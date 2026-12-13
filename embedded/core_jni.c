#include <jni.h>
#include <stdlib.h>
#include "core_host.h"
#define J(name) Java_org_tt2hd_embedded_EmbeddedCore_##name
static void error(JNIEnv *e,const char *msg){
 if(!(*e)->ExceptionCheck(e)){jclass c=(*e)->FindClass(e,"java/io/IOException");if(c)(*e)->ThrowNew(e,c,msg);}
}
JNIEXPORT void JNICALL J(nativeOpen)(JNIEnv *e,jclass cl,jstring lib,jstring dir,jbyteArray rom){
 (void)cl;const char *l=(*e)->GetStringUTFChars(e,lib,NULL);if(!l)return;
 const char *d=(*e)->GetStringUTFChars(e,dir,NULL);if(!d){(*e)->ReleaseStringUTFChars(e,lib,l);return;}
 jbyte *r=(*e)->GetByteArrayElements(e,rom,NULL);
 if(r){
  int rc=tt2_open(l,d,r,(size_t)(*e)->GetArrayLength(e,rom));
  (*e)->ReleaseByteArrayElements(e,rom,r,JNI_ABORT);
  if(rc)error(e,tt2_error());
 }
 (*e)->ReleaseStringUTFChars(e,dir,d);(*e)->ReleaseStringUTFChars(e,lib,l);
}
JNIEXPORT jobject JNICALL J(nativeStep)(JNIEnv *e,jclass cl,jint mask){
 (void)cl;tt2_frame f;
 if(tt2_step((unsigned)mask,&f)){error(e,tt2_error());return NULL;}
 jsize n=(jsize)(f.width*f.height),a=(jsize)(f.audio_frames*2);
 jintArray pixels=(*e)->NewIntArray(e,n);if(!pixels)return NULL;
 (*e)->SetIntArrayRegion(e,pixels,0,n,(const jint*)f.pixels);
 if((*e)->ExceptionCheck(e))return NULL;
 jshortArray audio=(*e)->NewShortArray(e,a);if(!audio)return NULL;
 (*e)->SetShortArrayRegion(e,audio,0,a,(const jshort*)f.audio);
 if((*e)->ExceptionCheck(e))return NULL;
 jclass k=(*e)->FindClass(e,"org/tt2hd/embedded/EmbeddedCore$Frame");if(!k)return NULL;
 jmethodID ctor=(*e)->GetMethodID(e,k,"<init>","(II[I[S)V");if(!ctor)return NULL;
 return (*e)->NewObject(e,k,ctor,(jint)f.width,(jint)f.height,pixels,audio);
}
JNIEXPORT jdoubleArray JNICALL J(nativeTiming)(JNIEnv *e,jclass cl){
 (void)cl;jdouble v[2]={tt2_fps(),tt2_sample_rate()};jdoubleArray a=(*e)->NewDoubleArray(e,2);if(a)(*e)->SetDoubleArrayRegion(e,a,0,2,v);return a;
}
JNIEXPORT jbyteArray JNICALL J(nativeSave)(JNIEnv *e,jclass cl){
 (void)cl;size_t n=tt2_state_size();if(!n){error(e,"Invalid state size");return NULL;}
 void *p=malloc(n);if(!p){error(e,"Out of memory");return NULL;}
 if(tt2_save(p,n)){free(p);error(e,tt2_error());return NULL;}
 jbyteArray a=(*e)->NewByteArray(e,(jsize)n);if(a)(*e)->SetByteArrayRegion(e,a,0,(jsize)n,(const jbyte*)p);free(p);return a;
}
JNIEXPORT void JNICALL J(nativeLoad)(JNIEnv *e,jclass cl,jbyteArray state){
 (void)cl;jbyte *s=(*e)->GetByteArrayElements(e,state,NULL);if(!s)return;
 int rc=tt2_load(s,(size_t)(*e)->GetArrayLength(e,state));
 (*e)->ReleaseByteArrayElements(e,state,s,JNI_ABORT);if(rc)error(e,tt2_error());
}
JNIEXPORT void JNICALL J(nativeClose)(JNIEnv *e,jclass cl){(void)e;(void)cl;tt2_close();}

JNIEXPORT jbyteArray JNICALL J(nativeReadSram)(JNIEnv *e,jclass cl){
 (void)cl;size_t n=tt2_sram_size();
 jbyteArray a=(*e)->NewByteArray(e,(jsize)n);if(!a||!n)return a;
 void *p=malloc(n);if(!p){error(e,"Out of memory");return NULL;}
 if(tt2_sram_read(p,n)){free(p);error(e,tt2_error());return NULL;}
 (*e)->SetByteArrayRegion(e,a,0,(jsize)n,(const jbyte*)p);free(p);return a;
}
JNIEXPORT void JNICALL J(nativeWriteSram)(JNIEnv *e,jclass cl,jbyteArray a){
 (void)cl;jbyte *p=(*e)->GetByteArrayElements(e,a,NULL);if(!p)return;
 int rc=tt2_sram_write(p,(size_t)(*e)->GetArrayLength(e,a));
 (*e)->ReleaseByteArrayElements(e,a,p,JNI_ABORT);if(rc)error(e,tt2_error());
}

#include "frame_packet.h"
JNIEXPORT jboolean JNICALL J(nativeHdAvailable)(JNIEnv *e,jclass cl){(void)e;(void)cl;return tt2_hd_available()?JNI_TRUE:JNI_FALSE;}
JNIEXPORT jbyteArray JNICALL J(nativeHdSnapshot)(JNIEnv *e,jclass cl){
 (void)cl;uint8_t *p=malloc(TT2_PACKET_SIZE);if(!p){error(e,"Out of memory");return NULL;}
 size_t n=tt2_hd_snapshot(p,TT2_PACKET_SIZE);if(!n){free(p);return NULL;}
 jbyteArray a=(*e)->NewByteArray(e,(jsize)n);if(a)(*e)->SetByteArrayRegion(e,a,0,(jsize)n,(const jbyte*)p);free(p);return a;
}
