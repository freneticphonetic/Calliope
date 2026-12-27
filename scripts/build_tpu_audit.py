#!/usr/bin/env python3
from pathlib import Path
import os,subprocess,sys,tempfile
ROOT=Path(__file__).resolve().parents[1]
if '--host-test' in sys.argv:
 java=Path(os.environ['JAVA_HOME'])
 with tempfile.TemporaryDirectory() as d:
  binary=Path(d)/'audit-test'
  subprocess.check_call(['g++','-std=c++17','-I'+str(ROOT/'native/tflite-exact'),'-I'+str(java/'include'),'-I'+str(java/'include/linux'),str(ROOT/'native/tests/tpu-audit-test.cc'),'-o',str(binary)])
  subprocess.check_call([str(binary)])
else:
 ndk=os.environ.get('ANDROID_NDK_HOME') or os.environ.get('ANDROID_NDK_ROOT')
 assert ndk,'Set ANDROID_NDK_HOME to NDK 27.2.12479018'
 compiler=Path(ndk)/'toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang++'
 output=ROOT/'app/src/main/jniLibs/arm64-v8a/libcalliope-tpu-audit.so';output.parent.mkdir(parents=True,exist_ok=True)
 subprocess.check_call([str(compiler),'-std=c++17','-O2','-shared','-fPIC','-static-libstdc++','-Wl,-z,max-page-size=16384','-I'+str(ROOT/'native/tflite-exact'),str(ROOT/'native/tpu-audit.cc'),'-o',str(output)])
 print('Built audited, named-NNAPI delegate bridge for Android ARM64')
