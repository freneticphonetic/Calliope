package dev.alex.calliope

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ModelInstallationTest {
    private val hashes = mapOf("model" to "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad") // abc
    private fun withRoot(test: (File) -> Unit) {
        val dir=Files.createTempDirectory("calliope-model-test").toFile()
        try { test(File(dir,"voice")) } finally { dir.deleteRecursively() }
    }
    @Test fun installIsVerifiedAndResidentDataIsReused() = withRoot { root ->
        ModelInstallation.ensure(root,"1",hashes) { File(it,"model").writeText("abc") }
        ModelInstallation.ensure(root,"1",hashes) { error("Should reuse installed model") }
        assertEquals("abc",File(root,"model").readText())
    }
    @Test fun failedUpgradePreservesPreviousWorkingModel() = withRoot { root ->
        ModelInstallation.ensure(root,"old",hashes) { File(it,"model").writeText("abc") }
        try { ModelInstallation.ensure(root,"new",hashes) { File(it,"model").writeText("damaged") }; fail() }
        catch (_: IllegalStateException) {}
        assertEquals("abc",File(root,"model").readText()); assertEquals("old",File(root,".ready").readText())
    }
    @Test fun missingFileDespiteReadyMarkerRepairsFromBundledAssets() = withRoot { root ->
        root.mkdirs(); File(root,".ready").writeText("1")
        ModelInstallation.ensure(root,"1",hashes) { File(it,"model").writeText("abc") }
        assertEquals("abc",File(root,"model").readText())
    }
    @Test fun interruptedPublishRecoversBackupBeforeAttemptingUpgrade() = withRoot { root ->
        val backup=File(root.parentFile,root.name+".previous");backup.mkdirs()
        File(backup,"model").writeText("abc");File(backup,".ready").writeText("1")
        ModelInstallation.ensure(root,"1",hashes) { error("Recovered data should be used") }
        assertEquals("abc",File(root,"model").readText())
    }
}
