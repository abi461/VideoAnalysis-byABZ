package com.taktik.app.ui

import com.taktik.app.model.RelPoint

data class VideoViewport(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
)

enum class LoupeSide {
    LEFT_MARGIN,
    RIGHT_MARGIN
}

object CoordinateMapper {

    fun computeCenteredViewport(
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        videoWidth: Int,
        videoHeight: Int
    ): VideoViewport {
        val safeW = videoWidth.coerceAtLeast(1).toFloat()
        val safeH = videoHeight.coerceAtLeast(1).toFloat()
        val videoAspect = safeW / safeH
        val canvasAspect = canvasWidthPx.coerceAtLeast(1f) / canvasHeightPx.coerceAtLeast(1f)

        val fitW: Float
        val fitH: Float
        if (canvasAspect > videoAspect) {
            fitH = canvasHeightPx
            fitW = fitH * videoAspect
        } else {
            fitW = canvasWidthPx
            fitH = fitW / videoAspect
        }

        val left = (canvasWidthPx - fitW) * 0.5f
        val top = (canvasHeightPx - fitH) * 0.5f
        return VideoViewport(left, top, fitW, fitH)
    }

    fun screenToRelative(
        touchX: Float,
        touchY: Float,
        viewport: VideoViewport
    ): RelPoint? {
        if (viewport.widthPx <= 0f || viewport.heightPx <= 0f) return null
        val rx = (touchX - viewport.leftPx) / viewport.widthPx
        val ry = (touchY - viewport.topPx) / viewport.heightPx
        if (rx < 0f || rx > 1f || ry < 0f || ry > 1f) return null
        return RelPoint(rx.coerceIn(0f, 1f), ry.coerceIn(0f, 1f))
    }

    fun relativeToScreen(point: RelPoint, viewport: VideoViewport): Pair<Float, Float> {
        val sx = viewport.leftPx + point.x.coerceIn(0f, 1f) * viewport.widthPx
        val sy = viewport.topPx + point.y.coerceIn(0f, 1f) * viewport.heightPx
        return sx to sy
    }

    fun pickLoupeSide(relX: Float): LoupeSide {
        return if (relX < 0.5f) LoupeSide.RIGHT_MARGIN else LoupeSide.LEFT_MARGIN
    }
}
