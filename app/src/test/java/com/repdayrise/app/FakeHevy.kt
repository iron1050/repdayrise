package com.repdayrise.app

import com.repdayrise.app.data.hevy.HevyHttp
import com.repdayrise.app.data.hevy.HevyReply
import java.io.IOException
import java.time.Instant

/** A pretend Hevy that pages and orders its replies the way the docs describe. */
class FakeHevy(private val validKey: String = KEY) : HevyHttp {
    private data class Workout(val id: String, val start: String, val updated: String)

    private val workouts = LinkedHashMap<String, Workout>()
    private val deleted = LinkedHashMap<String, String>()
    val requests = mutableListOf<String>()
    var pro = true
    var offline = false
    /** Forces a status for every request, or for requests whose path contains [failOn]. */
    var failWith: Int? = null
    var failOn: String = ""
    var onRequest: suspend (String) -> Unit = {}

    fun log(id: String, start: String, updated: String = start) { workouts[id] = Workout(id, start, updated) }
    fun delete(id: String, at: String) { workouts.remove(id); deleted[id] = at }

    override suspend fun get(path: String, key: String): HevyReply {
        requests += path
        onRequest(path)
        if (offline) throw IOException("no route to host")
        failWith?.let { if (failOn in path) return HevyReply(it, "") }
        if (key != validKey) return HevyReply(401, "InvalidApiKey")
        val query = path.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val page = query["page"]?.toInt() ?: 1
        return when (path.substringBefore('?')) {
            "/v1/user/info" -> HevyReply(200, """{"data":{"id":"u1","username":"sam","name":"Sam","url":"https://hevy.com/user/sam","weight_unit":"kg","is_pro":$pro}}""")
            "/v1/workouts/count" -> HevyReply(200, """{"workout_count":${workouts.size}}""")
            "/v1/workouts" -> paged(page, "workouts", workouts.values.sortedByDescending { it.start }.map(::json))
            "/v1/workouts/events" -> {
                val since = Instant.parse(query.getValue("since"))
                val events = workouts.values.map { it.updated to """{"type":"updated","workout":${json(it)}}""" } +
                    deleted.map { (id, at) -> at to """{"type":"deleted","id":"$id","deleted_at":"$at"}""" }
                paged(page, "events", events.filter { Instant.parse(it.first) >= since }.sortedByDescending { it.first }.map { it.second })
            }
            else -> HevyReply(404, "")
        }
    }

    private fun paged(page: Int, name: String, items: List<String>): HevyReply {
        val pages = items.chunked(10)
        if (page > maxOf(pages.size, 1)) return HevyReply(404, """{"error":"Page not found"}""")
        return HevyReply(200, """{"page":$page,"page_count":${pages.size},"$name":[${pages.getOrElse(page - 1) { emptyList() }.joinToString(",")}]}""")
    }

    /** A full workout as in Hevy's docs, so parsing is tested against everything the app ignores too. */
    private fun json(w: Workout) = """{"id":"${w.id}","title":"Morning Workout 💪","routine_id":null,"description":null,
        "start_time":"${w.start}","end_time":"${w.start}","updated_at":"${w.updated}","created_at":"${w.start}","media":[],
        "exercises":[{"index":0,"title":"Bench Press (Barbell)","notes":null,"exercise_template_id":"05293BCA","superset_id":null,
        "sets":[{"index":0,"type":"normal","weight_kg":100,"reps":10,"distance_meters":null,"duration_seconds":null,"rpe":9.5,"custom_metric":null}]}]}"""

    companion object { const val KEY = "test-key-not-real" }
}
