from pathlib import Path
import numpy as np,json,re,math,time,wave,hashlib
from ai_edge_litert.interpreter import Interpreter
root=Path(__file__).resolve().parents[1]/'app/src/main/assets/matcha';config=json.loads((root/'config.json').read_text())
import gzip
lex={}
for line in (root/'g2p_dict.txt').open():
 if '\t' in line:
  k,v=line.rstrip('\n').split('\t',1);lex[k]=v
symbols={s:i for i,s in enumerate(config['symbols'])};emb=np.fromfile(root/'emb.bin',dtype='<f4').reshape(178,192)
models={}
stage_ms={}
for name in ['textenc','decoder','vocoder']:
 it=Interpreter(model_path=str(root/f'matcha_{name}_fp16.tflite'),num_threads=4);it.allocate_tensors();models[name]=it

def run(name,*values):
 it=models[name]
 for d,x in zip(it.get_input_details(),values):it.set_tensor(d['index'],x.astype(np.float32).reshape(d['shape']))
 started_stage=time.monotonic();it.invoke();stage_ms[name]=stage_ms.get(name,0)+(time.monotonic()-started_stage)*1000
 return [it.get_tensor(d['index']).copy() for d in it.get_output_details()]
def synth(text,speed=1.0):
 ipa=' '.join(lex[w] if w in lex else w for w in re.findall('[a-z]+',text.lower()))+'.'
 ph=[symbols[c] for c in ipa if c in symbols];assert len(ph)<=127
 ids=np.zeros(256,dtype=np.int32);ids[1:2*len(ph):2]=ph
 mask=(np.arange(256)<len(ph)*2+1).astype(np.float32)
 mu,logw=run('textenc',emb[ids],mask);mu=mu[0];logw=logw.reshape(-1)
 dur=np.ceil(np.exp(logw)*mask)*.95/speed;cum=np.cumsum(dur);length=int(cum[-1]);assert 1<=length<=512
 muy=np.zeros((80,512),np.float32);muy[:,:length]=mu[:,np.searchsorted(cum,np.arange(length),'right').clip(max=255)]
 mm=(np.arange(512)<length).astype(np.float32);x=np.zeros((80,512),np.float32);x[:,:length]=np.random.default_rng(42).standard_normal((80,length)).astype(np.float32)
 for step in range(10):
  e=1000*(step/10)*np.exp(np.arange(80)*(-math.log(10000)/79));t=np.concatenate([np.sin(e),np.cos(e)]).astype(np.float32)
  x+=.1*run('decoder',x,muy,t,mm)[0].reshape(80,512)
 mel=np.zeros((80,512),np.float32);mel[:,:length]=x[:,:length]*2.116101-5.536622
 out=run('vocoder',mel)[0].reshape(-1)[:length*256]
 assert np.isfinite(out).all() and np.max(np.abs(out))>1e-6
 assert np.mean(np.abs(out)>=.999)<.1
 return out,mel
started=time.monotonic();audio,mel=synth('Please preserve the beginning of every word.',1.235/.981);elapsed=time.monotonic()-started
out=Path(__file__).resolve().parents[1]/'matcha-validation-output';out.mkdir(exist_ok=True)
with wave.open(str(out/'Calliope-Matcha-Voice-Sample.wav'),'wb') as w:
 w.setnchannels(1);w.setsampwidth(2);w.setframerate(22050);w.writeframes((np.clip(audio,-1,1)*32767).astype('<i2').tobytes())
np.save(out/'reference_mel.npy',mel)
r={'stage_invoke_ms':stage_ms,'litert_version':__import__('importlib.metadata',fromlist=['version']).version('ai-edge-litert'),'environment':'Linux x86_64, LiteRT CPU. Not a phone or TPU test.','text':'Please preserve the beginning of every word.','sample_rate':22050,'samples':int(audio.size),'audio_seconds':float(audio.size/22050),'elapsed_seconds':elapsed,'waveform_finite':True,'peak':float(np.max(np.abs(audio))),'model_files':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in root.iterdir()}}
(Path(__file__).resolve().parents[1]/'MATCHA-CPU-VALIDATION.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
