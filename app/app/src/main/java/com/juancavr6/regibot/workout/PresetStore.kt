package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One part of a workout at a steady speed, as set on the treadmill. */
data class Interval(val minutes: Int, val speedKmh: Double) {
    val km: Double get() = speedKmh * minutes / 60.0
}

/**
 * A complete activity, ready to save. Also used for saved presets the user can log again with
 * one tap. Calories, average speed and intervals are optional.
 */
data class Preset(
    val kind: ActivityKind,
    val distanceKm: Double,
    val minutes: Int,
    val calories: Int? = null,
    val speedKmh: Double? = null,
    val intervals: List<Interval> = emptyList(),
)

/** Keeps presets in the app's private SharedPreferences as a small JSON list. */
class PresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("presets", Context.MODE_PRIVATE)

    fun load(): List<Preset> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.getJSONObject(i)
                val kind = runCatching { ActivityKind.valueOf(o.getString("kind")) }.getOrNull()
                    ?: return@mapNotNull null
                val intervals = o.optJSONArray("intervals")?.let { list ->
                    (0 until list.length()).map { j ->
                        val item = list.getJSONObject(j)
                        Interval(item.getInt("minutes"), item.getDouble("speedKmh"))
                    }
                }.orEmpty()
                Preset(
                    kind = kind,
                    distanceKm = o.getDouble("distanceKm"),
                    minutes = o.getInt("minutes"),
                    calories = if (o.has("calories")) o.getInt("calories") else null,
                    speedKmh = if (o.has("speedKmh")) o.getDouble("speedKmh") else null,
                    intervals = intervals,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(preset: Preset) = save(load() + preset)

    fun removeAt(index: Int) = save(load().filterIndexed { i, _ -> i != index })

    private fun save(presets: List<Preset>) {
        val array = JSONArray()
        presets.forEach { preset ->
            val o = JSONObject()
                .put("kind", preset.kind.name)
                .put("distanceKm", preset.distanceKm)
                .put("minutes", preset.minutes)
            preset.calories?.let { o.put("calories", it) }
            preset.speedKmh?.let { o.put("speedKmh", it) }
            if (preset.intervals.isNotEmpty()) {
                val list = JSONArray()
                preset.intervals.forEach {
                    list.put(JSONObject().put("minutes", it.minutes).put("speedKmh", it.speedKmh))
                }
                o.put("intervals", list)
            }
            array.put(o)
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "presets"
    }
}
