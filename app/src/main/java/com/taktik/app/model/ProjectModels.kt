package com.taktik.app.model

enum class TacticalShapeType {
    ARROW_STRAIGHT,
    ARROW_CURVED,
    LINK_CIRCLE,
    SPACE_POLYGON,
    LIGHT_BEAM
}

enum class PresetColor(val label: String, val argbHex: Long) {
    YELLOW("Ruang / Operan", 0xFFFFD60A),
    TEAM_LIGHT("Tim Sendiri", 0xFFE0F7FA),
    ENEMY_RED("Lawan / Ancaman", 0xFFFF3B30)
}

data class RelPoint(
    val x: Float,
    val y: Float
)

data class ChromaKeySettings(
    val enabled: Boolean = true,
    val hueCenter: Float = 110f,
    val hueRange: Float = 28f,
    val satMin: Float = 0.22f,
    val shadowSoftness: Float = 0.18f
)

data class FreezeMoment(
    val id: String,
    val atMs: Long,
    val durationMs: Long = 2500L
)

data class TacticalLayer(
    val id: String,
    val type: TacticalShapeType,
    val underPlayer: Boolean = true,
    val startMs: Long,
    val endMs: Long,
    val revealDelayMs: Long = 0L,
    val colorHex: Long = PresetColor.YELLOW.argbHex,
    val strokeWidthRel: Float = 0.0055f,
    val points: List<RelPoint> = emptyList()
)

data class PlayerTrackKeyframe(
    val ms: Long,
    val centerX: Float,
    val centerY: Float,
    val boxWidth: Float = 0.06f,
    val boxHeight: Float = 0.14f
)

data class SinglePlayerTrack(
    val processWidthPx: Int = 480,
    val keyframes: List<PlayerTrackKeyframe> = emptyList()
)

data class FieldCornersKeyframe(
    val ms: Long,
    val corners: List<RelPoint>
)

data class FieldPlaneSegment(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val stepFrames: Int = 6,
    val smoothing: Float = 0.65f,
    val maxJumpRatio: Float = 0.12f,
    val bakedKeyframes: List<FieldCornersKeyframe> = emptyList()
)

data class EventClip(
    val id: String,
    val title: String,
    val trimInMs: Long,
    val trimOutMs: Long,
    val chromaKey: ChromaKeySettings = ChromaKeySettings(),
    val freezes: List<FreezeMoment> = emptyList(),
    val layers: List<TacticalLayer> = emptyList(),
    val playerTrack: SinglePlayerTrack = SinglePlayerTrack(),
    val fieldSegments: List<FieldPlaneSegment> = emptyList()
) {
    val durationMs: Long
        get() = (trimOutMs - trimInMs).coerceIn(5_000L, 15_000L)
}

data class AnalysisDraft(
    val id: String,
    val name: String,
    val sourceVideoUri: String,
    val sourceWidth: Int = 1920,
    val sourceHeight: Int = 1080,
    val sourceFps: Int = 30,
    val lastEditedEpochMs: Long = System.currentTimeMillis(),
    val events: List<EventClip> = emptyList()
)
