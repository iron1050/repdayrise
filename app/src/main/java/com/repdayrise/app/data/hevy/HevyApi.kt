package com.repdayrise.app.data.hevy

import com.repdayrise.app.data.sharing.SharingJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime

/*
 * Hevy's public API (https://developers.hevy.com), read-only. What matters here:
 *   - A personal key goes in the `api-key` header and needs Hevy Pro. A bad key gets a 401.
 *   - Lists come 10 at a time at most, with the number of pages in `page_count`.
 *   - /v1/workouts/events lists edits and deletes since a time, newest first. A delete carries only the workout's id.
 *   - 1,000 requests per 5 minutes per IP address. Over that: a 429 with an empty body and no Retry-After.
 */

/** Why Hevy can't be read right now. The messages are shown as they are. */
enum class HevyProblem(val message: String) {
    INVALID_KEY("Hevy doesn't accept this key. It may have been replaced, or your Hevy Pro may have ended."),
    NO_PRO("This Hevy account doesn't have Hevy Pro. Hevy only opens its API to Pro members."),
    RATE_LIMITED("Hevy is getting too many requests from your network. Wait a few minutes and try again."),
    OFFLINE("Couldn't reach Hevy. Check your connection and try again."),
    HEVY_DOWN("Hevy is having trouble right now. Try again later."),
    UNREADABLE("Hevy sent something Dayrise couldn't read. An app update may be needed."),
    KEY_LOST("This phone can't unlock your saved key any more. Enter it again."),
}

/** Carries no detail from the request, so logging one can never leak the key. */
class HevyException(val problem: HevyProblem) : Exception(problem.message)

class HevyReply(val status: Int, val body: String)

/** One GET to Hevy. Tests swap in canned replies. */
fun interface HevyHttp {
    suspend fun get(path: String, key: String): HevyReply
}

/** The real thing. The address is fixed and redirects are refused, so the key only ever goes to Hevy. */
internal object HevyWeb : HevyHttp {
    private const val BASE = "https://api.hevyapp.com"

    override suspend fun get(path: String, key: String): HevyReply = withContext(Dispatchers.IO) {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("api-key", key)
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            HevyReply(status, stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }
}

// Wire formats. Only the fields Dayrise uses; sets, weights and notes are skipped while parsing and never stored.

@Serializable
internal data class HevyWorkout(
    val id: String,
    @SerialName("start_time") val startTime: String,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
internal data class WorkoutsPage(@SerialName("page_count") val pageCount: Int, val workouts: List<HevyWorkout>)

/** `type` is "updated" (with the whole [workout]) or "deleted" (with just its [id]). */
@Serializable
internal data class HevyEvent(
    val type: String,
    val workout: HevyWorkout? = null,
    val id: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

@Serializable
internal data class EventsPage(@SerialName("page_count") val pageCount: Int, val events: List<HevyEvent>)

@Serializable
internal data class HevyUser(val name: String? = null, val username: String? = null, @SerialName("is_pro") val isPro: Boolean? = null)

@Serializable
internal data class UserReply(val data: HevyUser)

@Serializable
internal data class CountReply(@SerialName("workout_count") val count: Int)

/** "2021-09-14T12:00:00Z", or the same with an offset. */
internal fun hevyTime(text: String): Instant = OffsetDateTime.parse(text).toInstant()

internal class HevyApi(private val http: HevyHttp) {

    suspend fun user(key: String): HevyUser = parse<UserReply>(call("/v1/user/info", key)).data

    /** Every workout on the account. */
    suspend fun workouts(key: String): List<HevyWorkout> = pages { page ->
        val reply = call("/v1/workouts?page=$page&pageSize=$PAGE_SIZE", key)
        // The docs don't say what an account with no workouts gets. If it's "not found", make sure that's the reason.
        if (reply.status == 404 && page == 1 && parse<CountReply>(call("/v1/workouts/count", key)).count == 0) return@pages emptyList<HevyWorkout>() to 0
        pageOrEnd(reply, page) { parse<WorkoutsPage>(it).let { p -> p.workouts to p.pageCount } }
    }

    /** Edits and deletes since [since], newest first. */
    suspend fun events(key: String, since: Instant): List<HevyEvent> = pages { page ->
        pageOrEnd(call("/v1/workouts/events?page=$page&pageSize=$PAGE_SIZE&since=$since", key), page) {
            parse<EventsPage>(it).let { p -> p.events to p.pageCount }
        }
    }

    /** Reads pages until the last one. The page count is re-read each time, since it can change while we're reading. */
    private suspend fun <T> pages(read: suspend (Int) -> Pair<List<T>, Int>): List<T> {
        val all = mutableListOf<T>()
        var page = 1
        while (true) {
            val (items, count) = read(page)
            all += items
            if (page >= count) return all
            page++
        }
    }

    /** A page past the end is "not found": the list got shorter while we were reading it. */
    private inline fun <T> pageOrEnd(reply: HevyReply, page: Int, parse: (HevyReply) -> Pair<List<T>, Int>): Pair<List<T>, Int> = when {
        reply.status != 404 -> parse(reply)
        page > 1 -> emptyList<T>() to 0
        else -> throw HevyException(HevyProblem.HEVY_DOWN)
    }

    /** Returns a success or a 404; everything else is thrown as a [HevyProblem]. */
    private suspend fun call(path: String, key: String): HevyReply {
        val reply = try {
            http.get(path, key)
        } catch (e: IOException) {
            throw HevyException(HevyProblem.OFFLINE)
        }
        return when (reply.status) {
            in 200..299, 404 -> reply
            401 -> throw HevyException(HevyProblem.INVALID_KEY)
            402, 403 -> throw HevyException(HevyProblem.NO_PRO)
            429 -> throw HevyException(HevyProblem.RATE_LIMITED)
            else -> throw HevyException(HevyProblem.HEVY_DOWN)
        }
    }

    private inline fun <reified T> parse(reply: HevyReply): T = try {
        if (reply.status == 404) throw HevyException(HevyProblem.HEVY_DOWN)
        SharingJson.decodeFromString<T>(reply.body)
    } catch (e: SerializationException) {
        throw HevyException(HevyProblem.UNREADABLE)
    }

    companion object {
        /** The most Hevy allows. */
        const val PAGE_SIZE = 10

        /** Runs [block], turning a date Hevy formatted in some new way into a [HevyProblem]. */
        inline fun <T> readingDates(block: () -> T): T = try {
            block()
        } catch (e: DateTimeException) {
            throw HevyException(HevyProblem.UNREADABLE)
        }
    }
}
