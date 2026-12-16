package com.repdayrise.app.wear

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Keep identical to wear/src/main/java/com/repdayrise/app/wear/WearProtocol.kt: the phone and the watch exchange these.

/** Data Layer paths shared by the phone and the watch. */
object WearPaths {
    /** DataItem the phone keeps up to date with today's snapshot (JSON under [SNAPSHOT_KEY]). */
    const val TODAY = "/dayrise/today"
    const val SNAPSHOT_KEY = "snapshot"

    /** Message from the watch: log one tap on a habit. Payload is the habit id as UTF-8 text. */
    const val LOG = "/dayrise/log"

    /** Message from the watch: please push a fresh snapshot (e.g. after midnight). */
    const val REFRESH = "/dayrise/refresh"

    /** Capability the phone app advertises (res/values/wear.xml) so the watch can find it. */
    const val PHONE_CAPABILITY = "dayrise_phone"
}

@Serializable
data class WearSnapshot(
    val epochDay: Long,
    val done: Int,
    val total: Int,
    val progress: Float,
    val perfectStreak: Int,
    val habits: List<WearHabit>,
)

@Serializable
data class WearHabit(
    val id: Long,
    val name: String,
    val icon: String,
    /** Opaque ARGB. */
    val color: Int,
    /** "CHECK", "COUNT" or "TIMER". */
    val type: String,
    val done: Boolean,
    val fraction: Float,
    /** "5 / 8 glasses", "12m / 20m", or "" for a check habit. */
    val amount: String,
    val streak: Int,
    val streakUnit: String,
)

val WearJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
