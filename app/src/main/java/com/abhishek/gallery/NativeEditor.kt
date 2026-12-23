package com.abhishek.gallery

import android.graphics.Bitmap

object NativeEditor {
    init { System.loadLibrary("fasteditor") }
    external fun pixelateRegion(bitmap: Bitmap, cx: Int, cy: Int, radius: Int, blockSize: Int)
}
