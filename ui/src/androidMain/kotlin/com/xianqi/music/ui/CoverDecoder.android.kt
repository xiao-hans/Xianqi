package com.xianqi.music.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

internal actual fun decodeCoverBytes(bytes: ByteArray, thumbnail: Boolean): ImageBitmap? {
    if (bytes.isEmpty()) return null
    return runCatching {
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        options.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val maxSize = if (thumbnail) 180 else 1024
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()
}
