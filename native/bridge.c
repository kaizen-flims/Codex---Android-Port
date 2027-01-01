#include <jni.h>
#include <stdbool.h>
#include <stddef.h>
extern bool valid(const jbyte *, size_t);
typedef struct {
  JNIEnv *env;
  jbyteArray result;
} Output;
extern void diff(const jbyte *, size_t, const jbyte *, size_t, void *,
                 void (*)(void *, const jbyte *, size_t));

static void emit(void *ctx, const jbyte *s, size_t size) {
  Output *out = ctx;
  JNIEnv *e = out->env;
  out->result = (*e)->NewByteArray(e, size);
  if (out->result)
    (*e)->SetByteArrayRegion(e, out->result, 0, size, s);
}
JNIEXPORT jboolean JNICALL Java_io_kaizen_codex_Tree_valid(JNIEnv *e, jclass c,
                                                           jbyteArray a) {
  jbyte *p = (*e)->GetByteArrayElements(e, a, NULL);
  if (!p)
    return JNI_FALSE;
  bool ok = valid(p, (*e)->GetArrayLength(e, a));
  (*e)->ReleaseByteArrayElements(e, a, p, JNI_ABORT);
  return ok;
}
JNIEXPORT jbyteArray JNICALL Java_io_kaizen_codex_Tree_diff(JNIEnv *e, jclass c,
                                                            jbyteArray a,
                                                            jbyteArray b) {
  Output out = {e, NULL};
  jbyte *p = (*e)->GetByteArrayElements(e, a, NULL);
  if (!p)
    return NULL;
  jbyte *q = (*e)->GetByteArrayElements(e, b, NULL);
  if (q) {
    diff(p, (*e)->GetArrayLength(e, a), q, (*e)->GetArrayLength(e, b), &out,
         emit);
    (*e)->ReleaseByteArrayElements(e, b, q, JNI_ABORT);
  }
  (*e)->ReleaseByteArrayElements(e, a, p, JNI_ABORT);
  return out.result;
}
