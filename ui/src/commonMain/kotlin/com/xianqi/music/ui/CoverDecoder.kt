package com.xianqi.music.ui

import androidx.compose.ui.graphics.ImageBitmap

internal expect fun decodeCoverBytes(bytes: ByteArray, thumbnail: Boolean): ImageBitmap?
