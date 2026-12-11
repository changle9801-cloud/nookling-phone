package org.nookling.phone

import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * A user-drawn invisible platform or sloped slide on the phone screen, stored in normalized 0..1 coordinates
 * relative to the safe screen area so it adapts cleanly across portrait / foldable sizes.
 *
 * - kind == KIND_FLAT: horizontal one-way ledge she can land on, walk across, sit on, or jump between.
 * - kind == KIND_SLIDE: tilted ramp she slides joyfully down (sliding toward the lower end!).
 * - appPkg == "": active globally on every screen; otherwise active only while that package is in front.
 */
data class ScreenLedge(
    val id: String,
    val x1: Float, // normalized 0..1, always <= x2
    val y1: Float, // normalized 0..1
    val x2: Float, // normalized 0..1
    val y2: Float, // normalized 0..1 (equals y1 for KIND_FLAT)
    val kind: String = KIND_FLAT,
    val appPkg: String = "",
    val appLabel: String = "",
) {
    companion object {
        const val KIND_FLAT = "flat"
        const val KIND_SLIDE = "slide"

        fun fromJson(o: JSONObject): ScreenLedge? {
            val id = o.optString("id").ifBlank { UUID.randomUUID().toString().take(8) }
            val rawX1 = o.optDouble("x1", -1.0).toFloat()
            val rawY1 = o.optDouble("y1", -1.0).toFloat()
            val rawX2 = o.optDouble("x2", -1.0).toFloat()
            val rawY2 = o.optDouble("y2", -1.0).toFloat()
            if (rawX1 < 0f || rawY1 < 0f || rawX2 < 0f || rawY2 < 0f) return null
            val kind = if (o.optString("kind") == KIND_SLIDE) KIND_SLIDE else KIND_FLAT
            val pkg = o.optString("appPkg", "")
            val label = o.optString("appLabel", "")
            return normalized(id, rawX1, rawY1, rawX2, rawY2, kind, pkg, label)
        }

        /** Ensures x1 <= x2, clamps coordinates into safe bounds, and forces y2 == y1 for flat ledges. */
        fun normalized(
            id: String = UUID.randomUUID().toString().take(8),
            ax: Float,
            ay: Float,
            bx: Float,
            by: Float,
            kind: String,
            appPkg: String = "",
            appLabel: String = "",
        ): ScreenLedge {
            val swap = bx < ax
            val nx1 = (if (swap) bx else ax).coerceIn(0.02f, 0.98f)
            val nx2 = (if (swap) ax else bx).coerceIn(0.02f, 0.98f)
            val ny1 = (if (swap) by else ay).coerceIn(0.08f, 0.95f)
            val ny2 = (if (swap) ay else by).coerceIn(0.08f, 0.95f)
            return if (kind == KIND_FLAT) {
                val midY = ((ny1 + ny2) * 0.5f).coerceIn(0.08f, 0.95f)
                ScreenLedge(id, nx1, midY, nx2, midY, KIND_FLAT, appPkg, appLabel)
            } else {
                ScreenLedge(id, nx1, ny1, nx2, ny2, KIND_SLIDE, appPkg, appLabel)
            }
        }
    }

    val isSlide: Boolean get() = kind == KIND_SLIDE && abs(y2 - y1) >= 0.02f

    fun px1(a: Rect): Float = a.left + x1 * a.width()
    fun py1(a: Rect): Float = a.top + y1 * a.height()
    fun px2(a: Rect): Float = a.left + x2 * a.width()
    fun py2(a: Rect): Float = a.top + y2 * a.height()

    fun lengthPx(a: Rect): Float = hypot(px2(a) - px1(a), py2(a) - py1(a))

    fun containsX(px: Float, a: Rect, padPx: Float = 0f): Boolean =
        px >= px1(a) - padPx && px <= px2(a) + padPx

    /** Surface Y in screen pixels at horizontal coordinate px (clamped to endpoints). */
    fun surfaceYAt(px: Float, a: Rect): Float {
        val sx1 = px1(a)
        val sx2 = px2(a)
        val sy1 = py1(a)
        val sy2 = py2(a)
        val span = (sx2 - sx1).coerceAtLeast(1f)
        val t = ((px - sx1) / span).coerceIn(0f, 1f)
        return sy1 + (sy2 - sy1) * t
    }

    /** Signed slope angle in radians: > 0 slopes down-right (+X), < 0 slopes down-left (-X). */
    fun slopeAngleRad(a: Rect): Float = atan2(py2(a) - py1(a), (px2(a) - px1(a)).coerceAtLeast(1f))

    /** +1 slides down-right, -1 slides down-left, 0 for horizontal ledge. */
    fun slideDir(a: Rect): Int {
        if (!isSlide) return 0
        return if (py2(a) > py1(a)) 1 else -1
    }

    /** Shortest distance from a screen tap (tx, ty) to this line segment in pixels (for tap-to-delete). */
    fun distanceToPointPx(tx: Float, ty: Float, a: Rect): Float {
        val ax = px1(a)
        val ay = py1(a)
        val bx = px2(a)
        val by = py2(a)
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1f) return hypot(tx - ax, ty - ay)
        val t = (((tx - ax) * dx + (ty - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(tx - (ax + t * dx), ty - (ay + t * dy))
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("x1", x1.toDouble())
        put("y1", y1.toDouble())
        put("x2", x2.toDouble())
        put("y2", y2.toDouble())
        put("kind", kind)
        put("appPkg", appPkg)
        put("appLabel", appLabel)
    }
}

object LedgeStore {

    fun all(prefs: Prefs): List<ScreenLedge> {
        val out = mutableListOf<ScreenLedge>()
        runCatching {
            val arr = JSONArray(prefs.ledgesJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                ScreenLedge.fromJson(obj)?.let { out.add(it) }
            }
        }
        return out
    }

    fun saveAll(prefs: Prefs, list: List<ScreenLedge>) {
        val arr = JSONArray()
        for (item in list) arr.put(item.toJson())
        prefs.ledgesJson = arr.toString()
    }

    /** Returns global ledges plus ledges scoped specifically to the given foreground app package. */
    fun activeForApp(prefs: Prefs, appPkg: String): List<ScreenLedge> =
        all(prefs).filter { it.appPkg.isEmpty() || (appPkg.isNotEmpty() && it.appPkg == appPkg) }

    fun add(prefs: Prefs, ledge: ScreenLedge): List<ScreenLedge> {
        val next = all(prefs).toMutableList()
        next.add(ledge)
        saveAll(prefs, next)
        return next
    }

    fun remove(prefs: Prefs, id: String): List<ScreenLedge> {
        val next = all(prefs).filterNot { it.id == id }
        saveAll(prefs, next)
        return next
    }

    fun clearScope(prefs: Prefs, appPkg: String): List<ScreenLedge> {
        val next = all(prefs).filterNot { it.appPkg == appPkg }
        saveAll(prefs, next)
        return next
    }

    fun clearAll(prefs: Prefs) {
        prefs.ledgesJson = "[]"
    }

    /** Adds a fun starter playground (2 horizontal shelves + 1 diagonal slide) for instant testing! */
    fun addSamplePlayground(prefs: Prefs, appPkg: String = "", appLabel: String = ""): List<ScreenLedge> {
        val next = all(prefs).toMutableList()
        next.add(ScreenLedge.normalized(ax = 0.08f, ay = 0.36f, bx = 0.48f, by = 0.36f, kind = ScreenLedge.KIND_FLAT, appPkg = appPkg, appLabel = appLabel))
        next.add(ScreenLedge.normalized(ax = 0.24f, ay = 0.44f, bx = 0.84f, by = 0.68f, kind = ScreenLedge.KIND_SLIDE, appPkg = appPkg, appLabel = appLabel))
        next.add(ScreenLedge.normalized(ax = 0.12f, ay = 0.78f, bx = 0.62f, by = 0.78f, kind = ScreenLedge.KIND_FLAT, appPkg = appPkg, appLabel = appLabel))
        saveAll(prefs, next)
        return next
    }

    fun summaryJson(prefs: Prefs): JSONObject {
        val list = all(prefs)
        val arr = JSONArray()
        for (l in list) arr.put(l.toJson())
        return JSONObject().apply {
            put("total", list.size)
            put("flats", list.count { !it.isSlide })
            put("slides", list.count { it.isSlide })
            put("items", arr)
        }
    }
}
