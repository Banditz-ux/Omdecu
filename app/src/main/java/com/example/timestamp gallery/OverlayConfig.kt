package com.example.timestampgallery

import android.graphics.Bitmap

enum class OverlayPosition(val label: String) {
    TOP_LEFT("Kiri Atas"),
    TOP_CENTER("Tengah Atas"),
    TOP_RIGHT("Kanan Atas"),
    BOTTOM_LEFT("Kiri Bawah"),
    BOTTOM_CENTER("Tengah Bawah"),
    BOTTOM_RIGHT("Kanan Bawah")
}

data class OverlayConfig(
    var fullName: String = "",
    var date: String = "",
    var time: String = "",
    var coordinates: String = "",
    var location: String = "",
    var altitude: String = "",
    var speed: String = "",

    var textPosition: OverlayPosition = OverlayPosition.BOTTOM_LEFT,
    var mapPosition: OverlayPosition = OverlayPosition.BOTTOM_RIGHT,
    var compassPosition: OverlayPosition = OverlayPosition.TOP_RIGHT,
    var logoPosition: OverlayPosition = OverlayPosition.TOP_LEFT,

    var textScale: Float = 1.0f,
    var textAlpha: Int = 255,

    var mapScale: Float = 1.0f,
    var mapAlpha: Int = 220,

    var compassScale: Float = 1.0f,
    var compassAlpha: Int = 255,
    var compassAzimuth: Float = 0f,

    var logoScale: Float = 1.0f,
    var logoAlpha: Int = 255,

    var mapBitmap: Bitmap? = null,
    var compassBitmap: Bitmap? = null,
    var logoBitmap: Bitmap? = null
)
