package com.mutqin.data.halaqa

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// --- wire models --------------------------------------------------------------

data class HalaqaCircle(
    val id: String,
    val name: String,
    val timezone: String,
    val createdAt: String,
    /** Who created the circle. The only person with the managing abilities. */
    val createdBy: String? = null,
)

data class HalaqaSitting(
    val id: String,
    val halaqahId: String,
    val title: String,
    val dueOn: String,
    val startSurah: Int,
    val startAyah: Int,
    val endSurah: Int,
    val endAyah: Int,
    val note: String?,
) {
    /** True when this sitting's portion includes the given ayah. */
    fun covers(surahId: Int, ayah: Int): Boolean {
        val position = surahId * 1_000 + ayah
        return position in (startSurah * 1_000 + startAyah)..(endSurah * 1_000 + endAyah)
    }
}

data class HalaqaMember(
    val userId: String,
    val displayName: String,
    val role: String,
)

data class HalaqaProgress(
    val userId: String,
    val displayName: String,
    val role: String,
    val ayatDone: Int,
    val ayatPassed: Int,
    val lastUpdated: String?,
)

data class HalaqaNote(
    val id: String,
    val halaqahId: String,
    val sittingId: String?,
    val authorId: String,
    val memberId: String?,
    val body: String,
    val createdAt: String,
)

data class HalaqaInvite(
    val id: String,
    val code: String,
    val role: String,
    val expiresAt: String?,
    val maxUses: Int?,
    val uses: Int,
)

data class HalaqaResult(
    val userId: String,
    val sittingId: String,
    val surahId: Int,
    val ayahNumber: Int,
    val score: Int,
    val passed: Boolean,
)

data class HalaqaSummary(
    val id: String,
    val name: String,
    val role: String,
    val memberCount: Int,
    val nextSitting: HalaqaSitting?,
    val isCreator: Boolean = false,
)

data class HalaqaDetail(
    val circle: HalaqaCircle,
    val myRole: String,
    val isCreator: Boolean,
    val members: List<HalaqaMember>,
    val sittings: List<HalaqaSitting>,
    val progress: List<HalaqaProgress>,
    val notes: List<HalaqaNote>,
    val invites: List<HalaqaInvite>,
    val myResults: List<HalaqaResult>,
    /** Every member's results when the caller teaches; otherwise just theirs. */
    val allResults: List<HalaqaResult>,
)

/**
 * One row of a circle's week.
 *
 * No score and no sitting: the board answers "how much did each person memorise
 * this week", and a teacher already has the ayah-level detail in the member
 * cards below it.
 */
data class HalaqaWeekRow(
    val userId: String,
    val displayName: String,
    val role: String,
    val ayat: Int,
)

/**
 * The Halaqa half of the Supabase API.
 *
 * Every read is a PostgREST query and every mutation is either an RPC from
 * `0001_halaqa.sql` or a plain insert whose RLS policy already enforces the
 * same rule. Nothing here trusts the client: `record_recitation` recomputes
 * `passed` from the 80% mark, and a member cannot write another member's row.
 */
class HalaqaApi(private val session: HalaqaSession) {

    private val baseUrl = com.mutqin.BuildConfig.SUPABASE_URL.trim().trimEnd('/')

    // --- circles ------------------------------------------------------------

    suspend fun listCircles(): List<HalaqaSummary> {
        val uid = session.user?.id ?: throw HalaqaException("Sign in first.")

        val memberships = array(
            send("GET", "rest/v1/halaqah_members?select=halaqah_id,role&user_id=eq.${enc(uid)}"),
        )
        if (memberships.length() == 0) return emptyList()

        val roles = buildMap {
            for (i in 0 until memberships.length()) {
                val row = memberships.getJSONObject(i)
                put(row.getString("halaqah_id"), row.getString("role"))
            }
        }
        val ids = roles.keys.toList()
        val idList = inList(ids)

        val circles = array(
            send(
                "GET",
                "rest/v1/halaqahs?select=id,name,timezone,created_at,created_by&id=in.($idList)" +
                    "&order=created_at.asc",
            ),
        )

        val memberRows = array(
            send(
                "GET",
                "rest/v1/halaqah_members?select=halaqah_id&halaqah_id=in.($idList)",
            ),
        )
        val memberCounts = mutableMapOf<String, Int>()
        for (i in 0 until memberRows.length()) {
            val id = memberRows.getJSONObject(i).getString("halaqah_id")
            memberCounts[id] = (memberCounts[id] ?: 0) + 1
        }

        val today = todayIso()
        val sittingRows = array(
            send(
                "GET",
                "rest/v1/halaqah_sittings?select=id,halaqah_id,title,due_on,start_surah," +
                    "start_ayah,end_surah,end_ayah,note&halaqah_id=in.($idList)" +
                    "&due_on=gte.$today&order=due_on.asc,title.asc",
            ),
        )
        val nextSitting = mutableMapOf<String, HalaqaSitting>()
        for (i in 0 until sittingRows.length()) {
            val sitting = parseSitting(sittingRows.getJSONObject(i))
            if (nextSitting[sitting.halaqahId] == null) nextSitting[sitting.halaqahId] = sitting
        }

        return (0 until circles.length()).map { i ->
            val row = circles.getJSONObject(i)
            val id = row.getString("id")
            HalaqaSummary(
                id = id,
                name = row.getString("name"),
                role = roles[id] ?: "member",
                memberCount = memberCounts[id] ?: 0,
                nextSitting = nextSitting[id],
                isCreator = row.optString("created_by", "") == uid,
            )
        }
    }

    suspend fun circle(halaqahId: String): HalaqaDetail {
        val uid = session.user?.id ?: throw HalaqaException("Sign in first.")

        val circleRows = array(
            send(
                "GET",
                "rest/v1/halaqahs?select=id,name,timezone,created_at,created_by&id=eq.${enc(halaqahId)}",
            ),
        )
        if (circleRows.length() == 0) {
            throw HalaqaException("That circle is no longer available to you.")
        }
        val circleRow = circleRows.getJSONObject(0)
        val circle = HalaqaCircle(
            id = circleRow.getString("id"),
            name = circleRow.getString("name"),
            timezone = circleRow.optString("timezone", "UTC"),
            createdAt = circleRow.optString("created_at", ""),
            createdBy = circleRow.optString("created_by", "").ifBlank { null },
        )

        val memberRows = array(
            send(
                "GET",
                "rest/v1/halaqah_members?select=user_id,role,joined_at" +
                    "&halaqah_id=eq.${enc(halaqahId)}&order=joined_at.asc",
            ),
        )
        val roles = mutableMapOf<String, String>()
        val joined = mutableMapOf<String, String>()
        for (i in 0 until memberRows.length()) {
            val row = memberRows.getJSONObject(i)
            val id = row.getString("user_id")
            roles[id] = row.getString("role")
            joined[id] = row.optString("joined_at", "")
        }
        val myRole = roles[uid] ?: throw HalaqaException("You are not in this circle.")

        val names = profileNames(roles.keys.toList())
        val members = roles.map { (id, role) ->
            HalaqaMember(
                userId = id,
                displayName = names[id] ?: "Learner",
                role = role,
            )
        }.sortedBy { it.displayName.lowercase() }

        val sittings = sittings(halaqahId)
        val progress = progress(halaqahId)
        val notes = notes(halaqahId)
        // RLS decides the width of this answer: a member receives only their
        // own rows; a teacher receives everyone's. The client does not ask for
        // a user filter it could forget to apply.
        val results = results(sittings.map { it.id })
        val invites = if (myRole == "teacher") {
            // Reading codes is teacher-only by RLS. A temporary failure here
            // must not blank the whole circle, so it degrades to an empty list.
            runCatching { invites(halaqahId) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return HalaqaDetail(
            circle = circle,
            myRole = myRole,
            isCreator = circle.createdBy == uid,
            members = members,
            sittings = sittings,
            progress = progress,
            notes = notes,
            invites = invites,
            myResults = results.filter { it.userId == uid },
            allResults = results,
        )
    }

    suspend fun createCircle(name: String): HalaqaCircle {
        val body = JSONObject()
            .put("p_name", name.trim())
            .put("p_timezone", java.util.TimeZone.getDefault().id.take(64))
        val row = JSONObject(send("POST", "rest/v1/rpc/create_halaqah", body))
        return HalaqaCircle(
            id = row.getString("id"),
            name = row.getString("name"),
            timezone = row.optString("timezone", "UTC"),
            createdAt = row.optString("created_at", ""),
        )
    }

    suspend fun join(code: String): String {
        val clean = code.trim().uppercase(Locale.ROOT)
        if (clean.length !in 6..12) throw HalaqaException("Enter the 8-character invite code.")
        val body = JSONObject().put("p_code", clean)
        return unquote(send("POST", "rest/v1/rpc/join_halaqah", body))
    }

    suspend fun leave(halaqahId: String) {
        send(
            "POST",
            "rest/v1/rpc/leave_halaqah",
            JSONObject().put("p_halaqah", halaqahId),
        )
    }

    suspend fun setRole(halaqahId: String, userId: String, role: String) {
        val body = JSONObject()
            .put("p_halaqah", halaqahId)
            .put("p_user", userId)
            .put("p_role", role)
        send("POST", "rest/v1/rpc/set_member_role", body)
    }

    // --- invites ------------------------------------------------------------

    suspend fun createInvite(halaqahId: String, role: String = "member"): String {
        val body = JSONObject()
            .put("p_halaqah", halaqahId)
            .put("p_role", role)
        return unquote(send("POST", "rest/v1/rpc/create_invite", body))
    }

    suspend fun invites(halaqahId: String): List<HalaqaInvite> {
        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_invites?select=id,code,role,expires_at,max_uses,uses" +
                    "&halaqah_id=eq.${enc(halaqahId)}&revoked_at=is.null" +
                    "&order=created_at.desc",
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaInvite(
                id = row.getString("id"),
                code = row.getString("code"),
                role = row.getString("role"),
                expiresAt = row.text("expires_at"),
                maxUses = if (row.isNull("max_uses")) null else row.optInt("max_uses"),
                uses = row.optInt("uses", 0),
            )
        }
    }

    suspend fun revokeInvite(inviteId: String) {
        send(
            "POST",
            "rest/v1/rpc/revoke_invite",
            JSONObject().put("p_invite", inviteId),
        )
    }

    // --- sittings -----------------------------------------------------------

    suspend fun sittings(halaqahId: String): List<HalaqaSitting> {
        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_sittings?select=id,halaqah_id,title,due_on,start_surah," +
                    "start_ayah,end_surah,end_ayah,note&halaqah_id=eq.${enc(halaqahId)}" +
                    "&order=due_on.desc,title.asc",
            ),
        )
        return (0 until rows.length()).map { parseSitting(rows.getJSONObject(it)) }
    }

    /** Every sitting in every circle the caller belongs to, for result sync. */
    suspend fun sittingsForSync(): List<HalaqaSitting> {
        val uid = session.user?.id ?: return emptyList()
        val memberships = array(
            send("GET", "rest/v1/halaqah_members?select=halaqah_id&user_id=eq.${enc(uid)}"),
        )
        if (memberships.length() == 0) return emptyList()
        val ids = (0 until memberships.length())
            .map { memberships.getJSONObject(it).getString("halaqah_id") }
            .distinct()
        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_sittings?select=id,halaqah_id,title,due_on,start_surah," +
                    "start_ayah,end_surah,end_ayah,note&halaqah_id=in.(${inList(ids)})" +
                    "&order=due_on.desc,created_at.desc",
            ),
        )
        return (0 until rows.length()).map { parseSitting(rows.getJSONObject(it)) }
    }

    suspend fun createSitting(
        halaqahId: String,
        title: String,
        dueOn: String,
        startSurah: Int,
        startAyah: Int,
        endSurah: Int,
        endAyah: Int,
        note: String?,
    ): HalaqaSitting {
        val uid = session.user?.id ?: throw HalaqaException("Sign in first.")
        if (title.trim().length !in 2..120) {
            throw HalaqaException("Give the sitting a title (2–120 characters).")
        }
        if (!validAyah(startSurah, startAyah) || !validAyah(endSurah, endAyah)) {
            throw HalaqaException("Use a real surah (1–114) and ayah (1–286).")
        }
        if (!validDate(dueOn)) {
            throw HalaqaException("Use a real date, like 2026-11-15.")
        }
        if (endSurah * 1_000 + endAyah < startSurah * 1_000 + startAyah) {
            throw HalaqaException("The portion ends before it starts.")
        }

        val body = JSONObject()
            .put("halaqah_id", halaqahId)
            .put("title", title.trim())
            .put("due_on", dueOn)
            .put("start_surah", startSurah)
            .put("start_ayah", startAyah)
            .put("end_surah", endSurah)
            .put("end_ayah", endAyah)
            .put("created_by", uid)
        if (!note.isNullOrBlank()) body.put("note", note.trim().take(2000))

        val rows = array(
            send("POST", "rest/v1/halaqah_sittings", body, prefer = "return=representation"),
        )
        if (rows.length() == 0) throw HalaqaException("The sitting was not saved.")
        return parseSitting(rows.getJSONObject(0))
    }

    // --- results and notes --------------------------------------------------

    suspend fun record(sittingId: String, surahId: Int, ayah: Int, score: Int) {
        val body = JSONObject()
            .put("p_sitting", sittingId)
            .put("p_surah", surahId)
            .put("p_ayah", ayah)
            .put("p_score", score.coerceIn(0, 100))
        send("POST", "rest/v1/rpc/record_recitation", body)
    }

    /**
     * A teacher's verdict on a member's ayah.
     *
     * Separate from [record] because that one writes for `auth.uid()` — the
     * caller — and a teacher marking a student must write the student's row.
     */
    suspend fun grade(
        sittingId: String,
        memberId: String,
        surahId: Int,
        ayah: Int,
        score: Int,
        passed: Boolean,
    ) {
        val body = JSONObject()
            .put("p_sitting", sittingId)
            .put("p_member", memberId)
            .put("p_surah", surahId)
            .put("p_ayah", ayah)
            .put("p_score", score.coerceIn(0, 100))
            .put("p_passed", passed)
        send("POST", "rest/v1/rpc/grade_recitation", body)
    }

    suspend fun results(sittingIds: List<String>): List<HalaqaResult> {
        if (sittingIds.isEmpty()) return emptyList()
        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_results?select=user_id,sitting_id,surah_id,ayah_number," +
                    "score,passed&sitting_id=in.(${inList(sittingIds)})",
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaResult(
                userId = row.getString("user_id"),
                sittingId = row.getString("sitting_id"),
                surahId = row.getInt("surah_id"),
                ayahNumber = row.getInt("ayah_number"),
                score = row.getInt("score"),
                passed = row.getBoolean("passed"),
            )
        }
    }

    suspend fun progress(halaqahId: String): List<HalaqaProgress> {
        val rows = array(
            send(
                "POST",
                "rest/v1/rpc/halaqah_progress",
                JSONObject().put("p_halaqah", halaqahId),
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaProgress(
                userId = row.getString("user_id"),
                displayName = row.optString("display_name", "Learner"),
                role = row.optString("role", "member"),
                ayatDone = row.optInt("ayat_done", 0),
                ayatPassed = row.optInt("ayat_passed", 0),
                lastUpdated = row.text("last_updated"),
            )
        }
    }

    /**
     * The circle's week: ayat that passed a graded attempt, per member.
     *
     * [weekStart] is the device-local Monday (`weekStart(today)`), but the RPC
     * resolves midnight in the circle's timezone — the same date, the circle's
     * clock. A member whose phone is in another zone still sees the board the
     * teacher sees.
     */
    suspend fun weekLeaderboard(halaqahId: String, weekStart: String): List<HalaqaWeekRow> {
        val rows = array(
            send(
                "POST",
                "rest/v1/rpc/halaqah_week_leaderboard",
                JSONObject()
                    .put("p_halaqah", halaqahId)
                    .put("p_week_start", weekStart),
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaWeekRow(
                userId = row.getString("user_id"),
                displayName = row.optString("display_name", "Learner"),
                role = row.optString("role", "member"),
                ayat = row.optInt("ayat", 0),
            )
        }
    }

    suspend fun notes(halaqahId: String): List<HalaqaNote> {        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_notes?select=id,halaqah_id,sitting_id,author_id,member_id," +
                    "body,created_at&halaqah_id=eq.${enc(halaqahId)}&order=created_at.desc",
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaNote(
                id = row.getString("id"),
                halaqahId = row.getString("halaqah_id"),
                sittingId = row.text("sitting_id"),
                authorId = row.getString("author_id"),
                memberId = row.text("member_id"),
                body = row.getString("body"),
                createdAt = row.optString("created_at", ""),
            )
        }
    }

    suspend fun addNote(
        halaqahId: String,
        body: String,
        sittingId: String? = null,
        memberId: String? = null,
    ) {
        val uid = session.user?.id ?: throw HalaqaException("Sign in first.")
        if (body.trim().length !in 1..2000) {
            throw HalaqaException("Write a note first.")
        }
        val json = JSONObject()
            .put("halaqah_id", halaqahId)
            .put("author_id", uid)
            .put("body", body.trim())
        if (sittingId != null) json.put("sitting_id", sittingId)
        if (memberId != null) json.put("member_id", memberId)
        send("POST", "rest/v1/halaqah_notes", json, prefer = "return=minimal")
    }

    // --- verse audio ----------------------------------------------------------

    /**
     * Upload one recording and index it.
     *
     * The object goes first and the row second: a row is what a teacher sees,
     * and a row without an object is a broken player. The reverse — an object
     * with no row — is merely an orphan the next attempt overwrites.
     *
     * Returns false on any failure that is worth retrying. It never throws for a
     * network problem: the queue decides when to try again.
     */
    suspend fun uploadAudio(entry: PendingAudio, file: File, userId: String): Boolean {
        val token = session.validToken() ?: throw HalaqaException("Sign in to use Halaqa.")
        val path = entry.objectPath(userId)
        val bytes = try {
            withContext(Dispatchers.IO) { file.readBytes() }
        } catch (e: Exception) {
            return false
        }
        val reply = try {
            withContext(Dispatchers.IO) {
                HalaqaHttp.upload(
                    url = "$baseUrl/storage/v1/object/halaqa-audio/${encodePath(path)}",
                    headers = session.authHeaders(token) + ("x-upsert" to "false"),
                    contentType = "audio/mp4",
                    bytes = bytes,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        // 409 means a previous attempt stored the object but never indexed it.
        if (!reply.ok && reply.code != 409) return false

        val body = JSONObject()
            .put("halaqah_id", entry.halaqahId)
            .put("sitting_id", entry.sittingId)
            .put("user_id", userId)
            .put("surah_id", entry.surahId)
            .put("ayah_number", entry.ayah)
            .put("object_path", path)
            .put("duration_ms", entry.durationMs.coerceIn(500, 600_000))
            .put("byte_size", bytes.size)
        return try {
            // Upsert keyed on the path, so a retry after a lost reply does not
            // create a second row for the same file.
            send(
                "POST",
                "rest/v1/halaqah_audio?on_conflict=object_path",
                body,
                prefer = "resolution=ignore-duplicates,return=minimal",
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /**
     * The circle's recordings.
     *
     * RLS narrows the answer: a member receives their own, a teacher receives
     * everyone's. The client does not pass a user filter it could forget.
     */
    suspend fun audio(halaqahId: String): List<HalaqaAudio> {
        val rows = array(
            send(
                "GET",
                "rest/v1/halaqah_audio?select=id,halaqah_id,sitting_id,user_id,surah_id," +
                    "ayah_number,object_path,duration_ms,created_at" +
                    "&halaqah_id=eq.${enc(halaqahId)}&order=created_at.desc",
            ),
        )
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            HalaqaAudio(
                id = row.getString("id"),
                halaqahId = row.getString("halaqah_id"),
                sittingId = row.getString("sitting_id"),
                userId = row.getString("user_id"),
                surahId = row.getInt("surah_id"),
                ayah = row.getInt("ayah_number"),
                objectPath = row.getString("object_path"),
                durationMs = row.optInt("duration_ms", 0),
                createdAt = row.optString("created_at", ""),
            )
        }
    }

    /**
     * A short-lived URL for one recording.
     *
     * The bucket is private, and handing a player a URL with an Authorization
     * header means writing a custom data source. A signed URL is valid for an
     * hour, is useless without the token inside it, and expires on its own.
     */
    suspend fun signedAudioUrl(objectPath: String): String {
        val reply = send(
            "POST",
            "storage/v1/object/sign/halaqa-audio/${encodePath(objectPath)}",
            JSONObject().put("expiresIn", 3_600),
        )
        val signed = runCatching { JSONObject(reply).optString("signedURL") }.getOrNull()
        if (signed.isNullOrBlank()) throw HalaqaException("That recording is not available.")
        return "$baseUrl/storage/v1$signed"
    }

    /**
     * Delete a recording: the object, then the row.
     *
     * The order is deliberate. A row without an object is a player that says
     * "not available"; an object without a row is a file nobody can see or
     * remove from the app, which is the worse of the two.
     */
    suspend fun deleteAudio(audio: HalaqaAudio) {
        // A previous attempt may have removed the object but failed on the row.
        // Treat "object not found" as success so the retry can finish the job.
        send(
            method = "DELETE",
            path = "storage/v1/object/halaqa-audio/${encodePath(audio.objectPath)}",
            allowStatuses = setOf(404),
        )
        send("DELETE", "rest/v1/halaqah_audio?id=eq.${enc(audio.id)}")
    }

    // --- profiles -----------------------------------------------------------

    suspend fun profileNames(ids: List<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val rows = array(
            send(
                "GET",
                "rest/v1/profiles?select=id,display_name&id=in.(${inList(ids)})",
            ),
        )
        val out = mutableMapOf<String, String>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            out[row.getString("id")] = row.optString("display_name", "Learner")
        }
        return out
    }

    // --- plumbing -----------------------------------------------------------

    private suspend fun send(
        method: String,
        path: String,
        body: JSONObject? = null,
        prefer: String? = null,
        allowStatuses: Set<Int> = emptySet(),
    ): String {
        val token = session.validToken() ?: throw HalaqaException("Sign in to use Halaqa.")
        val headers = session.authHeaders(token).toMutableMap()
        prefer?.let { headers["Prefer"] = it }
        val reply = try {
            withContext(Dispatchers.IO) {
                HalaqaHttp.request(
                    method = method,
                    url = "$baseUrl/$path",
                    headers = headers,
                    body = body?.toString(),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw HalaqaException(
                if (HalaqaHttp.isOffline(e)) {
                    "No connection. Halaqa will sync when you are back online."
                } else {
                    e.message ?: "Could not reach the Halaqa server."
                },
            )
        }
        if (!reply.ok && reply.code !in allowStatuses) {
            throw HalaqaException(HalaqaHttp.message(reply))
        }
        return reply.body
    }

    private fun array(body: String): JSONArray =
        if (body.isBlank()) JSONArray() else JSONArray(body)

    private fun parseSitting(row: JSONObject): HalaqaSitting = HalaqaSitting(
        id = row.getString("id"),
        halaqahId = row.getString("halaqah_id"),
        title = row.getString("title"),
        dueOn = row.getString("due_on"),
        startSurah = row.getInt("start_surah"),
        startAyah = row.getInt("start_ayah"),
        endSurah = row.getInt("end_surah"),
        endAyah = row.getInt("end_ayah"),
        note = row.text("note"),
    )

    private fun unquote(body: String): String =
        body.trim().removeSurrounding("\"")

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** Encode a storage path segment by segment, keeping the separators. */
    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { enc(it) }

    private fun inList(values: List<String>): String =
        values.joinToString(",") { enc(it) }

    private fun JSONObject.text(name: String): String? =
        optString(name).takeIf { it.isNotBlank() && it != "null" }

    private fun validAyah(surah: Int, ayah: Int): Boolean =
        surah in 1..114 && ayah in 1..286

    private fun validDate(value: String): Boolean {
        if (!value.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) return false
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(value)
        }.getOrNull() != null
    }

    companion object {
        fun todayIso(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}
