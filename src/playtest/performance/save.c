/* Lab only. Produce one complete zlib stream or reject it before region I/O. */
#include <jni.h>
#include <libdeflate.h>
#include <stdlib.h>

JNIEXPORT jint JNICALL Java_SaveLab_encode(JNIEnv *env, jclass cls, jbyteArray source,
                                           jbyteArray target, jint level) {
    (void)cls;
    if (!source || !target || (level != 6 && level != 7)) return -1;
    jsize len = (*env)->GetArrayLength(env, source);
    jsize cap = (*env)->GetArrayLength(env, target);
    if (len <= 0 || len > (2 << 20) || cap <= 0 || cap > 255 * 4096 - 5) return -1;
    struct libdeflate_compressor *codec = libdeflate_alloc_compressor(level);
    if (!codec) return -1;
    unsigned char *in = malloc((size_t)len);
    unsigned char *out = malloc((size_t)cap);
    jint result = -1;
    if (in && out) {
        (*env)->GetByteArrayRegion(env, source, 0, len, (jbyte *)in);
        if (!(*env)->ExceptionCheck(env)) {
            size_t n = libdeflate_zlib_compress(codec, in, (size_t)len, out, (size_t)cap);
            if (n > 0 && n <= (size_t)cap) {
                (*env)->SetByteArrayRegion(env, target, 0, (jsize)n, (const jbyte *)out);
                if (!(*env)->ExceptionCheck(env)) result = (jint)n;
            }
        }
    }
    free(in);
    free(out);
    libdeflate_free_compressor(codec);
    return result;
}
