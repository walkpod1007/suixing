// A narrow JNI wrapper for Vosk's exported C API. One worker owns each recognizer.
#include <jni.h>
#include <stdint.h>

typedef struct VoskModel VoskModel;
typedef struct VoskRecognizer VoskRecognizer;
extern void vosk_set_log_level(int);
extern VoskModel *vosk_model_new(const char *);
extern void vosk_model_free(VoskModel *);
extern VoskRecognizer *vosk_recognizer_new(VoskModel *, float);
extern VoskRecognizer *vosk_recognizer_new_grm(VoskModel *, float, const char *);
extern void vosk_recognizer_set_words(VoskRecognizer *, int);
extern void vosk_recognizer_free(VoskRecognizer *);
extern int vosk_recognizer_accept_waveform(VoskRecognizer *,const char *,int);
extern const char *vosk_recognizer_partial_result(VoskRecognizer *);
extern const char *vosk_recognizer_result(VoskRecognizer *);
extern const char *vosk_recognizer_final_result(VoskRecognizer *);
#define S(name) Java_com_dog3c_field_OfflineVoice_##name
JNIEXPORT jlong JNICALL S(openNative)(JNIEnv *env,jclass cls,jstring path,jstring grammar){
  if(!path)return 0;
  const char *name=(*env)->GetStringUTFChars(env,path,NULL);
  if(!name)return 0;
  vosk_set_log_level(-1);
  VoskModel *model=vosk_model_new(name);
  (*env)->ReleaseStringUTFChars(env,path,name);
  if(!model)return 0;
  VoskRecognizer *rec=NULL;
  if(grammar){
    const char *words=(*env)->GetStringUTFChars(env,grammar,NULL);
    if(words){
      rec=vosk_recognizer_new_grm(model,16000.0f,words);
      (*env)->ReleaseStringUTFChars(env,grammar,words);
      if(rec)vosk_recognizer_set_words(rec,1);
    }
  }else rec=vosk_recognizer_new(model,16000.0f);
  vosk_model_free(model); // The recognizer retains a reference.
  return (jlong)(intptr_t)rec;
}
JNIEXPORT jbyteArray JNICALL S(decodeNative)(JNIEnv *env,jclass cls,jlong h,jbyteArray samples,jint n){
  VoskRecognizer *rec=(VoskRecognizer *)(intptr_t)h;
  if(!rec)return NULL;
  const char *json;
  if(!samples){json=vosk_recognizer_final_result(rec);}
  else{
    if(n<=0||n>32768||(n&1)||n>(*env)->GetArrayLength(env,samples))return NULL;
    char bytes[32768];
    (*env)->GetByteArrayRegion(env,samples,0,n,(jbyte *)bytes);
    if((*env)->ExceptionCheck(env))return NULL;
    int r=vosk_recognizer_accept_waveform(rec,bytes,n);
    if(r<0)return NULL;
    json=r?vosk_recognizer_result(rec):vosk_recognizer_partial_result(rec);
  }
  if(!json||__builtin_strlen(json)>1024*1024)return NULL;
  jsize bytes=(jsize)__builtin_strlen(json);
  jbyteArray out=(*env)->NewByteArray(env,bytes);
  if(out)(*env)->SetByteArrayRegion(env,out,0,bytes,(const jbyte*)json);
  return out;
}
JNIEXPORT void JNICALL S(closeNative)(JNIEnv *env,jclass cls,jlong h){
  if(h)vosk_recognizer_free((VoskRecognizer *)(intptr_t)h);
}
