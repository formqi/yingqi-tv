#include "leb_connection_api.h"
#include <jni.h>
#include <stdatomic.h>

extern void *malloc(size_t);
extern void *calloc(size_t,size_t);
extern void free(void*);
extern void *memcpy(void*,const void*,size_t);
extern int usleep(unsigned int);
typedef struct Frame {struct Frame *next;int kind,size;int64_t pts,dts;uint8_t data[];} Frame;
typedef struct {
 LebConnectionHandle *handle;
 LebCallback callbacks;
 LebConfig cfg;
 atomic_flag lock;
 atomic_int error;
 Frame *first,*last;
 int count,bytes;
 char url[];
} Session;
static void enter(Session *s){while(atomic_flag_test_and_set(&s->lock))usleep(40);}
static void leave(Session *s){atomic_flag_clear(&s->lock);}
static void sendFrame(Session *s,int kind,const void *data,size_t n,int64_t pts,int64_t dts){
 if(!data||!n||s->error)return;
 if(n>4*1024*1024){s->error=11;return;}
 Frame *f=malloc(sizeof(Frame)+n);
 if(!f){s->error=12;return;}
 f->next=NULL;f->kind=kind;f->size=n;f->pts=pts;f->dts=dts;memcpy(f->data,data,n);
 enter(s);
 if(s->count>=400||s->bytes>8*1024*1024){s->error=13;leave(s);free(f);return;}
 if(s->last)s->last->next=f;else s->first=f;
 s->last=f;s->count++;s->bytes+=n;
 leave(s);
}
static void vi(void *x,LebVideoInfo i){
 if(i.codec_type!=kH264){((Session*)x)->error=14;return;}
 if(i.extra_size<=sizeof(i.extra_data))sendFrame(x,1,i.extra_data,i.extra_size,0,0);
}
static void ai(void *x,LebAudioInfo i){
 if(i.codec_type!=kAAC){((Session*)x)->error=15;return;}
 if(i.extra_size<=sizeof(i.extra_data))sendFrame(x,2,i.extra_data,i.extra_size,0,0);
}
static void vf(void *x,LebEncodedVideoFrame f){sendFrame(x,f.is_keyframe?3:4,f.data,f.size,f.pts,f.dts);}
static void af(void *x,LebEncodedAudioFrame f){sendFrame(x,5,f.data,f.size,f.pts,f.dts);}
static void failure(void *x,LebErrorCode e){((Session*)x)->error=e;}
#define JNI(name) Java_local_footballroom_tv_LebSource_##name
JNIEXPORT jlong JNICALL JNI(connect)(JNIEnv *env,jclass c,jstring url){
 int len=(*env)->GetStringUTFLength(env,url);
 if(len<1||len>8192)return 0;
 Session *s=calloc(1,sizeof(Session)+len+1);if(!s)return 0;
 atomic_flag_clear(&s->lock);atomic_init(&s->error,0);
 (*env)->GetStringUTFRegion(env,url,0,(*env)->GetStringLength(env,url),s->url);
 s->callbacks=(LebCallback){.onVideoInfo=vi,.onAudioInfo=ai,.onEncodedVideo=vf,.onEncodedAudio=af,.onError=failure};
 s->cfg=(LebConfig){.stream_url=s->url,.signal_address="webrtc-dk.tliveplay.com",.receive_video=1,.receive_audio=1,.enable_aac=1,.enable_flex_fec=1,.stats_period_ms=1000,.max_jitter_delay_ms=3000,.min_jitter_delay_ms=200,.max_output_speed=1.2f,.min_output_speed=.9f,.enable_minisdp=1,.open_timeout_ms=9000};
 s->handle=OpenLebConnection(s,kWarning);
 if(!s->handle){free(s);return 0;}
 RegisterLebCallback(s->handle,&s->callbacks);StartLebConnection(s->handle,s->cfg);
 return (jlong)(uintptr_t)s;
}
JNIEXPORT jbyteArray JNICALL JNI(next)(JNIEnv *env,jclass c,jlong ptr,jlongArray out){
 Session *s=(Session*)(uintptr_t)ptr;
 Frame *f=NULL;
 enter(s);f=s->first;
 if(f){s->first=f->next;if(!s->first)s->last=NULL;s->count--;s->bytes-=f->size;}
 leave(s);
 jlong meta[3]={f?f->kind:-s->error,f?f->pts:0,f?f->dts:0};
 (*env)->SetLongArrayRegion(env,out,0,3,meta);if(!f)return NULL;
 jbyteArray bytes=(*env)->NewByteArray(env,f->size);
 if(bytes)(*env)->SetByteArrayRegion(env,bytes,0,f->size,(const jbyte*)f->data);
 free(f);return bytes;
}
JNIEXPORT void JNICALL JNI(disconnect)(JNIEnv *env,jclass c,jlong ptr){
 Session *s=(Session*)(uintptr_t)ptr;
 StopLebConnection(s->handle);CloseLebConnection(s->handle);
 Frame *f=s->first;
 while(f){Frame *n=f->next;free(f);f=n;}
 free(s);
}
