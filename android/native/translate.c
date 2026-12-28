// Small JNI bridge for the two pinned Marian encoder/decoder pairs.
// One translation worker owns every OrtSession. No text is passed to ORT.
#include <jni.h>
#include <stddef.h>
#include <stdlib.h>
#include <stdint.h>
#include <math.h>
#include "onnxruntime_c_api.h"

#define MT(name) Java_com_dog3c_field_PocketTranslator_##name
#define WIDTH 65001
#define MAXSRC 128
#define MAXDST 92
#define TRY(x) do { OrtStatus* failure=(x); if (failure) { a->ReleaseStatus(failure); goto finish; } } while(0)
typedef struct {
  const OrtApi *api;
  OrtEnv *env;
  OrtMemoryInfo *memory;
  OrtSession *encoder, *decoder;
} Machine;
static void release_machine(Machine *m) {
  if (!m) return;
  const OrtApi *a=m->api;
  if (m->decoder) a->ReleaseSession(m->decoder);
  if (m->encoder) a->ReleaseSession(m->encoder);
  if (m->memory) a->ReleaseMemoryInfo(m->memory);
  if (m->env) a->ReleaseEnv(m->env);
  free(m);
}
JNIEXPORT void JNICALL MT(closeModel)(JNIEnv *env,jclass cls,jlong raw) {
  release_machine((Machine*)(intptr_t)raw);
}
JNIEXPORT jlong JNICALL MT(openModel)(JNIEnv *env,jclass cls,jstring encoder,jstring decoder) {
  if (!encoder||!decoder) return 0;
  const OrtApi *a=OrtGetApiBase()->GetApi(ORT_API_VERSION);
  if (!a) return 0;
  Machine *m=calloc(1,sizeof(*m));
  if (!m) return 0;
  m->api=a;
  OrtSessionOptions *opts=NULL;
  const char *e=NULL, *d=NULL;
  int success=0;
  e=(*env)->GetStringUTFChars(env,encoder,NULL);
  if (!e) goto finish;
  d=(*env)->GetStringUTFChars(env,decoder,NULL);
  if (!d) goto finish;
  TRY(a->CreateEnv(ORT_LOGGING_LEVEL_FATAL,"field",&m->env));
  TRY(a->CreateSessionOptions(&opts));
  TRY(a->SetSessionGraphOptimizationLevel(opts,ORT_ENABLE_ALL));
  TRY(a->SetIntraOpNumThreads(opts,3));
  TRY(a->SetInterOpNumThreads(opts,1));
  TRY(a->AddSessionConfigEntry(opts,"session.intra_op.allow_spinning","0"));
  TRY(a->CreateCpuMemoryInfo(OrtArenaAllocator,OrtMemTypeDefault,&m->memory));
  TRY(a->CreateSession(m->env,e,opts,&m->encoder));
  TRY(a->CreateSession(m->env,d,opts,&m->decoder));
  success=1;
finish:
  if (d) (*env)->ReleaseStringUTFChars(env,decoder,d);
  if (e) (*env)->ReleaseStringUTFChars(env,encoder,e);
  if (opts) a->ReleaseSessionOptions(opts);
  if (!success) {release_machine(m);return 0;}
  return (jlong)(intptr_t)m;
}
JNIEXPORT jintArray JNICALL MT(runModel)(JNIEnv *env,jclass cls,jlong raw,jintArray source) {
  Machine *m=(Machine*)(intptr_t)raw;
  if (!m||!source) return NULL;
  const OrtApi *a=m->api;
  int n=(*env)->GetArrayLength(env,source);
  if (n<2||n>MAXSRC) return NULL;
  jint ids[MAXSRC],tokens[MAXDST];
  (*env)->GetIntArrayRegion(env,source,0,n,ids);
  if ((*env)->ExceptionCheck(env)) return NULL;
  int64_t src[MAXSRC],mask[MAXSRC],target[MAXDST+1]={65000};
  for(int i=0;i<n;i++) {
    if(ids[i]<0||ids[i]>=WIDTH) return NULL;
    src[i]=ids[i];mask[i]=1;
  }
  int64_t shape[2]={1,n};
  OrtValue *input=NULL,*attention=NULL,*hidden=NULL,*prior=NULL,*scores=NULL;
  OrtTensorTypeAndShapeInfo *layout=NULL;
  const char *enc_names[]={"input_ids","attention_mask"};
  const char *enc_result[]={"last_hidden_state"};
  const char *dec_names[]={"encoder_attention_mask","input_ids","encoder_hidden_states"};
  const char *dec_result[]={"logits"};
  jintArray result=NULL;
  int limit=n*3+14,count=0;
  if(limit>MAXDST)limit=MAXDST;
  TRY(a->CreateTensorWithDataAsOrtValue(m->memory,src,n*sizeof(*src),shape,2,ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64,&input));
  TRY(a->CreateTensorWithDataAsOrtValue(m->memory,mask,n*sizeof(*mask),shape,2,ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64,&attention));
  const OrtValue *args[]={input,attention};
  TRY(a->Run(m->encoder,NULL,enc_names,args,2,enc_result,1,&hidden));
  for(int t=0;t<limit;t++) {
    shape[1]=t+1;
    TRY(a->CreateTensorWithDataAsOrtValue(m->memory,target,(t+1)*sizeof(*target),shape,2,ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64,&prior));
    const OrtValue *values[]={attention,prior,hidden};
    TRY(a->Run(m->decoder,NULL,dec_names,values,3,dec_result,1,&scores));
    TRY(a->GetTensorTypeAndShape(scores,&layout));
    size_t elements=0;
    ONNXTensorElementDataType type;
    TRY(a->GetTensorShapeElementCount(layout,&elements));
    TRY(a->GetTensorElementType(layout,&type));
    a->ReleaseTensorTypeAndShapeInfo(layout);layout=NULL;
    if (elements!=(size_t)(t+1)*WIDTH||type!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT) goto finish;
    void *data=NULL;
    TRY(a->GetTensorMutableData(scores,&data));
    if (!data) goto finish;
    float *logits=(float*)data+(size_t)t*WIDTH;
    int best=0;
    for(int i=1;i<WIDTH-1;i++) if(logits[i]>logits[best]) best=i;
    if (!isfinite(logits[best])) goto finish;
    a->ReleaseValue(scores);scores=NULL;
    a->ReleaseValue(prior);prior=NULL;
    if(!best)break;
    target[t+1]=best;tokens[count++]=best;
    // Reject a decoder loop instead of presenting invented repeated clauses.
    for(int k=1;k<=8&&k*4<=count;k++){
      int repeated=1;
      for(int j=1;j<=k*3;j++) if(tokens[count-j]!=tokens[count-k-j]){repeated=0;break;}
      if(repeated) goto finish;
    }
  }
  if (count==0||count==limit)goto finish;
  result=(*env)->NewIntArray(env,count);
  if(result)(*env)->SetIntArrayRegion(env,result,0,count,tokens);
finish:
  if(layout)a->ReleaseTensorTypeAndShapeInfo(layout);
  if(scores)a->ReleaseValue(scores);
  if(prior)a->ReleaseValue(prior);
  if(hidden)a->ReleaseValue(hidden);
  if(attention)a->ReleaseValue(attention);
  if(input)a->ReleaseValue(input);
  return result;
}
