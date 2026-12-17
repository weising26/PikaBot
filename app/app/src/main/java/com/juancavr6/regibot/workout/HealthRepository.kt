package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Velocity
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** One activity this app wrote, as read back from Health Connect. */
data class LoggedActivity(
    val sessionId: String,
    val start: Instant,
    val end: Instant,
    val kind: ActivityKind?,
    val distanceKm: Double?,
    val calories: Double?,
    val intervals: Int,
)

/** All Health Connect access lives here. */
class HealthRepository(private val context: Context) {

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(SpeedRecord::class),
        HealthPermission.getWritePermission(SpeedRecord::class),
    )

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    suspend fun hasAllPermissions(): Boolean =
        client.permissionController.getGrantedPermissions().containsAll(permissions)

    /**
     * Saves one finished activity that ended at [end], which must not be in the future:
     * - an exercise session, with one lap per interval if intervals were given;
     * - one distance record for the whole session;
     * - the calories shown by the machine, if given;
     * - the speeds the user entered, if any: each interval's speed, or else the average speed.
     * Every record is marked as a manual entry so other apps can tell it was typed in.
     */
    suspend fun logActivity(entry: Preset, end: Instant) {
        require(!end.isAfter(Instant.now())) { "The finish time can't be in the future." }
        val start = end.minus(Duration.ofMinutes(entry.minutes.toLong()))
        val zone = ZoneId.systemDefault().rules
        val startOffset = zone.getOffset(start)
        val endOffset = zone.getOffset(end)

        // Intervals run one after another from the start of the session.
        val spans = mutableListOf<Triple<Instant, Instant, Interval>>()
        var cursor = start
        entry.intervals.forEach { interval ->
            val next = cursor.plus(Duration.ofMinutes(interval.minutes.toLong()))
            spans += Triple(cursor, next, interval)
            cursor = next
        }

        val records = mutableListOf<Record>(
            ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                metadata = Metadata.manualEntry(),
                exerciseType = entry.kind.exerciseType,
                title = context.getString(entry.kind.labelRes),
                laps = spans.map { (lapStart, lapEnd, interval) ->
                    ExerciseLap(startTime = lapStart, endTime = lapEnd, length = Length.kilometers(interval.km))
                },
            ),
            DistanceRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                distance = Length.kilometers(entry.distanceKm),
                metadata = Metadata.manualEntry(),
            ),
        )
        if (entry.calories != null) {
            records += ActiveCaloriesBurnedRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                energy = Energy.kilocalories(entry.calories.toDouble()),
                metadata = Metadata.manualEntry(),
            )
        }

        // Speed: a steady value across each interval (a point at its start and just before its
        // end), or the average speed across the whole session.
        val steadyParts = when {
            spans.isNotEmpty() -> spans.map { (s, e, interval) -> Triple(s, e, interval.speedKmh) }
            entry.speedKmh != null -> listOf(Triple(start, end, entry.speedKmh))
            else -> emptyList()
        }
        if (steadyParts.isNotEmpty()) {
            records += SpeedRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                samples = steadyParts.flatMap { (s, e, kmh) ->
                    val speed = Velocity.kilometersPerHour(kmh)
                    listOf(SpeedRecord.Sample(s, speed), SpeedRecord.Sample(e.minusSeconds(1), speed))
                },
                metadata = Metadata.manualEntry(),
            )
        }
        client.insertRecords(records)
    }

    /** Activities written by this app in the last [days] days, newest first. */
    /**
     * Saves one finished piece of a live session: an exercise session, its distance and its
     * steady speed, all marked as manual entries. [end] must not be in the future.
     */
    suspend fun logPiece(kind: ActivityKind, start: Instant, end: Instant, km: Double, speedKmh: Double) {
        require(!end.isAfter(Instant.now())) { "A piece can't end in the future." }
        val zone = ZoneId.systemDefault().rules
        val startOffset = zone.getOffset(start)
        val endOffset = zone.getOffset(end)
        val speed = Velocity.kilometersPerHour(speedKmh)
        client.insertRecords(
            listOf(
                ExerciseSessionRecord(
                    startTime = start,
                    startZoneOffset = startOffset,
                    endTime = end,
                    endZoneOffset = endOffset,
                    metadata = Metadata.manualEntry(),
                    exerciseType = kind.exerciseType,
                    title = context.getString(kind.labelRes),
                ),
                DistanceRecord(
                    startTime = start,
                    startZoneOffset = startOffset,
                    endTime = end,
                    endZoneOffset = endOffset,
                    distance = Length.kilometers(km),
                    metadata = Metadata.manualEntry(),
                ),
                SpeedRecord(
                    startTime = start,
                    startZoneOffset = startOffset,
                    endTime = end,
                    endZoneOffset = endOffset,
                    samples = listOf(SpeedRecord.Sample(start, speed), SpeedRecord.Sample(end.minusSeconds(1), speed)),
                    metadata = Metadata.manualEntry(),
                ),
            )
        )
    }

    suspend fun recentActivities(days: Long = 30): List<LoggedActivity> {
        val range = TimeRangeFilter.after(Instant.now().minus(Duration.ofDays(days)))
        val ownData = setOf(DataOrigin(context.packageName))
        val treadmillWalkTitle = context.getString(R.string.treadmill_walk)

        val sessions = client.readRecords(
            ReadRecordsRequest(ExerciseSessionRecord::class, range, dataOriginFilter = ownData)
        ).records
        val distances = client.readRecords(
            ReadRecordsRequest(DistanceRecord::class, range, dataOriginFilter = ownData)
        ).records
        val calories = client.readRecords(
            ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, range, dataOriginFilter = ownData)
        ).records

        return sessions
            .sortedByDescending { it.startTime }
            .map { session ->
                val sameSpan = { start: Instant, end: Instant ->
                    start == session.startTime && end == session.endTime
                }
                val km = distances.filter { sameSpan(it.startTime, it.endTime) }.sumOf { it.distance.inKilometers }
                val kcal = calories.filter { sameSpan(it.startTime, it.endTime) }.sumOf { it.energy.inKilocalories }
                LoggedActivity(
                    sessionId = session.metadata.id,
                    start = session.startTime,
                    end = session.endTime,
                    kind = ActivityKind.fromSession(session.exerciseType, session.title, treadmillWalkTitle),
                    distanceKm = km.takeIf { it > 0.0 },
                    calories = kcal.takeIf { it > 0.0 },
                    intervals = session.laps.size,
                )
            }
    }

    /** Removes the session and the distance, calories and speed this app wrote for the same time span. */
    suspend fun delete(activity: LoggedActivity) {
        client.deleteRecords(
            ExerciseSessionRecord::class,
            recordIdsList = listOf(activity.sessionId),
            clientRecordIdsList = emptyList(),
        )
        // Deleting by time range only ever removes data written by this app.
        val span = TimeRangeFilter.between(activity.start, activity.end)
        client.deleteRecords(DistanceRecord::class, span)
        client.deleteRecords(ActiveCaloriesBurnedRecord::class, span)
        client.deleteRecords(SpeedRecord::class, span)
    }
}
