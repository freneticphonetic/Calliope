package dev.alex.calliope

import android.content.*
import android.os.*
import java.io.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Native inference lives in a separate process, with PCM over a pipe, not Binder. */
class ComputeClient(context: Context) : ServiceConnection {
    private val app=context.applicationContext
    @Volatile private var remote: Messenger?=null
    @Volatile private var connected=CountDownLatch(1)
    @Volatile private var closed=false
    @Volatile private var reader: ParcelFileDescriptor?=null
    @Volatile private var activeJob=0
    @Volatile private var remotePid=0
    private val bound=app.bindService(Intent(app,ComputeService::class.java),this,Context.BIND_AUTO_CREATE)
    companion object { private val ids=AtomicInteger(1) }
    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { remote=Messenger(binder); connected.countDown() }
    override fun onServiceDisconnected(name: ComponentName?) { remote=null; connected=CountDownLatch(1) }
    private fun connection(cancelled: ()->Boolean): Messenger {
        val deadline=SystemClock.elapsedRealtime()+15000
        while(!closed && !cancelled() && SystemClock.elapsedRealtime()<deadline) {
            remote?.let { return it }
            connected.await(50,TimeUnit.MILLISECONDS)
        }
        throw IOException("Compute connection unavailable")
    }
    private fun open(command: Int,bundle: Bundle,cancelled: ()->Boolean): DataInputStream {
        val service=connection(cancelled)
        val pipes=ParcelFileDescriptor.createPipe()
        val id=ids.getAndIncrement(); activeJob=id; reader=pipes[0]
        try {
            bundle.putInt("job",id);bundle.putParcelable("output",pipes[1])
            service.send(Message.obtain(null,command).apply { data=bundle })
        } catch(e: Exception) { pipes[0].close();throw e }
        finally { pipes[1].close() }
        return DataInputStream(BufferedInputStream(ParcelFileDescriptor.AutoCloseInputStream(pipes[0])))
    }
    fun cancelActive() {
        try { remote?.send(Message.obtain(null,ComputeWire.CANCEL).apply { arg1=activeJob }) } catch(_:Exception) {}
        try { reader?.close() } catch(_:Exception) {}
        reader=null
    }
    fun synthesize(data: Bundle, output: SpeechStream, settings: EngineSettings) {
        val gate=DeliveryGate(output::emit)
        if(data.getString("backend") in listOf("cpu","kokoro-stream") && !gate.primeCpu()) return
        for(attempt in 0..1) {
            gate.beginAttempt()
            try {
                open(ComputeWire.SYNTH,Bundle(data)) { output.isStopped() }.use { input ->
                    while(!output.isStopped()) when(val packet=ComputeWire.read(input)) {
                        is ComputeWire.Packet.ProcessId -> { remotePid=packet.pid;if(!output.emit(SpeechStream.Event.Job(activeJob))) return }
                        is ComputeWire.Packet.Start -> {
                            if(!gate.format(packet.sampleRate,data.getString("backend")=="cpu")) return
                        }
                        is ComputeWire.Packet.Lead -> gate.leading(packet.bytes)
                        is ComputeWire.Packet.Info -> settings.recordInfo(packet.json)
                        is ComputeWire.Packet.Audio -> {
                            if(!gate.delivered) {
                                settings.recordInfo(org.json.JSONObject().put("job",activeJob)
                                    .put("requestToFirstDeliveredMs",SystemClock.elapsedRealtime()-data.getLong("requestedAt",SystemClock.elapsedRealtime())).toString())
                            }
                            if(!gate.audio(packet.bytes)) return
                        }
                        is ComputeWire.Packet.Error -> throw IOException(packet.message)
                        ComputeWire.Packet.End -> {
                            gate.finish()
                            return
                        }
                    }
                }
                return
            } catch(e: Exception) {
                if(output.isStopped()) return
                val experimental=data.getString("backend")!="cpu"
                if(experimental) settings.quarantine()
                if(attempt==0 && !gate.delivered && experimental) {
                    // Retry only before any speech was delivered, avoiding duplicated words.
                    data.putString("backend","cpu");data.putInt("threads",2)
                } else throw e
            } finally { cancelActive() }
        }
    }
    fun probe(profile: Profile,preferTpu: Boolean=false,onProgress: (String)->Unit): String {
        var result=""
        try {
            open(ComputeWire.PROBE,Bundle().apply { putString("profile",profile.json().toString());putBoolean("preferTpu",preferTpu) }) { closed }.use { input ->
                while(!closed) when(val packet=ComputeWire.read(input)) {
                    is ComputeWire.Packet.ProcessId -> remotePid=packet.pid
                    is ComputeWire.Packet.Info -> { result=packet.json;onProgress(result) }
                    is ComputeWire.Packet.Error -> throw IOException(packet.message)
                    ComputeWire.Packet.End -> return result
                    else -> error("Unexpected probe record")
                }
            }
        } finally { cancelActive() }
        throw IOException("Tuning cancelled")
    }
    fun abortProbe() {
        EngineSettings(app).quarantine()
        val pid=remotePid
        if(pid>0 && pid!=Process.myPid() && remote?.binder?.isBinderAlive==true) Process.killProcess(pid)
        cancelActive()
    }
    fun close() { closed=true;cancelActive();if(bound) app.unbindService(this) }
}
