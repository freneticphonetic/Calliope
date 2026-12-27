// Calliope native runtime controls. GPL-3.0-or-later.
#include <jni.h>
#include <cstdlib>
#include <sstream>
#include <string>
#include "onnxruntime_cxx_api.h"
#if defined(__ANDROID__)
#include <android/NeuralNetworks.h>
#endif
static std::string Quote(const std::string &s) {
  std::string out="\"";
  for(unsigned char c:s) { if(c=='"'||c=='\\') out+='\\'; if(c>=32) out+=c; }
  return out+"\"";
}
extern "C" JNIEXPORT jstring JNICALL Java_dev_alex_calliope_NativeControl_providers(JNIEnv *env,jobject) {
  std::string out="[";bool first=true;
  for(const auto &p:Ort::GetAvailableProviders()) {if(!first)out+=",";first=false;out+=Quote(p);}
  out+="]";return env->NewStringUTF(out.c_str());
}
extern "C" JNIEXPORT void JNICALL Java_dev_alex_calliope_NativeControl_setProfilePrefix(JNIEnv *env,jobject,jstring value) {
  const char *p=env->GetStringUTFChars(value,nullptr);setenv("CALLIOPE_PROFILE_PREFIX",p,1);env->ReleaseStringUTFChars(value,p);
}
extern "C" JNIEXPORT jstring JNICALL Java_dev_alex_calliope_NativeControl_devices(JNIEnv *env,jobject) {
  std::string out="[";
#if defined(__ANDROID__)
  uint32_t count=0;
  if(ANeuralNetworks_getDeviceCount(&count)==ANEURALNETWORKS_NO_ERROR) {
    bool first=true;
    for(uint32_t i=0;i<count;++i) {
      ANeuralNetworksDevice *device=nullptr;const char *name="unknown";int32_t type=0;int64_t level=0;
      if(ANeuralNetworks_getDevice(i,&device)!=ANEURALNETWORKS_NO_ERROR)continue;
      ANeuralNetworksDevice_getName(device,&name);ANeuralNetworksDevice_getType(device,&type);ANeuralNetworksDevice_getFeatureLevel(device,&level);
      if(!first)out+=",";first=false;
      out+="{\"name\":"+Quote(name?name:"unknown")+",\"type\":"+std::to_string(type)+",\"featureLevel\":"+std::to_string(level)+"}";
    }
  }
#endif
  out+="]";return env->NewStringUTF(out.c_str());
}
