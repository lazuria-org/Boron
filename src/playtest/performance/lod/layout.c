/* Private Lab bridge. Timing includes both transfers at the Java call site. */
#include <jni.h>
#include "crest/capsule.h"

JNIEXPORT void JNICALL Java_Layout_reduce(JNIEnv *env, jclass type, jobject source, jobject target) {
  (void)type;
  jlong n = (*env)->GetDirectBufferCapacity(env, source);
  if (n != 53125 * 16 || (*env)->GetDirectBufferCapacity(env, target) != n / 4)
    return;
  const unsigned char *in = (*env)->GetDirectBufferAddress(env, source);
  unsigned char *out = (*env)->GetDirectBufferAddress(env, target);
  if (!in || !out)
    return;
  unsigned char scratch[4] = {0};
  for (int i=0; i<53125; i++)
    crest(in+16*i, out+4*i, scratch);
}
