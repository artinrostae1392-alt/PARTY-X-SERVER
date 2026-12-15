package com.partyx.server

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.random.Random

class PartyXBackend(private val root: File) {
    private val lock = Any()
    private val stateFile = File(root, "partyx-data.json")
    val adminKeyFile = File(root, "admin.key")
    private var state: JSONObject
    private val sessions = HashMap<String, String>()
    private val random = SecureRandom()

    init {
        root.mkdirs()
        if (!adminKeyFile.exists()) adminKeyFile.writeText(UUID.randomUUID().toString().replace("-", ""))
        state = if (stateFile.isFile) try { JSONObject(stateFile.readText()) } catch (_: Exception) { JSONObject() } else JSONObject()
        if (!state.has("players")) state.put("players", JSONObject())
        if (!state.has("rooms")) state.put("rooms", JSONObject())
        if (!state.has("codes")) state.put("codes", JSONObject())
        if (!state.has("accounts")) state.put("accounts", JSONObject())
        if (!state.has("sessions")) state.put("sessions", JSONObject())
        val savedSessions = state.getJSONObject("sessions")
        val sessionKeys = savedSessions.keys()
        while (sessionKeys.hasNext()) { val key = sessionKeys.next(); sessions[key] = savedSessions.optString(key) }
        save()
    }

    private fun save() { stateFile.writeText(state.toString(), Charsets.UTF_8) }
    private fun cleanName(value: String) = value.trim().take(24).ifBlank { "Player" }
    private fun accountKey(value: String) = value.trim().lowercase()
    private fun player(name: String): JSONObject {
        val key = cleanName(name)
        val players = state.getJSONObject("players")
        if (!players.has(key)) players.put(key, JSONObject().put("username", key).put("coins", 0).put("trophies", 0).put("wins", 0).put("losses", 0).put("xp", 0).put("level", 1))
        return players.getJSONObject(key)
    }
    private fun passwordHash(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        return try { Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded) } finally { spec.clearPassword() }
    }
    private fun salt(): ByteArray = ByteArray(16).also { random.nextBytes(it) }
    private fun tokenDigest(token: String): String = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))

    fun register(displayNameInput: String, usernameInput: String, password: String): JSONObject = synchronized(lock) {
        val display = displayNameInput.trim().take(30)
        val username = usernameInput.trim()
        if (display.length < 2) return@synchronized JSONObject().put("error", "display_name_invalid")
        if (!username.matches(Regex("[A-Za-z0-9_]{3,20}"))) return@synchronized JSONObject().put("error", "username_invalid")
        if (password.isNotEmpty() && password.length < 8) return@synchronized JSONObject().put("error", "password_too_short")
        val key = accountKey(username)
        val accounts = state.getJSONObject("accounts")
        if (accounts.has(key)) return@synchronized JSONObject().put("error", "username_taken")
        val account = JSONObject().put("id", UUID.randomUUID().toString()).put("username", username).put("displayName", display)
        if (password.isNotEmpty()) {
            val s = salt()
            account.put("salt", Base64.getEncoder().encodeToString(s)).put("passwordHash", passwordHash(password, s))
        }
        accounts.put(key, account)
        val p = player(username).put("displayName", display)
        save()
        issueSession(username, display, p)
    }

    fun login(usernameInput: String, password: String): JSONObject = synchronized(lock) {
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(usernameInput))
            ?: return@synchronized JSONObject().put("error", "account_not_found")
        if (account.has("passwordHash")) {
            if (password.isEmpty()) return@synchronized JSONObject().put("error", "password_required")
            val salt = Base64.getDecoder().decode(account.getString("salt"))
            val expected = Base64.getDecoder().decode(account.getString("passwordHash"))
            val actual = Base64.getDecoder().decode(passwordHash(password, salt))
            if (!MessageDigest.isEqual(expected, actual)) return@synchronized JSONObject().put("error", "wrong_password")
        }
        issueSession(account.getString("username"), account.optString("displayName"), player(account.getString("username")))
    }

    private fun issueSession(username: String, displayName: String, p: JSONObject): JSONObject {
        val token = ByteArray(32).also { random.nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        val digest = tokenDigest(token)
        sessions[digest] = username
        state.getJSONObject("sessions").put(digest, username)
        save()
        return JSONObject().put("success", true).put("token", token).put("username", username)
            .put("displayName", displayName).put("profile", JSONObject(p.toString()))
    }

    fun usernameForToken(token: String): String? = synchronized(lock) { sessions[tokenDigest(token)] }
    fun logout(token: String): JSONObject = synchronized(lock) {
        val digest = tokenDigest(token)
        sessions.remove(digest)
        state.getJSONObject("sessions").remove(digest)
        save()
        JSONObject().put("success", true)
    }
    fun setPassword(token: String, current: String, next: String): JSONObject = synchronized(lock) {
        val username = sessions[token] ?: return@synchronized JSONObject().put("error", "unauthorized")
        if (next.isNotEmpty() && next.length < 8) return@synchronized JSONObject().put("error", "password_too_short")
        val account = state.getJSONObject("accounts").getJSONObject(accountKey(username))
        if (account.has("passwordHash")) {
            if (current.isEmpty()) return@synchronized JSONObject().put("error", "current_password_required")
            val oldSalt = Base64.getDecoder().decode(account.getString("salt"))
            val oldHash = Base64.getDecoder().decode(account.getString("passwordHash"))
            if (!MessageDigest.isEqual(oldHash, Base64.getDecoder().decode(passwordHash(current, oldSalt))))
                return@synchronized JSONObject().put("error", "wrong_password")
        }
        account.remove("salt"); account.remove("passwordHash")
        if (next.isNotEmpty()) {
            val s = salt()
            account.put("salt", Base64.getEncoder().encodeToString(s)).put("passwordHash", passwordHash(next, s))
        }
        save()
        JSONObject().put("success", true).put("passwordEnabled", next.isNotEmpty())
    }

    fun profile(name: String): JSONObject = synchronized(lock) { JSONObject(player(name).toString()) }
    fun leaderboard(): JSONObject = synchronized(lock) {
        val rows = ArrayList<JSONObject>(); val keys = state.getJSONObject("players").keys()
        while (keys.hasNext()) rows.add(JSONObject(state.getJSONObject("players").getJSONObject(keys.next()).toString()))
        rows.sortWith(compareByDescending<JSONObject> { it.optInt("trophies") }.thenByDescending { it.optInt("wins") })
        val result = JSONArray(); rows.take(100).forEachIndexed { index, p -> p.put("rank", index + 1); result.put(p) }
        JSONObject().put("players", result)
    }
    fun shop(): JSONObject {
        val items = JSONArray()
        listOf(Triple("sticker_crown", "تاج طلایی", 120), Triple("sticker_dragon", "اژدهای آتشین", 180), Triple("sticker_rocket", "موشک فضایی", 100), Triple("sticker_ghost", "روح بامزه", 90), Triple("sticker_trophy", "جام افسانه‌ای", 220), Triple("sticker_unicorn", "تک‌شاخ رنگین", 160), Triple("sticker_robot", "ربات نئون", 140), Triple("sticker_diamond", "الماس درخشان", 250)).forEach { (id,n,p) -> items.put(JSONObject().put("id",id).put("name",n).put("price",p).put("type","animated_sticker")) }
        return JSONObject().put("items", items)
    }
    fun createRoom(name: String, game: String): JSONObject = synchronized(lock) {
        val rooms = state.getJSONObject("rooms"); var code: String
        do { code = Random.nextInt(100000,1000000).toString() } while (rooms.has(code))
        val room = JSONObject().put("code",code).put("host",cleanName(name)).put("game",game.take(40)).put("players",JSONArray().put(cleanName(name))).put("createdAt",System.currentTimeMillis())
        rooms.put(code,room); save(); JSONObject(room.toString())
    }
    fun joinRoom(codeInput: String, name: String): JSONObject = synchronized(lock) {
        val code=codeInput.filter(Char::isDigit).take(6); val rooms=state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error","room_not_found")
        val room=rooms.getJSONObject(code); val players=room.getJSONArray("players"); val username=cleanName(name)
        var exists=false; for(i in 0 until players.length()) if(players.optString(i)==username) exists=true
        if(!exists) players.put(username); save(); JSONObject(room.toString())
    }
    fun matchResult(name: String, won: Boolean, isPrivate: Boolean): JSONObject = synchronized(lock) {
        val p=player(name)
        if(!isPrivate) {
            if(won) { p.put("wins",p.optInt("wins")+1).put("coins",p.optInt("coins")+10).put("trophies",p.optInt("trophies")+3).put("xp",p.optInt("xp")+25) }
            else { p.put("losses",p.optInt("losses")+1).put("trophies",(p.optInt("trophies")-1).coerceAtLeast(0)).put("xp",p.optInt("xp")+5) }
            p.put("level",1+p.optInt("xp")/100); save()
        }
        JSONObject(p.toString()).put("privateMatch",isPrivate)
    }
    fun redeem(name: String, codeInput: String): JSONObject = synchronized(lock) {
        val code=codeInput.trim().uppercase(); val codes=state.getJSONObject("codes")
        if(!codes.has(code)) return@synchronized JSONObject().put("error","invalid_code")
        val reward=codes.getJSONObject(code)
        if(!reward.optBoolean("active",true)) return@synchronized JSONObject().put("error","inactive_code")
        val used=reward.getJSONArray("usedBy"); val username=cleanName(name)
        for(i in 0 until used.length()) if(used.optString(i)==username) return@synchronized JSONObject().put("error","already_used")
        used.put(username); val p=player(username); p.put("coins",p.optInt("coins")+reward.optInt("coins")); save()
        JSONObject().put("success",true).put("coinsAwarded",reward.optInt("coins")).put("profile",JSONObject(p.toString()))
    }
    fun createReward(coins: Int, requested: String = ""): JSONObject = synchronized(lock) {
        val codes=state.getJSONObject("codes"); var code=requested.trim().uppercase().filter { it.isLetterOrDigit() }.take(16)
        if(code.isBlank()) do { code="PX"+Random.nextInt(100000,999999) } while(codes.has(code))
        if(codes.has(code)) return@synchronized JSONObject().put("error","code_exists")
        codes.put(code,JSONObject().put("coins",coins.coerceIn(1,100000)).put("active",true).put("usedBy",JSONArray())); save()
        JSONObject().put("code",code).put("coins",coins.coerceIn(1,100000))
    }
    fun resetLeaderboard(): JSONObject = synchronized(lock) {
        val players=state.getJSONObject("players"); val keys=players.keys()
        while(keys.hasNext()) { val p=players.getJSONObject(keys.next()); p.put("trophies",0).put("wins",0).put("losses",0) }
        save(); JSONObject().put("success",true).put("reset","leaderboard_and_trophies")
    }
    fun isAdmin(key: String)=key.isNotBlank() && key==adminKeyFile.readText().trim()
}