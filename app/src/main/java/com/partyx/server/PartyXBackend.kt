package com.partyx.server

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.random.Random

/**
 * Small persistent game API store. All game rewards are calculated here,
 * never trusted from the client. The store is intended for a single host process.
 */
class PartyXBackend(private val root: File) {
    private val lock = Any()
    private val stateFile = File(root, "partyx-data.json")
    val adminKeyFile = File(root, "admin.key")
    private var state: JSONObject

    init {
        root.mkdirs()
        if (!adminKeyFile.exists()) adminKeyFile.writeText(UUID.randomUUID().toString().replace("-", ""))
        state = if (stateFile.isFile) {
            try { JSONObject(stateFile.readText()) } catch (_: Exception) { JSONObject() }
        } else JSONObject()
        if (!state.has("players")) state.put("players", JSONObject())
        if (!state.has("rooms")) state.put("rooms", JSONObject())
        if (!state.has("codes")) state.put("codes", JSONObject())
        save()
    }

    private fun save() { stateFile.writeText(state.toString(), Charsets.UTF_8) }
    private fun cleanName(value: String) = value.trim().take(24).ifBlank { "Player" }
    private fun player(name: String): JSONObject {
        val key = cleanName(name)
        val players = state.getJSONObject("players")
        if (!players.has(key)) players.put(key, JSONObject()
            .put("username", key).put("coins", 0).put("trophies", 0)
            .put("wins", 0).put("losses", 0).put("xp", 0).put("level", 1))
        return players.getJSONObject(key)
    }

    fun profile(name: String): JSONObject = synchronized(lock) {
        JSONObject(player(name).toString())
    }

    fun leaderboard(): JSONObject = synchronized(lock) {
        val players = state.getJSONObject("players")
        val rows = ArrayList<JSONObject>()
        val keys = players.keys()
        while (keys.hasNext()) rows.add(JSONObject(players.getJSONObject(keys.next()).toString()))
        rows.sortWith(compareByDescending<JSONObject> { it.optInt("trophies") }
            .thenByDescending { it.optInt("wins") })
        val result = JSONArray()
        rows.take(100).forEachIndexed { index, p -> p.put("rank", index + 1); result.put(p) }
        JSONObject().put("players", result)
    }

    fun shop(): JSONObject {
        val items = JSONArray()
        val products = listOf(
            Triple("sticker_crown", "تاج طلایی", 120),
            Triple("sticker_dragon", "اژدهای آتشین", 180),
            Triple("sticker_rocket", "موشک فضایی", 100),
            Triple("sticker_ghost", "روح بامزه", 90),
            Triple("sticker_trophy", "جام افسانه‌ای", 220),
            Triple("sticker_unicorn", "تک‌شاخ رنگین", 160),
            Triple("sticker_robot", "ربات نئون", 140),
            Triple("sticker_diamond", "الماس درخشان", 250)
        )
        products.forEach { (id, name, price) ->
            items.put(JSONObject().put("id", id).put("name", name).put("price", price).put("type", "animated_sticker"))
        }
        return JSONObject().put("items", items)
    }

    fun createRoom(name: String, game: String): JSONObject = synchronized(lock) {
        val rooms = state.getJSONObject("rooms")
        var code: String
        do { code = Random.nextInt(100000, 1000000).toString() } while (rooms.has(code))
        val room = JSONObject().put("code", code).put("host", cleanName(name))
            .put("game", game.take(40)).put("players", JSONArray().put(cleanName(name)))
            .put("createdAt", System.currentTimeMillis())
        rooms.put(code, room); save()
        JSONObject(room.toString())
    }

    fun joinRoom(codeInput: String, name: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val rooms = state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error", "room_not_found")
        val room = rooms.getJSONObject(code)
        val players = room.getJSONArray("players")
        val username = cleanName(name)
        var exists = false
        for (i in 0 until players.length()) if (players.optString(i) == username) exists = true
        if (!exists) players.put(username)
        save()
        JSONObject(room.toString())
    }

    fun matchResult(name: String, won: Boolean, isPrivate: Boolean): JSONObject = synchronized(lock) {
        val p = player(name)
        if (!isPrivate) {
            if (won) {
                p.put("wins", p.optInt("wins") + 1)
                p.put("coins", p.optInt("coins") + 10)
                p.put("trophies", p.optInt("trophies") + 3)
                p.put("xp", p.optInt("xp") + 25)
            } else {
                p.put("losses", p.optInt("losses") + 1)
                p.put("trophies", (p.optInt("trophies") - 1).coerceAtLeast(0))
                p.put("xp", p.optInt("xp") + 5)
            }
            p.put("level", 1 + p.optInt("xp") / 100)
            save()
        }
        JSONObject(p.toString()).put("privateMatch", isPrivate)
    }

    fun redeem(name: String, codeInput: String): JSONObject = synchronized(lock) {
        val code = codeInput.trim().uppercase()
        val codes = state.getJSONObject("codes")
        if (!codes.has(code)) return@synchronized JSONObject().put("error", "invalid_code")
        val reward = codes.getJSONObject(code)
        if (!reward.optBoolean("active", true)) return@synchronized JSONObject().put("error", "inactive_code")
        val used = reward.getJSONArray("usedBy")
        val username = cleanName(name)
        for (i in 0 until used.length()) if (used.optString(i) == username)
            return@synchronized JSONObject().put("error", "already_used")
        used.put(username)
        val p = player(username)
        p.put("coins", p.optInt("coins") + reward.optInt("coins"))
        save()
        JSONObject().put("success", true).put("coinsAwarded", reward.optInt("coins")).put("profile", JSONObject(p.toString()))
    }

    fun createReward(coins: Int, requested: String = ""): JSONObject = synchronized(lock) {
        val codes = state.getJSONObject("codes")
        var code = requested.trim().uppercase().filter { it.isLetterOrDigit() }.take(16)
        if (code.isBlank()) {
            do { code = "PX" + Random.nextInt(100000, 999999) } while (codes.has(code))
        }
        if (codes.has(code)) return@synchronized JSONObject().put("error", "code_exists")
        codes.put(code, JSONObject().put("coins", coins.coerceIn(1, 100000)).put("active", true).put("usedBy", JSONArray()))
        save()
        JSONObject().put("code", code).put("coins", coins.coerceIn(1, 100000))
    }

    fun resetLeaderboard(): JSONObject = synchronized(lock) {
        val players = state.getJSONObject("players")
        val keys = players.keys()
        while (keys.hasNext()) {
            val p = players.getJSONObject(keys.next())
            p.put("trophies", 0).put("wins", 0).put("losses", 0)
        }
        save()
        JSONObject().put("success", true).put("reset", "leaderboard_and_trophies")
    }

    fun isAdmin(key: String) = key.isNotBlank() && key == adminKeyFile.readText().trim()
}
