package com.taktik.app.data

import android.content.Context
import android.net.Uri
import com.taktik.app.model.AnalysisDraft
import com.taktik.app.model.ChromaKeySettings
import com.taktik.app.model.EventClip
import com.taktik.app.model.FieldCornersKeyframe
import com.taktik.app.model.FieldPlaneSegment
import com.taktik.app.model.FreezeMoment
import com.taktik.app.model.PlayerTrackKeyframe
import com.taktik.app.model.RelPoint
import com.taktik.app.model.SinglePlayerTrack
import com.taktik.app.model.TacticalLayer
import com.taktik.app.model.TacticalShapeType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class DraftRepository(private val context: Context) {

    private val draftsDir: File
        get() = File(context.filesDir, "drafts").apply { if (!exists()) mkdirs() }

    val bakeTempDir: File
        get() = File(context.cacheDir, "bake_tmp").apply { if (!exists()) mkdirs() }

    fun saveDraft(draft: AnalysisDraft) {
        val updated = draft.copy(lastEditedEpochMs = System.currentTimeMillis())
        File(draftsDir, "${updated.id}.json").writeText(draftToJson(updated).toString())
    }

    fun loadAllDrafts(): List<AnalysisDraft> {
        val files = draftsDir.listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching { jsonToDraft(JSONObject(file.readText())) }.getOrNull()
        }.sortedByDescending { it.lastEditedEpochMs }
    }

    fun deleteDraft(draftId: String) {
        val file = File(draftsDir, "$draftId.json")
        if (file.exists()) file.delete()
    }

    fun isSourceVideoAccessible(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun clearTempFiles() {
        bakeTempDir.listFiles()?.forEach { it.deleteRecursively() }
    }
    private fun draftToJson(d: AnalysisDraft): JSONObject = JSONObject().apply {
        put("id", d.id)
        put("name", d.name)
        put("sourceVideoUri", d.sourceVideoUri)
        put("sourceWidth", d.sourceWidth)
        put("sourceHeight", d.sourceHeight)
        put("sourceFps", d.sourceFps)
        put("lastEditedEpochMs", d.lastEditedEpochMs)
        put("events", JSONArray().apply { d.events.forEach { put(eventToJson(it)) } })
    }

    private fun eventToJson(e: EventClip): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("trimInMs", e.trimInMs)
        put("trimOutMs", e.trimOutMs)
        put("chromaKey", JSONObject().apply {
            put("enabled", e.chromaKey.enabled)
            put("hueCenter", e.chromaKey.hueCenter.toDouble())
            put("hueRange", e.chromaKey.hueRange.toDouble())
            put("satMin", e.chromaKey.satMin.toDouble())
            put("shadowSoftness", e.chromaKey.shadowSoftness.toDouble())
        })
        put("freezes", JSONArray().apply {
            e.freezes.forEach { f ->
                put(JSONObject().apply {
                    put("id", f.id)
                    put("atMs", f.atMs)
                    put("durationMs", f.durationMs)
                })
            }
        })
        put("layers", JSONArray().apply {
            e.layers.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("type", l.type.name)
                    put("underPlayer", l.underPlayer)
                    put("startMs", l.startMs)
                    put("endMs", l.endMs)
                    put("revealDelayMs", l.revealDelayMs)
                    put("colorHex", l.colorHex)
                    put("strokeWidthRel", l.strokeWidthRel.toDouble())
                    put("points", pointsToJson(l.points))
                })
            }
        })
        put("playerTrack", JSONObject().apply {
            put("processWidthPx", e.playerTrack.processWidthPx)
            put("keyframes", JSONArray().apply {
                e.playerTrack.keyframes.forEach { k ->
                    put(JSONObject().apply {
                        put("ms", k.ms)
                        put("centerX", k.centerX.toDouble())
                        put("centerY", k.centerY.toDouble())
                        put("boxWidth", k.boxWidth.toDouble())
                        put("boxHeight", k.boxHeight.toDouble())
                    })
                }
            })
        })
        put("fieldSegments", JSONArray().apply {
            e.fieldSegments.forEach { seg ->
                put(JSONObject().apply {
                    put("id", seg.id)
                    put("startMs", seg.startMs)
                    put("endMs", seg.endMs)
                    put("stepFrames", seg.stepFrames)
                    put("smoothing", seg.smoothing.toDouble())
                    put("maxJumpRatio", seg.maxJumpRatio.toDouble())
                    put("bakedKeyframes", JSONArray().apply {
                        seg.bakedKeyframes.forEach { bk ->
                            put(JSONObject().apply {
                                put("ms", bk.ms)
                                put("corners", pointsToJson(bk.corners))
                            })
                        }
                    })
                })
            }
        })
    }

    private fun pointsToJson(points: List<RelPoint>): JSONArray = JSONArray().apply {
        points.forEach { p ->
            put(JSONObject().apply {
                put("x", p.x.toDouble())
                put("y", p.y.toDouble())
            })
        }
    }
    private fun jsonToDraft(o: JSONObject): AnalysisDraft {
        val eventsArr = o.optJSONArray("events") ?: JSONArray()
        val events = (0 until eventsArr.length()).map { jsonToEvent(eventsArr.getJSONObject(it)) }
        return AnalysisDraft(
            id = o.getString("id"),
            name = o.getString("name"),
            sourceVideoUri = o.getString("sourceVideoUri"),
            sourceWidth = o.optInt("sourceWidth", 1920),
            sourceHeight = o.optInt("sourceHeight", 1080),
            sourceFps = o.optInt("sourceFps", 30),
            lastEditedEpochMs = o.optLong("lastEditedEpochMs", System.currentTimeMillis()),
            events = events
        )
    }

    private fun jsonToEvent(o: JSONObject): EventClip {
        val ck = o.optJSONObject("chromaKey")
        val chroma = if (ck != null) {
            ChromaKeySettings(
                enabled = ck.optBoolean("enabled", true),
                hueCenter = ck.optDouble("hueCenter", 110.0).toFloat(),
                hueRange = ck.optDouble("hueRange", 28.0).toFloat(),
                satMin = ck.optDouble("satMin", 0.22).toFloat(),
                shadowSoftness = ck.optDouble("shadowSoftness", 0.18).toFloat()
            )
        } else ChromaKeySettings()

        val freezesArr = o.optJSONArray("freezes") ?: JSONArray()
        val freezes = (0 until freezesArr.length()).map { i ->
            val f = freezesArr.getJSONObject(i)
            FreezeMoment(f.getString("id"), f.getLong("atMs"), f.optLong("durationMs", 2500L))
        }

        val layersArr = o.optJSONArray("layers") ?: JSONArray()
        val layers = (0 until layersArr.length()).map { i ->
            val l = layersArr.getJSONObject(i)
            TacticalLayer(
                id = l.getString("id"),
                type = TacticalShapeType.valueOf(l.getString("type")),
                underPlayer = l.optBoolean("underPlayer", true),
                startMs = l.getLong("startMs"),
                endMs = l.getLong("endMs"),
                revealDelayMs = l.optLong("revealDelayMs", 0L),
                colorHex = l.getLong("colorHex"),
                strokeWidthRel = l.optDouble("strokeWidthRel", 0.0055).toFloat(),
                points = jsonToPoints(l.optJSONArray("points"))
            )
        }

        val ptObj = o.optJSONObject("playerTrack")
        val ptFramesArr = ptObj?.optJSONArray("keyframes") ?: JSONArray()
        val ptFrames = (0 until ptFramesArr.length()).map { i ->
            val k = ptFramesArr.getJSONObject(i)
            PlayerTrackKeyframe(
                ms = k.getLong("ms"),
                centerX = k.getDouble("centerX").toFloat(),
                centerY = k.getDouble("centerY").toFloat(),
                boxWidth = k.optDouble("boxWidth", 0.06).toFloat(),
                boxHeight = k.optDouble("boxHeight", 0.14).toFloat()
            )
        }

        val segArr = o.optJSONArray("fieldSegments") ?: JSONArray()
        val segments = (0 until segArr.length()).map { i ->
            val s = segArr.getJSONObject(i)
            val bkArr = s.optJSONArray("bakedKeyframes") ?: JSONArray()
            val bks = (0 until bkArr.length()).map { j ->
                val bk = bkArr.getJSONObject(j)
                FieldCornersKeyframe(bk.getLong("ms"), jsonToPoints(bk.optJSONArray("corners")))
            }
            FieldPlaneSegment(
                id = s.getString("id"),
                startMs = s.getLong("startMs"),
                endMs = s.getLong("endMs"),
                stepFrames = s.optInt("stepFrames", 6),
                smoothing = s.optDouble("smoothing", 0.65).toFloat(),
                maxJumpRatio = s.optDouble("maxJumpRatio", 0.12).toFloat(),
                bakedKeyframes = bks
            )
        }

        return EventClip(
            id = o.getString("id"),
            title = o.getString("title"),
            trimInMs = o.getLong("trimInMs"),
            trimOutMs = o.getLong("trimOutMs"),
            chromaKey = chroma,
            freezes = freezes,
            layers = layers,
            playerTrack = SinglePlayerTrack(ptObj?.optInt("processWidthPx", 480) ?: 480, ptFrames),
            fieldSegments = segments
        )
    }

    private fun jsonToPoints(arr: JSONArray?): List<RelPoint> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            RelPoint(p.getDouble("x").toFloat(), p.getDouble("y").toFloat())
        }
    }
}
