package com.utako.app.temu

import com.utako.app.data.supabase.Supabase
import org.json.JSONArray
import org.json.JSONObject

/** A member as the server sends it; [tasteAt] null when the member never uploaded a taste. */
data class TemuMemberInfo(
    val id: String,
    val name: String = "",
    val username: String? = null,
    val avatar: String? = null,
    val joinedAt: Long = 0L,
    val tasteAt: Long? = null,
)

/** One room as UtaKo's Supabase returns it, with the members' snapshots decoded. */
class TemuRoom(
    val id: String,
    val name: String,
    val code: String,
    val owner: String,
    val createdAt: Long,
    val members: List<TemuMemberInfo>,
    private val tastes: Map<String, TasteSnapshot>,
) {
    /** Members in join order (the creator first), as on every phone. */
    val ordered: List<TemuMemberInfo> get() =
        members.sortedWith(compareBy<TemuMemberInfo>({ it.joinedAt }, { it.id }))

    /** The engine's members (taste null = not uploaded yet), in join order. */
    fun engineMembers(): List<TemuMember> =
        ordered.map { TemuMember(it.id, it.name, tastes[it.id]) }

    /** One member's uploaded taste, or null. */
    fun tasteOf(userId: String): TasteSnapshot? = tastes[userId]

    /** The group match for this room's uploaded tastes, or null when fewer than two tastes exist. */
    fun groupMatch(): Int? = TemuMatch.group(tastes.values.toList())
}

/** Talks to UtaKo's Supabase Titik Temu RPCs (supabase/migrations/0004 + 0008). */
class TemuRepo(private val supabase: Supabase) {
    /** The user's rooms (the rooms whose membership lists auth.uid()). */
    suspend fun list(): List<TemuRoom> {
        val text = supabase.socialRpc("utako_temu_list")
        if (text.isBlank()) return emptyList()
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) return parseArray(JSONArray(trimmed))
        val o = JSONObject(trimmed)
        val arr = o.optJSONArray("temu") ?: o.optJSONArray("items") ?: HTTP_EMPTY
        return parseArray(arr)
    }

    /** One room with every member that joined it and the taste each uploaded. */
    suspend fun get(id: String): TemuRoom =
        parseRoom(JSONObject(supabase.socialRpc("utako_temu_get", JSONObject().put("p_id", id))))

    /** Creates a room named [name] and makes auth.uid() a member of it. */
    suspend fun create(name: String): TemuRoom =
        parseRoom(JSONObject(supabase.socialRpc("utako_temu_create", JSONObject().put("p_name", name))))

    /** Joins the room whose invite code is [code]. */
    suspend fun join(code: String): TemuRoom =
        parseRoom(JSONObject(supabase.socialRpc("utako_temu_join", JSONObject().put("p_code", code))))

    /** Leaves [id] (the last member leaving deletes it on the server). Already gone there counts as done. */
    suspend fun leave(id: String) {
        try { supabase.socialRpc("utako_temu_leave", JSONObject().put("p_id", id)) } catch (_: Exception) {}
    }

    /** Uploads [snapshot] to every membership of auth.uid() on Supabase. */
    suspend fun setTaste(snapshot: TasteSnapshot): Boolean {
        val body = TasteJson.write(snapshot)
        if (body.toByteArray(Charsets.UTF_8).size > UploadRules.MAX_BYTES) return false
        return try {
            supabase.socialRpc("utako_temu_set_taste", JSONObject().put("p_taste", JSONObject(body)))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun parseArray(arr: JSONArray): List<TemuRoom> =
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::parseRoom) }

    private fun parseRoom(o: JSONObject): TemuRoom {
        val members = mutableListOf<TemuMemberInfo>()
        val tastes = LinkedHashMap<String, TasteSnapshot>()
        val arr = o.optJSONArray("memberList") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optString("userId")
            if (id.isBlank()) continue
            val raw = m.optJSONObject("taste")
            val taste = if (raw != null && raw.length() > 0) TasteJson.readElement(raw) else null
            if (taste != null) tastes[id] = taste
            members +=
                TemuMemberInfo(
                    id = id,
                    name = m.optString("name", "").trim().takeIf { it.isNotBlank() }
                        ?: m.optString("username", "").takeIf { it.isNotBlank() } ?: "Teman",
                    username = m.optString("username").takeIf { it.isNotBlank() },
                    avatar = m.optString("avatar").takeIf { it.isNotBlank() },
                    joinedAt = m.optLong("joinedAt", 0L),
                    tasteAt = taste?.at?.takeIf { it > 0 },
                )
        }
        val owner = o.optString("owner", "")
        // utako_temu_create / join answer without memberList: the caller is the only (or a new) member
        if (members.isEmpty() && owner.isNotBlank()) {
            members += TemuMemberInfo(owner, "Kamu", joinedAt = o.optLong("createdAt", 0L))
        }
        return TemuRoom(
            id = o.optString("id"),
            name = o.optString("name", "").ifBlank { "Titik Temu" },
            code = o.optString("inviteCode", o.optString("code", "")),
            owner = owner,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            members = members,
            tastes = tastes,
        )
    }

    private companion object {
        val HTTP_EMPTY = JSONArray()
    }
}

/** When the snapshot may be built and sent (battery and quota friendly). Pure. */
object UploadRules {
    const val MAX_BYTES = 128 * 1024
    const val START_AGE = 20L * 60 * 60 * 1000
    const val PAGE_AGE = 6L * 60 * 60 * 1000

    enum class Reason { JOINED, START, PAGE }

    /**
     * Whether to build a snapshot for [reason]. [lastAt] = when the last one was built and found sent (null = never);
     * [groups] = how many Titik Temu the user is in. A [lastAt] in the future (the clock was changed) counts as old.
     */
    fun due(reason: Reason, now: Long, lastAt: Long?, groups: Int): Boolean {
        val age = if (lastAt == null || lastAt > now + START_AGE) Long.MAX_VALUE else now - lastAt
        return when (reason) {
            Reason.JOINED -> true
            Reason.START -> groups >= 1 && age > START_AGE
            Reason.PAGE -> age > PAGE_AGE
        }
    }
}
