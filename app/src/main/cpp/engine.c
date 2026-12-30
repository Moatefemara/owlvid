// الوصلة بين جافا ومحرّك التشغيل mpv.
#include <jni.h>
#include <libavcodec/jni.h>
#include <mpv/client.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include <sys/system_properties.h>

JavaVM *owl_vm;
static mpv_handle *mpv;
static jclass cls;
static jmethodID on_event, on_prop;
static jobject surface;
static pthread_t thread;
static _Atomic double position, duration;

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *r)
{
    (void)r;
    owl_vm = vm;
    av_jni_set_java_vm(vm, NULL);
    JNIEnv *env;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return -1;
    jclass c = (*env)->FindClass(env, "com/owlvid/player/Native");
    if (!c) return -1;
    cls = (*env)->NewGlobalRef(env, c);
    on_event = (*env)->GetStaticMethodID(env, cls, "onEvent", "(II)V");
    on_prop = (*env)->GetStaticMethodID(env, cls, "onProp", "(Ljava/lang/String;[B)V");
    return JNI_VERSION_1_6;
}

// أسماء الملفات والعناوين ممكن يكون فيها رموز مش سليمة، فبتعدّي لجافا كبايتات وهي اللي بتقراها
static jbyteArray bytes(JNIEnv *env, const char *s)
{
    if (!s) return NULL;
    jsize n = (jsize)strlen(s);
    jbyteArray a = (*env)->NewByteArray(env, n);
    if (a) (*env)->SetByteArrayRegion(env, a, 0, n, (const jbyte *)s);
    return a;
}

static char *text(JNIEnv *env, jbyteArray a)
{
    if (!a) return NULL;
    jsize n = (*env)->GetArrayLength(env, a);
    char *s = malloc((size_t)n + 1);
    (*env)->GetByteArrayRegion(env, a, 0, n, (jbyte *)s);
    s[n] = 0;
    return s;
}

static void *events(void *arg)
{
    mpv_handle *h = arg;
    JNIEnv *env;
    JavaVMAttachArgs at = {JNI_VERSION_1_6, "owl events", NULL};
    if ((*owl_vm)->AttachCurrentThread(owl_vm, &env, &at) != JNI_OK) return NULL;
    while (1) {
        mpv_event *e = mpv_wait_event(h, -1);
        if (e->event_id == MPV_EVENT_SHUTDOWN) break;
        if (e->event_id == MPV_EVENT_PROPERTY_CHANGE) {
            mpv_event_property *p = e->data;
            if (!strcmp(p->name, "time-pos")) {
                if (p->format == MPV_FORMAT_DOUBLE) atomic_store(&position, *(double *)p->data);
                continue;
            }
            if (!strcmp(p->name, "duration")) {
                atomic_store(&duration, p->format == MPV_FORMAT_DOUBLE ? *(double *)p->data : 0);
                continue;
            }
            jstring n = (*env)->NewStringUTF(env, p->name);
            jbyteArray v = p->format == MPV_FORMAT_STRING ? bytes(env, *(char **)p->data) : NULL;
            (*env)->CallStaticVoidMethod(env, cls, on_prop, n, v);
            (*env)->DeleteLocalRef(env, n);
            if (v) (*env)->DeleteLocalRef(env, v);
        } else if (e->event_id == MPV_EVENT_FILE_LOADED || e->event_id == MPV_EVENT_PLAYBACK_RESTART || e->event_id == MPV_EVENT_START_FILE) {
            (*env)->CallStaticVoidMethod(env, cls, on_event, (jint)e->event_id, 0);
        } else if (e->event_id == MPV_EVENT_LOG_MESSAGE) {
            mpv_event_log_message *m = e->data;
            __android_log_print(ANDROID_LOG_INFO, "owlvid", "[%s] %s", m->prefix, m->text);
        } else if (e->event_id == MPV_EVENT_END_FILE) {
            mpv_event_end_file *f = e->data;
            (*env)->CallStaticVoidMethod(env, cls, on_event, (jint)e->event_id, (jint)(f->reason == MPV_END_FILE_REASON_ERROR ? f->error : 0));
        }
        if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionDescribe(env); (*env)->ExceptionClear(env); }
    }
    (*owl_vm)->DetachCurrentThread(owl_vm);
    return NULL;
}

#define FN(r, n) JNIEXPORT r JNICALL Java_com_owlvid_player_Native_##n

FN(jboolean, create)(JNIEnv *env, jclass c, jobjectArray options)
{
    (void)c;
    if (mpv) return JNI_TRUE;
    mpv_handle *h = mpv_create();
    if (!h) return JNI_FALSE;
    jsize n = (*env)->GetArrayLength(env, options);
    for (jsize i = 0; i + 1 < n; i += 2) {
        jstring k = (*env)->GetObjectArrayElement(env, options, i), v = (*env)->GetObjectArrayElement(env, options, i + 1);
        const char *ks = (*env)->GetStringUTFChars(env, k, NULL), *vs = (*env)->GetStringUTFChars(env, v, NULL);
        mpv_set_option_string(h, ks, vs);
        (*env)->ReleaseStringUTFChars(env, k, ks);
        (*env)->ReleaseStringUTFChars(env, v, vs);
        (*env)->DeleteLocalRef(env, k);
        (*env)->DeleteLocalRef(env, v);
    }
    if (mpv_initialize(h) < 0) {
        mpv_terminate_destroy(h);
        return JNI_FALSE;
    }
    char level[PROP_VALUE_MAX] = ""; // للتجارب: setprop debug.owlvid v
    __system_property_get("debug.owlvid", level);
    mpv_request_log_messages(h, level[0] ? level : "no");
    mpv_observe_property(h, 0, "time-pos", MPV_FORMAT_DOUBLE);
    mpv_observe_property(h, 0, "duration", MPV_FORMAT_DOUBLE);
    static const char *const text_props[] = {"pause", "eof-reached", "paused-for-cache", "track-list", "video-out-params", "chapter-list", "speed", "hwdec-current", NULL};
    for (int i = 0; text_props[i]; i++) mpv_observe_property(h, 0, text_props[i], MPV_FORMAT_STRING);
    mpv = h;
    pthread_create(&thread, NULL, events, h);
    return JNI_TRUE;
}

FN(jdouble, position)(JNIEnv *env, jclass c) { (void)env; (void)c; return atomic_load(&position); }
FN(jdouble, duration)(JNIEnv *env, jclass c) { (void)env; (void)c; return atomic_load(&duration); }
FN(void, clearTime)(JNIEnv *env, jclass c, jdouble at) { (void)env; (void)c; atomic_store(&position, at); atomic_store(&duration, 0); }

FN(jint, command)(JNIEnv *env, jclass c, jobjectArray args, jboolean wait)
{
    (void)c;
    if (!mpv) return -1;
    jsize n = (*env)->GetArrayLength(env, args);
    char **a = calloc((size_t)n + 1, sizeof(char *));
    for (jsize i = 0; i < n; i++) {
        jbyteArray s = (*env)->GetObjectArrayElement(env, args, i);
        a[i] = text(env, s);
        (*env)->DeleteLocalRef(env, s);
    }
    int r = wait ? mpv_command(mpv, (const char **)a) : mpv_command_async(mpv, 0, (const char **)a);
    for (jsize i = 0; i < n; i++) free(a[i]);
    free(a);
    return r;
}

FN(jint, set)(JNIEnv *env, jclass c, jstring name, jbyteArray value)
{
    (void)c;
    if (!mpv) return -1;
    const char *k = (*env)->GetStringUTFChars(env, name, NULL);
    char *v = text(env, value);
    int r = mpv_set_property_async(mpv, 0, k, MPV_FORMAT_STRING, &v);
    free(v);
    (*env)->ReleaseStringUTFChars(env, name, k);
    return r;
}

FN(jbyteArray, get)(JNIEnv *env, jclass c, jstring name)
{
    (void)c;
    if (!mpv) return NULL;
    const char *k = (*env)->GetStringUTFChars(env, name, NULL);
    char *v = mpv_get_property_string(mpv, k);
    (*env)->ReleaseStringUTFChars(env, name, k);
    jbyteArray r = bytes(env, v);
    mpv_free(v);
    return r;
}

FN(void, attach)(JNIEnv *env, jclass c, jobject s, jint w, jint h)
{
    (void)c;
    if (!mpv) return;
    jobject old = surface;
    surface = (*env)->NewGlobalRef(env, s);
    int64_t wid = (int64_t)(intptr_t)surface;
    char size[32];
    snprintf(size, sizeof size, "%dx%d", w, h);
    mpv_set_property_string(mpv, "android-surface-size", size);
    mpv_set_option(mpv, "wid", MPV_FORMAT_INT64, &wid);
    mpv_set_property_string(mpv, "force-window", "yes");
    mpv_set_property_string(mpv, "vo", "gpu");
    if (old) (*env)->DeleteGlobalRef(env, old);
}

// بيستنى لحد ما الرسم يقف فعلًا، لأن أندرويد بيشيل السطح بعدها على طول
FN(void, detach)(JNIEnv *env, jclass c)
{
    (void)c;
    if (!mpv || !surface) return;
    mpv_set_property_string(mpv, "vo", "null");
    mpv_set_property_string(mpv, "force-window", "no");
    int64_t wid = 0;
    mpv_set_option(mpv, "wid", MPV_FORMAT_INT64, &wid);
    (*env)->DeleteGlobalRef(env, surface);
    surface = NULL;
}

FN(jstring, error)(JNIEnv *env, jclass c, jint code) { (void)c; return (*env)->NewStringUTF(env, mpv_error_string(code)); }
