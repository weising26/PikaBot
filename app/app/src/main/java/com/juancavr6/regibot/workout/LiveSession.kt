package com.juancavr6.regibot.workout

import android.content.Context
import java.time.Instant

/**
 * A live session: a real walk or run the user is doing now, at a steady speed. Each finished
 * piece (3 km by default) is written to Health Connect once that much time has passed since the
 * start, with its real, already-passed start and end times. Stopping early writes nothing more.
 *
 * Kept in SharedPreferences, so a session survives the app or its service being restarted:
 * pieces that finished meanwhile are written with their real times when it comes back.
 */
data class LiveSession(
    val kind: ActivityKind,
    val speedKmh: Double,
    val targetKm: Double,
    val pieceKm: Double,
    val startMs: Long,
    val loggedKm: Double,
    val loggedUntilMs: Long,
    val error: String? = null,
) {
    val done: Boolean get() = loggedKm >= targetKm - 0.001

    /** The next piece to write: its size and when it ends. Null once the target is reached. */
    fun nextPiece(): Pair<Double, Long>? {
        if (done) return null
        val km = minOf(pieceKm, targetKm - loggedKm)
        return km to (loggedUntilMs + (km / speedKmh * 3_600_000).toLong())
    }

    /** How far the user has walked by now, at the session's speed, up to the target. */
    fun walkedKm(now: Long = System.currentTimeMillis()): Double =
        minOf(targetKm, (now - startMs).coerceAtLeast(0) / 3_600_000.0 * speedKmh)

    companion object {
        private const val PREFS = "live_session"

        fun load(context: Context): LiveSession? {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!p.getBoolean("running", false)) return null
            val kind = runCatching { ActivityKind.valueOf(p.getString("kind", "") ?: "") }.getOrNull() ?: return null
            return LiveSession(
                kind = kind,
                speedKmh = p.getFloat("speed", 5f).toDouble(),
                targetKm = p.getFloat("target", 0f).toDouble(),
                pieceKm = p.getFloat("piece", 3f).toDouble(),
                startMs = p.getLong("start", 0),
                loggedKm = p.getFloat("logged", 0f).toDouble(),
                loggedUntilMs = p.getLong("until", 0),
                error = p.getString("error", null),
            )
        }

        fun save(context: Context, s: LiveSession) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("running", true)
                .putString("kind", s.kind.name)
                .putFloat("speed", s.speedKmh.toFloat())
                .putFloat("target", s.targetKm.toFloat())
                .putFloat("piece", s.pieceKm.toFloat())
                .putLong("start", s.startMs)
                .putFloat("logged", s.loggedKm.toFloat())
                .putLong("until", s.loggedUntilMs)
                .putString("error", s.error)
                .apply()
        }

        fun clear(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }

        fun begin(context: Context, kind: ActivityKind, speedKmh: Double, targetKm: Double, pieceKm: Double): LiveSession {
            val now = Instant.now().toEpochMilli()
            val s = LiveSession(kind, speedKmh, targetKm, pieceKm, now, 0.0, now)
            save(context, s)
            return s
        }
    }
}
