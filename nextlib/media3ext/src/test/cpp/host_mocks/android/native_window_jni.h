#ifndef MOCK_ANDROID_NATIVE_WINDOW_JNI_H
#define MOCK_ANDROID_NATIVE_WINDOW_JNI_H

#include <cstdint>

struct ANativeWindow {};
struct ANativeWindow_Buffer {
    int32_t width = 0;
    int32_t height = 0;
    int32_t stride = 0;
    int32_t format = 0;
    void *bits = nullptr;
};
struct ARect {};

#define WINDOW_FORMAT_RGBA_8888 1

inline ANativeWindow *ANativeWindow_fromSurface(void *, void *) { return nullptr; }
inline void ANativeWindow_release(ANativeWindow *) {}
inline int32_t ANativeWindow_setBuffersGeometry(ANativeWindow *, int32_t, int32_t, int32_t) { return 0; }
inline int32_t ANativeWindow_lock(ANativeWindow *, ANativeWindow_Buffer *, ARect *) { return -1; }
inline int32_t ANativeWindow_unlockAndPost(ANativeWindow *) { return 0; }

#endif
