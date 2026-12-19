#include <jni.h>
#include "../../native-core/ps.h"
#define PLAY(name) Java_vn_hgh_Play_##name
JNIEXPORT jboolean JNICALL PLAY(wake)(JNIEnv *env,jclass c,jstring host,jboolean ps5,jbyteArray key){
    if(!key||(*env)->GetArrayLength(env,key)!=32)return JNI_FALSE;
    uint8_t bytes[32];
    (*env)->GetByteArrayRegion(env,key,0,32,(jbyte*)bytes);
    const char *address=(*env)->GetStringUTFChars(env,host,NULL);
    if(!address)return JNI_FALSE;
    int ok=hgh_wake(address,ps5,bytes);
    (*env)->ReleaseStringUTFChars(env,host,address);
    return ok;
}
JNIEXPORT jbyteArray JNICALL PLAY(pair)(JNIEnv *env,jclass c,jstring host,jboolean ps5,jbyteArray id,jint pin){
    if(!id||(*env)->GetArrayLength(env,id)!=8)return NULL;
    uint8_t user[8],result[32];
    (*env)->GetByteArrayRegion(env,id,0,8,(jbyte*)user);
    const char *address=(*env)->GetStringUTFChars(env,host,NULL);
    if(!address)return NULL;
    int ok=hgh_pair(address,ps5,user,pin,result);
    (*env)->ReleaseStringUTFChars(env,host,address);
    if(!ok)return NULL;
    jbyteArray out=(*env)->NewByteArray(env,32);
    if(out)(*env)->SetByteArrayRegion(env,out,0,32,(jbyte*)result);
    return out;
}
JNIEXPORT jlong JNICALL PLAY(open)(JNIEnv *env,jclass c,jstring host,jboolean ps5,jbyteArray key,jint height,jint fps,jint bitrate){
    if(!key||(*env)->GetArrayLength(env,key)!=32)return 0;
    uint8_t data[32];
    (*env)->GetByteArrayRegion(env,key,0,32,(jbyte*)data);
    const char *address=(*env)->GetStringUTFChars(env,host,NULL);
    if(!address)return 0;
    HGHPlay *p=hgh_open(address,ps5,data,height,fps,bitrate);
    (*env)->ReleaseStringUTFChars(env,host,address);
    return (jlong)(intptr_t)p;
}
JNIEXPORT jint JNICALL PLAY(read)(JNIEnv *env,jclass c,jlong ptr,jboolean audio,jobject out){
    return hgh_read((HGHPlay*)(intptr_t)ptr,audio,(*env)->GetDirectBufferAddress(env,out),(*env)->GetDirectBufferCapacity(env,out));
}
JNIEXPORT void JNICALL PLAY(input)(JNIEnv *env,jclass c,jlong ptr,jint mask,jint lx,jint ly,jint rx,jint ry,jint lt,jint rt){
    hgh_input((HGHPlay*)(intptr_t)ptr,mask,lx,ly,rx,ry,lt,rt);
}
JNIEXPORT void JNICALL PLAY(close)(JNIEnv *env,jclass c,jlong ptr){hgh_close((HGHPlay*)(intptr_t)ptr);}
