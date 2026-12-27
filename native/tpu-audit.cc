// GPL-3.0-or-later. Audit an explicitly selected NNAPI delegate through its public C ABI.
#include <jni.h>
#include <cstdint>
#include "tflite/c/common.h"
struct Audit {
  TfLiteDelegate wrapper{};
  TfLiteDelegate *target=nullptr;
  int partitions=0, operators=0, preparation_status=-1;
};
static Audit* State(TfLiteDelegate* d) { return static_cast<Audit*>(d->data_); }
static TfLiteStatus Prepare(TfLiteContext* ctx,TfLiteDelegate* wrapper) {
  auto *s=State(wrapper);s->partitions=0;s->operators=0;
  TfLiteStatus status=s->target->Prepare(ctx,s->target);s->preparation_status=status;
  if(status!=kTfLiteOk)return status;
  TfLiteIntArray* plan=nullptr;
  if(ctx->GetExecutionPlan(ctx,&plan)!=kTfLiteOk||!plan) return kTfLiteError;
  for(int i=0;i<plan->size;++i) {
    TfLiteNode* node=nullptr;TfLiteRegistration* registration=nullptr;
    if(ctx->GetNodeAndRegistration(ctx,plan->data[i],&node,&registration)!=kTfLiteOk) return kTfLiteError;
    if(node && node->delegate==s->target) {
      ++s->partitions;
      auto *parameters=static_cast<TfLiteDelegateParams*>(node->builtin_data);
      if(parameters && parameters->nodes_to_replace) s->operators+=parameters->nodes_to_replace->size;
    }
  }
  return status;
}
static TfLiteStatus CopyFrom(TfLiteContext* c,TfLiteDelegate* d,TfLiteBufferHandle h,TfLiteTensor* t) {
 auto *s=State(d);return s->target->CopyFromBufferHandle?s->target->CopyFromBufferHandle(c,s->target,h,t):kTfLiteError;
}
static TfLiteStatus CopyTo(TfLiteContext* c,TfLiteDelegate* d,TfLiteBufferHandle h,TfLiteTensor* t) {
 auto *s=State(d);return s->target->CopyToBufferHandle?s->target->CopyToBufferHandle(c,s->target,h,t):kTfLiteError;
}
static void FreeHandle(TfLiteContext* c,TfLiteDelegate* d,TfLiteBufferHandle* h) {
 auto *s=State(d);if(s->target->FreeBufferHandle)s->target->FreeBufferHandle(c,s->target,h);
}
extern "C" JNIEXPORT jlong JNICALL Java_dev_alex_calliope_TpuAudit_create(JNIEnv* env,jobject,jlong handle) {
 auto *target=reinterpret_cast<TfLiteDelegate*>(handle);
 if(!target || !target->Prepare || target->opaque_delegate_builder) {
  env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),"Unsupported NNAPI delegate ABI");return 0;
 }
 auto *s=new Audit();s->target=target;s->wrapper.data_=s;s->wrapper.Prepare=Prepare;
 s->wrapper.flags=target->flags;s->wrapper.CopyFromBufferHandle=CopyFrom;s->wrapper.CopyToBufferHandle=CopyTo;s->wrapper.FreeBufferHandle=FreeHandle;
 return reinterpret_cast<jlong>(&s->wrapper);
}
extern "C" JNIEXPORT jintArray JNICALL Java_dev_alex_calliope_TpuAudit_counts(JNIEnv* env,jobject,jlong handle) {
 auto *s=State(reinterpret_cast<TfLiteDelegate*>(handle));jint data[]={s->partitions,s->operators,s->preparation_status};
 auto out=env->NewIntArray(3);env->SetIntArrayRegion(out,0,3,data);return out;
}
extern "C" JNIEXPORT void JNICALL Java_dev_alex_calliope_TpuAudit_destroy(JNIEnv*,jobject,jlong handle) {
 if(handle)delete State(reinterpret_cast<TfLiteDelegate*>(handle));
}
