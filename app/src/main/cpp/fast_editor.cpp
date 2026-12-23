#include <jni.h>
#include <android/bitmap.h>
#include <cstdint>
#include <algorithm>

extern "C" JNIEXPORT void JNICALL
Java_com_abhishek_gallery_NativeEditor_pixelateRegion(
        JNIEnv* env, jobject, jobject bitmap,
        jint cx, jint cy, jint radius, jint blockSize) {
    AndroidBitmapInfo info;
    void* pixels;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    auto* buf = static_cast<uint32_t*>(pixels);
    int w = info.width;
    int h = info.height;
    int x0 = std::max(0, cx - radius);
    int y0 = std::max(0, cy - radius);
    int x1 = std::min(w, cx + radius);
    int y1 = std::min(h, cy + radius);
    int b = std::max(6, blockSize);

    for (int y = y0; y < y1; y += b) {
        for (int x = x0; x < x1; x += b) {
            int sx = std::min(w - 1, x + b / 2);
            int sy = std::min(h - 1, y + b / 2);
            uint32_t color = buf[sy * w + sx];
            int by1 = std::min(y1, y + b);
            int bx1 = std::min(x1, x + b);
            for (int by = y; by < by1; ++by) {
                for (int bx = x; bx < bx1; ++bx) {
                    buf[by * w + bx] = color;
                }
            }
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);
}
