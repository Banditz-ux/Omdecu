package com.example.timestampgallery

import android.graphics.*
import kotlin.math.roundToInt

object ImageRenderer {

    fun render(source: Bitmap, config: OverlayConfig): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val width = result.width.toFloat()
        val height = result.height.toFloat()
        val margin = width * 0.03f

        // 1. Gambar Peta (Maps)
        config.mapBitmap?.let { map ->
            val baseSize = width * 0.22f * config.mapScale
            drawBitmapAtPosition(canvas, map, baseSize, baseSize, config.mapPosition, config.mapAlpha, margin)
        }

        // 2. Gambar Kompas (Dengan Rotasi Otomatis + Derajat)
        config.compassBitmap?.let { compass ->
            val baseSize = width * 0.14f * config.compassScale
            drawCompassWithRotation(
                canvas,
                compass,
                baseSize,
                config.compassPosition,
                config.compassAlpha,
                config.compassAzimuth,
                margin
            )
        }

        // 3. Gambar Logo
        config.logoBitmap?.let { logo ->
            val targetW = width * 0.18f * config.logoScale
            val ratio = logo.height.toFloat() / logo.width.toFloat()
            val targetH = targetW * ratio
            drawBitmapAtPosition(canvas, logo, targetW, targetH, config.logoPosition, config.logoAlpha, margin)
        }

        // 4. Gambar Teks Timestamp
        drawTimestampText(canvas, width, height, config, margin)

        return result
    }

    private fun drawCompassWithRotation(
        canvas: Canvas,
        bitmap: Bitmap,
        size: Float,
        position: OverlayPosition,
        alpha: Int,
        azimuth: Float,
        margin: Float
    ) {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()

        val left = when (position) {
            OverlayPosition.TOP_LEFT, OverlayPosition.BOTTOM_LEFT -> margin
            OverlayPosition.TOP_CENTER, OverlayPosition.BOTTOM_CENTER -> (w - size) / 2f
            OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_RIGHT -> w - size - margin
        }

        val top = when (position) {
            OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT -> margin
            OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_CENTER, OverlayPosition.BOTTOM_RIGHT -> h - size - margin - (size * 0.25f)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = alpha.coerceIn(0, 255)
        }

        canvas.save()
        val centerX = left + size / 2f
        val centerY = top + size / 2f
        canvas.rotate(-azimuth, centerX, centerY)
        val destRect = RectF(left, top, left + size, top + size)
        canvas.drawBitmap(bitmap, null, destRect, paint)
        canvas.restore()

        val directionLabel = "${azimuth.roundToInt()}° ${getCardinalDirection(azimuth)}"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.22f
            this.alpha = alpha.coerceIn(0, 255)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(3f, 1.5f, 1.5f, Color.BLACK)
        }
        canvas.drawText(directionLabel, centerX, top + size + (size * 0.22f), textPaint)
    }

    private fun getCardinalDirection(azimuth: Float): String {
        val normalized = (azimuth % 360 + 360) % 360
        return when {
            normalized >= 337.5 || normalized < 22.5 -> "N"
            normalized < 67.5 -> "NE"
            normalized < 112.5 -> "E"
            normalized < 157.5 -> "SE"
            normalized < 202.5 -> "S"
            normalized < 247.5 -> "SW"
            normalized < 292.5 -> "W"
            else -> "NW"
        }
    }

    private fun drawBitmapAtPosition(
        canvas: Canvas,
        bitmap: Bitmap,
        targetW: Float,
        targetH: Float,
        position: OverlayPosition,
        alpha: Int,
        margin: Float
    ) {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()

        val left = when (position) {
            OverlayPosition.TOP_LEFT, OverlayPosition.BOTTOM_LEFT -> margin
            OverlayPosition.TOP_CENTER, OverlayPosition.BOTTOM_CENTER -> (w - targetW) / 2f
            OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_RIGHT -> w - targetW - margin
        }

        val top = when (position) {
            OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT -> margin
            OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_CENTER, OverlayPosition.BOTTOM_RIGHT -> h - targetH - margin
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = alpha.coerceIn(0, 255)
        }
        val destRect = RectF(left, top, left + targetW, top + targetH)
        canvas.drawBitmap(bitmap, null, destRect, paint)
    }

    private fun drawTimestampText(
        canvas: Canvas,
        canvasW: Float,
        canvasH: Float,
        config: OverlayConfig,
        margin: Float
    ) {
        val lines = listOfNotNull(
            config.fullName.takeIf { it.isNotBlank() }?.let { "Nama: $it" },
            listOf(config.date, config.time).filter { it.isNotBlank() }.joinToString(" | ").takeIf { it.isNotBlank() },
            config.coordinates.takeIf { it.isNotBlank() }?.let { "Koordinat: $it" },
            config.location.takeIf { it.isNotBlank() }?.let { "Lokasi: $it" },
            listOf(
                config.altitude.takeIf { it.isNotBlank() }?.let { "Alt: $it m" },
                config.speed.takeIf { it.isNotBlank() }?.let { "Speed: $it km/h" }
            ).filterNotNull().joinToString(" | ").takeIf { it.isNotBlank() }
        )

        if (lines.isEmpty()) return

        val textSize = (canvasW * 0.028f) * config.textScale
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            alpha = config.textAlpha.coerceIn(0, 255)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }

        val lineHeight = textSize * 1.3f
        val totalHeight = lineHeight * lines.size

        var startY = when (config.textPosition) {
            OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT -> margin + textSize
            OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_CENTER, OverlayPosition.BOTTOM_RIGHT -> canvasH - margin - totalHeight + textSize
        }

        for (line in lines) {
            val textWidth = paint.measureText(line)
            val startX = when (config.textPosition) {
                OverlayPosition.TOP_LEFT, OverlayPosition.BOTTOM_LEFT -> margin
                OverlayPosition.TOP_CENTER, OverlayPosition.BOTTOM_CENTER -> (canvasW - textWidth) / 2f
                OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_RIGHT -> canvasW - textWidth - margin
            }
            canvas.drawText(line, startX, startY, paint)
            startY += lineHeight
        }
    }
}
