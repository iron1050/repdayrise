package com.repdayrise.app.data.account

import com.repdayrise.app.data.sharing.DayriseHttp
import com.repdayrise.app.data.sharing.SharingJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * What each synced record holds. The server stores these as opaque JSON, so this file and the web app define the
 * format between them. Records point at each other by sync id (uid), never by a device's local row id.
 *
 *   group     id = group uid                 GroupRecord
 *   habit     id = habit uid                 HabitRecord
 *   reminder  id = reminder uid              ReminderRecord
 *   entry     id = "<habit uid>:<epochDay>"  EntryRecord
 */

@Serializable
data class GroupRecord(val name: String, val sortOrder: Int = 0, val collapsed: Boolean = false)

@Serializable
data class HabitRecord(
    val name: String,
    val icon: String = "sun",
    val colorIndex: Int = 0,
    val type: String = "CHECK",
    val goal: Double = 1.0,
    val unit: String = "",
    val scheduleType: String = "DAILY",
    val daysMask: Int = 127,
    val timesPerPeriod: Int = 3,
    val groupUid: String? = null,
    /** Epoch day. */
    val startDate: Long,
    val createdAt: Long = 0,
    val archived: Boolean = false,
    val archivedAt: Long? = null,
    val sortOrder: Int = 0,
    val healthSource: String = "NONE",
    val note: String = "",
    /** Minutes after midnight; sleep habits only. */
    val wakeMinutes: Int? = null,
)

@Serializable
data class ReminderRecord(val habitUid: String, val hour: Int, val minute: Int, val daysMask: Int = 127, val enabled: Boolean = true)

@Serializable
data class EntryRecord(val habitUid: String, val date: Long, val value: Double, val fromHevy: Boolean = false)

@Serializable data class AccountUser(val id: String, val email: String, val name: String = "", val createdAt: Long = 0)
@Serializable internal data class SignInBody(val idToken: String)
@Serializable internal data class SignInResponse(val user: AccountUser, val token: String)
@Serializable internal data class MeResponse(val user: AccountUser)

@Serializable
internal data class SyncRecord(
    val kind: String,
    val id: String,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val data: JsonObject? = null,
)

@Serializable internal data class PullResponse(val records: List<SyncRecord>, val cursor: Long, val more: Boolean = false)
@Serializable internal data class PushBody(val changes: List<SyncRecord>)
@Serializable internal data class PushResponse(val applied: Int)

/** Client for the backend's /v1/auth, /v1/me and /v1/sync endpoints. The session token is the bearer token. */
internal class AccountApi {
    suspend fun signInWithGoogle(base: String, idToken: String): SignInResponse =
        SharingJson.decodeFromString(DayriseHttp.call(base, "POST", "/v1/auth/google", body = SharingJson.encodeToString(SignInBody(idToken))).body)

    suspend fun me(base: String, token: String): AccountUser =
        SharingJson.decodeFromString<MeResponse>(DayriseHttp.call(base, "GET", "/v1/me", token).body).user

    suspend fun signOut(base: String, token: String) {
        DayriseHttp.call(base, "POST", "/v1/auth/signout", token)
    }

    suspend fun deleteAccount(base: String, token: String) {
        DayriseHttp.call(base, "DELETE", "/v1/me", token)
    }

    suspend fun pull(base: String, token: String, since: Long): PullResponse =
        SharingJson.decodeFromString(DayriseHttp.call(base, "GET", "/v1/sync?since=$since", token).body)

    suspend fun push(base: String, token: String, changes: List<SyncRecord>): PushResponse =
        SharingJson.decodeFromString(DayriseHttp.call(base, "POST", "/v1/sync", token, SharingJson.encodeToString(PushBody(changes))).body)
}
