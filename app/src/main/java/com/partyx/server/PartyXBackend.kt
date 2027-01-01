package com.partyx.server

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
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
        if (!state.has("announcements")) state.put("announcements", JSONObject()
            .put("enabled", false).put("title", "اطلاعیه PARTY X").put("message", "")
            .put("buttonLabel", "متوجه شدم").put("game", "همه بازی‌ها")
            .put("showOnGameEntry", true).put("updatedAt", System.currentTimeMillis())
            .put("countdownEndsAt", 0L).put("countdownMessage", "سرور بازی به‌زودی خاموش می‌شود."))
        if (!state.has("players")) state.put("players", JSONObject())
        if (!state.has("shopPricing")) state.put("shopPricing", JSONObject())
        if (!state.has("dailyShopOffers")) state.put("dailyShopOffers", JSONObject())
        if (!state.has("rooms")) state.put("rooms", JSONObject())
        if (!state.has("publicQueues")) state.put("publicQueues", JSONObject())
        if (!state.has("publicMatches")) state.put("publicMatches", JSONObject())
        if (!state.has("codes")) state.put("codes", JSONObject())
        if (!state.has("accounts")) state.put("accounts", JSONObject())
        if (!state.has("sessions")) state.put("sessions", JSONObject())
        if (!state.has("clans")) state.put("clans", JSONObject())
        if (!state.has("groups")) state.put("groups", JSONObject())
        if (!state.has("socialMessages")) state.put("socialMessages", JSONArray())
        if (!state.has("presence")) state.put("presence", JSONObject())
        if (!state.has("reports")) state.put("reports", JSONArray())
        if (!state.has("nameFamilyDictionary")) state.put("nameFamilyDictionary", JSONObject())
        if (!state.has("nameFamilyCategories")) state.put("nameFamilyCategories", JSONObject()
            .put("name", JSONObject().put("title", "اسم").put("enabled", true))
            .put("surname", JSONObject().put("title", "فامیل").put("enabled", true))
            .put("city", JSONObject().put("title", "شهر").put("enabled", true))
            .put("country", JSONObject().put("title", "کشور").put("enabled", true))
            .put("food", JSONObject().put("title", "غذا").put("enabled", true))
            .put("animal", JSONObject().put("title", "حیوان").put("enabled", true))
            .put("body", JSONObject().put("title", "اعضای بدن").put("enabled", false))
            .put("object", JSONObject().put("title", "اشیا").put("enabled", false)))
        val nameFamilyCategories = state.getJSONObject("nameFamilyCategories")
        listOf("color" to "رنگ", "fruit" to "میوه", "flower" to "گل و گیاه", "job" to "شغل", "sport" to "ورزش", "vehicle" to "وسیله نقلیه", "clothing" to "پوشاک", "tool" to "ابزار", "book" to "کتاب", "movie" to "فیلم").forEach { (id, title) ->
            if (!nameFamilyCategories.has(id)) nameFamilyCategories.put(id, JSONObject().put("title", title).put("enabled", false).put("builtInEnabled", false))
        }
        val migrationKeys = nameFamilyCategories.keys()
        while (migrationKeys.hasNext()) { val item = nameFamilyCategories.optJSONObject(migrationKeys.next()) ?: continue; if (!item.has("builtInEnabled")) item.put("builtInEnabled", true) }

        if (!state.has("creatureEvent")) state.put("creatureEvent", JSONObject()
            .put("enabled", true).put("title", "نبرد موجودات").put("currencyName", "جوهر")
            .put("winReward", 30).put("lossReward", 8).put("upgradeBaseCost", 25)
            .put("matchDurationSeconds", 180).put("unitCap", 8).put("towerHealth", 900)
            .put("energyMax", 10).put("energyRegenSeconds", 3)
            .put("botEnabled", true).put("botDifficulty", "normal")
            .put("guardianCost", 3).put("guardianHp", 150).put("guardianDamage", 28)
            .put("archerCost", 4).put("archerHp", 82).put("archerDamage", 36)
            .put("golemCost", 6).put("golemHp", 310).put("golemDamage", 62)
            .put("sparkCost", 2).put("sparkHp", 48).put("sparkDamage", 55))
        if (!state.has("creaturePlayers")) state.put("creaturePlayers", JSONObject())
        val creatureConfig = state.getJSONObject("creatureEvent")
        listOf("assassinCost" to 3, "assassinHp" to 65, "assassinDamage" to 80,
            "bomberCost" to 5, "bomberHp" to 70, "bomberDamage" to 110).forEach { (key, value) ->
            if (!creatureConfig.has(key)) creatureConfig.put(key, value)
        }
        if (!creatureConfig.has("botEnabled")) creatureConfig.put("botEnabled", true)
        if (!creatureConfig.has("botDifficulty")) creatureConfig.put("botDifficulty", "normal")
        if (!state.has("gameConfig")) state.put("gameConfig", JSONObject()
            .put("maintenanceMode", false)
            .put("newAccountsEnabled", true)
            .put("publicMatchmaking", true)
            .put("privateRooms", true)
            .put("clansEnabled", true)
            .put("chatEnabled", true)
            .put("shopEnabled", true)
            .put("rewardsEnabled", true)
            .put("matchWaitSeconds", 20)
            .put("winCoins", 10)
            .put("lossCoins", 0)
            .put("winGems", 0)
            .put("lossGems", 0)
            .put("winXp", 25)
            .put("lossXp", 5)
            .put("winTrophies", 3)
            .put("lossTrophies", 1))
        val savedSessions = state.getJSONObject("sessions")
        val sessionKeys = savedSessions.keys()
        while (sessionKeys.hasNext()) { val key = sessionKeys.next(); sessions[key] = savedSessions.optString(key) }
        save()
    }

    fun publicAnnouncements(): JSONObject = synchronized(lock) {
        val config = JSONObject(state.optJSONObject("announcements")?.toString() ?: "{}")
        val endAt = config.optLong("countdownEndsAt", 0L)
        val remaining = if (endAt > 0L) (endAt - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
        if (endAt > 0L && remaining == 0L) {
            state.getJSONObject("gameConfig").put("maintenanceMode", true)
            config.put("countdownEndsAt", 0L).put("countdownFinished", true)
            state.getJSONObject("announcements").put("countdownEndsAt", 0L)
            save()
        }
        config.put("remainingMs", remaining)
            .put("countdownActive", endAt > 0L && remaining > 0L)
            .put("countdownFinished", endAt > 0L && remaining == 0L)
    }

    fun adminUpdateAnnouncements(key: String, input: JSONObject): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val config = state.optJSONObject("announcements") ?: JSONObject().also { state.put("announcements", it) }
        if (input.has("enabled")) config.put("enabled", input.optBoolean("enabled"))
        if (input.has("title")) config.put("title", input.optString("title").trim().take(70))
        if (input.has("message")) config.put("message", input.optString("message").trim().take(600))
        if (input.has("buttonLabel")) config.put("buttonLabel", input.optString("buttonLabel").trim().take(28))
        if (input.has("game")) config.put("game", input.optString("game").trim().take(40))
        if (input.has("showOnGameEntry")) config.put("showOnGameEntry", input.optBoolean("showOnGameEntry"))
        if (input.has("countdownMessage")) config.put("countdownMessage", input.optString("countdownMessage").trim().take(180))
        if (input.has("countdownSeconds")) {
            val seconds = input.optInt("countdownSeconds", 0).coerceIn(0, 86400)
            config.put("countdownEndsAt", if (seconds == 0) 0L else System.currentTimeMillis() + seconds * 1000L)
            if (seconds == 0) state.getJSONObject("gameConfig").put("maintenanceMode", false)
        }
        config.put("updatedAt", System.currentTimeMillis())
        save()
        publicAnnouncements().put("success", true)
    }

    fun gameConfig(): JSONObject = synchronized(lock) { JSONObject(state.getJSONObject("gameConfig").toString()) }
    fun nameFamilyAdminConfig(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        JSONObject().put("categories", JSONObject(state.getJSONObject("nameFamilyCategories").toString()))
            .put("dictionary", JSONObject(state.getJSONObject("nameFamilyDictionary").toString()))
            .put("builtInDictionary", JSONObject().also { out -> builtInNameFamilyWords().forEach { (field, words) -> out.put(field, JSONArray(words.toList().sorted())) } })
            .put("turnSeconds", state.getJSONObject("gameConfig").optInt("nameFamilyTurnSeconds", 35))
    }

    fun updateNameFamilyCategory(key: String, idInput: String, titleInput: String, enabled: Boolean, builtInEnabled: Boolean? = null): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val id = idInput.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(24)
        val title = titleInput.trim().take(32)
        if (id.isBlank() || title.isBlank()) return@synchronized JSONObject().put("error", "invalid_category")
        val categories = state.getJSONObject("nameFamilyCategories")
        val old = categories.optJSONObject(id) ?: JSONObject()
        val hasBuiltInWords = builtInNameFamilyWords()[id].orEmpty().isNotEmpty()
        val useBuiltInWords = builtInEnabled ?: (old.optBoolean("builtInEnabled", false) || hasBuiltInWords)
        categories.put(id, old.put("title", title).put("enabled", enabled).put("builtInEnabled", useBuiltInWords))
        save()
        JSONObject().put("success", true).put("categories", JSONObject(categories.toString()))
    }

    fun removeNameFamilyCategory(key: String, idInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val id = idInput.trim().take(24)
        if (id in setOf("name","surname","city","country","food","animal")) return@synchronized JSONObject().put("error","protected_category")
        val categories = state.getJSONObject("nameFamilyCategories")
        if (!categories.has(id)) return@synchronized JSONObject().put("error","category_not_found")
        categories.remove(id)
        state.getJSONObject("nameFamilyDictionary").remove(id)
        save()
        JSONObject().put("success",true).put("categories",JSONObject(categories.toString()))
    }

    fun resetNameFamilyBuiltInWords(key: String, fieldInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val field = fieldInput.trim().take(24)
        if (!state.getJSONObject("nameFamilyCategories").has(field) || builtInNameFamilyWords()[field] == null)
            return@synchronized JSONObject().put("error", "invalid_category")
        state.getJSONObject("nameFamilyCategories").getJSONObject(field).put("disabledBuiltInWords", JSONArray())
        save()
        JSONObject().put("success", true).put("categories", JSONObject(state.getJSONObject("nameFamilyCategories").toString()))
    }

    fun updateNameFamilyBuiltInWord(key: String, fieldInput: String, wordInput: String, enabled: Boolean): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val field = fieldInput.trim().take(24)
        val word = wordInput.trim().take(80)
        val categories = state.getJSONObject("nameFamilyCategories")
        if (!categories.has(field) || word.isBlank() || builtInNameFamilyWords()[field].orEmpty().none { normalizePersianAnswer(it) == normalizePersianAnswer(word) })
            return@synchronized JSONObject().put("error", "invalid_builtin_word")
        val category = categories.getJSONObject(field)
        val disabled = category.optJSONArray("disabledBuiltInWords") ?: JSONArray()
        val filtered = JSONArray()
        for (i in 0 until disabled.length()) {
            val existing = disabled.optString(i)
            if (normalizePersianAnswer(existing) != normalizePersianAnswer(word)) filtered.put(existing)
        }
        if (!enabled) filtered.put(word)
        category.put("disabledBuiltInWords", filtered)
        save()
        JSONObject().put("success", true).put("categories", JSONObject(categories.toString()))
    }

    fun updateNameFamilyWord(key: String, fieldInput: String, wordInput: String, remove: Boolean = false): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val field = fieldInput.trim().take(24)
        val word = wordInput.trim().take(80)
        if (!state.getJSONObject("nameFamilyCategories").has(field) || word.isBlank())
            return@synchronized JSONObject().put("error", "invalid_word")
        val dictionary = state.getJSONObject("nameFamilyDictionary")
        val words = dictionary.optJSONArray(field) ?: JSONArray().also { dictionary.put(field, it) }
        val normalized = normalizePersianAnswer(word)
        val filtered = JSONArray()
        for (i in 0 until words.length()) {
            val existing = words.optString(i)
            if (normalizePersianAnswer(existing) != normalized) filtered.put(existing)
        }
        if (!remove) filtered.put(word)
        dictionary.put(field, filtered)
        save()
        JSONObject().put("success", true).put("dictionary", JSONObject(dictionary.toString()))
    }

    fun updateNameFamilyTurnSeconds(key: String, seconds: Int): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val safe = seconds.coerceIn(10, 180)
        state.getJSONObject("gameConfig").put("nameFamilyTurnSeconds", safe)
        save()
        JSONObject().put("success", true).put("turnSeconds", safe)
    }

    fun updateGameConfig(input: JSONObject): JSONObject = synchronized(lock) {
        val config = state.getJSONObject("gameConfig")
        val boolKeys = listOf("maintenanceMode","newAccountsEnabled","publicMatchmaking","privateRooms","clansEnabled","chatEnabled","shopEnabled","rewardsEnabled")
        boolKeys.forEach { key -> if(input.has(key)) config.put(key,input.optBoolean(key,config.optBoolean(key))) }
        if(input.has("matchWaitSeconds")) config.put("matchWaitSeconds",input.optInt("matchWaitSeconds",20).coerceIn(5,60))
        if(input.has("winCoins")) config.put("winCoins",input.optInt("winCoins",10).coerceIn(0,1000000))
        if(input.has("lossCoins")) config.put("lossCoins",input.optInt("lossCoins",0).coerceIn(0,1000000))
        config.put("winGems", 0).put("lossGems", 0)
        if(input.has("winXp")) config.put("winXp",input.optInt("winXp",25).coerceIn(0,1000000))
        if(input.has("lossXp")) config.put("lossXp",input.optInt("lossXp",5).coerceIn(0,1000000))
        if(input.has("winTrophies")) config.put("winTrophies",input.optInt("winTrophies",3).coerceIn(0,1000000))
        if(input.has("lossTrophies")) config.put("lossTrophies",input.optInt("lossTrophies",1).coerceIn(0,1000000))
        save()
        JSONObject(config.toString()).put("success",true)
    }
    private fun featureEnabled(key: String): Boolean = state.getJSONObject("gameConfig").optBoolean(key,true)

    private fun creatureProfile(name: String): JSONObject {
        val profiles = state.getJSONObject("creaturePlayers")
        val key = accountKey(name)
        return profiles.optJSONObject(key) ?: JSONObject().put("currency", 0)
            .put("unitLevels", JSONObject().put("guardian", 1).put("archer", 1).put("golem", 1).put("spark", 1).put("assassin", 1).put("bomber", 1))
            .also { profiles.put(key, it) }
    }

    fun creatureEventConfig(): JSONObject = synchronized(lock) { JSONObject(state.getJSONObject("creatureEvent").toString()) }

    fun creatureEventStatus(name: String): JSONObject = synchronized(lock) {
        JSONObject().put("event", JSONObject(state.getJSONObject("creatureEvent").toString()))
            .put("profile", JSONObject(creatureProfile(name).toString()))
    }

    fun upgradeCreature(name: String, unit: String): JSONObject = synchronized(lock) {
        if (!state.getJSONObject("creatureEvent").optBoolean("enabled", true)) return@synchronized JSONObject().put("error", "event_disabled")
        val costs = mapOf("guardian" to 3, "archer" to 4, "golem" to 6, "spark" to 2, "assassin" to 3, "bomber" to 5)
        if (!costs.containsKey(unit)) return@synchronized JSONObject().put("error", "unit_invalid")
        val profile = creatureProfile(name)
        val levels = profile.getJSONObject("unitLevels")
        val level = levels.optInt(unit, 1)
        if (level >= 20) return@synchronized JSONObject().put("error", "max_level")
        val cost = state.getJSONObject("creatureEvent").optInt("upgradeBaseCost", 25) * level
        if (profile.optInt("currency") < cost) return@synchronized JSONObject().put("error", "currency_low").put("cost", cost)
        profile.put("currency", profile.optInt("currency") - cost)
        levels.put(unit, level + 1)
        save()
        JSONObject().put("success", true).put("profile", JSONObject(profile.toString())).put("cost", cost)
    }

    fun updateCreatureEvent(input: JSONObject): JSONObject = synchronized(lock) {
        val config = state.getJSONObject("creatureEvent")
        if (input.has("enabled")) config.put("enabled", input.optBoolean("enabled"))
        if (input.has("title")) config.put("title", input.optString("title").take(30))
        if (input.has("currencyName")) config.put("currencyName", input.optString("currencyName").take(20))
        if (input.has("botEnabled")) config.put("botEnabled", input.optBoolean("botEnabled"))
        if (input.has("botDifficulty")) config.put("botDifficulty", input.optString("botDifficulty").take(12).let { if (it in setOf("easy", "normal", "hard")) it else "normal" })
        val limits = mapOf("winReward" to 1000000, "lossReward" to 1000000, "upgradeBaseCost" to 1000000,
            "matchDurationSeconds" to 900, "unitCap" to 20, "towerHealth" to 5000,
            "energyMax" to 20, "energyRegenSeconds" to 30,
            "guardianCost" to 10, "guardianHp" to 1000, "guardianDamage" to 500,
            "archerCost" to 10, "archerHp" to 1000, "archerDamage" to 500,
            "golemCost" to 10, "golemHp" to 1000, "golemDamage" to 500,
            "sparkCost" to 10, "sparkHp" to 1000, "sparkDamage" to 500,
            "assassinCost" to 10, "assassinHp" to 1000, "assassinDamage" to 500,
            "bomberCost" to 10, "bomberHp" to 1000, "bomberDamage" to 500)
        limits.forEach { (key, max) -> if (input.has(key)) config.put(key, input.optInt(key, config.optInt(key)).coerceIn(1, max)) }
        save()
        JSONObject(config.toString()).put("success", true)
    }

    fun resetCreatureEvent(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val count = state.getJSONObject("creaturePlayers").length()
        state.put("creaturePlayers", JSONObject())
        val matches = state.getJSONObject("publicMatches")
        val keys = matches.keys()
        val remove = ArrayList<String>()
        while (keys.hasNext()) { val id = keys.next(); if (matches.optJSONObject(id)?.optString("game") == "نبرد موجودات") remove.add(id) }
        remove.forEach { matches.remove(it) }
        state.getJSONObject("publicQueues").remove("نبرد موجودات")
        save()
        JSONObject().put("success", true).put("resetPlayers", count).put("removedMatches", remove.size)
    }

    private fun save() {
        val tempFile = File(stateFile.parentFile, stateFile.name + ".tmp")
        val payload = state.toString()
        tempFile.writeText(payload, Charsets.UTF_8)
        if (!tempFile.renameTo(stateFile)) {
            stateFile.writeText(payload, Charsets.UTF_8)
            tempFile.delete()
        }
    }
    private fun normalizePersianAnswer(value: String): String =
        value.trim().lowercase()
            .replace("ي","ی").replace("ى","ی").replace("ك","ک")
            .replace("أ","ا").replace("إ","ا").replace("آ","ا")
            .replace("ة","ه").replace("ؤ","و").replace("ئ","ی")
            .replace("ۀ","ه").replace("ـ","")
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace("‌","").replace(Regex("[\\s\\u200C\\u200D]+"), "")
            .replace(Regex("[،؛,.!؟?\\-]+"), "")

    private fun completeTimedNameFamilyRound(current: JSONObject, players: JSONArray) {
        val submissions = current.optJSONObject("submissions") ?: JSONObject()
        val fields = mutableListOf<String>()
        val categories = state.optJSONObject("nameFamilyCategories") ?: JSONObject()
        val keys = categories.keys()
        while (keys.hasNext()) { val field = keys.next(); if (categories.optJSONObject(field)?.optBoolean("enabled", false) == true) fields.add(field) }
        val scores = JSONObject()
        val categoryScores = JSONObject()
        for (i in 0 until players.length()) scores.put(players.optString(i), 0)
        for (field in fields) {
            val counts = HashMap<String, Int>()
            for (i in 0 until players.length()) {
                val playerName = players.optString(i)
                val value = submissions.optJSONObject(playerName)?.optString(field).orEmpty().trim()
                if (value.isNotBlank()) {
                    val normalized = normalizePersianAnswer(value)
                    counts[normalized] = (counts[normalized] ?: 0) + 1
                }
            }
            val fieldScores = JSONObject()
            for (i in 0 until players.length()) {
                val playerName = players.optString(i)
                val value = submissions.optJSONObject(playerName)?.optString(field).orEmpty().trim()
                val points = if (value.isBlank()) 0 else if ((counts[normalizePersianAnswer(value)] ?: 0) == 1) 10 else 5
                fieldScores.put(playerName, points)
                scores.put(playerName, scores.optInt(playerName) + points)
            }
            categoryScores.put(field, fieldScores)
        }
        var winner = ""
        var best = -1
        var tied = false
        for (i in 0 until players.length()) {
            val name = players.optString(i)
            val score = scores.optInt(name)
            if (score > best) { best = score; winner = name; tied = false }
            else if (score == best) tied = true
        }
        if (tied) winner = ""
        current.put("scores", scores).put("categoryScores", categoryScores)
            .put("winner", winner).put("result", "round_complete")
    }

    private fun builtInNameFamilyWords(): Map<String, Set<String>> {
                val dictionaries = mapOf(
                    "name" to setOf("آرین","آرتین","امیر","علی","احمد","امین","اشکان","پارسا","پرهام","پویان","پویا","پدرام","پریناز","پریا","ترانه","تارا","تینا","جواد","جمال","حسین","حامد","حمید","خسرو","دانیال","داریوش","رضا","رامین","رها","ریحانه","سارا","سامان","سینا","سحر","شایان","شهاب","شیما","صبا","طاها","طناز","عرفان","عسل","فاطمه","فرزاد","فرهاد","کیان","کیانا","محمد","مریم","مهدی","مهسا","نازنین","نرگس","نیما","نگار","هانیه","یاسمن"),
                    "surname" to setOf("احمدی","اکبری","امیری","بابایی","باقری","بهرامی","جعفری","حسینی","حیدری","خادمی","دادگر","رضایی","رحیمی","زارعی","سلیمانی","شریفی","صادقی","طاهری","عباسی","علیزاده","فراهانی","کریمی","محمدی","مرادی","موسوی","نادری","نوری","هاشمی","یزدانی"),
                    "city" to setOf("تهران","تبریز","تربت","اصفهان","اراک","اردبیل","اهواز","ایلام","بابل","بندرعباس","بوشهر","کرج","کرمان","کاشان","قم","قزوین","مشهد","مهاباد","نیشابور","یزد","زنجان","شیراز","سنندج","ساری","رشت","همدان","خرم آباد","دزفول","کیش","لاهیجان"),
                    "country" to setOf("ایران","ترکیه","تاجیکستان","ترکمنستان","پاکستان","پرتغال","فرانسه","فنلاند","آلمان","افغانستان","عراق","عمان","قطر","قزاقستان","کانادا","کوبا","مصر","مکزیک","نروژ","نیجریه","هند","یمن","ژاپن","چین","روسیه","سوئد","سوریه","سنگاپور","استرالیا","آرژانتین"),
                    "food" to setOf("آش","آبگوشت","املت","باقالی پلو","بستنی","برنج","پیتزا","پلو","ترشی","ته چین","جوجه","خورشت","دلمه","زرشک پلو","سالاد","سوپ","شله زرد","عدس پلو","قیمه","قرمه سبزی","کباب","کتلت","کوکو","ماکارونی","مرغ","نان","نودل","همبرگر","یخنی","ژله"),
                    "animal" to setOf("آهو","اسب","الاغ","ببر","پلنگ","پنگوئن","تمساح","خرس","خرگوش","دلفین","روباه","زرافه","سگ","شتر","شیر","فیل","قورباغه","گاو","گربه","گورخر","مار","میمون","موش","نهنگ","عقاب","کبوتر","لاکپشت","یوز","خرچنگ","جغد")
                )
                val expandedDictionary = mapOf(
                    "name" to setOf("آیدا","آوا","آتنا","آرمین","آرزو","آرش","آریا","ابوالفضل","اسماعیل","الهام","الناز","امیرحسین","امیرعلی","باران","بهنام","بیتا","پروانه","پگاه","پیمان","تابان","ترنم","ثنا","جابر","جلال","حامیه","حدیث","حکیم","خاطره","داریان","درسا","دل‌آرا","رایان","روناک","روژان","سپهر","ستایش","سودابه","سوگند","شروین","شیرین","صدف","عارف","فریبا","فرزانه","فرناز","کامران","کتایون","گلناز","لاله","لیلا","ماهان","مانی","مبینا","محدثه","مهراد","مهرسا","مونا","مهتاب","مهرداد","نادر","نازنین‌زهرا","نیکا","هلیا","هومن","یگانه"),
                    "surname" to setOf("آذری","آقایی","ابراهیمی","اسدی","افشاری","انصاری","ایزدی","باقرزاده","براتی","بزرگی","پاکزاد","پورمحمدی","ترابی","جعفری‌نژاد","جهانی","حاجی‌زاده","حسنی","خانی","دادخواه","درویشی","دهقانی","رستمی","رنجبر","روستایی","زاهدی","ساعی","سبحانی","سجادی","سلیمی","شاکری","شمس","صفری","طباطبایی","عابدی","عزیزی","غفاری","فلاح","قاسمی","قنبری","کاظمی","گلستانی","لطفی","مجیدی","محبی","مختاری","مددی","مقدم","مهرابی","نصیری","نیکنام","هادیان","یوسفی"),
                    "city" to setOf("آبادان","آمل","آستارا","آشتیان","ابهر","ابرکوه","اردکان","ارومیه","ازنا","اسلامشهر","اندیمشک","بجنورد","بیرجند","پاکدشت","پرند","پلدختر","تاکستان","تنکابن","خمین","خمینی‌شهر","خرم‌آباد","خوی","دامغان","درود","رامسر","رفسنجان","زرند","سمنان","شاهرود","شهرکرد","طبس","فردوس","فیروزآباد","گرگان","گنبدکاووس","لنگرود","مراغه","ملایر","میاندوآب","ورامین","کازرون","چابهار","ایذه","بندرلنگه","بندرترکمن","قائم‌شهر","بندرگز","بهشهر"),
                    "country" to setOf("آذربایجان","آفریقای جنوبی","اتریش","اردن","ارمنستان","اسپانیا","استونی","اسلواکی","اسلوونی","اوکراین","ایتالیا","ایرلند","بحرین","بلژیک","بلغارستان","برزیل","بنگلادش","بوسنی","تایلند","دانمارک","رواندا","رومانی","زامبیا","زیمبابوه","سودان","سوئیس","شیلی","صربستان","عربستان","غنا","قبرس","کره جنوبی","کره شمالی","کلمبیا","کنیا","لبنان","لیبی","مالزی","مجارستان","مراکش","نپال","نیوزیلند","هلند","ویتنام","یونان"),
                    "food" to setOf("آلبالوپلو","آش رشته","آش دوغ","آش شله قلمکار","باقالی","باقالی‌پلو","بامیه","باقلوا","بریان","بیسکویت","پاستا","پاناکوتا","پوره","ترخینه","حلوا","حلیم","خوراک لوبیا","خورش بادمجان","خورش فسنجان","خورش کرفس","دیزی","رشته‌پلو","زرشک","زولبیا","سمنو","شامی","شیرینی","عدسی","فرنی","فلافل","قلیه ماهی","قیمه نثار","کلم‌پلو","کله‌پاچه","کشک بادمجان","لازانیا","لوبیاپلو","مرصع‌پلو","نان سنگک","نان بربری","نان لواش","نان تافتون","نرگسی","وافل","یخ در بهشت"),
                    "animal" to setOf("آفتاب‌پرست","آلباتروس","آرمادیلو","بز","بزکوهی","بوقلمون","بلدرچین","پاندا","پشه","جوجه‌تیغی","حواصیل","خفاش","راکون","سمور","سنجاب","شاهین","شغال","عروس دریایی","غزال","فک","قناری","قوچ","کفتار","کرم ابریشم","گوزن","لاما","لک‌لک","مارمولک","مورچه","نهنگ آبی","وال","یوزپلنگ")
                )
                val extraDictionary = mapOf(
                    "name" to setOf("آرمیتا","آراد","آریانا","آدرینا","آبتین","ارغوان","افشین","البرز","امید","ایلیا","بردیا","بهار","پارمیس","پریسا","پندار","پوریا","تهمینه","ثریا","جیران","دلارام","رادین","رعنا","زهره","ژینا","ساغر","سپیده","سروش","شهراد","شهرزاد","فرشید","کاوه","کیارش","گیتی","مهران","مهشید","نوشین","هژیر","یاس"),
                    "surname" to setOf("آهنگر","آزاد","ارجمند","اشرفی","افشار","اکبری‌نیا","باقری‌پور","پارسا","پارسایی","پورحسین","جعفری‌پور","جهانگیری","حکیمی","خوشنام","دانش","راد","رسولی","زینلی","سپهری","شجاعی","صالحی","عطار","فدایی","قربانی","کمالی","کیانی","گرامی","نیک‌خواه","هاشمیان","یاری"),
                    "city" to setOf("آباده","آذرشهر","بافق","بانه","برازجان","بروجن","بندرماهشهر","بوکان","تفرش","جاجرم","چالوس","خاش","داراب","رامهرمز","سربندر","سراب","سپیدان","فومن","قوچان","گچساران","لردگان","مبارکه","نهاوند","هشتگرد","هریس","ماکو","میناب","مرند","شوشتر","کنگان"),
                    "country" to setOf("آلبانی","آنگولا","اتیوپی","ازبکستان","السالوادور","اکوادور","پاکستان","پرو","پاراگوئه","تانزانیا","تونس","جمهوری چک","جمهوری دومینیکن","چاد","کرواسی","کاستاریکا","لائوس","لتونی","لیتوانی","مالت","موناکو","موریس","میانمار","نیکاراگوئه","پاپوآ گینه نو","سنگال","سریلانکا","ساحل عاج","فنلاند","مقدونیه شمالی"),
                    "food" to setOf("آش انار","آش جو","آش ماست","آش گندم","اشکنه","باقلوا","بامیه","بستنی سنتی","بورانی","پوره سیب‌زمینی","پیتزا مخلوط","خوراک مرغ","خورش آلو","خورش قیمه","رولت","سوسیس","سمبوسه","شیر برنج","عدس‌پلو","کباب تابه‌ای","کوفته","ماهی","میرزا قاسمی","نان جو","نان فطیر","نخودآب","هویج‌پلو","یخنی"),
                    "animal" to setOf("آفتاب‌ماهی","بزمجه","بوفالو","پلیکان","تشی","جگوار","خرس قطبی","سوسمار","شترمرغ","طاووس","عقرب","قاقم","کبک","کوسه","گراز","گورکن","مار آبی","مار کبرا","مرغابی","مرغ مگس‌خوار","میمون رزوس","هدهد","یاک","یوز آسیایی")
                )
        val supplementalDictionary = mapOf(
            "name" to setOf("آرمین","آرزو","آریانا","آدرینا","آبتین","ارغوان","افشین","البرز","امید","ایلیا","بردیا","بهار","پارمیس","پریسا","پوریا","تهمینه","ثریا","ثنا","جیران","دلارام","رادین","رعنا","زهره","ژاله","ژینا","ژیلا","ساغر","سپیده","سروش","شهراد","شهرزاد","ضحی","ضیا","ظفر","عارف","علی","عسل","غزل","غزاله","غلام","فریبا","فرزانه","فرناز","قاسم","قباد","قهرمان","کاوه","کیارش","گیتی","مهران","مهشید","نوشین","هژیر","وحید","ویدا","یاس","یاسمن"),
            "surname" to setOf("آهنگر","آزاد","ارجمند","اشرفی","افشار","اکبری‌نیا","باقری‌پور","پارسا","پارسایی","پورحسین","جعفری‌پور","جهانگیری","چگینی","حکیمی","خوشنام","ذاکری","ذوالفقاری","راد","رسولی","زینلی","سپهری","شجاعی","صالحی","عباسی","عسگری","ثقفی","ثابتی","ضیایی","ظفری","غیاثی","فدایی","قاسمی","قربانی","کمالی","کیانی","گرامی","نیک‌خواه","هاشمیان","یاری","یوسفی","ولی‌زاده"),
            "city" to setOf("آباده","آذرشهر","بافق","بانه","برازجان","بروجن","بندرماهشهر","بوکان","تفرش","جاجرم","چالوس","چابهار","خاش","داراب","رامهرمز","سراب","سپیدان","فومن","قوچان","قائن","گچساران","لردگان","مبارکه","نهاوند","هشتگرد","هریس","ماکو","میناب","مرند","شوشتر","کنگان","ورامین","یزد","ژنو","عسلویه","عجب‌شیر","غرق‌آباد","ضیاءآباد","ظفرآباد"),
            "country" to setOf("آلبانی","آنگولا","اتیوپی","ازبکستان","السالوادور","اکوادور","پاکستان","پرو","پاراگوئه","تانزانیا","تونس","جمهوری چک","چاد","چین","کرواسی","کاستاریکا","لائوس","لتونی","لیتوانی","مالت","موناکو","موریس","میانمار","نیکاراگوئه","پاپوآ گینه نو","سنگال","سریلانکا","ساحل عاج","فنلاند","مقدونیه شمالی","قبرس","قطر","قرقیزستان","عراق","عمان","عربستان","غنا","ویتنام","یونان","ژاپن"),
            "food" to setOf("آش انار","آش جو","آش ماست","آش گندم","اشکنه","باقلوا","بامیه","بستنی سنتی","بورانی","پوره سیب‌زمینی","پیتزا مخلوط","خوراک مرغ","خورش آلو","خورش قیمه","رولت","سوسیس","سمبوسه","شیر برنج","عدس‌پلو","کباب تابه‌ای","کوفته","ماهی","میرزا قاسمی","نان جو","نان فطیر","نخودآب","هویج‌پلو","یخنی","ثرید","ذرت","ژله","غوره","قیمه","قورمه‌سبزی","عدسی","عسل","چلوکباب","وافل"),
            "animal" to setOf("آفتاب‌ماهی","بزمجه","بوفالو","پلیکان","تشی","جگوار","خرس قطبی","سوسمار","شترمرغ","طاووس","عقرب","قاقم","کبک","کوسه","گراز","گورکن","مار آبی","مار کبرا","مرغابی","مرغ مگس‌خوار","میمون رزوس","هدهد","یاک","یوز آسیایی","چیتا","پاندا","قاطر","قو","عقاب","غزال","غاز","ژاکو"),
            "body" to setOf("ابرو","استخوان","بازو","بینی","پا","پاشنه","پوست","پهلو","پیشانی","چشم","چانه","دندان","دست","دهان","زانو","زبان","سر","شانه","شکم","صورت","فک","گردن","گوش","قلب","کبد","کلیه","کمر","مغز","مچ","مو","ناخن","ناف","لب","لثه","ران","ریه","آرنج","پلک","تاندون","حنجره","خون","دنده","رگ","ستون فقرات","عصب","عضله","معده","مثانه","وِرید"),
            "object" to setOf("آینه","آبکش","اتو","بخاری","بطری","بشقاب","پتو","پنکه","چراغ","چمدان","چاقو","چتر","چنگال","جارو","جعبه","دفتر","در","دستمال","رادیو","زنگ","سبد","سطل","ساعت","قاب","قاشق","قفل","کتاب","کتری","لیوان","میز","مبل","مداد","نردبان","یخچال","قابلمه","گوشی","لپ‌تاپ","ذره‌بین","ژتون","ظرف","فنجان","کوله‌پشتی"),
            "color" to setOf("آبی","آبی آسمانی","ارغوانی","بادمجانی","بنفش","برنزی","خاکستری","خاکی","خردلی","دودی","زرد","زرشکی","سبز","سبز زیتونی","سربی","سفید","سیاه","شتری","فیروزه‌ای","قرمز","قهوه‌ای","کرم","گلبهی","مرجانی","مسی","نارنجی","نیلی","نخودی","نقره‌ای","یاسی","یشمی","لاجوردی","طلایی","صورتی","زیتونی","عنابی","کبود","آلبالویی"),
            "fruit" to setOf("آلبالو","آناناس","انار","انگور","به","پرتقال","توت","توت‌فرنگی","خرمالو","خرما","خربزه","زردآلو","سیب","شلیل","طالبی","لیمو","نارنگی","هلو","هندوانه","گلابی","کیوی","موز","نارگیل","انجیر","ازگیل","تمشک","زغال‌اخته","بلوبری","گیلاس","انبه","پاپایا","پسته"),
            "flower" to setOf("آفتابگردان","ارکیده","بنفشه","بهارنارنج","پامچال","پیچک","داوودی","رز","زنبق","سنبل","شب‌بو","شقایق","لاله","مریم","نرگس","نیلوفر","یاس","یاسمن","میخک","گل محمدی","گل ختمی","ژربرا","چمن"),
            "job" to setOf("آرایشگر","آهنگر","آشپز","آتش‌نشان","بازیگر","باغبان","بنا","برنامه‌نویس","پزشک","پرستار","پلیس","پستچی","تعمیرکار","خیاط","راننده","روانشناس","روزنامه‌نگار","زرگر","سرباز","معلم","مهندس","نانوا","نجار","وکیل","دامپزشک","عکاس","نقاش","مترجم","فروشنده","قاضی","غواص","کارمند","کشاورز","مکانیک"),
            "sport" to setOf("بسکتبال","فوتبال","والیبال","کشتی","شنا","تنیس","بدمینتون","بوکس","ژیمناستیک","شطرنج","دوچرخه‌سواری","دوومیدانی","تیراندازی","اسکی","اسکیت","کاراته","تکواندو","جودو","وزنه‌برداری","هندبال","قایقرانی","چوگان","گلف","غواصی"),
            "vehicle" to setOf("اتوبوس","آمبولانس","اسکوتر","اتومبیل","بالگرد","بنز","تراکتور","تریلی","تاکسی","قطار","قایق","کشتی","کامیون","موتور","مینی‌بوس","هواپیما","هلیکوپتر","ون","واگن","دوچرخه","زیردریایی","ماشین آتش‌نشانی","چرخ‌دستی"),
            "clothing" to setOf("آستین","بارانی","بلوز","پالتو","پیراهن","جوراب","جلیقه","چادر","چکمه","دامن","روسری","شال","شلوار","کفش","کلاه","کت","مانتو","مقنعه","لباس","دستکش","عبا","کراوات","کاپشن","ژاکت"),
            "tool" to setOf("آچار","اره","انبردست","بیل","پیچ‌گوشتی","چکش","دریل","دم‌باریک","رنده","سوهان","سیم‌چین","فرغون","فازمتر","گیره","متر","مته","نردبان","میخ","میخ‌کش","واشر","هویه","قیچی","چاقو"),
            "book" to setOf("آوای وحش","بینوایان","بابا لنگ دراز","بوف کور","شازده کوچولو","کلیله و دمنه","گلستان","بوستان","مثنوی معنوی","شاهنامه","سمفونی مردگان","سووشون","چشم‌هایش","مدیر مدرسه","قصه‌های مجید","جزیره گنج","هری پاتر","هملت","دن کیشوت","صد سال تنهایی","پیرمرد و دریا","چراغ‌ها را من خاموش می‌کنم","کلیدر"),
            "movie" to setOf("آژانس شیشه‌ای","جدایی نادر از سیمین","درباره الی","فروشنده","ابد و یک روز","متری شیش و نیم","مارمولک","اخراجی‌ها","بچه‌های آسمان","شهر موش‌ها","کلاه قرمزی","هری پاتر","ارباب حلقه‌ها","تایتانیک","آواتار","شیرشاه","در جستجوی نمو","داستان اسباب‌بازی","عصر یخبندان","ماتریکس","میان‌ستاره‌ای","تلقین","گلادیاتور","ژاندارک")
        )
        return (dictionaries.keys + supplementalDictionary.keys).associateWith { field ->
            dictionaries[field].orEmpty() + expandedDictionary[field].orEmpty() +
                extraDictionary[field].orEmpty() + supplementalDictionary[field].orEmpty()
        }
    }

    private fun isKnownNameFamilyAnswer(field: String, value: String): Boolean {
        val normalized = normalizePersianAnswer(value)
        val category = state.optJSONObject("nameFamilyCategories")?.optJSONObject(field) ?: JSONObject()
        val disabledBuiltIn = category.optJSONArray("disabledBuiltInWords") ?: JSONArray()
        val wordDisabled = (0 until disabledBuiltIn.length()).any { normalizePersianAnswer(disabledBuiltIn.optString(it)) == normalized }
        val builtIn = category.optBoolean("builtInEnabled", true) && !wordDisabled && builtInNameFamilyWords()[field].orEmpty().any { normalizePersianAnswer(it) == normalized }
        val custom = state.optJSONObject("nameFamilyDictionary")?.optJSONArray(field)
        val adminApproved = custom?.let { words -> (0 until words.length()).any { normalizePersianAnswer(words.optString(it)) == normalized } } == true
        return builtIn || adminApproved
    }

    private fun cleanName(value: String) = value.trim().take(24).ifBlank { "Player" }
    private fun accountKey(value: String) = value.trim().lowercase()
    private fun player(name: String): JSONObject {
        val key = cleanName(name)
        val players = state.getJSONObject("players")
        if (!players.has(key)) players.put(key, JSONObject().put("username", key).put("coins", 0).put("gems", 0).put("trophies", 0).put("wins", 0).put("losses", 0).put("xp", 0).put("level", 1))
        val current = players.getJSONObject(key)
        if (!current.has("walletHistory")) current.put("walletHistory", JSONArray())
        return current
    }
    private fun recordWalletEvent(username: String, asset: String, delta: Int, source: String, description: String) {
        if (delta == 0) return
        val p = player(username)
        val history = p.optJSONArray("walletHistory") ?: JSONArray().also { p.put("walletHistory", it) }
        val label = when (asset) { "coins" -> "سکه"; "gems" -> "جم"; else -> "آیتم" }
        val signed = if (delta > 0) "+$delta" else delta.toString()
        val message = "$description: $signed $label"
        history.put(JSONObject().put("asset", asset).put("delta", delta).put("source", source).put("text", message).put("createdAt", System.currentTimeMillis()))
        while (history.length() > 100) history.remove(0)
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(username))
        if (account != null) {
            val notices = account.optJSONArray("notifications") ?: JSONArray().also { account.put("notifications", it) }
            notices.put(JSONObject().put("text", message).put("createdAt", System.currentTimeMillis()).put("type", "wallet"))
            while (notices.length() > 30) notices.remove(0)
        }
    }
    private fun passwordHash(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        return try { Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded) } finally { spec.clearPassword() }
    }
    private fun salt(): ByteArray = ByteArray(16).also { random.nextBytes(it) }
    private fun tokenDigest(token: String): String = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))
    private fun recoveryKey(): ByteArray = MessageDigest.getInstance("SHA-256").digest(adminKeyFile.readText().trim().toByteArray(Charsets.UTF_8))
    private fun encryptRecoveryCode(code: String): String {
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(recoveryKey(), "AES"), GCMParameterSpec(128, nonce))
        return Base64.getEncoder().encodeToString(nonce + cipher.doFinal(code.toByteArray(Charsets.UTF_8)))
    }
    private fun decryptRecoveryCode(value: String): String {
        val bytes = Base64.getDecoder().decode(value)
        val nonce = bytes.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(recoveryKey(), "AES"), GCMParameterSpec(128, nonce))
        return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    private fun newRecoveryCode(accounts: JSONObject): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        while (true) {
            val raw = ByteArray(20).also { random.nextBytes(it) }
            val code = raw.joinToString("") { alphabet[(it.toInt() and 255) % alphabet.length].toString() }.chunked(5).joinToString("-")
            var used = false
            val keys = accounts.keys()
            while (keys.hasNext()) {
                val existing = accounts.optJSONObject(keys.next())?.optString("recoveryCodeEnc") ?: ""
                if (existing.isNotBlank() && try { decryptRecoveryCode(existing) == code } catch (_: Exception) { false }) { used = true; break }
            }
            if (!used) return code
        }
    }

    fun register(displayNameInput: String, usernameInput: String, password: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("newAccountsEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","registration_disabled")
        val display = displayNameInput.trim().take(30)
        val username = usernameInput.trim()
        if (display.length < 2) return@synchronized JSONObject().put("error", "display_name_invalid")
        if (!username.matches(Regex("[A-Za-z0-9_]{3,20}"))) return@synchronized JSONObject().put("error", "username_invalid")
        if (password.isNotEmpty() && password.length < 8) return@synchronized JSONObject().put("error", "password_too_short")
        val key = accountKey(username)
        val accounts = state.getJSONObject("accounts")
        if (accounts.has(key)) return@synchronized JSONObject().put("error", "username_taken")
        val recoveryCode = newRecoveryCode(accounts)
        val account = JSONObject().put("id", UUID.randomUUID().toString()).put("username", username).put("displayName", display)
            .put("recoveryCodeEnc", encryptRecoveryCode(recoveryCode)).put("twoFactorEnabled", password.isNotEmpty())
        if (password.isNotEmpty()) {
            val s = salt()
            account.put("salt", Base64.getEncoder().encodeToString(s)).put("passwordHash", passwordHash(password, s))
        }
        accounts.put(key, account)
        val p = player(username).put("displayName", display)
        save()
        issueSession(username, display, p).put("recoveryCode", recoveryCode)
    }

    fun login(usernameInput: String, recoveryCodeInput: String, password: String): JSONObject = synchronized(lock) {
        val accounts = state.getJSONObject("accounts")
        val account = accounts.optJSONObject(accountKey(usernameInput))
            ?: return@synchronized JSONObject().put("error", "account_not_found")
        if (account.optBoolean("banned", false) && account.optLong("banUntil", 0L) > 0L && System.currentTimeMillis() >= account.optLong("banUntil")) {
            account.put("banned", false).put("banUntil", 0L).put("banReason", "")
            save()
        }
        if (account.optBoolean("banned", false)) return@synchronized JSONObject().put("error", "account_banned").put("banReason", account.optString("banReason"))
        if (!account.has("recoveryCodeEnc")) {
            if (account.has("passwordHash")) {
                if (password.isEmpty()) return@synchronized JSONObject().put("error", "password_required")
                val legacySalt = Base64.getDecoder().decode(account.getString("salt"))
                val legacyHash = Base64.getDecoder().decode(account.getString("passwordHash"))
                if (!MessageDigest.isEqual(legacyHash, Base64.getDecoder().decode(passwordHash(password, legacySalt))))
                    return@synchronized JSONObject().put("error", "wrong_password")
            }
            val migratedCode = newRecoveryCode(accounts)
            account.put("recoveryCodeEnc", encryptRecoveryCode(migratedCode)).put("twoFactorEnabled", false)
            save()
            return@synchronized issueSession(account.getString("username"), account.optString("displayName"), player(account.getString("username"))).put("recoveryCode", migratedCode)
        }
        val storedCode = try { decryptRecoveryCode(account.getString("recoveryCodeEnc")) } catch (_: Exception) { "" }
        val normalized = recoveryCodeInput.trim().uppercase().replace("-", "").chunked(5).joinToString("-")
        if (storedCode.isBlank() || !MessageDigest.isEqual(storedCode.toByteArray(Charsets.UTF_8), normalized.toByteArray(Charsets.UTF_8)))
            return@synchronized JSONObject().put("error", "wrong_recovery_code")
        if (account.optBoolean("twoFactorEnabled", false)) {
            if (password.isEmpty()) return@synchronized JSONObject().put("error", "two_factor_required")
            if (!account.has("passwordHash")) return@synchronized JSONObject().put("error", "two_factor_not_configured")
            val salt = Base64.getDecoder().decode(account.getString("salt"))
            val expected = Base64.getDecoder().decode(account.getString("passwordHash"))
            val actual = Base64.getDecoder().decode(passwordHash(password, salt))
            if (!MessageDigest.isEqual(expected, actual)) return@synchronized JSONObject().put("error", "wrong_two_factor")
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

    fun usernameForToken(token: String): String? = synchronized(lock) {
        val digest = tokenDigest(token)
        val username = sessions[digest] ?: return@synchronized null
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(username))
        if (account == null) {
            sessions.remove(digest); state.getJSONObject("sessions").remove(digest); save()
            return@synchronized null
        }
        if (account.optBoolean("banned", false) && account.optLong("banUntil", 0L) > 0L && System.currentTimeMillis() >= account.optLong("banUntil")) {
            account.put("banned", false).put("banUntil", 0L).put("banReason", "")
            save()
        }
        if (account.optBoolean("banned", false)) {
            sessions.remove(digest); state.getJSONObject("sessions").remove(digest); save()
            return@synchronized null
        }
        username
    }
    fun logout(token: String): JSONObject = synchronized(lock) {
        val digest = tokenDigest(token)
        sessions.remove(digest)
        state.getJSONObject("sessions").remove(digest)
        save()
        JSONObject().put("success", true)
    }
    fun setPassword(token: String, current: String, next: String): JSONObject = synchronized(lock) {
        val username = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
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
        } else account.put("twoFactorEnabled", false)
        save()
        JSONObject().put("success", true).put("passwordEnabled", next.isNotEmpty()).put("twoFactorEnabled", account.optBoolean("twoFactorEnabled"))
    }
    fun setTwoFactor(token: String, enabled: Boolean, password: String): JSONObject = synchronized(lock) {
        val username = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
        val account = state.getJSONObject("accounts").getJSONObject(accountKey(username))
        if (enabled && !account.has("passwordHash")) return@synchronized JSONObject().put("error", "password_setup_required")
        if (account.has("passwordHash")) {
            if (password.isEmpty()) return@synchronized JSONObject().put("error", "password_required")
            val salt = Base64.getDecoder().decode(account.getString("salt"))
            val expected = Base64.getDecoder().decode(account.getString("passwordHash"))
            val actual = Base64.getDecoder().decode(passwordHash(password, salt))
            if (!MessageDigest.isEqual(expected, actual)) return@synchronized JSONObject().put("error", "wrong_password")
        }
        account.put("twoFactorEnabled", enabled); save()
        JSONObject().put("success", true).put("twoFactorEnabled", enabled)
    }
    fun security(token: String): JSONObject = synchronized(lock) {
        val username = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
        val accounts = state.getJSONObject("accounts")
        val account = accounts.getJSONObject(accountKey(username))
        if (!account.has("recoveryCodeEnc")) {
            val migratedCode = newRecoveryCode(accounts)
            account.put("recoveryCodeEnc", encryptRecoveryCode(migratedCode)).put("twoFactorEnabled", false)
            save()
        }
        val active = JSONArray()
        for ((digest, owner) in sessions) if (owner == username) active.put(JSONObject().put("id", digest.take(10)).put("current", digest == tokenDigest(token)))
        JSONObject().put("recoveryCode", decryptRecoveryCode(account.getString("recoveryCodeEnc")))
            .put("twoFactorEnabled", account.optBoolean("twoFactorEnabled"))
            .put("passwordEnabled", account.has("passwordHash")).put("sessions", active)
    }
    fun changeRecoveryCode(token: String): JSONObject = synchronized(lock) {
        val username = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
        val accounts = state.getJSONObject("accounts")
        val account = accounts.getJSONObject(accountKey(username))
        val code = newRecoveryCode(accounts)
        account.put("recoveryCodeEnc", encryptRecoveryCode(code)); save()
        JSONObject().put("success", true).put("recoveryCode", code)
    }
    fun revokeAllSessions(token: String): JSONObject = synchronized(lock) {
        val username = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value == username) { state.getJSONObject("sessions").remove(entry.key); iterator.remove() }
        }
        save()
        JSONObject().put("success", true)
    }


    fun heartbeat(usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        val now = System.currentTimeMillis()
        val presence = state.getJSONObject("presence")
        val previous = presence.optLong(username, 0L)
        presence.put(username, now)
        // Avoid rewriting the entire JSON database on every client heartbeat.
        if (previous == 0L || now - previous >= 30_000L) save()
        var onlineUsers = 0
        val activeKeys = presence.keys()
        while (activeKeys.hasNext()) {
            val activeUser = activeKeys.next()
            if (now - presence.optLong(activeUser, 0L) <= 90_000L) onlineUsers++
        }
        JSONObject().put("success", true).put("serverTime", now)
            .put("onlineUsers", onlineUsers)
            .put("registeredUsers", state.getJSONObject("accounts").length())
    }

    fun adminLiveGames(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val now = System.currentTimeMillis()
        val rows = JSONArray()
        val matches = state.optJSONObject("publicMatches") ?: JSONObject()
        val keys = matches.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val match = matches.optJSONObject(id) ?: continue
            val players = match.optJSONArray("players") ?: JSONArray()
            val gameState = match.optJSONObject("gameState") ?: JSONObject()
            val result = gameState.optString("result")
            val finished = match.optBoolean("settled", false) || result.isNotBlank()
            val lastActivity = match.optLong("lastActivityAt", match.optLong("createdAt", now))
            val fresh = now - lastActivity <= 45_000L
            val status = when {
                finished -> "finished"
                fresh -> "live"
                else -> "inactive"
            }
            val online = JSONArray()
            val seen = match.optJSONObject("playerSeen") ?: JSONObject()
            for (i in 0 until players.length()) {
                val playerName = players.optString(i)
                if (now - seen.optLong(playerName, 0L) <= 20_000L) online.put(playerName)
            }
            val bots = match.optJSONArray("botPlayers") ?: JSONArray()
            for (i in 0 until bots.length()) if ((0 until online.length()).none { online.optString(it) == bots.optString(i) }) online.put(bots.optString(i))
            val row = JSONObject()
                .put("matchId", match.optString("matchId", id))
                .put("game", match.optString("game", "بازی نامشخص"))
                .put("players", JSONArray(players.toString()))
                .put("playerCount", players.length())
                .put("onlinePlayers", online)
                .put("status", status)
                .put("createdAt", match.optLong("createdAt", 0L))
                .put("lastActivityAt", lastActivity)
                .put("winner", gameState.optString("winner"))
                .put("result", result)
                .put("gameState", JSONObject(gameState.toString()))
                .put("privateRoomCode", match.optString("privateRoomCode"))
            rows.put(row)
        }
        val queues = JSONArray()
        val queueMap = state.optJSONObject("publicQueues") ?: JSONObject()
        val queueKeys = queueMap.keys()
        while (queueKeys.hasNext()) {
            val game = queueKeys.next()
            val queue = queueMap.optJSONObject(game) ?: continue
            val players = queue.optJSONArray("players") ?: JSONArray()
            queues.put(JSONObject()
                .put("game", game)
                .put("players", JSONArray(players.toString()))
                .put("playerCount", players.length())
                .put("createdAt", queue.optLong("createdAt", 0L))
                .put("countdown", queue.optLong("readyAt", 0L) > 0L))
        }
        JSONObject()
            .put("success", true)
            .put("serverTime", now)
            .put("activeCount", (0 until rows.length()).count { rows.optJSONObject(it)?.optString("status") == "live" })
            .put("totalMatches", rows.length())
            .put("matches", rows)
            .put("queues", queues)
    }

    fun adminPlayers(): JSONObject = synchronized(lock) {
        val accounts = state.getJSONObject("accounts")
        val players = state.getJSONObject("players")
        val presence = state.getJSONObject("presence")
        val now = System.currentTimeMillis()
        val result = JSONArray()
        val keys = accounts.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val account = accounts.optJSONObject(key) ?: continue
            val username = account.optString("username", key)
            val stats = players.optJSONObject(username) ?: players.optJSONObject(key) ?: JSONObject()
            val seenAt = presence.optLong(username, 0L)
            result.put(JSONObject()
                .put("username", username)
                .put("displayName", account.optString("displayName", username))
                .put("coins", stats.optInt("coins", 0))
                .put("gems", stats.optInt("gems", 0))
                .put("wins", stats.optInt("wins", 0))
                .put("losses", stats.optInt("losses", 0))
                .put("trophies", stats.optInt("trophies", 0))
                .put("level", stats.optInt("level", 1))
                .put("online", seenAt > 0L && now - seenAt <= 90_000L)
                .put("recoveryCodeConfigured", account.optString("recoveryCodeEnc").isNotBlank())
                .put("twoFactorEnabled", account.optBoolean("twoFactorEnabled", false))
                .put("banned", account.optBoolean("banned", false))
                .put("warningCount", account.optJSONArray("warnings")?.length() ?: 0))
        }
        JSONObject().put("players", result).put("total", result.length())
    }

    fun adminRegenerateRecoveryCode(key: String, usernameInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val username = usernameInput.trim().removePrefix("@")
        val accounts = state.getJSONObject("accounts")
        val account = accounts.optJSONObject(accountKey(username))
            ?: return@synchronized JSONObject().put("error", "user_not_found")
        val code = newRecoveryCode(accounts)
        account.put("recoveryCodeEnc", encryptRecoveryCode(code))
        val sessionIterator = sessions.entries.iterator()
        while (sessionIterator.hasNext()) {
            val entry = sessionIterator.next()
            if (entry.value.equals(account.optString("username"), true)) {
                state.getJSONObject("sessions").remove(entry.key)
                sessionIterator.remove()
            }
        }
        save()
        JSONObject().put("success", true).put("username", account.optString("username"))
            .put("recoveryCode", code).put("sessionsRevoked", true)
    }

    fun adminBanPlayer(key: String, usernameInput: String, banned: Boolean, reasonInput: String = ""): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val username = usernameInput.trim().removePrefix("@")
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(username))
            ?: return@synchronized JSONObject().put("error", "user_not_found")
        account.put("banned", banned).put("banReason", if (banned) reasonInput.trim().take(240) else "")
        if (banned) {
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.value.equals(account.optString("username"), true)) {
                    state.getJSONObject("sessions").remove(entry.key); iterator.remove()
                }
            }
        }
        save()
        JSONObject().put("success", true).put("username", account.optString("username")).put("banned", banned)
    }

    fun adminDeletePlayer(key: String, usernameInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val username = usernameInput.trim().removePrefix("@").take(24)
        val accountId = accountKey(username)
        val accounts = state.getJSONObject("accounts")
        val account = accounts.optJSONObject(accountId) ?: return@synchronized JSONObject().put("error", "user_not_found")
        val canonical = account.optString("username", username)
        val canonicalKey = accountKey(canonical)
        val sessionIterator = sessions.entries.iterator()
        while (sessionIterator.hasNext()) {
            val entry = sessionIterator.next()
            if (entry.value.equals(canonical, true)) {
                state.getJSONObject("sessions").remove(entry.key)
                sessionIterator.remove()
            }
        }
        accounts.remove(accountId)
        val players = state.getJSONObject("players")
        players.remove(canonical)
        players.remove(canonicalKey)
        state.getJSONObject("presence").remove(canonical)
        listOf("socialMessages", "reports", "debugReports").forEach { arrayName ->
            val array = state.optJSONArray(arrayName) ?: return@forEach
            val kept = JSONArray()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val fields = listOf("username", "sender", "recipient", "from", "to", "owner", "player", "reportedUser")
                val referencesUser = fields.any { field -> item.optString(field).equals(canonical, true) }
                if (!referencesUser) kept.put(item)
            }
            state.put(arrayName, kept)
        }
        save()
        JSONObject().put("success", true).put("username", canonical).put("sessionsRevoked", true).put("accountDeleted", true)
    }
    fun submitGameDebugReport(username: String, input: JSONObject): JSONObject = synchronized(lock) {
        val game = input.optString("game").trim().take(40)
        val matchId = input.optString("matchId").trim().take(80)
        val message = input.optString("message").trim().take(3000)
        if (game.isBlank() || message.isBlank()) return@synchronized JSONObject().put("error", "invalid_report")
        val now = System.currentTimeMillis()
        val rateKey = accountKey(username)
        val rateMap = state.optJSONObject("debugReportRate") ?: JSONObject().also { state.put("debugReportRate", it) }
        if (now - rateMap.optLong(rateKey, 0L) < 30000L) return@synchronized JSONObject().put("error", "rate_limited")
        rateMap.put(rateKey, now)
        val reports = state.optJSONArray("debugReports") ?: JSONArray().also { state.put("debugReports", it) }
        val report = JSONObject().put("id", UUID.randomUUID().toString())
            .put("username", username.take(32)).put("game", game).put("matchId", matchId)
            .put("message", message).put("appVersion", input.optString("appVersion").take(20))
            .put("createdAt", now).put("status", "new")
        reports.put(report)
        while (reports.length() > 200) reports.remove(0)
        save()
        JSONObject().put("success", true).put("reportId", report.optString("id"))
    }

    fun adminWarnPlayer(key: String, usernameInput: String, messageInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val username = usernameInput.trim().removePrefix("@")
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(username))
            ?: return@synchronized JSONObject().put("error", "user_not_found")
        val message = messageInput.trim().take(300)
        if (message.isBlank()) return@synchronized JSONObject().put("error", "empty_warning")
        val warning = JSONObject().put("id", UUID.randomUUID().toString()).put("text", message).put("createdAt", System.currentTimeMillis()).put("read", false)
        val warnings = account.optJSONArray("warnings") ?: JSONArray().also { account.put("warnings", it) }
        warnings.put(warning); save()
        JSONObject().put("success", true).put("username", account.optString("username")).put("warning", JSONObject(warning.toString()))
    }

    fun adminReports(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val result = JSONArray(); val reports = state.getJSONArray("reports")
        for (i in reports.length()-1 downTo 0) reports.optJSONObject(i)?.let { result.put(JSONObject(it.toString())) }
        JSONObject().put("reports", result).put("total", result.length())
    }

    fun adminReviewNameFamilyAnswer(key: String, reportId: String, approve: Boolean, reasonInput: String = ""): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val reports = state.getJSONArray("reports")
        val report = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
            .firstOrNull { it.optString("id") == reportId && it.optBoolean("gameReport") && it.optString("reportType") != "name_family_round" }
            ?: return@synchronized JSONObject().put("error", "report_not_found")
        if (report.optBoolean("reviewed")) return@synchronized JSONObject().put("error", "already_reviewed")
        val field = report.optString("field").trim().take(24)
        val answer = report.optString("answer").trim().take(80)
        val category = state.optJSONObject("nameFamilyCategories")?.optJSONObject(field)
            ?: return@synchronized JSONObject().put("error", "category_not_found")
        if (answer.isBlank() || !category.optBoolean("enabled", false))
            return@synchronized JSONObject().put("error", "invalid_answer")
        if (approve) {
            val normalizedAnswer = normalizePersianAnswer(answer)
            val normalizedLetter = normalizePersianAnswer(report.optString("letter")).take(1)
            if (normalizedLetter.isBlank() || !normalizedAnswer.startsWith(normalizedLetter))
                return@synchronized JSONObject().put("error", "answer_letter_mismatch")
            val dictionary = state.getJSONObject("nameFamilyDictionary")
            val words = dictionary.optJSONArray(field) ?: JSONArray().also { dictionary.put(field, it) }
            val exists = (0 until words.length()).any { normalizePersianAnswer(words.optString(it)) == normalizedAnswer }
            if (!exists) words.put(answer)
            report.put("decision", "approved").put("dictionaryAdded", !exists)
        } else {
            val reason = reasonInput.trim().take(240)
            if (reason.length < 3) return@synchronized JSONObject().put("error", "reason_required")
            report.put("decision", "rejected").put("reviewReason", reason)
        }
        report.put("reviewed", true).put("reviewedAt", System.currentTimeMillis())
        save()
        JSONObject().put("success", true).put("approved", approve)
            .put("dictionaryAdded", approve && report.optBoolean("dictionaryAdded"))
            .put("field", field).put("answer", answer)
    }

    fun adminResolveNameFamilyRoundReport(key: String, reportId: String, decisions: JSONObject): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val reports = state.getJSONArray("reports")
        val report = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
            .firstOrNull { it.optString("id") == reportId && it.optString("reportType") == "name_family_round" }
            ?: return@synchronized JSONObject().put("error", "report_not_found")
        if (report.optBoolean("reviewed")) return@synchronized JSONObject().put("error", "already_reviewed")
        val matchId = report.optString("matchId")
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val rawAll = report.optJSONObject("allAnswers") ?: JSONObject()
        val correctCounts = JSONObject()
        val wrongCounts = JSONObject()
        val coinRewards = JSONObject()
        var highest = -1
        val leaders = JSONArray()
        val playerKeys = rawAll.keys()
        while (playerKeys.hasNext()) {
            val playerName = playerKeys.next()
            val answers = rawAll.optJSONObject(playerName) ?: JSONObject()
            val playerDecisions = decisions.optJSONObject(playerName) ?: JSONObject()
            var correct = 0
            var wrong = 0
            val fields = answers.keys()
            while (fields.hasNext()) {
                val field = fields.next()
                val answer = answers.optString(field).trim()
                if (answer.isBlank()) continue
                if (playerDecisions.optBoolean(field, false)) correct++ else wrong++
            }
            correctCounts.put(playerName, correct)
            wrongCounts.put(playerName, wrong)
            if (correct > highest) {
                highest = correct
                leaders.put(playerName)
            } else if (correct == highest) leaders.put(playerName)
        }
        val coinPerCorrect = 2
        val leaderBonus = 5
        val profiles = JSONArray()
        val accounts = state.getJSONObject("accounts")
        val countKeys = correctCounts.keys()
        while (countKeys.hasNext()) {
            val playerName = countKeys.next()
            val correct = correctCounts.optInt(playerName)
            val isLeader = (0 until leaders.length()).any { leaders.optString(it) == playerName }
            val reward = correct * coinPerCorrect + if (isLeader && highest > 0) leaderBonus else 0
            val account = player(playerName)
            val previousReward = match.optJSONObject("gameState")?.optJSONObject("coinRewards")?.optInt(playerName, 0) ?: 0
            val reversible = minOf(previousReward.coerceAtLeast(0), account.optInt("coins", 0).coerceAtLeast(0))
            account.put("coins", (account.optInt("coins") - reversible).coerceAtLeast(0) + reward)
            account.put("xp", account.optInt("xp") + correct * 2)
            account.put("level", account.optInt("xp") / 100 + 1)
            coinRewards.put(playerName, reward)
            val accountData = accounts.optJSONObject(accountKey(playerName))
            if (accountData != null) {
                val notifications = accountData.optJSONArray("notifications") ?: JSONArray().also { accountData.put("notifications", it) }
                notifications.put(JSONObject().put("text", "بررسی اسم‌وفامیل انجام شد: $correct پاسخ درست و $reward سکه دریافت کردی.").put("createdAt", System.currentTimeMillis()).put("read", false))
            }
            profiles.put(JSONObject(account.toString()))
        }
        val finalWinner = if (leaders.length() == 1) leaders.optString(0) else ""
        report.put("reviewed", true).put("decision", "round_review").put("finalWinner", finalWinner)
            .put("correctCounts", correctCounts).put("wrongCounts", wrongCounts)
            .put("coinRewards", coinRewards).put("reviewedAt", System.currentTimeMillis())
        match.put("reviewPending", false).put("settled", true).put("winner", finalWinner)
            .put("finishedAt", System.currentTimeMillis()).put("lastActivityAt", System.currentTimeMillis())
        match.optJSONObject("gameState")?.put("winner", finalWinner)?.put("reviewed", true)?.put("coinRewards", JSONObject(coinRewards.toString()))
        save()
        JSONObject().put("success", true).put("winner", finalWinner).put("correctCounts", correctCounts)
            .put("wrongCounts", wrongCounts).put("coinRewards", coinRewards).put("profiles", profiles)
    }

    fun adminRejectNameFamilyRoundReport(key: String, reportId: String, reasonInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val reports = state.getJSONArray("reports")
        val report = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
            .firstOrNull { it.optString("id") == reportId && it.optString("reportType") == "name_family_round" }
            ?: return@synchronized JSONObject().put("error", "report_not_found")
        if (report.optBoolean("reviewed")) return@synchronized JSONObject().put("error", "already_reviewed")
        val reason = reasonInput.trim().take(240)
        if (reason.length < 3) return@synchronized JSONObject().put("error", "reason_required")
        val matchId = report.optString("matchId")
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val rawAll = report.optJSONObject("allAnswers") ?: JSONObject()
        val validationAll = report.optJSONObject("allValidation") ?: JSONObject()
        val bots = match.optJSONArray("botPlayers") ?: JSONArray()
        val correctCounts = JSONObject()
        var highest = -1
        val leaders = JSONArray()
        val playerKeys = rawAll.keys()
        while (playerKeys.hasNext()) {
            val playerName = playerKeys.next()
            if ((0 until bots.length()).any { bots.optString(it) == playerName }) continue
            val answers = rawAll.optJSONObject(playerName) ?: JSONObject()
            val verdicts = validationAll.optJSONObject(playerName) ?: JSONObject()
            var correct = 0
            val fields = answers.keys()
            while (fields.hasNext()) {
                val field = fields.next()
                if (answers.optString(field).isNotBlank() && verdicts.optString(field) == "valid") correct++
            }
            correctCounts.put(playerName, correct)
            if (correct > highest) { highest = correct; leaders.put(playerName) }
            else if (correct == highest) leaders.put(playerName)
        }
        val coinRewards = JSONObject()
        val accounts = state.getJSONObject("accounts")
        val countKeys = correctCounts.keys()
        while (countKeys.hasNext()) {
            val playerName = countKeys.next()
            val correct = correctCounts.optInt(playerName)
            val leader = (0 until leaders.length()).any { leaders.optString(it) == playerName }
            val reward = correct * 2 + if (leader && highest > 0) 5 else 0
            val account = player(playerName)
            account.put("coins", account.optInt("coins") + reward)
            account.put("xp", account.optInt("xp") + correct * 2)
            account.put("level", account.optInt("xp") / 100 + 1)
            coinRewards.put(playerName, reward)
            val accountData = accounts.optJSONObject(accountKey(playerName))
            if (accountData != null) {
                val notifications = accountData.optJSONArray("notifications") ?: JSONArray().also { accountData.put("notifications", it) }
                notifications.put(JSONObject().put("text", "گزارش اسم‌وفامیل رد شد؛ سیستم درست تشخیص داده بود. $correct پاسخ درست و $reward سکه دریافت کردی.").put("createdAt", System.currentTimeMillis()).put("read", false))
            }
        }
        val finalWinner = if (leaders.length() == 1) leaders.optString(0) else ""
        report.put("reviewed", true).put("decision", "rejected").put("rejectionReason", reason)
            .put("automaticCorrectCounts", correctCounts).put("coinRewards", coinRewards)
            .put("finalWinner", finalWinner).put("reviewedAt", System.currentTimeMillis())
        match.put("reviewPending", false).put("settled", true).put("reportRejected", true)
            .put("winner", finalWinner).put("finishedAt", System.currentTimeMillis())
            .put("lastActivityAt", System.currentTimeMillis())
        match.optJSONObject("gameState")?.put("reportRejected", true)?.put("reviewed", false)
            ?.put("winner", finalWinner)?.put("coinRewards", JSONObject(coinRewards.toString()))
        save()
        JSONObject().put("success", true).put("reportId", reportId).put("reason", reason)
            .put("correctCounts", correctCounts).put("coinRewards", coinRewards).put("winner", finalWinner)
    }

    fun adminResolveNameFamilyReport(key: String, reportId: String, winnerInput: String, rewardInput: Int, countsInput: JSONObject = JSONObject()): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val reports = state.getJSONArray("reports")
        val report = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
            .firstOrNull { it.optString("id") == reportId && it.optBoolean("gameReport") }
            ?: return@synchronized JSONObject().put("error", "report_not_found")
        if (report.optBoolean("reviewed")) return@synchronized JSONObject().put("error", "already_reviewed")
        val winner = winnerInput.trim().take(24)
        val matchId = report.optString("matchId")
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
        val players = match?.optJSONArray("players") ?: JSONArray()
        if (winner.isNotBlank() && (0 until players.length()).none { players.optString(it) == winner })
            return@synchronized JSONObject().put("error", "winner_not_in_match")
        val previousWinner = report.optString("originalWinner")
        val reward = rewardInput.coerceIn(0, 1000000)
        var transferred = 0
        if (winner.isNotBlank() && winner != previousWinner && reward > 0) {
            if (previousWinner.isNotBlank()) {
                val previous = player(previousWinner)
                transferred = minOf(reward, previous.optInt("coins", 0).coerceAtLeast(0))
                previous.put("coins", (previous.optInt("coins") - transferred).coerceAtLeast(0))
            } else transferred = reward
            if (transferred > 0) {
                val corrected = player(winner)
                corrected.put("coins", corrected.optInt("coins") + transferred)
            }
        }
        report.put("reviewed", true).put("decision", "game_award").put("finalWinner", winner)
            .put("correctIncorrectCounts", JSONObject(countsInput.toString()))
            .put("coinTransfer", transferred).put("reviewedAt", System.currentTimeMillis())
        val accounts = state.getJSONObject("accounts")
        if (previousWinner.isNotBlank() && previousWinner != winner) {
            val account = accounts.optJSONObject(accountKey(previousWinner))
            if (account != null) {
                val notifications = account.optJSONArray("notifications") ?: JSONArray().also { account.put("notifications", it) }
                notifications.put(JSONObject().put("text", "شما توسط سیستم به اشتباه برنده شده‌اید و جایزه‌ای که به شما داده شد پس گرفته شد.").put("createdAt", System.currentTimeMillis()).put("read", false))
            }
        }
        if (winner.isNotBlank() && winner != previousWinner) {
            val account = accounts.optJSONObject(accountKey(winner))
            if (account != null) {
                val notifications = account.optJSONArray("notifications") ?: JSONArray().also { account.put("notifications", it) }
                notifications.put(JSONObject().put("text", "شما توسط سیستم به اشتباه تشخیص داده شده‌اید؛ شما برنده‌اید و $transferred سکه جایزه دریافت کردید.").put("createdAt", System.currentTimeMillis()).put("read", false))
            }
        }
        if (match != null) {
            match.put("winner", winner)
            match.optJSONObject("gameState")?.put("winner", winner)
        }
        save()
        JSONObject().put("success", true).put("winner", winner).put("coinTransfer", transferred)
    }

    fun reportPlayer(reporter: String, targetInput: String, reasonInput: String): JSONObject = synchronized(lock) {
        val target = targetInput.trim().removePrefix("@")
        if (target.equals(reporter, true)) return@synchronized JSONObject().put("error", "cannot_report_self")
        if (!state.getJSONObject("accounts").has(accountKey(target))) return@synchronized JSONObject().put("error", "user_not_found")
        val reason = reasonInput.trim().take(500)
        if (reason.length < 5) return@synchronized JSONObject().put("error", "reason_too_short")
        val reports = state.getJSONArray("reports")
        val duplicate = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }.any {
            it.optString("reporter").equals(reporter,true) && it.optString("target").equals(target,true) &&
                !it.optBoolean("reviewed") && System.currentTimeMillis()-it.optLong("createdAt") < 300_000L
        }
        if (duplicate) return@synchronized JSONObject().put("error", "duplicate_report")
        val report = JSONObject().put("id", UUID.randomUUID().toString()).put("reporter", reporter).put("target", target)
            .put("reason", reason).put("createdAt", System.currentTimeMillis()).put("reviewed", false)
        reports.put(report); save()
        JSONObject().put("success", true).put("reportId", report.optString("id"))
    }

    fun adminResolveReport(key: String, reportId: String, decision: String = "reviewed"): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        if (decision !in setOf("reviewed", "accepted", "rejected")) return@synchronized JSONObject().put("error", "invalid_decision")
        val reports = state.getJSONArray("reports")
        for (i in 0 until reports.length()) {
            val report = reports.optJSONObject(i) ?: continue
            if (report.optString("id") == reportId) {
                if (report.optBoolean("gameReport") && decision == "accepted") {
                    val field = report.optString("field")
                    if (field in listOf("name","surname","city","country","food","animal")) {
                        val dictionary = state.getJSONObject("nameFamilyDictionary")
                        val words = dictionary.optJSONArray(field) ?: JSONArray().also { dictionary.put(field, it) }
                        val answer = report.optString("answer").trim().take(80)
                        val normalized = normalizePersianAnswer(answer)
                        val alreadyKnown = (0 until words.length()).any { normalizePersianAnswer(words.optString(it)) == normalized }
                        if (answer.isNotBlank() && !alreadyKnown) words.put(answer)
                    }
                }
                report.put("reviewed", true).put("decision", decision).put("reviewedAt", System.currentTimeMillis()); save()
                return@synchronized JSONObject().put("success", true).put("decision", decision)
            }
        }
        JSONObject().put("error", "report_not_found")
    }

    fun adminResolveDrawingReport(key: String, reportId: String, action: String, coinPenalty: Int, banHours: Int): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        if (action !in setOf("reject", "review", "deduct", "ban")) return@synchronized JSONObject().put("error", "invalid_action")
        val reports = state.getJSONArray("reports")
        val report = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
            .firstOrNull { it.optString("id") == reportId && it.optString("reportType") == "drawing_cheat" }
            ?: return@synchronized JSONObject().put("error", "report_not_found")
        if (report.optBoolean("reviewed")) return@synchronized JSONObject().put("error", "already_reviewed")
        val target = report.optString("target")
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(target))
            ?: return@synchronized JSONObject().put("error", "user_not_found")
        when (action) {
            "deduct" -> {
                val penalty = coinPenalty.coerceIn(0, 1_000_000)
                val before = account.optInt("coins", 0)
                account.put("coins", (before - penalty).coerceAtLeast(0))
                report.put("penaltyCoins", minOf(before, penalty))
            }
            "ban" -> {
                val hours = banHours.coerceIn(1, 24 * 365)
                account.put("banned", true).put("banReason", "تخلف تأییدشده در نقاشی و حدس")
                    .put("banUntil", System.currentTimeMillis() + hours * 3_600_000L)
                val sessionIterator = sessions.entries.iterator()
                while (sessionIterator.hasNext()) {
                    val entry = sessionIterator.next()
                    if (entry.value.equals(target, true)) {
                        state.getJSONObject("sessions").remove(entry.key); sessionIterator.remove()
                    }
                }
                report.put("banHours", hours)
            }
        }
        report.put("reviewed", true).put("decision", action).put("reviewedAt", System.currentTimeMillis())
        save()
        JSONObject().put("success", true).put("decision", action).put("target", target)
    }

    fun adminResetPurchases(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val players = state.getJSONObject("players"); val keys = players.keys(); var count = 0
        while (keys.hasNext()) {
            val p = players.optJSONObject(keys.next()) ?: continue
            p.put("inventory", JSONArray()).put("equippedFrame", "").put("equippedBadge", "")
                .put("equippedGameTheme", "").put("equippedProfileBackground", ""); count++
        }
        save(); JSONObject().put("success", true).put("resetPlayers", count)
    }

    fun adminResetAllData(key: String, deleteAccounts: Boolean): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val accountCount = state.getJSONObject("accounts").length()
        val playerCount = state.getJSONObject("players").length()
        state.put("players", JSONObject())
            .put("creaturePlayers", JSONObject())
            .put("rooms", JSONObject())
            .put("publicQueues", JSONObject())
            .put("publicMatches", JSONObject())
            .put("codes", JSONObject())
            .put("sessions", JSONObject())
            .put("clans", JSONObject())
            .put("groups", JSONObject())
            .put("socialMessages", JSONArray())
            .put("presence", JSONObject())
            .put("reports", JSONArray())
            .put("nameFamilyDictionary", JSONObject())
        if (deleteAccounts) state.put("accounts", JSONObject())
        sessions.clear()
        save()
        JSONObject()
            .put("success", true)
            .put("deletedAccounts", if (deleteAccounts) accountCount else 0)
            .put("preservedAccounts", if (deleteAccounts) 0 else accountCount)
            .put("resetPlayers", playerCount)
            .put("accountsDeleted", deleteAccounts)
    }

    fun adminResetWholeGame(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val players = state.getJSONObject("players"); val keys = players.keys(); var count = 0
        while (keys.hasNext()) {
            val p = players.optJSONObject(keys.next()) ?: continue
            p.put("coins", 0).put("gems", 0).put("trophies", 0).put("wins", 0).put("losses", 0).put("xp", 0).put("level", 1)
                .put("inventory", JSONArray()).put("equippedFrame", "").put("equippedBadge", "")
                .put("equippedGameTheme", "").put("equippedProfileBackground", "")
            count++
        }
        state.put("rooms", JSONObject()).put("publicQueues", JSONObject()).put("publicMatches", JSONObject())
            .put("creaturePlayers", JSONObject())
            .put("clans", JSONObject()).put("groups", JSONObject()).put("socialMessages", JSONArray()).put("codes", JSONObject())
            .put("sessions", JSONObject()).put("presence", JSONObject())
        // A full game reset must revoke every device session, even when accounts are preserved.
        sessions.clear()
        save()
        JSONObject().put("success", true).put("resetPlayers", count)
            .put("accountsPreserved", state.getJSONObject("accounts").length())
            .put("revokedSessions", true)
    }

    fun dashboardStats(): JSONObject = synchronized(lock) {
        val now = System.currentTimeMillis()
        val presence = state.getJSONObject("presence")
        val active = ArrayList<String>()
        val keys = presence.keys()
        while (keys.hasNext()) {
            val user = keys.next()
            if (now - presence.optLong(user) <= 90_000L) active.add(user)
        }
        JSONObject()
            .put("registeredUsers", state.getJSONObject("accounts").length())
            .put("onlineUsers", active.size)
            .put("clanCount", state.getJSONObject("clans").length())
            .put("roomCount", state.getJSONObject("rooms").length())
            .put("activeUsers", JSONArray(active))
    }

    fun allClans(): JSONObject = synchronized(lock) {
        val result = JSONArray()
        val clans = state.getJSONObject("clans")
        val keys = clans.keys()
        while (keys.hasNext()) {
            val clan = clans.optJSONObject(keys.next()) ?: continue
            result.put(JSONObject(clan.toString()).put("memberCount", clan.optJSONArray("members")?.length() ?: 0))
        }
        JSONObject().put("clans", result)
    }

    fun profile(name: String): JSONObject = synchronized(lock) {
        if (name.equals("support_official", true)) return@synchronized JSONObject().put("username", "support_official").put("displayName", "پشتیبانی رسمی").put("verified", true).put("supportOfficial", true)
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(name))
        val p = JSONObject(player(name).toString())
        if (account != null) p.put("displayName", account.optString("displayName", name)).put("username", account.optString("username", name))
            .put("verified", account.optBoolean("verified", false))
            .put("warnings", JSONArray(account.optJSONArray("warnings")?.toString() ?: "[]"))
            .put("notifications", JSONArray(account.optJSONArray("notifications")?.toString() ?: "[]"))
            .put("banned", account.optBoolean("banned", false))
        p
    }
    fun leaderboard(): JSONObject = synchronized(lock) {
        val rows = ArrayList<JSONObject>(); val keys = state.getJSONObject("players").keys()
        while (keys.hasNext()) rows.add(JSONObject(state.getJSONObject("players").getJSONObject(keys.next()).toString()))
        rows.sortWith(compareByDescending<JSONObject> { it.optInt("trophies") }.thenByDescending { it.optInt("wins") })
        val result = JSONArray(); rows.take(100).forEachIndexed { index, p -> p.put("rank", index + 1); result.put(p) }
        JSONObject().put("players", result)
    }
    fun shop(): JSONObject {
        val items = JSONArray()
        fun add(id: String, name: String, type: String, price: Int = 0, gemPrice: Int = 0, preview: String = "✨", category: String = "ویژه", minLevel: Int = 1) {
            val pricing = state.optJSONObject("shopPricing")?.optJSONObject(id) ?: JSONObject()
            val legacyGemPrice = pricing.optInt("originalGemPrice", gemPrice).coerceAtLeast(0)
            val storedCoinPrice = pricing.optInt("originalPrice", price).coerceAtLeast(0)
            val basePrice = if (storedCoinPrice > 0) storedCoinPrice else if (legacyGemPrice > 0) legacyGemPrice * 250 else price.coerceAtLeast(0)
            val baseGemPrice = 0
            val saleEnabled = pricing.optBoolean("saleEnabled", false)
            val salePrice = pricing.optInt("salePrice", 0).coerceAtLeast(0)
            val saleGemPrice = 0
            val finalCoins = if (saleEnabled && basePrice > 0 && salePrice > 0) salePrice.coerceIn(0, basePrice) else basePrice
            val finalGems = 0
            val currency = "سکه"
            val oldValue = basePrice
            val newValue = finalCoins
            val promo = if (saleEnabled && newValue < oldValue) "تخفیف ویژه! قیمت $name از $oldValue $currency به $newValue $currency کاهش یافت!" else ""
            items.put(JSONObject().put("id", id).put("name", name).put("type", type)
                .put("price", finalCoins).put("gemPrice", finalGems)
                .put("originalPrice", basePrice).put("originalGemPrice", baseGemPrice)
                .put("salePrice", salePrice).put("saleGemPrice", saleGemPrice)
                .put("saleEnabled", saleEnabled && newValue < oldValue).put("promoText", promo)
                .put("preview", preview).put("category", category).put("minLevel", minLevel.coerceIn(1, 1000)))
        }
        add("frame_neon", "قاب نئون سایبری", "profile_frame", price=6500, preview="💠", category="قاب", minLevel=12)
        add("frame_royal", "قاب سلطنتی", "profile_frame", price=12000, preview="🏆", category="قاب", minLevel=25)
        add("frame_spectrum", "قاب طیف رنگی", "profile_frame", price=8000, preview="🌈", category="قاب")
        add("badge_champion", "نشان قهرمان", "profile_badge", price=9000, preview="🏅", category="نشان")
        add("badge_veteran", "نشان بازیکن باسابقه", "profile_badge", price=3500, preview="🎖️", category="نشان")
        add("profile_background_midnight", "پس‌زمینه نیمه‌شب", "profile_background", price=4500, preview="🌌", category="پروفایل")
        add("profile_background_aurora", "پس‌زمینه شفق قطبی", "profile_background", price=8500, preview="🌠", category="پروفایل")
        add("sticker_crown", "پک تاج و افتخار", "animated_sticker", price=1200, preview="👑", category="ایموجی")
        add("sticker_dragon", "پک اژدهای آتشین", "animated_sticker", price=2200, preview="🐉", category="ایموجی")
        add("sticker_rocket", "پک موشک فضایی", "animated_sticker", price=900, preview="🚀", category="ایموجی")
        add("sticker_ghost", "پک روح بامزه", "animated_sticker", price=800, preview="👻", category="ایموجی")
        add("sticker_trophy", "پک جام افسانه‌ای", "animated_sticker", price=2800, preview="🏆", category="ایموجی")
        add("sticker_unicorn", "پک تک‌شاخ رنگین", "animated_sticker", price=1800, preview="🦄", category="ایموجی")
        add("sticker_robot", "پک ربات نئون", "animated_sticker", price=1500, preview="🤖", category="ایموجی")
        add("sticker_diamond", "پک الماس درخشان", "animated_sticker", price=5000, preview="💎", category="ایموجی")
        add("drawing_canvas_sky", "بوم آسمان", "drawing_canvas", price=1000, preview="☁️", category="بوم نقاشی")
        add("drawing_canvas_rose", "بوم صورتی", "drawing_canvas", price=1300, preview="🌸", category="بوم نقاشی")
        add("drawing_canvas_night", "بوم شب", "drawing_canvas", price=1800, preview="🌙", category="بوم نقاشی")
        add("drawing_canvas_mint", "بوم نعنایی", "drawing_canvas", price=1500, preview="🍃", category="بوم نقاشی")
        add("drawing_canvas_sunset", "بوم غروب", "drawing_canvas", price=3000, preview="🌅", category="بوم نقاشی")
        add("drawing_canvas_rainbow", "بوم رنگین‌کمانی", "drawing_canvas", price=4500, preview="🌈", category="بوم نقاشی")
        add("drawing_canvas_forest", "بوم سبز جنگلی", "drawing_canvas", price=1800, preview="🌿", category="بوم نقاشی")
        add("drawing_canvas_lavender", "بوم یاسی", "drawing_canvas", price=2000, preview="💜", category="بوم نقاشی")
        add("drawing_canvas_lemon", "بوم زرد لیمویی", "drawing_canvas", price=1600, preview="🍋", category="بوم نقاشی")
        add("drawing_canvas_ocean", "بوم اقیانوس", "drawing_canvas", price=2200, preview="🌊", category="بوم نقاشی")
        add("drawing_canvas_coral", "بوم مرجانی", "drawing_canvas", price=2400, preview="🪸", category="بوم نقاشی")
        add("drawing_canvas_berry", "بوم توت‌فرنگی", "drawing_canvas", price=2600, preview="🍓", category="بوم نقاشی")
        add("drawing_canvas_sand", "بوم ماسه‌ای", "drawing_canvas", price=1700, preview="🏖️", category="بوم نقاشی")
        add("drawing_canvas_slate", "بوم سنگی", "drawing_canvas", price=2100, preview="🪨", category="بوم نقاشی")
        add("drawing_canvas_ink", "بوم سرمه‌ای", "drawing_canvas", price=2800, preview="🌌", category="بوم نقاشی")
        add("drawing_canvas_peach", "بوم هلویی", "drawing_canvas", price=1900, preview="🍑", category="بوم نقاشی")
        add("drawing_canvas_ice", "بوم یخی", "drawing_canvas", price=2300, preview="🧊", category="بوم نقاشی")
        add("drawing_canvas_meadow", "بوم چمنزار", "drawing_canvas", price=2500, preview="🌱", category="بوم نقاشی")
        add("drawing_brush_violet", "گچ بنفش", "drawing_brush", price=1000, preview="💜", category="قلم نقاشی", minLevel=3)
        add("chat_bubble_gold", "حباب چت طلایی", "chat_cosmetic", price=6000, preview="💬", category="چت")
        add("profile_aura", "هاله پروفایل", "profile_cosmetic", price=12000, preview="🌟", category="ویژه")
        return JSONObject().put("items", items)
    }

    private fun utcDayKey(now: Long = System.currentTimeMillis()): String =
        java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
    fun dailyShopOffers(usernameInput: String): JSONObject = synchronized(lock) {
        val username=cleanName(usernameInput); val now=System.currentTimeMillis(); val result=JSONArray()
        val offers=state.getJSONObject("dailyShopOffers"); val keys=offers.keys(); val catalog=shop().getJSONArray("items")
        while(keys.hasNext()) { val id=keys.next(); val offer=offers.optJSONObject(id)?:continue
            if(!offer.optBoolean("active",true)||offer.optLong("expiresAt")<=now) continue
            val item=(0 until catalog.length()).mapNotNull{catalog.optJSONObject(it)}.firstOrNull{it.optString("id")==id}?:continue
            result.put(JSONObject(item.toString()).put("freeDaily",true).put("dailyStock",offer.optInt("remaining"))
                .put("dailyUnlimited",offer.optInt("stock")==0).put("dailyExpiresAt",offer.optLong("expiresAt"))
                .put("dailyClaimed",offer.optJSONObject("claimedBy")?.optString(username) == utcDayKey(now)))
        }
        JSONObject().put("offers",result).put("serverTime",now)
    }
    fun adminDailyShopOffers(key:String):JSONObject = synchronized(lock) {
        if(!isAdmin(key)) return@synchronized JSONObject().put("error","unauthorized")
        val result=JSONArray(); val offers=state.getJSONObject("dailyShopOffers"); val keys=offers.keys()
        while(keys.hasNext()){val id=keys.next();offers.optJSONObject(id)?.let{result.put(JSONObject(it.toString()).put("id",id))}}
        JSONObject().put("offers",result)
    }
    fun adminSetDailyFreeItem(key:String,itemIdInput:String,stockInput:Int,durationHoursInput:Int):JSONObject = synchronized(lock) {
        if(!isAdmin(key)) return@synchronized JSONObject().put("error","unauthorized")
        val id=itemIdInput.trim().take(64); val catalog=shop().getJSONArray("items")
        val item=(0 until catalog.length()).mapNotNull{catalog.optJSONObject(it)}.firstOrNull{it.optString("id")==id}
            ?:return@synchronized JSONObject().put("error","shop_item_not_found")
        val stock=stockInput.coerceIn(0,100000); val hours=durationHoursInput.coerceIn(1,720)
        val all=state.getJSONObject("dailyShopOffers"); val old=all.optJSONObject(id)
        val offer=JSONObject().put("active",true).put("stock",stock)
            .put("remaining",if(old!=null&&old.optLong("expiresAt")>System.currentTimeMillis()) old.optInt("remaining",stock).coerceAtMost(if(stock==0) Int.MAX_VALUE else stock) else stock)
            .put("expiresAt",System.currentTimeMillis()+hours*3600000L)
            .put("claimedBy",old?.optJSONObject("claimedBy")?:JSONObject()).put("updatedAt",System.currentTimeMillis())
        all.put(id,offer);save()
        JSONObject().put("success",true).put("id",id).put("name",item.optString("name")).put("stock",stock).put("remaining",offer.optInt("remaining"))
    }
    fun adminRemoveDailyFreeItem(key:String,itemIdInput:String):JSONObject = synchronized(lock) {
        if(!isAdmin(key)) return@synchronized JSONObject().put("error","unauthorized")
        val id=itemIdInput.trim().take(64); val offers=state.getJSONObject("dailyShopOffers")
        if(!offers.has(id)) return@synchronized JSONObject().put("error","daily_offer_not_found")
        offers.remove(id);save();JSONObject().put("success",true).put("id",id)
    }
    fun claimDailyFreeItem(usernameInput:String,itemIdInput:String):JSONObject = synchronized(lock) {
        if(!featureEnabled("shopEnabled")||featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val username=cleanName(usernameInput);val id=itemIdInput.trim().take(64)
        val offer=state.getJSONObject("dailyShopOffers").optJSONObject(id)?:return@synchronized JSONObject().put("error","daily_offer_not_found")
        val now=System.currentTimeMillis()
        if(!offer.optBoolean("active",true)||offer.optLong("expiresAt")<=now)return@synchronized JSONObject().put("error","daily_offer_expired")
        val claims=offer.optJSONObject("claimedBy")?:JSONObject().also{offer.put("claimedBy",it)}
        if(claims.optString(username)==utcDayKey(now))return@synchronized JSONObject().put("error","daily_already_claimed")
        val stock=offer.optInt("stock");val remaining=offer.optInt("remaining",stock)
        if(stock>0&&remaining<=0)return@synchronized JSONObject().put("error","daily_out_of_stock")
        val catalog=shop().getJSONArray("items")
        val item=(0 until catalog.length()).mapNotNull{catalog.optJSONObject(it)}.firstOrNull{it.optString("id")==id}
            ?:return@synchronized JSONObject().put("error","shop_item_not_found")
        val p=player(username);val inventory=p.optJSONArray("inventory")?:JSONArray().also{p.put("inventory",it)}
        if((0 until inventory.length()).any{inventory.optString(it)==id})return@synchronized JSONObject().put("error","already_owned")
        inventory.put(id);claims.put(username,utcDayKey(now));if(stock>0)offer.put("remaining",remaining-1)
        recordWalletEvent(username,"item",1,"daily_shop","دریافت رایگان "+item.optString("name"))
        save();JSONObject().put("success",true).put("item",JSONObject(item.toString())).put("profile",JSONObject(p.toString())).put("remaining",offer.optInt("remaining"))
    }
    private fun chestDefinitions() = listOf(
        JSONObject().put("id","chest_bronze").put("name","صندوق برنزی").put("preview","🟤").put("priceGems",5)
            .put("description","صندوق اقتصادی با جایزه‌های ویژه؛ خرید با جم و بدون محدودیت لول.")
            .put("rewards", JSONArray().put(JSONObject().put("type","coins").put("amount",250).put("label","۲۵۰ سکه"))
                .put(JSONObject().put("type","coins").put("amount",350).put("label","۳۵۰ سکه"))
                .put(JSONObject().put("type","item").put("itemId","drawing_brush_pink").put("label","گچ صورتی"))),
        JSONObject().put("id","chest_silver").put("name","صندوق نقره‌ای").put("preview","🥈").put("priceGems",15)
            .put("description","صندوق ارزشمند با آیتم‌های کمیاب؛ خرید با جم و بدون محدودیت لول.")
            .put("rewards", JSONArray().put(JSONObject().put("type","coins").put("amount",900).put("label","۹۰۰ سکه"))
                .put(JSONObject().put("type","item").put("itemId","drawing_brush_cyan").put("label","گچ نئونی"))
                .put(JSONObject().put("type","item").put("itemId","frame_gold").put("label","قاب طلایی"))),
        JSONObject().put("id","chest_gold").put("name","صندوق طلایی").put("preview","🏆").put("priceGems",40)
            .put("description","صندوق افسانه‌ای با آیتم‌های انحصاری؛ خرید با جم و بدون محدودیت لول.")
            .put("rewards", JSONArray().put(JSONObject().put("type","coins").put("amount",2200).put("label","۲۲۰۰ سکه"))
                .put(JSONObject().put("type","item").put("itemId","drawing_brush_gold").put("label","گچ طلایی"))
                .put(JSONObject().put("type","item").put("itemId","frame_spectrum").put("label","قاب طیف رنگی"))))
    fun chestStatus(usernameInput: String): JSONObject = synchronized(lock) {
        val p = player(usernameInput)
        val claims = p.optJSONObject("chestClaims") ?: JSONObject().also { p.put("chestClaims", it) }
        val level = p.optInt("level", 1).coerceAtLeast(1)
        val result = JSONArray()
        chestDefinitions().forEach { chest ->
            val id = chest.optString("id")
            result.put(JSONObject(chest.toString())
                .put("unlocked", true)
                .put("claimed", false)
                .put("canBuy", p.optInt("gems") >= chest.optInt("priceGems"))
                .put("currentGems", p.optInt("gems"))
                .put("currentLevel", level))
        }
        JSONObject().put("chests", result).put("level", level)
    }
    fun claimChest(usernameInput: String, chestId: String): JSONObject = synchronized(lock) {
        JSONObject().put("error", "chest_purchase_required")
    }

    fun buyChest(usernameInput: String, chestId: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        val p = player(username)
        val chest = chestDefinitions().firstOrNull { it.optString("id") == chestId }
            ?: return@synchronized JSONObject().put("error", "chest_not_found")
        val price = chest.optInt("priceGems").coerceAtLeast(0)
        val gems = p.optInt("gems").coerceAtLeast(0)
        if (gems < price) return@synchronized JSONObject().put("error", "not_enough_gems").put("required", price).put("current", gems)
        val rewards = chest.optJSONArray("rewards") ?: return@synchronized JSONObject().put("error", "chest_empty")
        if (rewards.length() == 0) return@synchronized JSONObject().put("error", "chest_empty")
        p.put("gems", gems - price)
        recordWalletEvent(username, "gems", -price, "chest_purchase", "خرید " + chest.optString("name"))
        val reward = rewards.optJSONObject(Random.nextInt(rewards.length())) ?: return@synchronized JSONObject().put("error", "chest_empty")
        val result = JSONObject(reward.toString())
        val inventory = p.optJSONArray("inventory") ?: JSONArray().also { p.put("inventory", it) }
        if (reward.optString("type") == "coins") {
            val amount = reward.optInt("amount").coerceAtLeast(0)
            p.put("coins", (p.optLong("coins") + amount).coerceAtMost(2_000_000_000L).toInt())
            recordWalletEvent(username, "coins", amount, "chest_reward", "جایزه " + chest.optString("name"))
        } else {
            val itemId = reward.optString("itemId")
            val owned = (0 until inventory.length()).any { inventory.optString(it) == itemId }
            if (owned) {
                val bonus = when (chestId) { "chest_gold" -> 2500; "chest_silver" -> 1000; else -> 300 }
                p.put("coins", (p.optLong("coins") + bonus).coerceAtMost(2_000_000_000L).toInt())
                result.put("type", "coins").put("amount", bonus).put("label", bonus.toString() + " سکه (آیتم تکراری)")
                recordWalletEvent(username, "coins", bonus, "chest_duplicate", "جایگزین جایزه تکراری صندوق")
            } else inventory.put(itemId)
        }
        save()
        JSONObject().put("success", true).put("reward", result).put("chest", chest).put("profile", JSONObject(p.toString()))
    }
    private val BATTLE_PASS_DAY_MS = 86_400_000L
    private val BATTLE_PASS_LENGTH_DAYS = 30
    private val BATTLE_PASS_MISSIONS_PER_TIER = 3
    private val BATTLE_PASS_TIERS = 30

    private fun battlePassSeasonStart(): Long {
        val now = System.currentTimeMillis()
        var start = state.optLong("battlePassSeasonStart", 0L)
        if (start <= 0L || now - start >= BATTLE_PASS_LENGTH_DAYS * BATTLE_PASS_DAY_MS) {
            start = now
            state.put("battlePassSeasonStart", start)
            state.put("battlePassSeasonId", "px-" + start)
        }
        return start
    }

    private fun battlePassReward(tier: Int): JSONObject {
        if (tier == BATTLE_PASS_TIERS) return JSONObject().put("type","iron_chest").put("label","صندوق آهنی").put("preview","🛡️")
        val itemRewards = mapOf(5 to ("sticker_dragon" to "پک اژدهای آتشین"), 10 to ("sticker_diamond" to "استیکر الماس"), 15 to ("badge_champion" to "نشان قهرمان"), 20 to ("profile_background_midnight" to "پس‌زمینه نیمه‌شب"), 25 to ("frame_royal" to "قاب سلطنتی"))
        val item = itemRewards[tier]
        return if (item != null) JSONObject().put("type","item").put("itemId",item.first).put("label",item.second).put("preview","🎁")
        else JSONObject().put("type","coins").put("amount",100 + tier * 20).put("label",(100 + tier * 20).toString()+" سکه").put("preview","🪙")
    }

    fun battlePassStatus(usernameInput: String): JSONObject = synchronized(lock) {
        val start = battlePassSeasonStart()
        val end = start + BATTLE_PASS_LENGTH_DAYS * BATTLE_PASS_DAY_MS
        val seasonId = state.optString("battlePassSeasonId")
        val p = player(usernameInput)
        if (p.optString("battlePassSeasonId") != seasonId) {
            p.put("battlePassSeasonId", seasonId).put("battlePassMissionClaims", 0).put("battlePassTierClaims", JSONObject())
        }
        val completed = p.optInt("battlePassMissionClaims", 0).coerceIn(0, BATTLE_PASS_TIERS * BATTLE_PASS_MISSIONS_PER_TIER)
        val claims = p.optJSONObject("battlePassTierClaims") ?: JSONObject().also { p.put("battlePassTierClaims", it) }
        val tiers = JSONArray()
        for (tier in 1..BATTLE_PASS_TIERS) {
            tiers.put(JSONObject().put("tier",tier).put("requiredMissions",tier * BATTLE_PASS_MISSIONS_PER_TIER)
                .put("unlocked",completed >= tier * BATTLE_PASS_MISSIONS_PER_TIER)
                .put("claimed",claims.optBoolean(tier.toString())).put("reward",battlePassReward(tier)))
        }
        save()
        JSONObject().put("seasonId",seasonId).put("seasonStart",start).put("seasonEnd",end)
            .put("daysRemaining",(((end-System.currentTimeMillis()).coerceAtLeast(0L)+BATTLE_PASS_DAY_MS-1)/BATTLE_PASS_DAY_MS).toInt())
            .put("completedMissions",completed).put("tiersCompleted",(completed/BATTLE_PASS_MISSIONS_PER_TIER).coerceAtMost(BATTLE_PASS_TIERS))
            .put("missionsPerTier",BATTLE_PASS_MISSIONS_PER_TIER).put("totalTiers",BATTLE_PASS_TIERS)
            .put("tiers",tiers).put("finalReward","صندوق آهنی")
    }

    fun claimBattlePassReward(usernameInput: String, tierInput: Int): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        battlePassStatus(username)
        val tier = tierInput
        if (tier !in 1..BATTLE_PASS_TIERS) return@synchronized JSONObject().put("error","invalid_battle_pass_tier")
        val p = player(username)
        val claims = p.optJSONObject("battlePassTierClaims") ?: JSONObject().also { p.put("battlePassTierClaims",it) }
        val key = tier.toString()
        if (claims.optBoolean(key)) return@synchronized JSONObject().put("error","battle_pass_reward_claimed")
        if (p.optInt("battlePassMissionClaims",0) < tier * BATTLE_PASS_MISSIONS_PER_TIER)
            return@synchronized JSONObject().put("error","battle_pass_tier_locked")
        val reward = battlePassReward(tier)
        val inventory = p.optJSONArray("inventory") ?: JSONArray().also { p.put("inventory",it) }
        var actualReward = JSONObject(reward.toString())
        when (reward.optString("type")) {
            "coins" -> {
                val amount = reward.optInt("amount").coerceAtLeast(0)
                p.put("coins",(p.optLong("coins")+amount).coerceAtMost(2_000_000_000L).toInt())
                recordWalletEvent(username,"coins",amount,"battle_pass","جایزه مرحله "+tier+" بتل‌پس")
            }
            "item" -> {
                val itemId = reward.optString("itemId")
                if ((0 until inventory.length()).any { inventory.optString(it)==itemId }) {
                    val bonus = 1200
                    p.put("coins",(p.optLong("coins")+bonus).coerceAtMost(2_000_000_000L).toInt())
                    actualReward = JSONObject().put("type","coins").put("amount",bonus).put("label",bonus.toString()+" سکه (جایگزین آیتم تکراری)")
                    recordWalletEvent(username,"coins",bonus,"battle_pass_duplicate","جایگزین جایزه تکراری بتل‌پس")
                } else inventory.put(itemId)
            }
            "iron_chest" -> {
                val prizes = listOf(
                    JSONObject().put("type","coins").put("amount",3500).put("label","۳۵۰۰ سکه"),
                    JSONObject().put("type","item").put("itemId","frame_royal").put("label","قاب سلطنتی"),
                    JSONObject().put("type","item").put("itemId","profile_background_galaxy").put("label","پس‌زمینه کهکشانی"),
                    JSONObject().put("type","item").put("itemId","sticker_diamond").put("label","استیکر الماس"),
                    JSONObject().put("type","item").put("itemId","profile_aura").put("label","هاله پروفایل")
                )
                val prize = prizes[Random.nextInt(prizes.size)]
                if (prize.optString("type")=="coins") {
                    val amount=prize.optInt("amount")
                    p.put("coins",(p.optLong("coins")+amount).coerceAtMost(2_000_000_000L).toInt())
                    actualReward = JSONObject(prize.toString())
                    recordWalletEvent(username,"coins",amount,"battle_pass_iron_chest","جایزه صندوق آهنی بتل‌پس")
                } else {
                    val itemId=prize.optString("itemId")
                    if ((0 until inventory.length()).any { inventory.optString(it)==itemId }) {
                        val bonus=2500
                        p.put("coins",(p.optLong("coins")+bonus).coerceAtMost(2_000_000_000L).toInt())
                        actualReward=JSONObject().put("type","coins").put("amount",bonus).put("label",bonus.toString()+" سکه (آیتم تکراری)")
                        recordWalletEvent(username,"coins",bonus,"battle_pass_iron_duplicate","جایگزین جایزه تکراری صندوق آهنی")
                    } else { inventory.put(itemId); actualReward=JSONObject(prize.toString()) }
                }
            }
        }
        claims.put(key,true)
        save()
        JSONObject().put("success",true).put("tier",tier).put("reward",actualReward).put("profile",JSONObject(p.toString()))
            .put("battlePass",battlePassStatus(username))
    }

    private fun missionDefinitions()=listOf(
        JSONObject().put("id","play_one").put("title","اولین مسابقه").put("description","یک مسابقه عمومی انجام بده").put("target",1).put("reward",10).put("metric","played"),
        JSONObject().put("id","play_three").put("title","بازیکن پرتلاش").put("description","سه مسابقه عمومی انجام بده").put("target",3).put("reward",25).put("metric","played"),
        JSONObject().put("id","win_one").put("title","طعم پیروزی").put("description","یک مسابقه عمومی را ببر").put("target",1).put("reward",15).put("metric","wins"))
    private fun resetMissionDay(p:JSONObject){val day=utcDayKey();if(p.optString("missionDay")!=day)p.put("missionDay",day).put("missionProgress",JSONObject().put("played",0).put("wins",0)).put("missionClaims",JSONObject())}
    fun missionStatus(usernameInput:String):JSONObject=synchronized(lock){
        val p=player(usernameInput);resetMissionDay(p);val progress=p.optJSONObject("missionProgress")?:JSONObject();val claims=p.optJSONObject("missionClaims")?:JSONObject();val result=JSONArray()
        missionDefinitions().forEach{d->val metric=d.optString("metric");val target=d.optInt("target");val value=progress.optInt(metric)
            result.put(JSONObject(d.toString()).put("progress",value.coerceAtMost(target)).put("completed",value>=target).put("claimed",claims.optBoolean(d.optString("id"))))}
        save();JSONObject().put("missions",result).put("day",p.optString("missionDay"))
    }
    fun claimMissionReward(usernameInput:String,missionIdInput:String):JSONObject=synchronized(lock){
        val username=cleanName(usernameInput);val p=player(username);resetMissionDay(p);battlePassStatus(username)
        val d=missionDefinitions().firstOrNull{it.optString("id")==missionIdInput}?:return@synchronized JSONObject().put("error","mission_not_found")
        val progress=p.optJSONObject("missionProgress")?:JSONObject();val claims=p.optJSONObject("missionClaims")?:JSONObject().also{p.put("missionClaims",it)};val id=d.optString("id")
        if(claims.optBoolean(id))return@synchronized JSONObject().put("error","mission_already_claimed")
        if(progress.optInt(d.optString("metric"))<d.optInt("target"))return@synchronized JSONObject().put("error","mission_not_completed")
        val reward=d.optInt("reward");p.put("coins",(p.optLong("coins")+reward).coerceAtMost(2000000000L).toInt());claims.put(id,true)
        recordWalletEvent(username,"coins",reward,"daily_mission","جایزه مأموریت "+d.optString("title"));p.put("battlePassMissionClaims", (p.optInt("battlePassMissionClaims",0)+1).coerceAtMost(BATTLE_PASS_TIERS*BATTLE_PASS_MISSIONS_PER_TIER));save()
        JSONObject().put("success",true).put("reward",reward).put("profile",JSONObject(p.toString())).put("battlePass",battlePassStatus(username))
    }
    private fun updateDailyMissionProgress(username:String,won:Boolean){val p=player(username);resetMissionDay(p);val progress=p.optJSONObject("missionProgress")?:JSONObject().also{p.put("missionProgress",it)};progress.put("played",progress.optInt("played")+1);if(won)progress.put("wins",progress.optInt("wins")+1)}

    fun adminUpdateShopPrice(key: String, itemIdInput: String, originalPriceInput: Int, salePriceInput: Int, saleEnabled: Boolean): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val itemId = itemIdInput.trim().take(64)
        val catalog = shop().getJSONArray("items")
        val item = (0 until catalog.length()).mapNotNull { catalog.optJSONObject(it) }.firstOrNull { it.optString("id") == itemId }
            ?: return@synchronized JSONObject().put("error", "shop_item_not_found")
        val original = originalPriceInput.coerceIn(0, 100000000)
        val sale = salePriceInput.coerceIn(0, 100000000)
        if (original <= 0 || (saleEnabled && (sale <= 0 || sale >= original)))
            return@synchronized JSONObject().put("error", "invalid_price")
        val pricing = state.getJSONObject("shopPricing")
        val saved = JSONObject()
            .put("originalPrice", original)
            .put("originalGemPrice", 0)
            .put("salePrice", sale)
            .put("saleGemPrice", 0)
            .put("saleEnabled", saleEnabled)
        pricing.put(itemId, saved)
        save()
        val updated = shop().getJSONArray("items").let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.first { it.optString("id") == itemId } }
        JSONObject().put("success", true).put("item", JSONObject(updated.toString()))
    }

    fun exchangeGems(usernameInput: String, gemsInput: Int): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        if (username.isBlank()) return@synchronized JSONObject().put("error", "invalid_username")
        val gems = gemsInput.coerceIn(1, 1000)
        if (gems != gemsInput) return@synchronized JSONObject().put("error", "invalid_gem_amount")
        val p = player(username)
        val currentGems = p.optInt("gems", 0).coerceAtLeast(0)
        if (currentGems < gems) return@synchronized JSONObject().put("error", "not_enough_gems")
        // Gems are intentionally scarce: 1 gem converts to only 50 coins.
        val coins = gems.toLong() * 50L
        val currentCoins = p.optLong("coins", 0L).coerceAtLeast(0L)
        if (currentCoins + coins > 2000000000L) return@synchronized JSONObject().put("error", "coin_balance_limit")
        p.put("gems", currentGems - gems)
        p.put("coins", (currentCoins + coins).toInt())
        save()
        JSONObject().put("success", true).put("profile", JSONObject(p.toString()))
            .put("coinsAwarded", coins.toInt()).put("gemsSpent", gems).put("exchangeRate", 50)
    }

    fun purchaseShopItem(usernameInput: String, itemId: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("shopEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val username = cleanName(usernameInput)
        val items = shop().getJSONArray("items")
        var selected: JSONObject? = null
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optString("id") == itemId) { selected = item; break }
        }
        val item = selected ?: return@synchronized JSONObject().put("error", "shop_item_not_found")
        val p = player(username)
        val requiredLevel = item.optInt("minLevel", 1).coerceAtLeast(1)
        val playerLevel = p.optInt("level", 1).coerceAtLeast(1)
        if (playerLevel < requiredLevel) return@synchronized JSONObject().put("error", "level_required").put("requiredLevel", requiredLevel).put("currentLevel", playerLevel)
        val inventory = p.optJSONArray("inventory") ?: JSONArray().also { p.put("inventory", it) }
        for (i in 0 until inventory.length()) if (inventory.optString(i) == itemId) {
            return@synchronized JSONObject().put("error", "already_owned")
        }
        val coinPrice = item.optInt("price").coerceAtLeast(0)
        if (p.optInt("coins") < coinPrice) return@synchronized JSONObject().put("error", "not_enough_coins")
        p.put("coins", p.optInt("coins") - coinPrice)
        inventory.put(itemId)
        recordWalletEvent(username, "coins", -coinPrice, "shop_purchase", "خرید " + item.optString("name") + " از فروشگاه")
        save()
        JSONObject().put("success", true).put("profile", JSONObject(p.toString())).put("item", JSONObject(item.toString()))
    }


    fun equipShopItem(usernameInput: String, itemId: String): JSONObject = synchronized(lock) {
        val p = player(usernameInput)
        val inventory = p.optJSONArray("inventory") ?: JSONArray()
        var owned = false
        for (i in 0 until inventory.length()) if (inventory.optString(i) == itemId) owned = true
        if (!owned) return@synchronized JSONObject().put("error", "item_not_owned")
        when {
            itemId.startsWith("frame_") -> p.put("equippedFrame", itemId)
            itemId.startsWith("badge_") -> p.put("equippedBadge", itemId)
            itemId.startsWith("drawing_canvas_") -> p.put("equippedDrawingCanvas", itemId)
            itemId.startsWith("profile_background_") -> p.put("equippedProfileBackground", itemId)
            else -> return@synchronized JSONObject().put("error", "item_not_equippable")
        }
        save()
        JSONObject().put("success", true).put("profile", JSONObject(p.toString()))
    }

    fun resetProfileFrame(usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        if (!state.getJSONObject("accounts").has(accountKey(username))) return@synchronized JSONObject().put("error", "user_not_found")
        val p = player(username)
        p.put("equippedFrame", "")
        save()
        JSONObject().put("success", true).put("profile", JSONObject(p.toString()))
    }

    fun adminGrantCoins(usernameInput: String, amountInput: Int): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        if (!state.getJSONObject("accounts").has(accountKey(username))) return@synchronized JSONObject().put("error", "user_not_found")
        if (amountInput !in 1..1000000) return@synchronized JSONObject().put("error", "invalid_amount")
        val p = player(username)
        p.put("coins", (p.optLong("coins") + amountInput.toLong()).coerceAtMost(2000000000L).toInt())
        recordWalletEvent(username, "coins", amountInput, "admin_gift", "مدیریت سرور به شما سکه داد")
        save()
        JSONObject().put("success", true).put("username", username).put("coins", p.optInt("coins"))
    }

    fun adminGrantGems(usernameInput: String, amountInput: Int): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        if (!state.getJSONObject("accounts").has(accountKey(username))) return@synchronized JSONObject().put("error", "user_not_found")
        if (amountInput !in 1..100000) return@synchronized JSONObject().put("error", "invalid_amount")
        val p = player(username)
        p.put("gems", (p.optLong("gems") + amountInput.toLong()).coerceAtMost(2000000000L).toInt())
        recordWalletEvent(username, "gems", amountInput, "admin_gift", "مدیریت سرور به شما جم داد")
        save()
        JSONObject().put("success", true).put("username", username).put("gems", p.optInt("gems"))
    }

    fun adminGrantItem(usernameInput: String, itemId: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        if (!state.getJSONObject("accounts").has(accountKey(username))) return@synchronized JSONObject().put("error", "user_not_found")
        val item = shop().getJSONArray("items").let { items ->
            (0 until items.length()).mapNotNull { items.optJSONObject(it) }.firstOrNull { it.optString("id") == itemId }
        } ?: return@synchronized JSONObject().put("error", "shop_item_not_found")
        val p = player(username)
        val inventory = p.optJSONArray("inventory") ?: JSONArray().also { p.put("inventory", it) }
        if ((0 until inventory.length()).any { inventory.optString(it) == itemId }) return@synchronized JSONObject().put("error", "already_owned")
        inventory.put(itemId)
        recordWalletEvent(username, "item", 1, "admin_gift", "مدیریت سرور آیتم " + item.optString("name") + " را به شما هدیه داد")
        save()
        JSONObject().put("success", true).put("username", username).put("item", JSONObject(item.toString()))
    }

    fun createRoom(name: String, game: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("privateRooms") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val rooms = state.getJSONObject("rooms"); var code: String
        do { code = Random.nextInt(100000,1000000).toString() } while (rooms.has(code))
        val room = JSONObject().put("code",code).put("host",cleanName(name)).put("game",game.take(40)).put("players",JSONArray().put(cleanName(name))).put("ready",JSONArray()).put("createdAt",System.currentTimeMillis())
        rooms.put(code,room); save(); JSONObject(room.toString())
    }
    fun joinRoom(codeInput: String, name: String): JSONObject = synchronized(lock) {
        val code=codeInput.filter(Char::isDigit).take(6); val rooms=state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error","room_not_found")
        val room=rooms.getJSONObject(code); val players=room.getJSONArray("players"); val username=cleanName(name)
        var exists=false; for(i in 0 until players.length()) if(players.optString(i)==username) exists=true
        if(!exists) players.put(username)
        if (!room.has("ready")) room.put("ready", JSONArray())
        save(); JSONObject(room.toString())
    }
    fun startRoom(codeInput: String, name: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val rooms = state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error", "room_not_found")
        val room = rooms.getJSONObject(code)
        val username = cleanName(name)
        if (room.optString("host") != username) return@synchronized JSONObject().put("error", "host_only")
        if (room.optBoolean("started", false)) return@synchronized JSONObject().put("success", true).put("matchId", room.optString("matchId")).put("game", room.optString("game"))
        val players = room.optJSONArray("players") ?: JSONArray()
        val ready = room.optJSONArray("ready") ?: JSONArray()
        val game = room.optString("game", "مافیا")
        val minimum = if (game == "مافیا") 5 else 2
        if (players.length() < minimum) return@synchronized JSONObject().put("error", "not_enough_players").put("minimum", minimum)
        if ((0 until players.length()).any { i -> (0 until ready.length()).none { ready.optString(it) == players.optString(i) } })
            return@synchronized JSONObject().put("error", "players_not_ready")
        val matchId = "private_" + code
        val matches = state.getJSONObject("publicMatches")
        val match = JSONObject()
            .put("matchId", matchId)
            .put("game", game)
            .put("players", JSONArray(players.toString()))
            .put("createdAt", System.currentTimeMillis())
            .put("lastActivityAt", System.currentTimeMillis())
            .put("playerSeen", JSONObject())
            .put("privateRoomCode", code)
        matches.put(matchId, match)
        room.put("started", true).put("matchId", matchId).put("startedAt", System.currentTimeMillis())
        save()
        JSONObject().put("success", true).put("matchId", matchId).put("game", game).put("players", JSONArray(players.toString()))
    }

    fun roomInfo(codeInput: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val rooms = state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error", "room_not_found")
        JSONObject(rooms.getJSONObject(code).toString())
    }
    fun setRoomReady(codeInput: String, name: String, ready: Boolean): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val rooms = state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("error", "room_not_found")
        val room = rooms.getJSONObject(code)
        val username = cleanName(name)
        val players = room.optJSONArray("players") ?: JSONArray()
        if ((0 until players.length()).none { players.optString(it) == username }) return@synchronized JSONObject().put("error", "not_room_member")
        val readyList = room.optJSONArray("ready") ?: JSONArray().also { room.put("ready", it) }
        val updated = JSONArray()
        for (i in 0 until readyList.length()) if (readyList.optString(i) != username) updated.put(readyList.optString(i))
        if (ready) updated.put(username)
        room.put("ready", updated)
        save()
        JSONObject(room.toString())
    }
    fun leaveRoom(codeInput: String, name: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val rooms = state.getJSONObject("rooms")
        if (!rooms.has(code)) return@synchronized JSONObject().put("success", true)
        val room = rooms.getJSONObject(code)
        val username = cleanName(name)
        val players = room.optJSONArray("players") ?: JSONArray()
        val remaining = JSONArray()
        for (i in 0 until players.length()) if (players.optString(i) != username) remaining.put(players.optString(i))
        val ready = room.optJSONArray("ready") ?: JSONArray()
        val remainingReady = JSONArray()
        for (i in 0 until ready.length()) if (ready.optString(i) != username) remainingReady.put(ready.optString(i))
        if (remaining.length() == 0) rooms.remove(code) else {
            room.put("players", remaining).put("ready", remainingReady)
            if (room.optString("host") == username) room.put("host", remaining.optString(0))
        }
        save()
        JSONObject().put("success", true)
    }
    fun joinPublicQueue(
        name: String,
        game: String,
        requiredPlayersInput: Int = 2,
        maxPlayersInput: Int = requiredPlayersInput,
        countdownSecondsInput: Int = 2
    ): JSONObject = synchronized(lock) {
        if(!featureEnabled("publicMatchmaking") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val username=cleanName(name)
        val selected=game.trim().take(40).ifBlank { "مافیا" }
        if (selected == "نبرد موجودات" && !state.getJSONObject("creatureEvent").optBoolean("enabled", true))
            return@synchronized JSONObject().put("error", "event_disabled")
        val configuredPlayers = when(selected) {
            "مافیا" -> 5 to 10
            "منچ" -> 2 to 4
            "اونو" -> 2 to 4
            "دار کلمات" -> 2 to 6
            "اسم و فامیل","نقاشی و حدس" -> 2 to 8
            "دوز","چهار در یک خط","نبرد موجودات" -> 2 to 2
            else -> requiredPlayersInput.coerceIn(2,10) to maxPlayersInput.coerceIn(2,10)
        }
        val requiredPlayers=configuredPlayers.first.coerceIn(2,10)
        val maxPlayers=configuredPlayers.second.coerceIn(requiredPlayers,10)
        val countdownSeconds=countdownSecondsInput.coerceIn(2,10)
        val waitSeconds=state.getJSONObject("gameConfig").optInt("matchWaitSeconds",20).coerceIn(5,60)
        val now=System.currentTimeMillis()
        val queues=state.getJSONObject("publicQueues")
        val matches=state.getJSONObject("publicMatches")
        val matchKeys=matches.keys()
        while(matchKeys.hasNext()) {
            val match=matches.optJSONObject(matchKeys.next()) ?: continue
            val previousState = match.optJSONObject("gameState")
            val activeAt = match.optLong("lastActivityAt", match.optLong("createdAt"))
            if(match.optString("game")!=selected || match.optBoolean("settled") ||
                previousState?.optString("result").orEmpty().isNotBlank() || now-activeAt>1_800_000L) continue
            val participants=match.optJSONArray("players") ?: JSONArray()
            for(i in 0 until participants.length()) if(participants.optString(i)==username)
                return@synchronized JSONObject(match.toString()).put("matched",true).put("waiting",false)
        }
        val existingQueue=queues.optJSONObject(selected)
        var queueChanged=existingQueue==null
        val queue=existingQueue ?: JSONObject()
            .put("game",selected).put("createdAt",now).put("players",JSONArray())
            .put("lastSeen",JSONObject()).put("readyAt",0L).also { queues.put(selected,it) }
        val players=queue.optJSONArray("players") ?: JSONArray().also { queue.put("players",it); queueChanged=true }
        val lastSeen=queue.optJSONObject("lastSeen") ?: JSONObject().also { queue.put("lastSeen",it) }
        var removed=false
        for(i in players.length()-1 downTo 0) {
            val playerName=players.optString(i)
            val queuePresenceLimit = if (selected == "نبرد موجودات" && state.getJSONObject("creatureEvent").optBoolean("botEnabled", true)) 90_000L else 20_000L
            if(now-lastSeen.optLong(playerName,0L)>queuePresenceLimit) {
                players.remove(i); lastSeen.remove(playerName); removed=true
            }
        }
        if(removed) queueChanged=true
        if(removed && players.length()<requiredPlayers) {
            queue.put("readyAt",0L)
            queue.put("createdAt",now)
        }
        var already=false
        for(i in 0 until players.length()) if(players.optString(i)==username) already=true
        if(!already && players.length()<maxPlayers) { players.put(username); queueChanged=true }
        lastSeen.put(username,now)
        if (selected == "نبرد موجودات" && players.length() == 1 &&
            state.getJSONObject("creatureEvent").optBoolean("botEnabled", true) &&
            now - queue.optLong("createdAt", now) >= (waitSeconds * 750L).toLong().coerceAtLeast(5_000L)) {
            val botName = "ربات آذر"
            if ((0 until players.length()).none { players.optString(it) == botName }) {
                players.put(botName)
                lastSeen.put(botName, now)
                queue.put("botPlayers", JSONArray().put(botName))
                queue.put("botDifficulty", state.getJSONObject("creatureEvent").optString("botDifficulty", "normal"))
                queueChanged = true
            }
        }
        var readyAt=queue.optLong("readyAt",0L)
        if(players.length()>=requiredPlayers) {
            if(readyAt<=0L) {
                readyAt=now
                queue.put("readyAt",readyAt)
                queueChanged=true
            }
            val remaining=(countdownSeconds*1000L-(now-readyAt)).coerceAtLeast(0L)
            if(remaining<=0L) {
                val matchId=UUID.randomUUID().toString()
                val match=JSONObject().put("matchId",matchId).put("game",selected)
                    .put("players",JSONArray(players.toString())).put("requiredPlayers",requiredPlayers)
                    .put("minPlayers",requiredPlayers).put("maxPlayers",maxPlayers)
                    .put("createdAt",now).put("lastActivityAt",now).put("matched",true)
                if (queue.has("botPlayers")) match.put("botPlayers", JSONArray(queue.optJSONArray("botPlayers")?.toString() ?: "[]"))
                if (queue.has("botDifficulty")) match.put("botDifficulty", queue.optString("botDifficulty", "normal"))
                matches.put(matchId,match); queues.remove(selected); save()
                return@synchronized JSONObject(match.toString()).put("waiting",false).put("countdownComplete",true)
            }
            if(queueChanged) save()
            return@synchronized JSONObject().put("success",true).put("matched",false).put("waiting",false)
                .put("countdown",true).put("countdownRemaining",kotlin.math.ceil(remaining/1000.0).toInt())
                .put("game",selected).put("players",JSONArray(players.toString()))
                .put("playerCount",players.length()).put("requiredPlayers",requiredPlayers)
                .put("minPlayers",requiredPlayers).put("maxPlayers",maxPlayers)
                .put("waitSeconds",waitSeconds).put("countdownSeconds",countdownSeconds)
        } else {
            if(readyAt>0L) {
                queue.put("readyAt",0L)
                queue.put("createdAt",now)
                queueChanged=true
            }
            if(queueChanged) save()
            return@synchronized JSONObject().put("success",true).put("matched",false).put("waiting",true)
                .put("countdown",false).put("game",selected).put("players",JSONArray(players.toString()))
                .put("playerCount",players.length()).put("requiredPlayers",requiredPlayers)
                .put("minPlayers",requiredPlayers).put("maxPlayers",maxPlayers)
                .put("waitSeconds",waitSeconds).put("countdownSeconds",countdownSeconds)
        }
    }


    private fun drawingChoices(answer: String): JSONArray {
        val sameCategory = DrawingGuessWords.all.filter {
            it != answer && DrawingGuessWords.category(it) == DrawingGuessWords.category(answer)
        }
        val pool = (if (sameCategory.size >= 9) sameCategory else DrawingGuessWords.all.filter { it != answer })
        val decoys = pool.distinct().shuffled().take(9)
        return JSONArray((decoys + answer).shuffled())
    }

    private fun advanceDrawingTurn(current: JSONObject, players: JSONArray) {
        current.put("lastTurnGuessers", JSONArray(current.optJSONArray("correctGuessers")?.toString() ?: "[]"))

        val order = current.optJSONArray("drawerOrder") ?: JSONArray()
        val nextIndex = current.optInt("drawerIndex", 0) + 1
        if (nextIndex >= order.length()) {
            current.put("result", "round_complete").put("winner", "").put("turnsCompleted", order.length())
            return
        }
        val nextDrawer = order.optString(nextIndex)
        val prompt = DrawingGuessWords.all.random()
        current.put("drawerIndex", nextIndex).put("drawer", nextDrawer).put("word", prompt)
            .put("choiceWords", drawingChoices(prompt))
            .put("categoryHint", DrawingGuessWords.category(prompt))
            .put("guesses", JSONObject()).put("correctGuessers", JSONArray())
            .put("strokes", JSONArray()).put("reported", false).put("awarded", JSONArray())
            .put("turnStartedAt", 0L).put("turnDurationSeconds", 60)
            .put("canvasId", player(nextDrawer).optString("equippedDrawingCanvas", ""))
            .put("turnsCompleted", nextIndex)
    }

    fun gameState(matchIdInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        val matchId = matchIdInput.take(80)
        val username = cleanName(usernameInput)
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val players = match.optJSONArray("players") ?: JSONArray()
        if (players.length() < 2) return@synchronized JSONObject().put("error", "match_waiting_for_players")
        var member = false
        for (i in 0 until players.length()) if (players.optString(i) == username) member = true
        if (!member) return@synchronized JSONObject().put("error", "not_match_player")
        val now = System.currentTimeMillis()
        // Match state is polled frequently. Refresh presence timestamps at a bounded
        // cadence so repeated read requests do not rewrite the same JSON fields on every tick.
        if (now - match.optLong("lastActivityAt", 0L) >= 3000L) {
            match.put("lastActivityAt", now)
        }
        val playerSeen = match.optJSONObject("playerSeen") ?: JSONObject().also { match.put("playerSeen", it) }
        if (now - playerSeen.optLong(username, 0L) >= 3000L) {
            playerSeen.put(username, now)
        }
        val existingState = match.optJSONObject("gameState")
        val existingLeft = existingState?.optJSONObject("leftPlayers")
        if (existingState != null && existingState.optString("result").isBlank() && existingLeft != null) {
            val expiredPlayer = (0 until players.length()).firstOrNull { index ->
                val leftAt = existingLeft.optLong(players.optString(index), 0L)
                leftAt > 0L && now - leftAt > 120_000L
            }
            if (expiredPlayer != null) {
                val departed = players.optString(expiredPlayer)
                val winner = (0 until players.length()).map { players.optString(it) }.firstOrNull { it != departed }.orEmpty()
                existingState.put("result", "forfeit").put("winner", winner)
                match.put("gameState", existingState)
                save()
            }
        }
        val gameState = match.optJSONObject("gameState") ?: JSONObject().also { fresh ->
            val selectedGame = match.optString("game")
            if (selectedGame == "دار کلمات") {
                val words = listOf("سیاره", "باران", "کتاب", "پنجره", "مدرسه", "دریا", "پرنده", "دوچرخه")
                val word = words[Random.nextInt(words.size)]
                fresh.put("word", word).put("masked", "□".repeat(word.length))
                    .put("usedLetters", JSONArray()).put("attemptsLeft", 6).put("winner", "")
            } else if (selectedGame == "نقاشی و حدس") {
                val order = (0 until players.length()).map { players.optString(it) }.shuffled()
                val prompt = DrawingGuessWords.all.random()
                fresh.put("drawerOrder", JSONArray(order)).put("drawerIndex", 0)
                    .put("drawer", order.first()).put("word", prompt)
                    .put("choiceWords", drawingChoices(prompt))
                    .put("guesses", JSONObject()).put("correctGuessers", JSONArray())
                    .put("strokes", JSONArray()).put("reported", false).put("awarded", JSONArray())
                    .put("turnsCompleted", 0).put("turnDurationSeconds", 60).put("turnStartedAt", 0L)
                    .put("categoryHint", DrawingGuessWords.category(prompt)).put("canvasId", player(order.first()).optString("equippedDrawingCanvas", ""))
            } else if (selectedGame == "اونو") {
                val deck = mutableListOf<String>()
                val colors = listOf("قرمز", "آبی", "سبز", "زرد")
                for (color in colors) {
                    deck.add("$color|0")
                    for (n in 1..9) repeat(2) { deck.add("$color|$n") }
                    repeat(2) {
                        deck.add("$color|+2")
                        deck.add("$color|برعکس")
                        deck.add("$color|پرش")
                    }
                }
                repeat(4) { deck.add("وحشی|تغییر رنگ"); deck.add("وحشی|+4") }
                repeat(2) {
                    deck.add("ویژه|روح")
                    deck.add("ویژه|ایکس‌ری")
                    deck.add("ویژه|هدف")
                    deck.add("ویژه|سپر")
                }
                repeat(4) { deck.add("ویژه|سفید") }
                deck.shuffle()
                val hands = JSONObject()
                // Card faces are unique across ALL starting hands, not just within one hand.
                val dealtFaces = mutableSetOf<String>()
                for (i in 0 until players.length()) {
                    val hand = JSONArray()
                    for (dealIndex in 0 until 7) {
                        val uniqueIndex = deck.indexOfFirst { it !in dealtFaces }
                        if (uniqueIndex < 0) break
                        val selected = deck.removeAt(uniqueIndex)
                        hand.put(selected)
                        dealtFaces.add(selected)
                    }
                    hands.put(players.optString(i), hand)
                }
                val firstIndex = deck.indexOfFirst { card ->
                    val parts = card.split("|", limit = 2)
                    parts.size == 2 && parts[0] in colors && parts[1].toIntOrNull() != null
                }
                val first = if (firstIndex >= 0) deck.removeAt(firstIndex) else deck.removeAt(deck.lastIndex)
                fresh.put("hands", hands).put("drawPile", JSONArray().also { a -> deck.forEach { a.put(it) } })
                    .put("discardPile", JSONArray().put(first)).put("topCard", first)
                    .put("currentColor", first.substringBefore("|")).put("turnIndex", 0).put("direction", 1)
                    .put("winner", "").put("unoPending", "").put("totalCards", 120)
            } else if (selectedGame == "نبرد موجودات") {
                val towers = JSONObject()
                val energy = JSONObject()
                for (i in 0 until players.length()) {
                    val playerName = players.optString(i)
                    val towerHp = state.getJSONObject("creatureEvent").optInt("towerHealth", 900)
                    towers.put(playerName, towerHp)
                    towers.put("${playerName}_lane0", towerHp)
                    towers.put("${playerName}_lane1", towerHp)
                    energy.put(playerName, state.getJSONObject("creatureEvent").optInt("energyMax", 10))
                    creatureProfile(playerName)
                }
                val eventConfig = state.getJSONObject("creatureEvent")
                val unitCosts = JSONObject().put("guardian",eventConfig.optInt("guardianCost",3))
                    .put("archer",eventConfig.optInt("archerCost",4)).put("golem",eventConfig.optInt("golemCost",6))
                    .put("spark",eventConfig.optInt("sparkCost",2)).put("assassin",eventConfig.optInt("assassinCost",3))
                    .put("bomber",eventConfig.optInt("bomberCost",5))
                fresh.put("towers", towers).put("towerMax", eventConfig.optInt("towerHealth", 900))
                    .put("unitCosts", unitCosts).put("energy", energy).put("energyMax", eventConfig.optInt("energyMax", 10))
                    .put("matchDurationSeconds", eventConfig.optInt("matchDurationSeconds", 180)).put("units", JSONArray())
                    .put("lastTick", System.currentTimeMillis()).put("winner", "")
                    .put("startedAt", System.currentTimeMillis())
            } else if (selectedGame == "منچ") {
                val pieces = JSONObject()
                for (i in 0 until players.length()) {
                    pieces.put(players.optString(i), JSONArray().put(-1).put(-1).put(-1).put(-1))
                }
                fresh.put("pieces", pieces).put("turnIndex", 0).put("dice", 0).put("rolled", false)
                    .put("sixStreak", 0).put("winner", "").put("safeCells", JSONArray(listOf(0, 8, 13, 21, 26, 34, 39, 47)))
            } else if (selectedGame == "اسم و فامیل") {
                val persianLetters = listOf(
                    "ا", "ب", "پ", "ت", "ث", "ج", "چ", "ح",
                    "خ", "د", "ذ", "ر", "ز", "ژ", "س", "ش",
                    "ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق",
                    "ک", "گ", "ل", "م", "ن", "و", "ه", "ی"
                )
                // Draw from a persisted shuffled bag: no repeats until all 32 letters are used.
                val savedLetterPool = state.optJSONArray("nameFamilyLetterPool")
                val remainingLetters = mutableListOf<String>()
                if (savedLetterPool != null) {
                    for (i in 0 until savedLetterPool.length()) {
                        val letter = savedLetterPool.optString(i)
                        if (letter in persianLetters && letter !in remainingLetters) remainingLetters.add(letter)
                    }
                }
                if (remainingLetters.isEmpty()) remainingLetters.addAll(persianLetters.shuffled())
                val selectedLetter = remainingLetters.removeAt(0)
                state.put("nameFamilyLetterPool", JSONArray(remainingLetters))
                fresh.put("letter", selectedLetter)
                    .put("letterPoolSize", persianLetters.size)
                    .put("letterCycleRemaining", remainingLetters.size)
                    .put("submissions", JSONObject()).put("scores", JSONObject()).put("winner", "")
                    .put("validation", JSONObject()).put("rawSubmissions", JSONObject()).put("botMessages", JSONArray())
                    .put("roundStartedAt", 0L).put("roundReadyPlayers", JSONArray())
                    .put("roundDurationSeconds", state.getJSONObject("gameConfig").optInt("nameFamilyTurnSeconds",60).coerceIn(15,180))
            } else {
                fresh.put("board", JSONArray().also { board -> repeat(if (selectedGame == "چهار در یک خط") 42 else 9) { board.put("") } })
                    .put("turn", "X")
            }
            fresh.put("result", "").put("events", JSONArray()).put("leftPlayers", JSONObject())
            match.put("gameState", fresh)
            save()
        }
        if (match.optString("game") == "اسم و فامیل" &&
            gameState.optString("result").isBlank() &&
            gameState.optLong("roundStartedAt", 0L) <= 0L) {
            // Name & Family is a simultaneous round: begin automatically on first state read.
            gameState.put("roundStartedAt", now)
            val readyPlayers = JSONArray()
            for (i in 0 until players.length()) readyPlayers.put(players.optString(i))
            gameState.put("roundReadyPlayers", readyPlayers)
            match.put("gameState", gameState)
            save()
        }
        if (match.optString("game") == "نبرد موجودات" && gameState.optString("result").isBlank()) {
            val battleNow = System.currentTimeMillis()
            tickCreatureBattle(gameState, players, battleNow)
            if (gameState.optString("result").isBlank()) runCreatureBot(match, gameState, players, battleNow)
            save()
        }
        if (match.optString("game") == "اسم و فامیل" && gameState.optString("result").isBlank() && players.length() > 0) {
            val subs = gameState.optJSONObject("submissions") ?: JSONObject()
            val seconds = gameState.optInt("roundDurationSeconds",60).coerceIn(15,180)
            val now = System.currentTimeMillis()
            val roundStartedAt = gameState.optLong("roundStartedAt", 0L)
            val normalTimeout = roundStartedAt > 0L && now - roundStartedAt >= seconds * 1000L
            if (subs.length() < players.length() && normalTimeout) {
                val empty = JSONObject()
                val verdict = JSONObject()
                val keys = (state.optJSONObject("nameFamilyCategories") ?: JSONObject()).keys()
                while(keys.hasNext()) { val field=keys.next(); if(state.optJSONObject("nameFamilyCategories")?.optJSONObject(field)?.optBoolean("enabled",false)==true) { empty.put(field,""); verdict.put(field,"timeout") } }
                for (i in 0 until players.length()) {
                    val player = players.optString(i)
                    if (!subs.has(player)) {
                        subs.put(player,JSONObject(empty.toString()))
                        (gameState.optJSONObject("rawSubmissions") ?: JSONObject().also { gameState.put("rawSubmissions",it) }).put(player,JSONObject(empty.toString()))
                        (gameState.optJSONObject("validation") ?: JSONObject().also { gameState.put("validation",it) }).put(player,JSONObject(verdict.toString()))
                    }
                }
                completeTimedNameFamilyRound(gameState,players)
                save()
            }
        }
        if (match.optString("game") == "نقاشی و حدس" && gameState.optString("result").isBlank()) {
            val prompt = gameState.optString("word").ifBlank {
                DrawingGuessWords.all.random().also { gameState.put("word", it) }
            }
            val existingChoices = gameState.optJSONArray("choiceWords")
            val validChoices = existingChoices != null &&
                existingChoices.length() == 10 &&
                (0 until existingChoices.length()).map { existingChoices.optString(it) }.distinct().size == 10 &&
                (0 until existingChoices.length()).any {
                    normalizePersianAnswer(existingChoices.optString(it)) == normalizePersianAnswer(prompt)
                }
            if (!validChoices) {
                gameState.put("choiceWords", drawingChoices(prompt))
                gameState.put("guesses", JSONObject())
                gameState.put("correctGuessers", JSONArray())
                save()
            }
        }
        if (match.optString("game") == "نقاشی و حدس" && gameState.optString("result").isBlank()) {
            val seconds = gameState.optInt("turnDurationSeconds", 60).coerceIn(15, 120)
            val turnStartedAt = gameState.optLong("turnStartedAt", 0L)
            if (turnStartedAt > 0L && now - turnStartedAt >= seconds * 1000L) {
                advanceDrawingTurn(gameState, players)
                save()
            }
        }
        val visibleState = JSONObject(gameState.toString()).put("matchId", matchId).put("game", match.optString("game"))
            .put("players", JSONArray(players.toString()))
        if (match.optString("game") == "اسم و فامیل" && players.length() > 0) {
            val seconds = gameState.optInt("roundDurationSeconds",60)
            visibleState.put("currentTurn","")
                .put("turnRemainingMs", if(gameState.optLong("roundStartedAt",0L) <= 0L) seconds*1000L else (gameState.optLong("roundStartedAt")+seconds*1000L-System.currentTimeMillis()).coerceAtLeast(0L))
                .put("turnReady", gameState.optLong("roundStartedAt",0L) > 0L)
                .put("turnSeconds",seconds)
                .put("myRawSubmission", JSONObject(gameState.optJSONObject("rawSubmissions")?.optJSONObject(username)?.toString() ?: "{}"))
                .put("myAcceptedSubmission", JSONObject(gameState.optJSONObject("submissions")?.optJSONObject(username)?.toString() ?: "{}"))
                .put("myValidation", JSONObject(gameState.optJSONObject("validation")?.optJSONObject(username)?.toString() ?: "{}"))
            val active = JSONArray()
            val categories = state.optJSONObject("nameFamilyCategories") ?: JSONObject()
            val categoryKeys = categories.keys()
            while(categoryKeys.hasNext()) {
                val id=categoryKeys.next()
                val item=categories.optJSONObject(id) ?: continue
                if(item.optBoolean("enabled",false)) active.put(JSONObject().put("id",id).put("title",item.optString("title",id)))
            }
            visibleState.put("activeCategories",active)
        }
        val onlinePlayers = JSONArray()
        for (i in 0 until players.length()) {
            val playerName = players.optString(i)
            if (System.currentTimeMillis() - playerSeen.optLong(playerName, 0L) <= 20_000L) onlinePlayers.put(playerName)
        }
        val botPlayers = match.optJSONArray("botPlayers") ?: JSONArray()
        for (i in 0 until botPlayers.length()) {
            val botName = botPlayers.optString(i)
            if ((0 until onlinePlayers.length()).none { onlinePlayers.optString(it) == botName }) onlinePlayers.put(botName)
        }
        visibleState.put("onlinePlayers", onlinePlayers)
        if (botPlayers.length() > 0) {
            visibleState.put("botPlayers", JSONArray(botPlayers.toString()))
            visibleState.put("botDifficulty", match.optString("botDifficulty", "normal"))
        }
        if (match.optString("game") == "دار کلمات") visibleState.remove("word")
        if (match.optString("game") == "نقاشی و حدس") {
            if (username != visibleState.optString("drawer")) visibleState.remove("word")
            val guesses = visibleState.optJSONObject("guesses") ?: JSONObject()
            val myGuessIndex = guesses.optInt(username, -1)
            visibleState.put("myGuess", if (myGuessIndex >= 0) visibleState.optJSONArray("choiceWords")?.optString(myGuessIndex).orEmpty() else "")
                .put("alreadyGuessed", guesses.has(username))
                .put("myGuessIndex", myGuessIndex)
                .put("guessCount", guesses.length())
                .put("guesserCount", (players.length() - 1).coerceAtLeast(0))
            visibleState.put("turnSeconds", gameState.optInt("turnDurationSeconds", 60))
            visibleState.put("turnRemainingMs", if(gameState.optLong("turnStartedAt",0L) <= 0L) gameState.optInt("turnDurationSeconds",60)*1000L else (gameState.optLong("turnStartedAt") + gameState.optInt("turnDurationSeconds", 60) * 1000L - now).coerceAtLeast(0L))
                .put("turnReady", gameState.optLong("turnStartedAt",0L) > 0L)
            visibleState.remove("guesses")
            visibleState.remove("events")
        }
        if (match.optString("game") == "اونو") {
            val allHands = visibleState.optJSONObject("hands") ?: JSONObject()
            val own = allHands.optJSONArray(username) ?: JSONArray()
            val counts = JSONObject()
            for (i in 0 until players.length()) counts.put(players.optString(i), allHands.optJSONArray(players.optString(i))?.length() ?: 0)
            visibleState.put("hand", own)
            visibleState.put("handCounts", counts)
            visibleState.put("drawPileCount", visibleState.optJSONArray("drawPile")?.length() ?: 0)
            visibleState.put("discardPileCount", visibleState.optJSONArray("discardPile")?.length() ?: 0)
            val peek = visibleState.optJSONObject("privatePeek")
            if (peek != null && peek.optString("for") != username) visibleState.remove("privatePeek")
            visibleState.remove("hands")
            visibleState.remove("drawPile")
            visibleState.remove("discardPile")
        }
        visibleState
    }

    
    fun gameChat(matchIdInput: String, usernameInput: String, textInput: String? = null): JSONObject = synchronized(lock) {
        val matchId = matchIdInput.take(80)
        val username = cleanName(usernameInput)
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val players = match.optJSONArray("players") ?: JSONArray()
        if ((0 until players.length()).none { players.optString(it) == username })
            return@synchronized JSONObject().put("error", "not_match_player")
        val current = match.optJSONObject("gameState") ?: JSONObject()
        val messages = current.optJSONArray("gameChat") ?: JSONArray().also { current.put("gameChat", it) }
        val drawingGame = match.optString("game") == "نقاشی و حدس"
        val isDrawer = drawingGame && current.optString("drawer") == username
        if (textInput != null) {
            if (isDrawer) return@synchronized JSONObject().put("error", "drawer_cannot_chat")
            val clean = textInput.trim().take(240)
            if (clean.isBlank()) return@synchronized JSONObject().put("error", "empty_message")
            if (drawingGame) {
                val correct = normalizePersianAnswer(clean) == normalizePersianAnswer(current.optString("word"))
                val result = gameAction(matchId, username, JSONObject().put("type", "submit_guess").put("text", clean))
                if (result.has("error")) return@synchronized result
                val refreshed = match.optJSONObject("gameState") ?: current
                val refreshedMessages = refreshed.optJSONArray("gameChat") ?: JSONArray().also { refreshed.put("gameChat", it) }
                refreshedMessages.put(JSONObject().put("username", username).put("text", clean).put("correct", correct).put("sentAt", System.currentTimeMillis()))
                while (refreshedMessages.length() > 120) refreshedMessages.remove(0)
                match.put("gameState", refreshed)
            } else messages.put(JSONObject().put("username", username).put("text", clean).put("sentAt", System.currentTimeMillis()))
            while (messages.length() > 120) messages.remove(0)
            match.put("gameState", current); save()
        }
        val visibleMessages = JSONArray()
        for (i in 0 until messages.length()) {
            val message = messages.optJSONObject(i) ?: continue
            if (!drawingGame || isDrawer || message.optString("username") == username) visibleMessages.put(JSONObject(message.toString()))
        }
        JSONObject().put("messages", visibleMessages)
    }

    fun gameAction(matchIdInput: String, usernameInput: String, action: JSONObject): JSONObject = synchronized(lock) {
        val matchId = matchIdInput.take(80)
        val username = cleanName(usernameInput)
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val players = match.optJSONArray("players") ?: JSONArray()
        var member = false
        for (i in 0 until players.length()) if (players.optString(i) == username) member = true
        if (!member) return@synchronized JSONObject().put("error", "not_match_player")
        if (players.length() < 2) return@synchronized JSONObject().put("error", "match_waiting_for_players")
        match.put("lastActivityAt", System.currentTimeMillis())
        val playerSeen = match.optJSONObject("playerSeen") ?: JSONObject().also { match.put("playerSeen", it) }
        playerSeen.put(username, System.currentTimeMillis())
        if (action.toString().length > 4000) return@synchronized JSONObject().put("error", "action_too_large")
        val game = match.optString("game")
        val current = match.optJSONObject("gameState") ?: JSONObject()
            .put("board", JSONArray().put("").put("").put("").put("").put("").put("").put("").put("").put(""))
            .put("turn", "X").put("result", "").put("events", JSONArray()).also { match.put("gameState", it) }
        if (action.optString("type") == "turn_ready") {
            val now = System.currentTimeMillis()
            when (game) {
                "نقاشی و حدس" -> {
                    if (username != current.optString("drawer")) return@synchronized JSONObject().put("error", "not_your_turn")
                    if (current.optLong("turnStartedAt", 0L) <= 0L) current.put("turnStartedAt", now)
                    match.put("gameState", current)
                    save()
                    return@synchronized JSONObject().put("success", true).put("turnReady", true)
                }
                "منچ", "اونو" -> {
                    val turnIndex = current.optInt("turnIndex", 0).coerceIn(0, players.length() - 1)
                    if (players.optString(turnIndex) != username) return@synchronized JSONObject().put("error", "not_your_turn")
                    return@synchronized JSONObject().put("success", true).put("turnReady", true)
                }
                "اسم و فامیل" -> {
                    if (current.optString("result").isNotBlank()) return@synchronized JSONObject().put("error", "game_finished")
                    val ready = current.optJSONArray("roundReadyPlayers") ?: JSONArray().also { current.put("roundReadyPlayers", it) }
                    if ((0 until ready.length()).none { ready.optString(it) == username }) ready.put(username)
                    val bots = match.optJSONArray("botPlayers") ?: JSONArray()
                    for (i in 0 until bots.length()) if ((0 until ready.length()).none { ready.optString(it) == bots.optString(i) }) ready.put(bots.optString(i))
                    val allReady = (0 until players.length()).all { i -> (0 until ready.length()).any { ready.optString(it) == players.optString(i) } }
                    if (allReady && current.optLong("roundStartedAt", 0L) <= 0L) current.put("roundStartedAt", now)
                    match.put("gameState", current)
                    save()
                    return@synchronized JSONObject().put("success", true).put("allReady", allReady)
                        .put("roundStartedAt", current.optLong("roundStartedAt",0L))
                }
            }
            return@synchronized JSONObject().put("error", "ready_not_supported")
        }
        val leaveType = action.optString("type")
        val leftPlayers = current.optJSONObject("leftPlayers") ?: JSONObject().also { current.put("leftPlayers", it) }
        if (leaveType == "leave_match") {
            val now = System.currentTimeMillis()
            leftPlayers.put(username, now)
            playerSeen.put(username, 0L)
            val allLeft = (0 until players.length()).all { leftPlayers.optLong(players.optString(it), 0L) > 0L }
            if (allLeft) current.put("result", "abandoned")
            match.put("gameState", current)
            save()
            return@synchronized JSONObject().put("success", true).put("reconnectUntil", now + 120_000L).put("opponentLeft", allLeft)
        }
        if (leaveType == "rejoin_match") {
            val now = System.currentTimeMillis()
            val ownLeftAt = leftPlayers.optLong(username, 0L)
            if (ownLeftAt > 0L && now - ownLeftAt > 120_000L)
                return@synchronized JSONObject().put("error", "reconnect_expired")
            val opponentLeft = (0 until players.length()).any { i ->
                val other = players.optString(i)
                other != username && leftPlayers.optLong(other, 0L) > 0L
            }
            if (opponentLeft || current.optString("result") == "abandoned")
                return@synchronized JSONObject().put("error", "opponent_left")
            leftPlayers.remove(username)
            playerSeen.put(username, now)
            match.put("lastActivityAt", now).put("gameState", current)
            save()
            return@synchronized JSONObject().put("success", true).put("rejoined", true)
        }
        if (game == "نبرد موجودات") {
            if (current.optString("result").isNotBlank()) return@synchronized JSONObject().put("error", "game_finished")
            tickCreatureBattle(current, players, System.currentTimeMillis())
            if (action.optString("type") == "deploy_unit") {
                val event = state.getJSONObject("creatureEvent")
                if (!event.optBoolean("enabled", true)) return@synchronized JSONObject().put("error", "event_disabled")
                val unitType = action.optString("unit")
                val lane = action.optInt("lane", -1)
                val definitions = mapOf(
                    "guardian" to Triple(event.optInt("guardianCost",3), event.optInt("guardianHp",150), event.optInt("guardianDamage",28)),
                    "archer" to Triple(event.optInt("archerCost",4), event.optInt("archerHp",82), event.optInt("archerDamage",36)),
                    "golem" to Triple(event.optInt("golemCost",6), event.optInt("golemHp",310), event.optInt("golemDamage",62)),
                    "spark" to Triple(event.optInt("sparkCost",2), event.optInt("sparkHp",48), event.optInt("sparkDamage",55)),
                    "assassin" to Triple(event.optInt("assassinCost",3), event.optInt("assassinHp",65), event.optInt("assassinDamage",80)),
                    "bomber" to Triple(event.optInt("bomberCost",5), event.optInt("bomberHp",70), event.optInt("bomberDamage",110))
                )
                val definition = definitions[unitType] ?: return@synchronized JSONObject().put("error", "unit_invalid")
                if (lane !in 0..1) return@synchronized JSONObject().put("error", "lane_invalid")
                val units = current.optJSONArray("units") ?: JSONArray().also { current.put("units", it) }
                if (units.length() >= event.optInt("unitCap", 8) * 2) return@synchronized JSONObject().put("error", "unit_cap")
                val energy = current.optJSONObject("energy") ?: JSONObject()
                val currentEnergy = energy.optInt(username, event.optInt("energyMax", 10))
                if (currentEnergy < definition.first) return@synchronized JSONObject().put("error", "energy_low")
                val profile = creatureProfile(username)
                val level = profile.optJSONObject("unitLevels")?.optInt(unitType, 1)?.coerceIn(1, 20) ?: 1
                val side = if (players.optString(0) == username) 0 else 1
                units.put(JSONObject().put("owner", username).put("lane", lane).put("side", side)
                    .put("id", UUID.randomUUID().toString()).put("unit", unitType).put("level", level).put("position", 0.0)
                    .put("hp", (definition.second * (1.0 + (level - 1) * 0.12)).toInt())
                    .put("maxHp", (definition.second * (1.0 + (level - 1) * 0.12)).toInt())
                    .put("damage", (definition.third * (1.0 + (level - 1) * 0.10)).toInt())
                    .put("nextMoveAt", System.currentTimeMillis() + 1800L))
                energy.put(username, currentEnergy - definition.first)
                current.put("energy", energy).put("units", units)
                save()
                return@synchronized JSONObject().put("success", true).put("energy", currentEnergy - definition.first)
            }
            return@synchronized JSONObject().put("error", "unknown_action")
        }
        if (game == "منچ") {
            if (current.optString("result").isNotBlank()) return@synchronized JSONObject().put("error", "game_finished")
            val turnIndex = current.optInt("turnIndex", 0).coerceIn(0, players.length() - 1)
            if (players.optString(turnIndex) != username) return@synchronized JSONObject().put("error", "not_your_turn")
            val pieces = current.optJSONObject("pieces") ?: JSONObject()
            val ownPieces = pieces.optJSONArray(username) ?: JSONArray().put(-1).put(-1).put(-1).put(-1)
            pieces.put(username, ownPieces)
            when (action.optString("type")) {
                "roll_dice" -> {
                    if (current.optBoolean("rolled", false)) return@synchronized JSONObject().put("error", "already_rolled")
                    val dice = Random.nextInt(1, 7)
                    val nextSixStreak = if (dice == 6) current.optInt("sixStreak", 0) + 1 else 0
                    if (nextSixStreak >= 3) {
                        current.put("sixStreak", 0).put("rolled", false).put("dice", 0)
                            .put("turnIndex", (turnIndex + 1) % players.length())
                            .put("lastMessage", "سه بار پشت سر هم ۶ آوردی؛ نوبتت از دست رفت.")
                        save()
                        return@synchronized JSONObject().put("success", true).put("dice", dice)
                            .put("canMove", false).put("turnSkipped", true)
                    }
                    current.put("sixStreak", nextSixStreak).put("dice", dice).put("rolled", true)
                    val canMove = (0 until 4).any { i ->
                        val position = ownPieces.optInt(i, -1)
                        if (position < 0) dice == 6 else position + dice <= 57
                    }
                    if (!canMove) {
                        current.put("rolled", false).put("dice", 0).put("sixStreak", 0)
                            .put("turnIndex", (turnIndex + 1) % players.length())
                            .put("lastMessage", "هیچ مهره‌ای حرکت مجاز نداشت؛ نوبت بعدی.")
                    } else {
                        current.put("lastMessage", if (dice == 6) "۶ آوردی؛ می‌توانی مهره خارج کنی یا حرکت بدهی و دوباره تاس بیندازی." else "تاس $dice؛ یکی از مهره‌های روشن را انتخاب کن.")
                    }
                    save()
                    return@synchronized JSONObject().put("success", true).put("dice", dice).put("canMove", canMove)
                }
                "move_piece" -> {
                    if (!current.optBoolean("rolled", false)) return@synchronized JSONObject().put("error", "roll_first")
                    val dice = current.optInt("dice", 0)
                    val pieceIndex = action.optInt("piece", -1)
                    if (pieceIndex !in 0..3) return@synchronized JSONObject().put("error", "invalid_piece")
                    val oldPosition = ownPieces.optInt(pieceIndex, -1)
                    if (oldPosition < 0 && dice != 6) return@synchronized JSONObject().put("error", "need_six_to_start")
                    val newPosition = if (oldPosition < 0) 0 else oldPosition + dice
                    if (newPosition > 57) return@synchronized JSONObject().put("error", "move_too_far")
                    ownPieces.put(pieceIndex, newPosition)
                    if (dice != 6) current.put("sixStreak", 0)
                    var captured = ""
                    if (newPosition in 0..51) {
                        val startOffset = (turnIndex * 13) % 52
                        val landing = (startOffset + newPosition) % 52
                        val safe = setOf(0, 8, 13, 21, 26, 34, 39, 47)
                        if (landing !in safe) {
                            for (i in 0 until players.length()) {
                                val opponent = players.optString(i)
                                if (opponent == username) continue
                                val opponentPieces = pieces.optJSONArray(opponent) ?: continue
                                val opponentStart = (i * 13) % 52
                                for (j in 0 until opponentPieces.length()) {
                                    val opponentPosition = opponentPieces.optInt(j, -1)
                                    if (opponentPosition in 0..51 && (opponentStart + opponentPosition) % 52 == landing) {
                                        opponentPieces.put(j, -1)
                                        captured = opponent
                                    }
                                }
                            }
                        }
                    }
                    val finished = (0 until 4).all { ownPieces.optInt(it, -1) == 57 }
                    if (finished) {
                        current.put("result", "won").put("winner", username)
                    } else {
                        if (dice != 6) current.put("turnIndex", (turnIndex + 1) % players.length())
                        current.put("lastMessage", if (captured.isNotBlank()) "یک مهره از $captured به خانه برگشت!" else if (dice == 6) "شش آوردی؛ دوباره تاس بینداز." else "")
                    }
                    current.put("dice", 0).put("rolled", false)
                    save()
                    return@synchronized JSONObject().put("success", true).put("captured", captured).put("finished", finished)
                }
                else -> return@synchronized JSONObject().put("error", "unknown_action")
            }
        }
        if (game == "اونو") {
            if (current.optString("result").isNotEmpty()) return@synchronized JSONObject().put("error", "game_finished")
            val turnIndex = current.optInt("turnIndex", 0).coerceIn(0, players.length() - 1)
            val hands = current.optJSONObject("hands") ?: return@synchronized JSONObject().put("error", "state_missing")
            val type = action.optString("type")
            val drawPile = current.optJSONArray("drawPile") ?: JSONArray()
            val discard = current.optJSONArray("discardPile") ?: JSONArray()
            fun drawOne(): String {
                // The 120-card deck is finite: never recycle the discard pile.
                if (drawPile.length() == 0) {
                    if (current.optString("result").isBlank()) {
                        current.put("result", "draw").put("winner", "")
                        current.put("lastActionMessage", "دستهٔ ۱۲۰ کارتی تمام شد؛ بازی مساوی شد.")
                    }
                    return ""
                }
                val cardsInHands = mutableSetOf<String>()
                for (p in 0 until players.length()) {
                    val activeHand = hands.optJSONArray(players.optString(p)) ?: continue
                    for (h in 0 until activeHand.length()) cardsInHands.add(activeHand.optString(h))
                }
                // Never fall back to a duplicate face. If no distinct face is available,
                // leave the pile untouched and report no drawable card.
                val uniqueIndex = (drawPile.length() - 1 downTo 0).firstOrNull {
                    drawPile.optString(it) !in cardsInHands
                } ?: return ""
                val card = drawPile.optString(uniqueIndex)
                drawPile.remove(uniqueIndex)
                if (drawPile.length() == 0) {
                    current.put("result", "draw").put("winner", "")
                    current.put("lastActionMessage", "دستهٔ ۱۲۰ کارتی تمام شد؛ بازی مساوی شد.")
                }
                return card
            }
            val pendingUno = current.optString("unoPending", "")
            if (type == "call_uno") {
                if (pendingUno != username) return@synchronized JSONObject().put("error", "uno_call_not_available")
                current.put("unoPending", "")
                save()
                return@synchronized JSONObject().put("ok", true)
            }
            if (type == "catch_uno") {
                if (pendingUno.isBlank() || pendingUno == username)
                    return@synchronized JSONObject().put("error", "uno_catch_not_available")
                val caughtHand = hands.optJSONArray(pendingUno) ?: return@synchronized JSONObject().put("error", "hand_missing")
                repeat(2) { val picked = drawOne(); if (picked.isNotBlank()) caughtHand.put(picked) }
                current.put("unoPending", "")
                save()
                return@synchronized JSONObject().put("ok", true).put("caught", pendingUno)
            }
            if (players.optString(turnIndex) != username) return@synchronized JSONObject().put("error", "not_your_turn")
            if (pendingUno.isNotBlank()) current.put("unoPending", "")
            val hand = hands.optJSONArray(username) ?: return@synchronized JSONObject().put("error", "hand_missing")
            val drawnBy = current.optString("drawnBy", "")
            val drawnCard = current.optString("drawnCard", "")
            if (type == "draw_card") {
                if (drawnBy == username) return@synchronized JSONObject().put("error", "already_drew_this_turn")
                val card = drawOne()
                if (card.isBlank()) return@synchronized JSONObject().put("error", "deck_empty")
                hand.put(card)
                current.put("drawnBy", username).put("drawnCard", card)
            } else if (type == "pass_turn") {
                if (drawnBy != username || drawnCard.isBlank())
                    return@synchronized JSONObject().put("error", "must_draw_before_passing")
                val step = current.optInt("direction", 1)
                current.put("turnIndex", (turnIndex + step + players.length()) % players.length())
                current.put("drawnBy", "").put("drawnCard", "")
            } else if (type == "play_card") {
                val card = action.optString("card")
                if (drawnBy == username && drawnCard.isNotBlank() && card != drawnCard)
                    return@synchronized JSONObject().put("error", "only_drawn_card_can_be_played")
                val handIndex = (0 until hand.length()).firstOrNull { hand.optString(it) == card } ?: -1
                if (handIndex < 0) return@synchronized JSONObject().put("error", "card_not_in_hand")
                val parts = card.split("|", limit = 2)
                if (parts.size != 2) return@synchronized JSONObject().put("error", "invalid_card")
                val color = parts[0]
                val face = parts[1]
                val top = current.optString("topCard").split("|", limit = 2).getOrElse(1) { "" }
                val currentColor = current.optString("currentColor")
                if (color != "وحشی" && color != "ویژه" && color != currentColor && face != top)
                    return@synchronized JSONObject().put("error", "card_not_playable")
                if (color == "وحشی" && face == "+4" && (0 until hand.length()).any { idx ->
                        idx != handIndex && hand.optString(idx).substringBefore("|") == currentColor
                    }) return@synchronized JSONObject().put("error", "wild_draw_four_not_allowed")
                val needsColor = color == "وحشی" || color == "ویژه"
                val selectedColor = if (needsColor) action.optString("wildColor") else if (color == "ویژه") currentColor else color
                if (needsColor && selectedColor !in listOf("قرمز", "آبی", "سبز", "زرد"))
                    return@synchronized JSONObject().put("error", "choose_wild_color")
                if (face == "روح" || face == "هدف" || face == "ایکس‌ری") {
                    val target = action.optString("target")
                    val opponents = (0 until players.length()).map { players.optString(it) }.filter { it != username }
                    if (target !in opponents) return@synchronized JSONObject().put("error", "target_invalid")
                    if (face == "روح") {
                        val minimum = opponents.minOfOrNull { hands.optJSONArray(it)?.length() ?: 0 } ?: 0
                        if ((hands.optJSONArray(target)?.length() ?: 0) != minimum)
                            return@synchronized JSONObject().put("error", "ghost_target_must_have_fewest")
                    }
                }
                hand.remove(handIndex)
                discard.put(card)
                current.put("topCard", card).put("currentColor", selectedColor)
                    .put("drawnBy", "").put("drawnCard", "")
                current.remove("lastActionMessage")
                current.put("unoPending", if (hand.length() == 1) username else "")
                if (hand.length() == 0) {
                    current.put("result", "won").put("winner", username)
                } else {
                    val previousColor = currentColor
                    val direction = current.optInt("direction", 1)
                    var next = (turnIndex + direction + players.length()) % players.length()
                    when (face) {
                        "برعکس" -> {
                            val reversed = -direction
                            current.put("direction", reversed)
                            next = if (players.length() == 2) turnIndex
                                else (turnIndex + reversed + players.length()) % players.length()
                            current.put("lastActionMessage", "جهت حرکت برعکس شد؛ نوبت‌ها در جهت مخالف ادامه پیدا می‌کنند.")
                        }
                        "پرش" -> next = (next + direction + players.length()) % players.length()
                        "+2" -> {
                            val target = players.optString(next)
                            val targetHand = hands.optJSONArray(target) ?: JSONArray()
                            repeat(2) { val picked = drawOne(); if (picked.isNotBlank()) targetHand.put(picked) }
                            next = (next + direction + players.length()) % players.length()
                            current.put("lastActionMessage", "$target کارت +۲ دریافت کرد؛ دو کارت به‌صورت خودکار برداشت و نوبتش رد شد.")
                        }
                        "+4" -> {
                            val target = players.optString(next)
                            val targetHand = hands.optJSONArray(target) ?: JSONArray()
                            repeat(4) { val picked = drawOne(); if (picked.isNotBlank()) targetHand.put(picked) }
                            next = (next + direction + players.length()) % players.length()
                            current.put("lastActionMessage", "$target کارت +۴ دریافت کرد؛ چهار کارت به‌صورت خودکار برداشته شد و نوبتش رد شد.")
                        }
                        "روح" -> {
                            val target = action.optString("target")
                            val opponents = (0 until players.length()).map { players.optString(it) }.filter { it != username }
                            if (target !in opponents) return@synchronized JSONObject().put("error", "target_invalid")
                            val minimum = opponents.minOfOrNull { hands.optJSONArray(it)?.length() ?: 0 } ?: 0
                            if ((hands.optJSONArray(target)?.length() ?: 0) != minimum)
                                return@synchronized JSONObject().put("error", "ghost_target_must_have_fewest")
                            val targetHand = hands.optJSONArray(target) ?: JSONArray()
                            repeat(2) { val picked = drawOne(); if (picked.isNotBlank()) targetHand.put(picked) }
                            current.put("lastActionMessage", "کارت روح: $target دو کارت به دستش اضافه شد.")
                        }
                        "هدف" -> {
                            val target = action.optString("target")
                            if (target !in (0 until players.length()).map { players.optString(it) }.filter { it != username })
                                return@synchronized JSONObject().put("error", "target_invalid")
                            val targetHand = hands.optJSONArray(target) ?: JSONArray()
                            repeat(4) { val picked = drawOne(); if (picked.isNotBlank()) targetHand.put(picked) }
                            current.put("lastActionMessage", "کارت هدف: $target چهار کارت برداشت.")
                        }
                        "ایکس‌ری" -> {
                            val target = action.optString("target")
                            if (target !in (0 until players.length()).map { players.optString(it) }.filter { it != username })
                                return@synchronized JSONObject().put("error", "target_invalid")
                            val targetHand = hands.optJSONArray(target) ?: JSONArray()
                            if (targetHand.length() > 0) {
                                val peeked = targetHand.optString(Random.nextInt(targetHand.length()))
                                current.put("privatePeek", JSONObject().put("for", username).put("target", target).put("card", peeked))
                            }
                            current.put("lastActionMessage", "کارت ایکس‌ری: یک کارت از دست $target فقط برای تو نمایش داده شد.")
                        }
                        "سفید" -> {
                            when (action.optString("whiteRule", "تغییر_رنگ")) {
                                "همه_یک_کارت" -> {
                                    for (p in 0 until players.length()) {
                                        val other = players.optString(p)
                                        if (other == username) continue
                                        val otherHand = hands.optJSONArray(other) ?: continue
                                        val picked = drawOne()
                                        if (picked.isNotBlank()) otherHand.put(picked)
                                    }
                                    current.put("lastActionMessage", "کارت سفید: همه حریف‌ها یک کارت برداشتند.")
                                }
                                "پرش" -> {
                                    next = (next + direction + players.length()) % players.length()
                                    current.put("lastActionMessage", "کارت سفید: نوبت بازیکن بعدی رد شد.")
                                }
                                "برعکس" -> {
                                    val reversed = -direction
                                    current.put("direction", reversed)
                                    next = if (players.length() == 2) turnIndex else (turnIndex + reversed + players.length()) % players.length()
                                    current.put("lastActionMessage", "کارت سفید: جهت بازی برعکس شد.")
                                }
                                else -> current.put("lastActionMessage", "کارت سفید: رنگ بازی تغییر کرد.")
                            }
                        }
                    }
                    current.put("turnIndex", next)
                }
            } else return@synchronized JSONObject().put("error", "unknown_action")
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "submit_guess") {
            return@synchronized JSONObject().put("error", "choice_required")
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "choose_guess") {
            if (username == current.optString("drawer")) return@synchronized JSONObject().put("error", "drawer_cannot_guess")
            if (current.optString("result").isNotBlank()) return@synchronized JSONObject().put("error", "game_finished")
            val guesses = current.optJSONObject("guesses") ?: JSONObject().also { current.put("guesses", it) }
            if (guesses.has(username)) return@synchronized JSONObject().put("error", "already_guessed")
            val choices = current.optJSONArray("choiceWords") ?: return@synchronized JSONObject().put("error", "choices_missing")
            val selectedIndex = action.optInt("index", -1)
            if (selectedIndex !in 0 until choices.length()) return@synchronized JSONObject().put("error", "invalid_choice")
            val selectedWord = choices.optString(selectedIndex)
            val correct = normalizePersianAnswer(selectedWord) == normalizePersianAnswer(current.optString("word"))
            guesses.put(username, selectedIndex)
            var rank = 0
            var coins = 0
            var trophies = 0
            if (correct) {
                val correctPlayers = current.optJSONArray("correctGuessers") ?: JSONArray().also { current.put("correctGuessers", it) }
                correctPlayers.put(username)
                rank = correctPlayers.length()
                coins = listOf(30, 20, 15, 10).getOrElse(rank - 1) { 5 }
                trophies = listOf(10, 7, 5, 3).getOrElse(rank - 1) { 2 }
                val stats = player(username)
                stats.put("coins", stats.optInt("coins") + coins)
                stats.put("trophies", stats.optInt("trophies") + trophies)
                val awarded = current.optJSONArray("awarded") ?: JSONArray().also { current.put("awarded", it) }
                awarded.put(username)
                current.put("lastGuessReward", JSONObject().put("username", username).put("rank", rank).put("coins", coins).put("trophies", trophies))
            }
            val guesserCount = (0 until players.length()).count { players.optString(it) != current.optString("drawer") }
            if (guesses.length() >= guesserCount) advanceDrawingTurn(current, players)
            save()
            return@synchronized JSONObject().put("success", true).put("correct", correct)
                .put("rank", rank).put("coins", coins).put("trophies", trophies)
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "set_canvas") {
            if (username != current.optString("drawer")) return@synchronized JSONObject().put("error", "only_drawer_can_draw")
            val itemId = action.optString("itemId").take(48)
            if (!itemId.startsWith("drawing_canvas_")) return@synchronized JSONObject().put("error", "invalid_canvas")
            val inventory = player(username).optJSONArray("inventory") ?: JSONArray()
            if ((0 until inventory.length()).none { inventory.optString(it) == itemId }) return@synchronized JSONObject().put("error", "canvas_not_owned")
            current.put("canvasId", itemId)
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "add_stroke") {
            if (username != current.optString("drawer")) return@synchronized JSONObject().put("error", "only_drawer_can_draw")
            val points = action.optJSONArray("points") ?: JSONArray()
            if (points.length() !in 1..80) return@synchronized JSONObject().put("error", "invalid_stroke")
            val strokes = current.optJSONArray("strokes") ?: JSONArray().also { current.put("strokes", it) }
            val requestedColor = action.optString("color", "#FFD45C").uppercase()
            val strokeColor = requestedColor.takeIf { it.matches(Regex("#[0-9A-F]{6}")) } ?: "#FFD45C"
            strokes.put(JSONObject().put("color", strokeColor)
                .put("width", action.optDouble("width", 5.0).coerceIn(1.0, 24.0)).put("points", JSONArray(points.toString())))
            // A monotonic revision prevents delayed polling responses from replacing a newer canvas.
            current.put("strokeRevision", current.optInt("strokeRevision", strokes.length() - 1) + 1)
            while (strokes.length() > 1200) strokes.remove(0)
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "clear_drawing") {
            if (username != current.optString("drawer")) return@synchronized JSONObject().put("error", "only_drawer_can_draw")
            current.put("strokes", JSONArray())
            current.put("strokeRevision", current.optInt("strokeRevision", 0) + 1)
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "report_drawer") {
            val drawer = current.optString("drawer")
            if (drawer.isBlank() || drawer == username) return@synchronized JSONObject().put("error", "invalid_report_target")
            if (current.optBoolean("reported", false)) return@synchronized JSONObject().put("error", "already_reported")
            val report = JSONObject().put("id", UUID.randomUUID().toString()).put("reporter", username).put("target", drawer)
                .put("reason", action.optString("reason", "نقاشی خارج از کلمهٔ تعیین‌شده").take(300))
                .put("gameReport", true).put("reportType", "drawing_cheat").put("matchId", matchId)
                .put("word", current.optString("word")).put("strokes", JSONArray(current.optJSONArray("strokes")?.toString() ?: "[]"))
                .put("createdAt", System.currentTimeMillis()).put("reviewed", false)
            state.getJSONArray("reports").put(report); current.put("reported", true); save()
            return@synchronized JSONObject().put("success", true).put("reportId", report.optString("id"))
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "award_guesser") {
            return@synchronized JSONObject().put("error", "automatic_rewards_only")
        }
        if (game == "نقاشی و حدس" && action.optString("type") == "next_drawer") {
            if (username != current.optString("drawer")) return@synchronized JSONObject().put("error", "only_drawer_can_advance")
            advanceDrawingTurn(current, players)
        }
        if (game == "اسم و فامیل" && action.optString("type") in setOf("submit_round", "finish_round")) {
            if (current.optString("result").isNotEmpty()) return@synchronized JSONObject().put("error", "game_finished")
            val submissions = current.optJSONObject("submissions") ?: JSONObject().also { current.put("submissions", it) }
            if (submissions.has(username)) return@synchronized JSONObject().put("error", "already_submitted")
            val roundSeconds = current.optInt("roundDurationSeconds",60).coerceIn(15,180)
            val roundStartedAt = current.optLong("roundStartedAt",0L)
            if (roundStartedAt <= 0L)
                return@synchronized JSONObject().put("error","round_not_started")
            if (System.currentTimeMillis()-roundStartedAt >= roundSeconds*1000L)
                return@synchronized JSONObject().put("error","round_expired")
            val incoming = action.optJSONObject("answers") ?: JSONObject()
            val fields = mutableListOf<String>()
            val categoryKeys = (state.optJSONObject("nameFamilyCategories") ?: JSONObject()).keys()
            while(categoryKeys.hasNext()) { val field=categoryKeys.next(); if(state.optJSONObject("nameFamilyCategories")?.optJSONObject(field)?.optBoolean("enabled",false)==true) fields.add(field) }
            val answers = JSONObject()
            val verdicts = JSONObject()
            val letter = current.optString("letter")
            val botMessages = current.optJSONArray("botMessages") ?: JSONArray().also { current.put("botMessages", it) }
            for (field in fields) {
                val raw = incoming.optString(field).trim().take(30)
                val value = normalizePersianAnswer(raw)
                val startsCorrectly = value.isBlank() || value.startsWith(normalizePersianAnswer(letter))
                val knownMeaning = value.isBlank() || isKnownNameFamilyAnswer(field, value)
                val accepted = value.isNotBlank() && startsCorrectly && knownMeaning
                answers.put(field, if (accepted) raw else "")
                verdicts.put(field, when {
                    raw.isBlank() -> "empty"
                    !startsCorrectly -> "wrong_letter"
                    !knownMeaning -> "unknown_meaning"
                    else -> "valid"
                })
                if (raw.isNotBlank() && !startsCorrectly)
                    botMessages.put("$username • $field: پاسخ با حرف «$letter» شروع نمی‌شد و خودکار حذف شد.")
                else if (raw.isNotBlank() && !knownMeaning)
                    botMessages.put("$username • $field: معنی پاسخ در واژه‌نامهٔ ربات پیدا نشد؛ امتیاز ندارد.")
            }
            val allValidation = current.optJSONObject("validation") ?: JSONObject().also { current.put("validation", it) }
            allValidation.put(username, verdicts)
            val rawSubmissions = current.optJSONObject("rawSubmissions") ?: JSONObject().also { current.put("rawSubmissions", it) }
            rawSubmissions.put(username, JSONObject(incoming.toString()))
            submissions.put(username, answers)
            if (submissions.length() >= players.length()) completeTimedNameFamilyRound(current, players)
        }
        if (game == "اسم و فامیل" && action.optString("type") == "report_round_answers") {
            if (current.optString("result") != "round_complete") return@synchronized JSONObject().put("error", "game_not_finished")
            val reports = state.getJSONArray("reports")
            val existing = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }
                .firstOrNull { it.optString("matchId") == matchId && it.optString("reportType") == "name_family_round" }
            if (existing != null) return@synchronized JSONObject().put("success", true).put("reportId", existing.optString("id")).put("alreadyReported", true)
            val report = JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("reporter", username)
                .put("gameReport", true)
                .put("reportType", "name_family_round")
                .put("matchId", matchId)
                .put("letter", current.optString("letter"))
                .put("players", JSONArray(players.toString()))
                .put("allAnswers", JSONObject(current.optJSONObject("rawSubmissions")?.toString() ?: "{}"))
                .put("allValidation", JSONObject(current.optJSONObject("validation")?.toString() ?: "{}"))
                .put("createdAt", System.currentTimeMillis())
                .put("reviewed", false)
            reports.put(report)
            match.put("reviewPending", true)
            save()
            return@synchronized JSONObject().put("success", true).put("reportId", report.optString("id"))
        }
        if (game == "اسم و فامیل" && action.optString("type") == "report_answer") {
            val target = cleanName(action.optString("target"))
            val field = action.optString("field").trim().take(24)
            val answer = action.optString("answer").trim().take(80)
            val category = state.optJSONObject("nameFamilyCategories")?.optJSONObject(field)
            val isOwnPlayer = target.equals(username, true) &&
                (0 until players.length()).any { players.optString(it).equals(username, true) }
            val rawAnswer = current.optJSONObject("rawSubmissions")?.optJSONObject(username)?.optString(field).orEmpty()
            if (current.optString("result") != "round_complete" ||
                !isOwnPlayer || category?.optBoolean("enabled", false) != true || answer.isBlank() ||
                normalizePersianAnswer(rawAnswer) != normalizePersianAnswer(answer))
                return@synchronized JSONObject().put("error", "invalid_game_report")
            val reports = state.getJSONArray("reports")
            val duplicate = (0 until reports.length()).mapNotNull { reports.optJSONObject(it) }.any {
                it.optBoolean("gameReport", false) &&
                    it.optString("matchId") == matchId &&
                    it.optString("reporter").equals(username, true) &&
                    it.optString("field") == field
            }
            if (duplicate) return@synchronized JSONObject().put("success", true)
                .put("alreadyReported", true)
            val verdict = current.optJSONObject("validation")?.optJSONObject(username)?.optString(field, "unknown") ?: "unknown"
            val acceptedAnswer = current.optJSONObject("submissions")?.optJSONObject(username)?.optString(field).orEmpty()
            val verdictText = when (verdict) {
                "valid" -> "ربات پاسخ را پذیرفته است"
                "wrong_letter" -> "ربات به‌دلیل حرف نادرست حذف کرده است"
                "unknown_meaning" -> "ربات معنی پاسخ را پیدا نکرده است"
                else -> "تشخیص نامشخص"
            }
            val report = JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("reporter", username)
                .put("target", username)
                .put("reason", "اعتراض به تشخیص ربات اسم‌وفامیل | مسابقه: $matchId | موضوع: $field | پاسخ ارسالی: $answer | تشخیص ربات: $verdictText")
                .put("gameReport", true)
                .put("matchId", matchId)
                .put("field", field)
                .put("answer", answer)
                .put("letter", current.optString("letter"))
                .put("botVerdict", verdict)
                .put("acceptedAnswer", acceptedAnswer)
                .put("originalWinner", current.optString("winner"))
                .put("originalScores", JSONObject(current.optJSONObject("scores")?.toString() ?: "{}"))
                .put("allAnswers", JSONObject(current.optJSONObject("rawSubmissions")?.toString() ?: "{}"))
                .put("acceptedAnswers", JSONObject(current.optJSONObject("submissions")?.toString() ?: "{}"))
                .put("allValidation", JSONObject(current.optJSONObject("validation")?.toString() ?: "{}"))
                .put("createdAt", System.currentTimeMillis())
                .put("reviewed", false)
            reports.put(report)
            save()
            return@synchronized JSONObject().put("success", true).put("reportId", report.optString("id"))
        }
        if (game == "دار کلمات" && action.optString("type") == "guess") {
            val word = current.optString("word")
            if (word.isBlank() || current.optString("result").isNotEmpty())
                return@synchronized JSONObject().put("error", "game_finished")
            val letter = action.optString("letter").trim().take(1)
                .replace("ي", "ی").replace("ى", "ی").replace("ك", "ک")
            if (letter.isBlank()) return@synchronized JSONObject().put("error", "invalid_letter")
            val used = current.optJSONArray("usedLetters") ?: JSONArray().also { current.put("usedLetters", it) }
            for (i in 0 until used.length()) if (used.optString(i) == letter)
                return@synchronized JSONObject().put("error", "letter_used")
            used.put(letter)
            val masked = StringBuilder(current.optString("masked"))
            var found = false
            for (i in word.indices) if (word.substring(i, i + 1) == letter) { masked.setCharAt(i, word[i]); found = true }
            current.put("masked", masked.toString())
            if (!found) current.put("attemptsLeft", (current.optInt("attemptsLeft", 6) - 1).coerceAtLeast(0))
            if (!masked.contains("□")) current.put("result", "won").put("winner", username)
            else if (current.optInt("attemptsLeft", 6) <= 0) current.put("result", "lost")
        }
        if (game == "دوز" && action.optString("type") == "move") {
            val board = current.optJSONArray("board") ?: JSONArray()
            val index = action.optInt("index", -1)
            val turn = current.optString("turn", "X")
            if (index !in 0..8 || board.optString(index).isNotEmpty() || current.optString("result").isNotEmpty())
                return@synchronized JSONObject().put("error", "invalid_move")
            if (username != players.optString(if (turn == "X") 0 else 1))
                return@synchronized JSONObject().put("error", "not_your_turn")
            board.put(index, turn)
            val lines = listOf(listOf(0,1,2),listOf(3,4,5),listOf(6,7,8),listOf(0,3,6),listOf(1,4,7),listOf(2,5,8),listOf(0,4,8),listOf(2,4,6))
            val won = lines.any { line -> line.all { board.optString(it) == turn } }
            if (won) current.put("result", turn) else if ((0 until 9).all { board.optString(it).isNotEmpty() }) current.put("result", "draw")
            else current.put("turn", if (turn == "X") "O" else "X")
        }
        else if (game == "چهار در یک خط" && action.optString("type") == "drop") {
            val board = current.optJSONArray("board") ?: JSONArray()
            val column = action.optInt("column", -1)
            val turn = current.optString("turn", "X")
            if (column !in 0..6 || current.optString("result").isNotEmpty())
                return@synchronized JSONObject().put("error", "invalid_move")
            if (username != players.optString(if (turn == "X") 0 else 1))
                return@synchronized JSONObject().put("error", "not_your_turn")
            var target = -1
            for (row in 5 downTo 0) if (board.optString(row * 7 + column).isEmpty()) { target = row * 7 + column; break }
            if (target < 0) return@synchronized JSONObject().put("error", "column_full")
            board.put(target, turn)
            fun hasFour(startRow: Int, startCol: Int, dr: Int, dc: Int): Boolean {
                return (0..3).all { step ->
                    val r = startRow + dr * step
                    val col = startCol + dc * step
                    r in 0..5 && col in 0..6 && board.optString(r * 7 + col) == turn
                }
            }
            var won = false
            for (r in 0..5) for (col in 0..6) {
                if (hasFour(r,col,0,1) || hasFour(r,col,1,0) || hasFour(r,col,1,1) || hasFour(r,col,1,-1)) won = true
            }
            if (won) current.put("result", turn)
            else if ((0 until 42).all { board.optString(it).isNotEmpty() }) current.put("result", "draw")
            else current.put("turn", if (turn == "X") "O" else "X")
        }
        val events = current.optJSONArray("events") ?: JSONArray().also { current.put("events", it) }
        events.put(JSONObject().put("player", username).put("action", JSONObject(action.toString())).put("at", System.currentTimeMillis()))
        while (events.length() > 100) events.remove(0)
        current.put("updatedAt", System.currentTimeMillis())
        match.put("gameState", current)
        save()
        val response = JSONObject(current.toString()).put("success", true)
        if (game == "دار کلمات") response.remove("word")
        if (game == "نقاشی و حدس") {
            if (username != current.optString("drawer")) response.remove("word")
            val privateGuesses = response.optJSONObject("guesses") ?: JSONObject()
            response.put("myGuess", privateGuesses.optString(username, ""))
            response.remove("guesses")
        }
        if (game == "اونو") {
            val allHands = response.optJSONObject("hands") ?: JSONObject()
            val own = allHands.optJSONArray(username) ?: JSONArray()
            val counts = JSONObject()
            for (i in 0 until players.length()) counts.put(players.optString(i), allHands.optJSONArray(players.optString(i))?.length() ?: 0)
            response.put("hand", own)
            response.put("handCounts", counts)
            response.remove("hands")
            response.remove("drawPile")
            response.remove("discardPile")
        }
        response
    }

    fun finishGame(matchIdInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        val matchId = matchIdInput.take(80)
        val username = cleanName(usernameInput)
        val match = state.getJSONObject("publicMatches").optJSONObject(matchId)
            ?: return@synchronized JSONObject().put("error", "match_not_found")
        val players = match.optJSONArray("players") ?: JSONArray()
        var member = false
        for (i in 0 until players.length()) if (players.optString(i) == username) member = true
        if (!member) return@synchronized JSONObject().put("error", "not_match_player")
        if (match.optBoolean("settled")) return@synchronized JSONObject().put("success", true).put("alreadySettled", true)
        val gameState = match.optJSONObject("gameState") ?: return@synchronized JSONObject().put("error", "game_not_finished")
        val result = gameState.optString("result")
        if (result.isBlank()) return@synchronized JSONObject().put("error", "game_not_finished")
        val winner = when (result) {
            "X" -> players.optString(0)
            "O" -> players.optString(1)
            "won", "round_complete", "forfeit" -> gameState.optString("winner")
            else -> ""
        }
        if (match.optString("game") == "اسم و فامیل") {
            if (match.optBoolean("reviewPending")) return@synchronized JSONObject().put("error", "review_pending")
            val rawAll = gameState.optJSONObject("rawSubmissions") ?: JSONObject()
            val validationAll = gameState.optJSONObject("validation") ?: JSONObject()
            val correctCounts = JSONObject()
            val coinRewards = JSONObject()
            val updatedProfiles = JSONArray()
            val allPlayers = match.optJSONArray("players") ?: JSONArray()
            val finalWinner = gameState.optString("winner").takeIf { candidate ->
                candidate.isNotBlank() && (0 until allPlayers.length()).any { allPlayers.optString(it) == candidate }
            } ?: ""
            for (i in 0 until allPlayers.length()) {
                val playerName = allPlayers.optString(i)
                val raw = rawAll.optJSONObject(playerName) ?: JSONObject()
                val verdicts = validationAll.optJSONObject(playerName) ?: JSONObject()
                var correct = 0
                val fields = raw.keys()
                while (fields.hasNext()) {
                    val field = fields.next()
                    if (raw.optString(field).isNotBlank() && verdicts.optString(field) == "valid") correct++
                }
                correctCounts.put(playerName, correct)
                val bots = match.optJSONArray("botPlayers") ?: JSONArray()
                if ((0 until bots.length()).any { bots.optString(it) == playerName }) continue
                val isWinner = finalWinner.isNotBlank() && playerName == finalWinner
                val reward = correct * 2 + if (isWinner) 5 else 0
                val account = player(playerName)
                account.put("coins", account.optInt("coins") + reward)
                account.put("xp", account.optInt("xp") + correct * 2)
                account.put("level", account.optInt("xp") / 100 + 1)
                coinRewards.put(playerName, reward)
                updatedProfiles.put(JSONObject(account.toString()))
            }
            match.put("settled", true).put("winner", finalWinner).put("finishedAt", System.currentTimeMillis())
                .put("lastActivityAt", System.currentTimeMillis())
            gameState.put("winner", finalWinner).put("coinRewards", coinRewards)
            save()
            return@synchronized JSONObject().put("success", true).put("winner", finalWinner).put("correctCounts", correctCounts)
                .put("coinRewards", coinRewards).put("profiles", updatedProfiles)
        }
        val config = state.getJSONObject("gameConfig")
        val updated = JSONArray()
        val botNames = match.optJSONArray("botPlayers") ?: JSONArray()
        for (i in 0 until players.length()) {
            val playerName = players.optString(i)
            if ((0 until botNames.length()).any { botNames.optString(it) == playerName }) continue
            val p = player(playerName)
            val won = winner.isNotBlank() && playerName == winner
            if (match.optString("game") == "نبرد موجودات") {
                val eventProfile = creatureProfile(playerName)
                val event = state.getJSONObject("creatureEvent")
                val reward = if (won) event.optInt("winReward", 30) else event.optInt("lossReward", 8)
                eventProfile.put("currency", eventProfile.optInt("currency") + reward)
            }
            if (won) {
                p.put("wins", p.optInt("wins") + 1)
                p.put("coins", p.optInt("coins") + config.optInt("winCoins", 10))
                p.put("xp", p.optInt("xp") + config.optInt("winXp", 25))
                p.put("trophies", (p.optInt("trophies") + config.optInt("winTrophies", 3)).coerceAtLeast(0))
            } else if (winner.isNotBlank()) {
                p.put("losses", p.optInt("losses") + 1)
                p.put("xp", p.optInt("xp") + config.optInt("lossXp", 5))
                p.put("trophies", (p.optInt("trophies") - config.optInt("lossTrophies", 1)).coerceAtLeast(0))
            }
            p.put("level", (p.optInt("xp") / 100) + 1)
            updated.put(JSONObject(p.toString()))
        }
        match.put("settled", true).put("winner", winner).put("finishedAt", System.currentTimeMillis())
            .put("lastActivityAt", System.currentTimeMillis())
        save()
        JSONObject().put("success", true).put("winner", winner).put("draw", winner.isBlank()).put("profiles", updated)
    }

    private fun runCreatureBot(match: JSONObject, current: JSONObject, players: JSONArray, now: Long) {
        val bots = match.optJSONArray("botPlayers") ?: return
        if (bots.length() == 0 || current.optString("result").isNotBlank()) return
        val botName = bots.optString(0)
        if ((0 until players.length()).none { players.optString(it) == botName }) return
        val difficulty = match.optString("botDifficulty", state.getJSONObject("creatureEvent").optString("botDifficulty", "normal"))
        val interval = when (difficulty) { "easy" -> 5200L; "hard" -> 1500L; else -> 3000L }
        if (now - current.optLong("botLastActionAt", current.optLong("startedAt", now)) < interval) return
        val event = state.getJSONObject("creatureEvent")
        val energy = current.optJSONObject("energy") ?: return
        val available = energy.optInt(botName, event.optInt("energyMax", 10))
        val options = listOf(
            Triple("guardian", event.optInt("guardianCost", 3), 1),
            Triple("archer", event.optInt("archerCost", 4), 2),
            Triple("golem", event.optInt("golemCost", 6), 3),
            Triple("spark", event.optInt("sparkCost", 2), 0),
            Triple("assassin", event.optInt("assassinCost", 3), 2),
            Triple("bomber", event.optInt("bomberCost", 5), 3)
        ).filter { it.second <= available }
        if (options.isEmpty()) return
        val units = current.optJSONArray("units") ?: JSONArray().also { current.put("units", it) }
        if (units.length() >= event.optInt("unitCap", 8) * 2) return
        val humanName = (0 until players.length()).map { players.optString(it) }.firstOrNull { it != botName } ?: return
        val humanUnits = (0 until units.length()).mapNotNull { units.optJSONObject(it) }.filter { it.optString("owner") == humanName }
        val lane = if (difficulty == "hard" && humanUnits.isNotEmpty()) {
            (0..1).minByOrNull { candidate -> humanUnits.count { it.optInt("lane") == candidate } } ?: Random.nextInt(0, 2)
        } else Random.nextInt(0, 2)
        val chosen = when (difficulty) {
            "easy" -> options.filter { it.first in setOf("spark", "guardian", "assassin") }.randomOrNull() ?: options.first()
            "hard" -> options.maxByOrNull { it.third * 10 + if (it.first == "bomber" && humanUnits.any { u -> u.optInt("lane") == lane }) 8 else 0 } ?: options.first()
            else -> options.random()
        }
        val level = when (difficulty) { "easy" -> 1; "hard" -> 4; else -> 2 }
        val hp = when (chosen.first) {
            "guardian" -> event.optInt("guardianHp", 150)
            "archer" -> event.optInt("archerHp", 82)
            "golem" -> event.optInt("golemHp", 310)
            "spark" -> event.optInt("sparkHp", 48)
            "assassin" -> event.optInt("assassinHp", 65)
            else -> event.optInt("bomberHp", 70)
        }
        val damage = when (chosen.first) {
            "guardian" -> event.optInt("guardianDamage", 28)
            "archer" -> event.optInt("archerDamage", 36)
            "golem" -> event.optInt("golemDamage", 62)
            "spark" -> event.optInt("sparkDamage", 55)
            "assassin" -> event.optInt("assassinDamage", 80)
            else -> event.optInt("bomberDamage", 110)
        }
        units.put(JSONObject().put("owner", botName).put("lane", lane).put("side", if (players.optString(0) == botName) 0 else 1)
            .put("unit", chosen.first).put("level", level).put("position", 0.0)
            .put("hp", (hp * (1.0 + (level - 1) * 0.12)).toInt())
            .put("damage", (damage * (1.0 + (level - 1) * 0.10)).toInt())
            .put("nextMoveAt", now + 1800L))
        energy.put(botName, available - chosen.second)
        current.put("energy", energy).put("units", units).put("botLastActionAt", now)
    }

    private fun tickCreatureBattle(current: JSONObject, players: JSONArray, now: Long) {
        val event = state.getJSONObject("creatureEvent")
        val energy = current.optJSONObject("energy") ?: JSONObject()
        val maxEnergy = event.optInt("energyMax", 10)
        val regenMs = event.optInt("energyRegenSeconds", 3).coerceAtLeast(1) * 1000L
        val lastTick = current.optLong("lastTick", now)
        val regen = ((now - lastTick) / regenMs).toInt().coerceAtLeast(0)
        if (regen > 0) {
            for (i in 0 until players.length()) {
                val name = players.optString(i)
                energy.put(name, (energy.optInt(name, maxEnergy) + regen).coerceAtMost(maxEnergy))
            }
            current.put("lastTick", lastTick + regen * regenMs)
        }
        val units = current.optJSONArray("units") ?: JSONArray()
        val towers = current.optJSONObject("towers") ?: JSONObject()
        for (i in units.length() - 1 downTo 0) {
            val unit = units.optJSONObject(i) ?: continue
            if (unit.optInt("hp") <= 0) { units.remove(i); continue }
            if (now < unit.optLong("nextMoveAt", now)) continue
            val side = unit.optInt("side", 0)
            val lane = unit.optInt("lane", 0)
            val owner = unit.optString("owner")
            val enemy = players.optString(if (side == 0) 1 else 0)
            // Positions are measured from each unit's own base. Convert them to
            // one shared lane coordinate so opposing units actually meet in the middle.
            val worldPosition = if (side == 0) unit.optDouble("position") else 6.0 - unit.optDouble("position")
            val enemyIndex = (0 until units.length()).firstOrNull { j ->
                if (j == i) false else {
                    val other = units.optJSONObject(j) ?: JSONObject()
                    val otherSide = other.optInt("side", 0)
                    val otherWorldPosition = if (otherSide == 0) other.optDouble("position") else 6.0 - other.optDouble("position")
                    other.optString("owner") == enemy && other.optInt("lane") == lane &&
                        kotlin.math.abs(otherWorldPosition - worldPosition) <= 1.1
                }
            }
            if (enemyIndex != null) {
                val enemyUnit = units.optJSONObject(enemyIndex) ?: JSONObject()
                val dealt = unit.optInt("damage")
                val retaliation = enemyUnit.optInt("damage")
                val enemyHp = (enemyUnit.optInt("hp") - dealt).coerceAtLeast(0)
                val ownHp = (unit.optInt("hp") - retaliation).coerceAtLeast(0)
                enemyUnit.put("hp", enemyHp)
                unit.put("hp", ownHp)
                current.put("combatEvent", JSONObject()
                    .put("id", UUID.randomUUID().toString()).put("kind", "unit_hit")
                    .put("attackerId", unit.optString("id")).put("targetId", enemyUnit.optString("id"))
                    .put("lane", lane).put("damage", dealt).put("at", now))
                if (ownHp <= 0) units.remove(i)
                else unit.put("nextMoveAt", now + 1800L)
            } else {
                val nextPosition = unit.optDouble("position") + 0.65
                if (nextPosition >= 6.0) {
                    val laneTowerKey = "${enemy}_lane$lane"
                    val laneHp = (towers.optInt(laneTowerKey, event.optInt("towerHealth", 900)) - unit.optInt("damage")).coerceAtLeast(0)
                    towers.put(laneTowerKey, laneHp)
                    current.put("combatEvent", JSONObject()
                        .put("id", UUID.randomUUID().toString()).put("kind", if (laneHp == 0) "tower_destroyed" else "tower_hit")
                        .put("attackerId", unit.optString("id")).put("owner", owner)
                        .put("target", laneTowerKey).put("lane", lane).put("damage", unit.optInt("damage"))
                        .put("remainingHp", laneHp).put("at", now))
                    val lane0Down = towers.optInt("${enemy}_lane0", event.optInt("towerHealth", 900)) <= 0
                    val lane1Down = towers.optInt("${enemy}_lane1", event.optInt("towerHealth", 900)) <= 0
                    towers.put(enemy, towers.optInt("${enemy}_lane0", 0) + towers.optInt("${enemy}_lane1", 0))
                    units.remove(i)
                    if (lane0Down && lane1Down) current.put("result", "won").put("winner", owner)
                } else unit.put("position", nextPosition).put("nextMoveAt", now + 1800L)
            }
        }
        current.put("energy", energy).put("units", units).put("towers", towers)
        if (current.optString("result").isBlank() &&
            now - current.optLong("startedAt", now) >= event.optInt("matchDurationSeconds", 180) * 1000L) {
            val first = players.optString(0)
            val second = players.optString(1)
            val firstHp = towers.optInt("${first}_lane0",0) + towers.optInt("${first}_lane1",0)
            val secondHp = towers.optInt("${second}_lane0",0) + towers.optInt("${second}_lane1",0)
            val winner = if (firstHp == secondHp) "" else if (firstHp > secondHp) first else second
            current.put("result", if (winner.isBlank()) "draw" else "won").put("winner", winner)
        }
    }

    private fun isClanMember(clan: JSONObject, username: String): Boolean {
        val members = clan.optJSONArray("members") ?: JSONArray()
        for (i in 0 until members.length()) if (members.optString(i) == username) return true
        return false
    }

    fun createClan(nameInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("clansEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val name = nameInput.trim().take(24)
        if (name.length < 3) return@synchronized JSONObject().put("error", "clan_name_invalid")
        val clans = state.getJSONObject("clans")
        val keys = clans.keys()
        while (keys.hasNext()) {
            val existing = clans.optJSONObject(keys.next()) ?: continue
            if (existing.optString("name").equals(name, true)) return@synchronized JSONObject().put("error", "clan_name_taken")
        }
        var code: String
        do { code = Random.nextInt(100000, 1000000).toString() } while (clans.has(code))
        val username = cleanName(usernameInput)
        val clan = JSONObject().put("id", code).put("name", name)
            .put("owner", username).put("members", JSONArray().put(username))
            .put("createdAt", System.currentTimeMillis())
        clans.put(code, clan); save()
        JSONObject(clan.toString()).put("inviteCode", code)
    }

    fun listClans(usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        val result = JSONArray()
        val clans = state.getJSONObject("clans")
        val keys = clans.keys()
        while (keys.hasNext()) {
            val clan = clans.optJSONObject(keys.next()) ?: continue
            if (isClanMember(clan, username)) result.put(JSONObject(clan.toString()))
        }
        JSONObject().put("clans", result)
    }

    fun joinClan(codeInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("clansEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val code = codeInput.filter(Char::isDigit).take(6)
        val clans = state.getJSONObject("clans")
        val clan = clans.optJSONObject(code) ?: return@synchronized JSONObject().put("error", "clan_not_found")
        val username = cleanName(usernameInput)
        val members = clan.optJSONArray("members") ?: JSONArray().also { clan.put("members", it) }
        if (!isClanMember(clan, username)) {
            if (members.length() >= 100) return@synchronized JSONObject().put("error", "clan_full")
            members.put(username); save()
        }
        JSONObject(clan.toString())
    }

    fun clanMessages(clanId: String, usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        val clan = state.getJSONObject("clans").optJSONObject(clanId)
            ?: return@synchronized JSONObject().put("error", "clan_not_found")
        if (!isClanMember(clan, username)) return@synchronized JSONObject().put("error", "not_clan_member")
        val result = JSONArray(); val all = state.getJSONArray("socialMessages")
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("type") == "clan" && item.optString("clanId") == clanId) result.put(JSONObject(item.toString()))
        }
        JSONObject().put("messages", result)
    }

    fun sendClanMessage(clanId: String, usernameInput: String, textInput: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("chatEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val username = cleanName(usernameInput); val text = textInput.trim().take(1000)
        if (text.isBlank()) return@synchronized JSONObject().put("error", "message_empty")
        val clan = state.getJSONObject("clans").optJSONObject(clanId)
            ?: return@synchronized JSONObject().put("error", "clan_not_found")
        if (!isClanMember(clan, username)) return@synchronized JSONObject().put("error", "not_clan_member")
        val message = JSONObject().put("id", UUID.randomUUID().toString()).put("type", "clan")
            .put("clanId", clanId).put("sender", username).put("text", text).put("createdAt", System.currentTimeMillis())
        state.getJSONArray("socialMessages").put(message); save()
        JSONObject(message.toString())
    }

    fun sendDirectMessage(fromInput: String, toInput: String, textInput: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("chatEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val from = cleanName(fromInput); val to = cleanName(toInput.removePrefix("@")); val text = textInput.trim().take(1000)
        if (from.equals(to, true)) return@synchronized JSONObject().put("error", "cannot_message_self")
        if (text.isBlank()) return@synchronized JSONObject().put("error", "message_empty")
        val accounts = state.getJSONObject("accounts")
        if (!accounts.has(accountKey(to)) && !to.equals("support_official", true)) return@synchronized JSONObject().put("error", "user_not_found")
        val message = JSONObject().put("id", UUID.randomUUID().toString()).put("type", "direct")
            .put("sender", from).put("recipient", to).put("text", text).put("createdAt", System.currentTimeMillis())
        state.getJSONArray("socialMessages").put(message); save()
        JSONObject(message.toString())
    }

    fun directThreads(usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput); val latest = LinkedHashMap<String, JSONObject>()
        val all = state.getJSONArray("socialMessages")
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("type") != "direct") continue
            val sender = item.optString("sender"); val recipient = item.optString("recipient")
            if (!sender.equals(username, true) && !recipient.equals(username, true)) continue
            val other = if (sender.equals(username, true)) recipient else sender
            val previous = latest[other]
            if (previous == null || item.optLong("createdAt") > previous.optLong("createdAt")) latest[other] = item
        }
        val result = JSONArray()
        latest.entries.sortedByDescending { it.value.optLong("createdAt") }.forEach { (other, item) ->
            result.put(JSONObject().put("username", other).put("lastMessage", item.optString("text")).put("createdAt", item.optLong("createdAt")))
        }
        JSONObject().put("threads", result)
    }

    fun directMessages(usernameInput: String, otherInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput); val other = cleanName(otherInput.removePrefix("@"))
        val result = JSONArray(); val all = state.getJSONArray("socialMessages")
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("type") != "direct") continue
            val sender = item.optString("sender"); val recipient = item.optString("recipient")
            if ((sender.equals(username, true) && recipient.equals(other, true)) ||
                (sender.equals(other, true) && recipient.equals(username, true))) result.put(JSONObject(item.toString()))
        }
        JSONObject().put("messages", result)
    }


    private fun replaceExactUsername(value: Any?, oldName: String, newName: String): Any? {
        return when (value) {
            is String -> if (value.equals(oldName, true)) newName else value
            is JSONObject -> {
                val out = JSONObject()
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val nextKey = if (key.equals(oldName, true)) newName else key
                    out.put(nextKey, replaceExactUsername(value.opt(key), oldName, newName))
                }
                out
            }
            is JSONArray -> {
                val out = JSONArray()
                for (i in 0 until value.length()) out.put(replaceExactUsername(value.opt(i), oldName, newName))
                out
            }
            else -> value
        }
    }

    fun updateProfile(token: String, displayNameInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        val oldName = sessions[tokenDigest(token)] ?: return@synchronized JSONObject().put("error", "unauthorized")
        val display = displayNameInput.trim().take(30)
        val nextName = usernameInput.trim()
        if (display.length < 2) return@synchronized JSONObject().put("error", "display_name_invalid")
        if (!nextName.matches(Regex("[A-Za-z0-9_]{3,20}"))) return@synchronized JSONObject().put("error", "username_invalid")
        val oldKey = accountKey(oldName)
        val nextKey = accountKey(nextName)
        val accounts = state.getJSONObject("accounts")
        if (nextKey != oldKey && accounts.has(nextKey)) return@synchronized JSONObject().put("error", "username_taken")
        val account = accounts.optJSONObject(oldKey) ?: return@synchronized JSONObject().put("error", "account_not_found")
        val players = state.getJSONObject("players")
        val playerData = players.optJSONObject(oldName) ?: player(oldName)
        if (nextKey != oldKey) {
            accounts.remove(oldKey)
            account.put("username", nextName)
            accounts.put(nextKey, account)
            players.remove(oldName)
            playerData.put("username", nextName)
            players.put(nextName, playerData)
            val sessionKeys = sessions.keys.toList()
            sessionKeys.forEach { digest ->
                if (sessions[digest].equals(oldName, true)) {
                    sessions[digest] = nextName
                    state.getJSONObject("sessions").put(digest, nextName)
                }
            }
            val presence = state.optJSONObject("presence") ?: JSONObject()
            val lastSeen = presence.optLong(oldName, 0L)
            presence.remove(oldName)
            if (lastSeen > 0L) presence.put(nextName, lastSeen)
            state.put("presence", presence)
            listOf("rooms", "publicQueues", "publicMatches", "clans", "socialMessages", "groups", "codes").forEach { key ->
                val data = state.opt(key)
                if (data != null) state.put(key, replaceExactUsername(data, oldName, nextName))
            }
        }
        account.put("displayName", display)
        playerData.put("displayName", display).put("username", nextName)
        save()
        JSONObject(playerData.toString()).put("success", true).put("username", nextName).put("displayName", display)
    }

    fun searchUser(usernameInput: String): JSONObject = synchronized(lock) {
        val query = usernameInput.trim().removePrefix("@")
        if (query.equals("support_official", true)) return@synchronized JSONObject().put("username", "support_official").put("displayName", "پشتیبانی رسمی").put("verified", true).put("supportOfficial", true)
        val account = state.getJSONObject("accounts").optJSONObject(accountKey(query))
            ?: return@synchronized JSONObject().put("error", "user_not_found")
        val name = account.optString("username")
        val p = state.getJSONObject("players").optJSONObject(name) ?: JSONObject()
        JSONObject().put("username", name).put("displayName", account.optString("displayName"))
            .put("verified", account.optBoolean("verified", false)).put("profile", JSONObject(p.toString()))
    }

    fun createGroup(usernameInput: String, nameInput: String, isPublic: Boolean): JSONObject = synchronized(lock) {
        if (!featureEnabled("chatEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error", "feature_disabled")
        val name = nameInput.trim().take(32)
        if (name.length < 3) return@synchronized JSONObject().put("error", "group_name_invalid")
        val groups = state.getJSONObject("groups")
        var code: String
        do { code = Random.nextInt(100000, 1000000).toString() } while (groups.has(code))
        val username = cleanName(usernameInput)
        val group = JSONObject().put("code", code).put("name", name).put("public", isPublic)
            .put("owner", username).put("members", JSONArray().put(username))
            .put("requests", JSONArray()).put("createdAt", System.currentTimeMillis())
        groups.put(code, group); save()
        JSONObject(group.toString()).put("memberCount", 1)
    }

    fun joinGroup(codeInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        if (!featureEnabled("chatEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error", "feature_disabled")
        val code = codeInput.filter(Char::isDigit).take(6)
        val group = state.getJSONObject("groups").optJSONObject(code) ?: return@synchronized JSONObject().put("error", "group_not_found")
        val username = cleanName(usernameInput)
        val members = group.optJSONArray("members") ?: JSONArray().also { group.put("members", it) }
        if ((0 until members.length()).any { members.optString(it).equals(username, true) })
            return@synchronized JSONObject().put("success", true).put("joined", true).put("group", JSONObject(group.toString()))
        if (group.optBoolean("public")) {
            if (members.length() >= 500) return@synchronized JSONObject().put("error", "group_full")
            members.put(username); save()
            JSONObject().put("success", true).put("joined", true).put("group", JSONObject(group.toString()))
        } else {
            val requests = group.optJSONArray("requests") ?: JSONArray().also { group.put("requests", it) }
            if (!(0 until requests.length()).any { requests.optString(it).equals(username, true) }) requests.put(username)
            save()
            JSONObject().put("success", true).put("joined", false).put("requestPending", true)
        }
    }

    fun listGroups(usernameInput: String): JSONObject = synchronized(lock) {
        val username = cleanName(usernameInput)
        val result = JSONArray()
        val groups = state.getJSONObject("groups")
        val keys = groups.keys()
        while (keys.hasNext()) {
            val group = groups.optJSONObject(keys.next()) ?: continue
            val members = group.optJSONArray("members") ?: JSONArray()
            if ((0 until members.length()).any { members.optString(it).equals(username, true) }) {
                result.put(JSONObject().put("code", group.optString("code")).put("name", group.optString("name"))
                    .put("public", group.optBoolean("public")).put("owner", group.optString("owner"))
                    .put("memberCount", members.length()))
            }
        }
        JSONObject().put("groups", result)
    }

    fun groupInfo(codeInput: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val group = state.getJSONObject("groups").optJSONObject(code) ?: return@synchronized JSONObject().put("error", "group_not_found")
        JSONObject().put("code", code).put("name", group.optString("name")).put("public", group.optBoolean("public"))
            .put("memberCount", group.optJSONArray("members")?.length() ?: 0)
    }

    fun groupRequests(codeInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        val group = state.getJSONObject("groups").optJSONObject(codeInput.filter(Char::isDigit).take(6))
            ?: return@synchronized JSONObject().put("error", "group_not_found")
        if (!group.optString("owner").equals(cleanName(usernameInput), true)) return@synchronized JSONObject().put("error", "not_group_owner")
        JSONObject().put("requests", JSONArray(group.optJSONArray("requests")?.toString() ?: "[]"))
    }

    fun decideGroupRequest(codeInput: String, usernameInput: String, requestedUser: String, accept: Boolean): JSONObject = synchronized(lock) {
        val group = state.getJSONObject("groups").optJSONObject(codeInput.filter(Char::isDigit).take(6))
            ?: return@synchronized JSONObject().put("error", "group_not_found")
        if (!group.optString("owner").equals(cleanName(usernameInput), true)) return@synchronized JSONObject().put("error", "not_group_owner")
        val requests = group.optJSONArray("requests") ?: JSONArray()
        val members = group.optJSONArray("members") ?: JSONArray().also { group.put("members", it) }
        val target = requestedUser.trim()
        var found = false
        val remaining = JSONArray()
        for (i in 0 until requests.length()) {
            val value = requests.optString(i)
            if (value.equals(target, true)) found = true else remaining.put(value)
        }
        if (!found) return@synchronized JSONObject().put("error", "request_not_found")
        group.put("requests", remaining)
        if (accept && !(0 until members.length()).any { members.optString(it).equals(target, true) }) members.put(target)
        save()
        JSONObject().put("success", true).put("accepted", accept)
    }

    fun groupMessages(codeInput: String, usernameInput: String): JSONObject = synchronized(lock) {
        val code = codeInput.filter(Char::isDigit).take(6)
        val group = state.getJSONObject("groups").optJSONObject(code) ?: return@synchronized JSONObject().put("error", "group_not_found")
        val username = cleanName(usernameInput)
        val members = group.optJSONArray("members") ?: JSONArray()
        if (!(0 until members.length()).any { members.optString(it).equals(username, true) }) return@synchronized JSONObject().put("error", "not_group_member")
        val result = JSONArray()
        val all = state.getJSONArray("socialMessages")
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("type") == "group" && item.optString("groupCode") == code) result.put(JSONObject(item.toString()))
        }
        JSONObject().put("messages", result)
    }

    fun sendGroupMessage(codeInput: String, usernameInput: String, textInput: String): JSONObject = synchronized(lock) {
        if (!featureEnabled("chatEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error", "feature_disabled")
        val code = codeInput.filter(Char::isDigit).take(6)
        val group = state.getJSONObject("groups").optJSONObject(code) ?: return@synchronized JSONObject().put("error", "group_not_found")
        val username = cleanName(usernameInput)
        val members = group.optJSONArray("members") ?: JSONArray()
        if (!(0 until members.length()).any { members.optString(it).equals(username, true) }) return@synchronized JSONObject().put("error", "not_group_member")
        val messageText = textInput.trim().take(1000)
        if (messageText.isBlank()) return@synchronized JSONObject().put("error", "message_empty")
        val message = JSONObject().put("id", UUID.randomUUID().toString()).put("type", "group")
            .put("groupCode", code).put("sender", username).put("text", messageText).put("createdAt", System.currentTimeMillis())
        state.getJSONArray("socialMessages").put(message); save()
        JSONObject(message.toString())
    }

    fun adminSupportInbox(key: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val result = JSONArray()
        val messages = state.getJSONArray("socialMessages")
        for (i in 0 until messages.length()) {
            val item = messages.optJSONObject(i) ?: continue
            if (item.optString("type") == "direct" && item.optString("recipient").equals("support_official", true))
                result.put(JSONObject(item.toString()))
        }
        JSONObject().put("messages", result)
    }

    fun adminSendOfficialSupportMessage(key: String, recipientInput: String, textInput: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        if (!featureEnabled("chatEnabled")) return@synchronized JSONObject().put("error", "feature_disabled")
        val text = textInput.trim().take(1000)
        if (text.isBlank()) return@synchronized JSONObject().put("error", "message_empty")
        val accounts = state.getJSONObject("accounts")
        val requested = recipientInput.trim().removePrefix("@")
        val targets = if (requested == "*" || requested.equals("all", true)) {
            val out = ArrayList<String>(); val keys = accounts.keys()
            while (keys.hasNext()) out.add(accounts.optJSONObject(keys.next())?.optString("username").orEmpty())
            out
        } else {
            val account = accounts.optJSONObject(accountKey(requested))
                ?: return@synchronized JSONObject().put("error", "user_not_found")
            listOf(account.optString("username"))
        }
        val messages = state.getJSONArray("socialMessages")
        targets.filter { it.isNotBlank() }.forEach { target ->
            messages.put(JSONObject().put("id", UUID.randomUUID().toString()).put("type", "direct")
                .put("sender", "support_official").put("senderDisplayName", "پشتیبانی رسمی")
                .put("senderVerified", true).put("recipient", target).put("text", text)
                .put("createdAt", System.currentTimeMillis()))
        }
        save()
        JSONObject().put("success", true).put("sentCount", targets.size).put("broadcast", requested == "*" || requested.equals("all", true))
    }

    fun matchResult(name: String, won: Boolean, isPrivate: Boolean): JSONObject = synchronized(lock) {
        val p=player(name)
        if(!isPrivate) {
            updateDailyMissionProgress(name, won)
            val config=state.getJSONObject("gameConfig")
            if(won) {
                p.put("wins",p.optInt("wins")+1)
                    .put("coins",p.optInt("coins")+config.optInt("winCoins",10))
                    .put("gems",p.optInt("gems")+config.optInt("winGems",0))
                    .put("trophies",p.optInt("trophies")+config.optInt("winTrophies",3))
                    .put("xp",p.optInt("xp")+config.optInt("winXp",25))
            } else {
                p.put("losses",p.optInt("losses")+1)
                    .put("coins",(p.optInt("coins")-config.optInt("lossCoins",0)).coerceAtLeast(0))
                    .put("gems",(p.optInt("gems")-config.optInt("lossGems",0)).coerceAtLeast(0))
                    .put("trophies",(p.optInt("trophies")-config.optInt("lossTrophies",1)).coerceAtLeast(0))
                    .put("xp",p.optInt("xp")+config.optInt("lossXp",5))
            }
            val coinDelta = if (won) config.optInt("winCoins",10) else -config.optInt("lossCoins",0)
            val gemDelta = if (won) config.optInt("winGems",0) else -config.optInt("lossGems",0)
            if (coinDelta != 0) recordWalletEvent(name, "coins", coinDelta, "match_result", if (won) "پاداش پیروزی مسابقه" else "کسر سکه بابت نتیجه مسابقه")
            if (gemDelta != 0) recordWalletEvent(name, "gems", gemDelta, "match_result", "تغییر جم بابت نتیجه مسابقه")
            p.put("level",1+p.optInt("xp")/100); save()
        }
        JSONObject(p.toString()).put("privateMatch",isPrivate)
    }
    fun redeem(name: String, codeInput: String): JSONObject = synchronized(lock) {
        if(!featureEnabled("rewardsEnabled") || featureEnabled("maintenanceMode")) return@synchronized JSONObject().put("error","feature_disabled")
        val code=codeInput.trim().uppercase(); val codes=state.getJSONObject("codes")
        if(!codes.has(code)) return@synchronized JSONObject().put("error","invalid_code")
        val reward=codes.getJSONObject(code)
        val now=System.currentTimeMillis()
        val blockedUntil=reward.optLong("blockedUntil",0L)
        if(blockedUntil>now) return@synchronized JSONObject().put("error","temporarily_blocked").put("blockedUntil",blockedUntil)
        if(blockedUntil>0L && blockedUntil<=now) { reward.remove("blockedUntil"); reward.put("active",true); save() }
        if(!reward.optBoolean("active",true)) return@synchronized JSONObject().put("error","inactive_code")
        val used=reward.optJSONArray("usedBy") ?: JSONArray().also { reward.put("usedBy",it) }
        val username=cleanName(name)
        val counts=reward.optJSONObject("useCounts") ?: JSONObject().also { reward.put("useCounts",it) }
        val prior=counts.optInt(username,0)
        val perPerson=reward.optInt("usesPerPerson",1).coerceAtLeast(1)
        if(prior>=perPerson) return@synchronized JSONObject().put("error","already_used")
        var personExists=false
        for(i in 0 until used.length()) if(used.optString(i)==username) personExists=true
        val maxPeople=reward.optInt("maxPeople",0)
        if(!personExists && maxPeople>0 && used.length()>=maxPeople) return@synchronized JSONObject().put("error","invalid_code")
        counts.put(username,prior+1)
        if(!personExists) used.put(username)
        val p=player(username); val rewardCoins=reward.optInt("coins"); p.put("coins",p.optInt("coins")+rewardCoins)
        recordWalletEvent(username, "coins", rewardCoins, "reward_code", "پاداش کد جایزه")
        save()
        JSONObject().put("success",true).put("coinsAwarded",reward.optInt("coins")).put("usesLeft",(perPerson-prior-1).coerceAtLeast(0)).put("profile",JSONObject(p.toString()))
    }
    fun createReward(coins: Int, requested: String = "", maxPeople: Int = 0, usesPerPerson: Int = 1): JSONObject = synchronized(lock) {
        val codes=state.getJSONObject("codes"); var code=requested.trim().uppercase().filter { it.isLetterOrDigit() }.take(16)
        if(code.isBlank()) do { code="PX"+Random.nextInt(100000,999999) } while(codes.has(code))
        if(codes.has(code)) return@synchronized JSONObject().put("error","code_exists")
        val people=maxPeople.coerceIn(0,1000000)
        val uses=usesPerPerson.coerceIn(1,1000000)
        codes.put(code,JSONObject().put("coins",coins.coerceIn(1,100000)).put("active",true).put("usedBy",JSONArray()).put("useCounts",JSONObject()).put("maxPeople",people).put("usesPerPerson",uses).put("createdAt",System.currentTimeMillis()))
        save()
        JSONObject().put("code",code).put("coins",coins.coerceIn(1,100000)).put("maxPeople",people).put("usesPerPerson",uses)
    }
    fun listRewards(): JSONObject = synchronized(lock) {
        val result=JSONArray(); val codes=state.getJSONObject("codes"); val keys=codes.keys()
        val now=System.currentTimeMillis()
        var changed=false
        while(keys.hasNext()) {
            val code=keys.next(); val reward=codes.getJSONObject(code)
            val blockedUntil=reward.optLong("blockedUntil",0L)
            if(blockedUntil>0L && blockedUntil<=now) {
                reward.remove("blockedUntil")
                reward.put("active",true)
                changed=true
            }
            result.put(JSONObject().put("code",code).put("coins",reward.optInt("coins")).put("active",reward.optBoolean("active",true))
                .put("maxPeople",reward.optInt("maxPeople",0)).put("usesPerPerson",reward.optInt("usesPerPerson",1))
                .put("peopleUsed",reward.optJSONArray("usedBy")?.length() ?: 0)
                .put("blockedUntil",reward.optLong("blockedUntil",0L))
                .put("temporarilyBlocked",reward.optLong("blockedUntil",0L)>now))
        }
        if(changed) save()
        JSONObject().put("codes",result)
    }
    fun deactivateReward(codeInput: String): JSONObject = synchronized(lock) {
        val code=codeInput.trim().uppercase(); val codes=state.getJSONObject("codes")
        if(!codes.has(code)) return@synchronized JSONObject().put("error","invalid_code")
        codes.remove(code)
        save()
        JSONObject().put("success",true).put("code",code).put("deleted",true)
    }
    fun temporarilyBlockReward(codeInput:String, durationMinutes:Int):JSONObject = synchronized(lock) {
        val code=codeInput.trim().uppercase()
        val reward=state.getJSONObject("codes").optJSONObject(code) ?: return@synchronized JSONObject().put("error","invalid_code")
        val minutes=durationMinutes.coerceIn(1,525600)
        val until=System.currentTimeMillis()+minutes*60_000L
        reward.put("active",false).put("blockedUntil",until)
        save()
        JSONObject().put("success",true).put("code",code).put("blockedUntil",until).put("durationMinutes",minutes)
    }
    fun resetLeaderboard(): JSONObject = synchronized(lock) {
        val players=state.getJSONObject("players"); val keys=players.keys()
        while(keys.hasNext()) { val p=players.getJSONObject(keys.next()); p.put("trophies",0).put("wins",0).put("losses",0) }
        save(); JSONObject().put("success",true).put("reset","leaderboard_and_trophies")
    }
    fun officialEndpoints(): JSONObject = synchronized(lock) {
        val list = state.optJSONArray("officialEndpoints") ?: JSONArray()
        JSONObject().put("success", true).put("endpoints", JSONArray(list.toString()))
    }

    fun adminAddOfficialEndpoint(key: String, input: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val endpoint = input.trim().trimEnd('/')
        if (!(endpoint.startsWith("http://") || endpoint.startsWith("https://")) || endpoint.length < 12 ||
            endpoint.any { it.isWhitespace() } || endpoint.contains("#") || endpoint.contains("?")) {
            return@synchronized JSONObject().put("error", "invalid_endpoint")
        }
        val list = state.optJSONArray("officialEndpoints") ?: JSONArray().also { state.put("officialEndpoints", it) }
        for (i in 0 until list.length()) if (list.optString(i).trimEnd('/') == endpoint) {
            return@synchronized JSONObject().put("success", true).put("duplicate", true).put("endpoints", JSONArray(list.toString()))
        }
        list.put(endpoint)
        save()
        JSONObject().put("success", true).put("endpoints", JSONArray(list.toString()))
    }

    fun adminRemoveOfficialEndpoint(key: String, input: String): JSONObject = synchronized(lock) {
        if (!isAdmin(key)) return@synchronized JSONObject().put("error", "unauthorized")
        val endpoint = input.trim().trimEnd('/')
        val old = state.optJSONArray("officialEndpoints") ?: JSONArray()
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optString(i).trimEnd('/')
            if (item != endpoint) next.put(item)
        }
        state.put("officialEndpoints", next)
        save()
        JSONObject().put("success", true).put("endpoints", JSONArray(next.toString()))
    }

    fun isAdmin(key: String)=key.isNotBlank() && key==adminKeyFile.readText().trim()
}