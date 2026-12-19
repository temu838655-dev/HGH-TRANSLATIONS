#include <jni.h>
#include "../../native-core/hgh.h"
JNIEXPORT jint JNICALL Java_vn_hgh_Main_port(JNIEnv *e,jclass c,jboolean v){return hgh_port(v);}
JNIEXPORT jstring JNICALL Java_vn_hgh_Main_search(JNIEnv *e,jclass c,jboolean v){return (*e)->NewStringUTF(e,hgh_search(v));}
JNIEXPORT jint JNICALL Java_vn_hgh_Main_status(JNIEnv *e,jclass c,jstring s){
 const char *p=(*e)->GetStringUTFChars(e,s,NULL);
 int r=hgh_status(p);
 (*e)->ReleaseStringUTFChars(e,s,p);
 return r;
}
