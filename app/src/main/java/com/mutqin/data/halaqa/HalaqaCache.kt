package com.mutqin.data.halaqa

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last thing the server said, kept for the next time there is no signal.
 *
 * ## Why a read cache rather than an offline database
 *
 * Halaqa is read on a phone that is often on a train. The screen that matters —
 * "what is my circle doing, and what am I supposed to recite" — changes when a
 * teacher posts a sitting, not per second. Keeping the last successful answer as
 * JSON means the learner can open the tab, see the portion and record a verse
 * with no connection at all; the result and the audio queue separately.
 *
 * It is not a local mirror of the database. There is no merge, no conflict rule
 * and no write-through: the cache is replaced wholesale by the next successful
 * read, and a cached view is always labelled as one. Anything cleverer than that
 * would need to answer "which teacher's edit wins", and this app has one writer
 * per row.
 *
 * Entries are scoped by the signed-in user id. A cache left by a previous
 * account is discarded rather than shown to the next one.
 */
object HalaqaCache {

    private const val PREFS = "mutqin.halaqa.cache"
    private const val CIRCLES = "circles"
    private const val DETAIL = "detail"

    // --- circles --------------------------------------------------------------

    fun saveCircles(context: Context, circles: List<HalaqaSummary>) {
        val uid = owner(context) ?: return
        val array = JSONArray()
        circles.forEach { array.put(summaryJson(it)) }
        prefs(context).edit().putString("$CIRCLES.$uid", array.toString()).apply()
    }

    fun circles(context: Context): List<HalaqaSummary>? {
        val uid = owner(context) ?: return null
        val raw = prefs(context).getString("$CIRCLES.$uid", null) ?: return null
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let(::parseSummary)
            }
        }.getOrNull()
    }

    // --- one circle -----------------------------------------------------------

    fun saveDetail(context: Context, detail: HalaqaDetail) {
        val uid = owner(context) ?: return
        val json = JSONObject()
            .put(
                "circle",
                JSONObject()
                    .put("id", detail.circle.id)
                    .put("name", detail.circle.name)
                    .put("timezone", detail.circle.timezone)
                    .put("created", detail.circle.createdAt),
            )
            .put("role", detail.myRole)
            .put("creator", detail.isCreator)
            .put("members", JSONArray().apply {
                detail.members.forEach {
                    put(
                        JSONObject()
                            .put("id", it.userId)
                            .put("name", it.displayName)
                            .put("role", it.role),
                    )
                }
            })
            .put("sittings", JSONArray().apply {
                detail.sittings.forEach { put(sittingJson(it)) }
            })
            .put("progress", JSONArray().apply {
                detail.progress.forEach {
                    put(
                        JSONObject()
                            .put("id", it.userId)
                            .put("name", it.displayName)
                            .put("role", it.role)
                            .put("done", it.ayatDone)
                            .put("passed", it.ayatPassed)
                            .put("updated", it.lastUpdated ?: JSONObject.NULL),
                    )
                }
            })
            .put("notes", JSONArray().apply {
                detail.notes.forEach {
                    put(
                        JSONObject()
                            .put("id", it.id)
                            .put("circle", it.halaqahId)
                            .put("sitting", it.sittingId ?: JSONObject.NULL)
                            .put("author", it.authorId)
                            .put("member", it.memberId ?: JSONObject.NULL)
                            .put("body", it.body)
                            .put("created", it.createdAt),
                    )
                }
            })
            .put("invites", JSONArray().apply {
                detail.invites.forEach {
                    put(
                        JSONObject()
                            .put("id", it.id)
                            .put("code", it.code)
                            .put("role", it.role)
                            .put("expires", it.expiresAt ?: JSONObject.NULL)
                            .put("max", it.maxUses ?: JSONObject.NULL)
                            .put("uses", it.uses),
                    )
                }
            })
            .put("mine", JSONArray().apply {
                detail.myResults.forEach { put(resultJson(it)) }
            })
            .put("all", JSONArray().apply {
                detail.allResults.forEach { put(resultJson(it)) }
            })

        prefs(context).edit()
            .putString("$DETAIL.$uid.${detail.circle.id}", json.toString())
            .apply()
    }

    fun detail(context: Context, halaqahId: String): HalaqaDetail? {
        val uid = owner(context) ?: return null
        val raw = prefs(context).getString("$DETAIL.$uid.$halaqahId", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val circle = json.getJSONObject("circle")
            val members = json.optJSONArray("members") ?: JSONArray()
            val sittings = json.optJSONArray("sittings") ?: JSONArray()
            val progress = json.optJSONArray("progress") ?: JSONArray()
            val notes = json.optJSONArray("notes") ?: JSONArray()
            val invites = json.optJSONArray("invites") ?: JSONArray()
            val mine = json.optJSONArray("mine") ?: JSONArray()
            val all = json.optJSONArray("all") ?: JSONArray()

            HalaqaDetail(
                circle = HalaqaCircle(
                    id = circle.getString("id"),
                    name = circle.getString("name"),
                    timezone = circle.optString("timezone", "UTC"),
                    createdAt = circle.optString("created", ""),
                ),
                myRole = json.optString("role", "member"),
                isCreator = if (json.has("creator")) {
                    json.optBoolean("creator")
                } else {
                    json.optString("role", "member") == "teacher"
                },
                members = (0 until members.length()).mapNotNull { i ->
                    members.optJSONObject(i)?.let {
                        HalaqaMember(
                            userId = it.getString("id"),
                            displayName = it.optString("name", "Learner"),
                            role = it.optString("role", "member"),
                        )
                    }
                },
                sittings = (0 until sittings.length()).mapNotNull { i ->
                    sittings.optJSONObject(i)?.let(::parseSitting)
                },
                progress = (0 until progress.length()).mapNotNull { i ->
                    progress.optJSONObject(i)?.let {
                        HalaqaProgress(
                            userId = it.getString("id"),
                            displayName = it.optString("name", "Learner"),
                            role = it.optString("role", "member"),
                            ayatDone = it.optInt("done", 0),
                            ayatPassed = it.optInt("passed", 0),
                            lastUpdated = it.text("updated"),
                        )
                    }
                },
                notes = (0 until notes.length()).mapNotNull { i ->
                    notes.optJSONObject(i)?.let {
                        HalaqaNote(
                            id = it.getString("id"),
                            halaqahId = it.optString("circle", halaqahId),
                            sittingId = it.text("sitting"),
                            authorId = it.getString("author"),
                            memberId = it.text("member"),
                            body = it.optString("body", ""),
                            createdAt = it.optString("created", ""),
                        )
                    }
                },
                invites = (0 until invites.length()).mapNotNull { i ->
                    invites.optJSONObject(i)?.let {
                        HalaqaInvite(
                            id = it.getString("id"),
                            code = it.optString("code", ""),
                            role = it.optString("role", "member"),
                            expiresAt = it.text("expires"),
                            maxUses = if (it.isNull("max")) null else it.optInt("max"),
                            uses = it.optInt("uses", 0),
                        )
                    }
                },
                myResults = (0 until mine.length()).mapNotNull { i ->
                    mine.optJSONObject(i)?.let(::parseResult)
                },
                allResults = (0 until all.length()).mapNotNull { i ->
                    all.optJSONObject(i)?.let(::parseResult)
                },
            )
        }.getOrNull()
    }

    /** Forget everything for the account that is signing out. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    // --- encoding -------------------------------------------------------------

    private fun summaryJson(summary: HalaqaSummary) = JSONObject()
        .put("id", summary.id)
        .put("name", summary.name)
        .put("role", summary.role)
        .put("creator", summary.isCreator)
        .put("members", summary.memberCount)
        .put("next", summary.nextSitting?.let(::sittingJson) ?: JSONObject.NULL)

    private fun parseSummary(json: JSONObject) = HalaqaSummary(
        id = json.getString("id"),
        name = json.getString("name"),
        role = json.optString("role", "member"),
        isCreator = json.optBoolean("creator", false),
        memberCount = json.optInt("members", 0),
        nextSitting = json.optJSONObject("next")?.let(::parseSitting),
    )

    private fun sittingJson(sitting: HalaqaSitting) = JSONObject()
        .put("id", sitting.id)
        .put("circle", sitting.halaqahId)
        .put("title", sitting.title)
        .put("due", sitting.dueOn)
        .put("start_s", sitting.startSurah)
        .put("start_a", sitting.startAyah)
        .put("end_s", sitting.endSurah)
        .put("end_a", sitting.endAyah)
        .put("note", sitting.note ?: JSONObject.NULL)

    private fun parseSitting(json: JSONObject) = HalaqaSitting(
        id = json.getString("id"),
        halaqahId = json.getString("circle"),
        title = json.getString("title"),
        dueOn = json.getString("due"),
        startSurah = json.optInt("start_s", 1),
        startAyah = json.optInt("start_a", 1),
        endSurah = json.optInt("end_s", 1),
        endAyah = json.optInt("end_a", 1),
        note = json.text("note"),
    )

    private fun resultJson(result: HalaqaResult) = JSONObject()
        .put("user", result.userId)
        .put("sitting", result.sittingId)
        .put("surah", result.surahId)
        .put("ayah", result.ayahNumber)
        .put("score", result.score)
        .put("passed", result.passed)

    private fun parseResult(json: JSONObject) = HalaqaResult(
        userId = json.getString("user"),
        sittingId = json.getString("sitting"),
        surahId = json.optInt("surah", 1),
        ayahNumber = json.optInt("ayah", 1),
        score = json.optInt("score", 0),
        passed = json.optBoolean("passed", false),
    )

    private fun JSONObject.text(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    // --- plumbing -------------------------------------------------------------

    private fun owner(context: Context): String? =
        HalaqaSession.get(context).user?.id

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
