#!/usr/bin/env python3
"""Rebuild Calliope's Android ARM64 NNAPI-enabled runtime. No global installation."""
from pathlib import Path
import os,sys,tempfile,subprocess,zipfile,tarfile,shutil,hashlib,json,urllib.request
ROOT=Path(__file__).resolve().parents[1]
lock=json.loads((ROOT/'dependencies.lock.json').read_text())
def sha(p):
 h=hashlib.sha256()
 with p.open('rb') as f:
  for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
 return h.hexdigest()
original=ROOT/'app/libs/sherpa-onnx-1.12.14.aar'
if not original.exists():
 original.parent.mkdir(parents=True,exist_ok=True)
 urllib.request.urlretrieve(lock['runtime']['url'],original)
assert sha(original)==lock['runtime']['sha256'],'Original runtime hash mismatch'
ndk=os.environ.get('ANDROID_NDK_HOME') or os.environ.get('ANDROID_NDK_ROOT')
if not ndk:
 sdk=os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
 if sdk: ndk=str(Path(sdk)/'ndk/27.2.12479018')
assert ndk and Path(ndk).is_dir(),'Install NDK 27.2.12479018 and set ANDROID_NDK_HOME'
cmake=shutil.which('cmake');ninja=shutil.which('ninja');assert cmake and ninja,'Install CMake 3.31.6 and Ninja'
with tempfile.TemporaryDirectory(prefix='calliope-native-') as directory:
 work=Path(directory);source=work/'sherpa-onnx-1.12.14'
 archive=ROOT/'licenses/sherpa-onnx-v1.12.14-source.tar.gz'
 assert sha(archive)==lock['native_source_sha256']
 with tarfile.open(archive) as tar:tar.extractall(work,filter='data')
 subprocess.check_call([sys.executable,str(ROOT/'native/patch_native.py'),str(source)])
 shutil.copyfile(ROOT/'native/calliope-control.cc',source/'sherpa-onnx/jni/calliope-control.cc')
 shutil.copyfile(ROOT/'licenses/espeak-ng-source.zip',source/'espeak-ng-f6fed6c58b5e0998b8e68c6610125e2d07d595a7.zip')
 lib=work/'ort';lib.mkdir()
 with zipfile.ZipFile(original) as z:(lib/'libonnxruntime.so').write_bytes(z.read('jni/arm64-v8a/libonnxruntime.so'))
 env=os.environ.copy();env['SHERPA_ONNXRUNTIME_INCLUDE_DIR']=str(ROOT/'native/ort-include');env['SHERPA_ONNXRUNTIME_LIB_DIR']=str(lib)
 options=['-G','Ninja','-S',str(source),'-B',str(work/'build'),'-DCMAKE_MAKE_PROGRAM='+ninja,
  '-DCMAKE_TOOLCHAIN_FILE='+str(Path(ndk)/'build/cmake/android.toolchain.cmake'),'-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-29','-DANDROID_STL=c++_static','-DCMAKE_BUILD_TYPE=Release',
  '-DSHERPA_ONNX_ENABLE_JNI=ON','-DSHERPA_ONNX_ENABLE_C_API=OFF','-DSHERPA_ONNX_ENABLE_BINARY=OFF','-DSHERPA_ONNX_BUILD_C_API_EXAMPLES=OFF','-DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF','-DSHERPA_ONNX_ENABLE_WEBSOCKET=OFF','-DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF','-DBUILD_SHARED_LIBS=OFF']
 subprocess.check_call([cmake]+options,env=env)
 subprocess.check_call([cmake,'--build',str(work/'build'),'--target','sherpa-onnx-jni','-j',str(min(6,os.cpu_count() or 2))],env=env)
 binary=work/'build/lib/libsherpa-onnx-jni.so'
 strip=Path(ndk)/'toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip'
 subprocess.check_call([str(strip),'--strip-unneeded',str(binary)])
 output=ROOT/'app/libs/calliope-sherpa-1.12.14.aar'
 with zipfile.ZipFile(original) as old,zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED) as z:
  for n in old.namelist():
   if not n.startswith('jni/') or n=='jni/arm64-v8a/libonnxruntime.so':z.writestr(n,old.read(n))
  z.write(binary,'jni/arm64-v8a/libsherpa-onnx-jni.so')
 lock['custom_runtime_sha256']=sha(output)
 (ROOT/'dependencies.lock.json').write_text(json.dumps(lock,indent=2)+'\n')
 print('Built Android ARM64 runtime; updated its hash in dependencies.lock.json')
subprocess.check_call([sys.executable,str(ROOT/'scripts/build_tpu_audit.py')])
