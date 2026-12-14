package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import androidx.health.connect.client.records.ExerciseSessionRecord

/**
 * The kinds of activity the app can log, with a typical pace used when no duration is given.
 *
 * Health Connect has a treadmill type for running but not for walking, so a treadmill walk is
 * saved as walking with its own title.
 */
enum class ActivityKind(
    val labelRes: Int,
    val exerciseType: Int,
    val typicalSpeedKmh: Double,
) {
    WALK(R.string.walk, ExerciseSessionRecord.EXERCISE_TYPE_WALKING, 5.0),
    RUN(R.string.run, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 10.0),
    TREADMILL_WALK(R.string.treadmill_walk, ExerciseSessionRecord.EXERCISE_TYPE_WALKING, 5.0),
    TREADMILL_RUN(R.string.treadmill_run, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL, 10.0);

    companion object {
        /** Works out the kind from what Health Connect stored: the exercise type plus the title. */
        fun fromSession(exerciseType: Int, title: String?, treadmillWalkTitle: String): ActivityKind? = when {
            exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> TREADMILL_RUN
            exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_WALKING && title == treadmillWalkTitle -> TREADMILL_WALK
            exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> WALK
            exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> RUN
            else -> null
        }
    }
}
