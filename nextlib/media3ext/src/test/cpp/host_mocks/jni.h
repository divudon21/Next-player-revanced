#ifndef MOCK_JNI_H
#define MOCK_JNI_H

#include <cstddef>
#include <cstdint>

typedef int32_t jint;
typedef int64_t jlong;
typedef uint8_t jboolean;
typedef int8_t jbyte;
typedef jint jsize;

#define JNI_TRUE 1
#define JNI_FALSE 0
#define JNIEXPORT
#define JNICALL

struct _jobject {};
typedef _jobject *jobject;
struct _jclass : _jobject {};
typedef _jclass *jclass;
struct _jstring : _jobject {};
typedef _jstring *jstring;
struct _jbyteArray : _jobject {};
typedef _jbyteArray *jbyteArray;
struct _jfieldID {};
typedef _jfieldID *jfieldID;
struct _jmethodID {};
typedef _jmethodID *jmethodID;

struct JNIEnv {
    jboolean ExceptionCheck() { return JNI_FALSE; }
    void ExceptionDescribe() {}
    jobject NewGlobalRef(jobject o) { return o; }
    void DeleteGlobalRef(jobject) {}
    void DeleteLocalRef(jobject) {}
    jboolean IsSameObject(jobject a, jobject b) { return a == b ? JNI_TRUE : JNI_FALSE; }
    jclass GetObjectClass(jobject) {
        static _jclass cls{};
        return &cls;
    }
    jclass FindClass(const char *) {
        static _jclass cls{};
        return &cls;
    }
    jfieldID GetFieldID(jclass, const char *, const char *) {
        static _jfieldID fid{};
        return &fid;
    }
    jmethodID GetMethodID(jclass, const char *, const char *) {
        static _jmethodID mid{};
        return &mid;
    }
    void CallVoidMethod(jobject, jmethodID, ...) {}
    jboolean CallBooleanMethod(jobject, jmethodID, ...) { return JNI_TRUE; }
    jobject CallObjectMethod(jobject, jmethodID, ...) { return nullptr; }
    jint CallIntMethod(jobject, jmethodID, ...) { return 0; }
    jlong CallLongMethod(jobject, jmethodID, ...) { return 0; }
    jobject GetObjectField(jobject, jfieldID) { return nullptr; }
    jlong GetLongField(jobject, jfieldID) { return 0; }
    void SetLongField(jobject, jfieldID, jlong) {}
    jbyteArray NewByteArray(jsize) { return nullptr; }
    void SetByteArrayRegion(jbyteArray, jsize, jsize, const jbyte *) {}
    void GetByteArrayRegion(jbyteArray, jsize, jsize, jbyte *) {}
    jsize GetArrayLength(jbyteArray) { return 0; }
    jstring NewStringUTF(const char *) { return nullptr; }
    const char *GetStringUTFChars(jstring, jboolean *) { return ""; }
    void ReleaseStringUTFChars(jstring, const char *) {}
    void *GetDirectBufferAddress(jobject) { return nullptr; }
    jlong GetDirectBufferCapacity(jobject) { return 0; }
    void ThrowNew(jclass, const char *) {}
};

#endif
