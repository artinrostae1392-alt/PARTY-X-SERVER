package com.partyx.server

import android.Manifest
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.wifi.WifiManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import java.net.NetworkInterface
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.json.JSONArray

private val Gold = Color(0xFFFFC400)
private val Deep = Color(0xFF17110B)
private val Panel = Color(0xFF2A1D12)
private val Cream = Color(0xFFFFF6E5)
private val MutedColor = Color(0xFFC5B49B)

private suspend fun searchNameFamilySuggestions(topic: String): List<String> = withContext(Dispatchers.IO) {
    val query = URLEncoder.encode(topic.trim(), "UTF-8")
    val url = URL("https://fa.wikipedia.org/w/api.php?action=query&list=search&srsearch=$query&format=json&utf8=1&srlimit=30")
    val connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 9000
        readTimeout = 12000
        setRequestProperty("User-Agent", "PARTYX-Server/1.0 (word suggestion helper)")
    }
    try {
        val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val results = JSONObject(response).optJSONObject("query")?.optJSONArray("search") ?: JSONArray()
        val words = linkedSetOf<String>()
        for (i in 0 until results.length()) {
            val title = results.optJSONObject(i)?.optString("title").orEmpty()
                .replace(Regex("<[^>]*>"), "")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'")
                .trim()
            if (title.length in 2..48 && title.split(" ").size <= 5 &&
                !title.contains("رده:") && !title.contains("ویکی‌پدیا")) words.add(title)
        }
        words.toList()
    } finally {
        connection.disconnect()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme=darkColorScheme(
            primary=Gold,
            onPrimary=Deep,
            secondary=Color(0xFF8FA8C8),
            background=Deep,
            surface=Panel,
            surfaceVariant=Color(0xFF252C36),
            onSurface=Color(0xFFF2F4F7),
            onBackground=Color(0xFFF2F4F7)
        )) { ServerApp() } }
    }
}

@Composable fun ServerApp() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    fun detectLanAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
            val ordered = interfaces.sortedBy { iface ->
                val n = iface.name.lowercase()
                when {
                    n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("wifi") -> 0
                    n.startsWith("eth") -> 1
                    n.startsWith("rmnet") || n.startsWith("ccmni") -> 3
                    else -> 2
                }
            }
            ordered.flatMap { it.inetAddresses.toList() }
                .filterIsInstance<java.net.Inet4Address>()
                .firstOrNull { address ->
                    !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                        (address.hostAddress.startsWith("192.168.") || address.hostAddress.startsWith("10.") || address.hostAddress.startsWith("172."))
                }?.hostAddress
                ?: ordered.flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<java.net.Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }?.hostAddress
                ?: "IP در دسترس نیست"
        } catch (_: Exception) { "IP در دسترس نیست" }
    }
    var lanAddress by remember { mutableStateOf(detectLanAddress()) }
    var running by remember { mutableStateOf(context.getSharedPreferences("partyx_server_runtime", android.content.Context.MODE_PRIVATE).getBoolean("enabled", false)) }
    var page by remember { mutableStateOf("خانه") }
    var selectedApk by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("فایلی انتخاب نشده") }
    var versionName by remember { mutableStateOf("1.0.67") }
    var versionCode by remember { mutableStateOf("67") }
    var notes by remember { mutableStateOf("بهبود عملکرد و رفع مشکلات") }
    var releaseTopic by remember { mutableStateOf("به‌روزرسانی PARTY X") }
    var publishMessage by remember { mutableStateOf("") }
    var forceUpdate by remember { mutableStateOf(false) }
    var publishedVersions by remember { mutableStateOf(listOf<JSONObject>()) }
    var rewardCode by remember { mutableStateOf("") }
    var rewardCoins by remember { mutableStateOf("100") }
    var rewardMaxPeople by remember { mutableStateOf("0") }
    var rewardUses by remember { mutableStateOf("1") }
    var rewardBlockMinutes by remember { mutableStateOf("60") }
    var rewardRows by remember { mutableStateOf(listOf<JSONObject>()) }
    val adminMessageState = remember { mutableStateOf("") }
    var adminMessage by adminMessageState
    var announcementTitle by remember { mutableStateOf("اطلاعیه PARTY X") }
    var announcementBody by remember { mutableStateOf("") }
    var announcementGame by remember { mutableStateOf("همه بازی‌ها") }
    var announcementEnabled by remember { mutableStateOf(false) }
    var announcementOnEntry by remember { mutableStateOf(true) }
    var shutdownSeconds by remember { mutableStateOf("10") }
    var shutdownMessage by remember { mutableStateOf("سرور بازی به‌زودی خاموش می‌شود.") }
    var announcementStatus by remember { mutableStateOf("") }
    val officialEndpointInputState = remember { mutableStateOf("") }
    var officialEndpointInput by officialEndpointInputState
    val officialEndpointRowsState = remember { mutableStateOf(listOf<String>()) }
    var officialEndpointRows by officialEndpointRowsState
    var httpServer by remember { mutableStateOf<UpdateHttpServer?>(null) }
    val dashboardState = remember { mutableStateOf<JSONObject?>(null) }
    var liveGamesSnapshot by remember { mutableStateOf(JSONObject()) }
    var dashboard by dashboardState
    val allClansState = remember { mutableStateOf(listOf<JSONObject>()) }
    var allClans by allClansState
    var gameConfig by remember { mutableStateOf(JSONObject()) }
    var configMessage by remember { mutableStateOf("") }
    var creatureEventConfig by remember { mutableStateOf(JSONObject().put("enabled",true).put("title","نبرد موجودات").put("currencyName","جوهر").put("winReward",30).put("lossReward",8).put("upgradeBaseCost",25).put("matchDurationSeconds",180).put("unitCap",8).put("towerHealth",900).put("energyMax",10).put("energyRegenSeconds",3)) }
    var creatureEventMessage by remember { mutableStateOf("") }
    var creatureEventResetConfirm by remember { mutableStateOf(false) }
    var supportRecipient by remember { mutableStateOf("") }
    var supportText by remember { mutableStateOf("") }
    var supportInboxRows by remember { mutableStateOf(listOf<JSONObject>()) }
    var giftTarget by remember { mutableStateOf("") }
    var giftCoins by remember { mutableStateOf("100") }
    var giftItem by remember { mutableStateOf("frame_gold") }
    val shopAdminRowsState = remember { mutableStateOf(listOf<JSONObject>()) }
    var shopAdminRows by shopAdminRowsState
    val dailyFreeStockState = remember { mutableStateOf("0") }
    var dailyFreeStock by dailyFreeStockState
    val dailyFreeHoursState = remember { mutableStateOf("24") }
    var dailyFreeHours by dailyFreeHoursState
    val dailyOfferRowsState = remember { mutableStateOf(listOf<JSONObject>()) }
    var dailyOfferRows by dailyOfferRowsState
    val shopAdminItemIdState = remember { mutableStateOf("") }
    var shopAdminItemId by shopAdminItemIdState
    val shopAdminOriginalState = remember { mutableStateOf("") }
    var shopAdminOriginal by shopAdminOriginalState
    val shopAdminSaleState = remember { mutableStateOf("") }
    var shopAdminSale by shopAdminSaleState
    val shopAdminSaleEnabledState = remember { mutableStateOf(true) }
    var shopAdminSaleEnabled by shopAdminSaleEnabledState
    val shopAdminMenuState = remember { mutableStateOf(false) }
    var shopAdminMenu by shopAdminMenuState
    var giftMenuExpanded by remember { mutableStateOf(false) }
    var giftMode by remember { mutableStateOf("coins") }
    val allPlayersState = remember { mutableStateOf(listOf<JSONObject>()) }
    val playerSearchState = remember { mutableStateOf("") }
    val deletePlayerTargetState = remember { mutableStateOf("") }
    val recoveryCodeResultState = remember { mutableStateOf("") }
    val recoveryCodeTargetState = remember { mutableStateOf("") }
    val moderationTargetState = remember { mutableStateOf("") }
    val moderationReasonState = remember { mutableStateOf("") }
    val warningTextState = remember { mutableStateOf("") }
    var allPlayers by allPlayersState
    var recoveryCodeResult by recoveryCodeResultState
    var recoveryCodeTarget by recoveryCodeTargetState
    var reportRows by remember { mutableStateOf(listOf<JSONObject>()) }
    var nameFamilyConfig by remember { mutableStateOf(JSONObject()) }
    var nameFamilyCategoryId by remember { mutableStateOf("") }
    var nameFamilyCategoryTitle by remember { mutableStateOf("") }
    var nameFamilyTurnSeconds by remember { mutableIntStateOf(35) }
    var nameFamilyWordField by remember { mutableStateOf("name") }
    var nameFamilyWord by remember { mutableStateOf("") }
    var nameFamilyBulkWords by remember { mutableStateOf("") }
    var nameFamilyBuiltInSearch by remember { mutableStateOf("") }
    var nameFamilySuggestions by remember { mutableStateOf(listOf<String>()) }
    var nameFamilySuggestionLoading by remember { mutableStateOf(false) }
    var nameFamilySuggestionMessage by remember { mutableStateOf("") }
    val nameFamilySuggestionScope = rememberCoroutineScope()
    var resetConfirm by remember { mutableStateOf("") }
    var resetPhrase by remember { mutableStateOf("") }

    val offlineQueueLock = remember { Any() }

    fun readOfflineQueue(file: File): JSONArray? {
        if (!file.isFile) return JSONArray()
        return try {
            JSONArray(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            val backup = File(context.filesDir, "pending-admin-actions.corrupt-${System.currentTimeMillis()}.json")
            val preserved = file.renameTo(backup)
            adminMessage = if (preserved) {
                "صف عملیات خراب بود؛ نسخهٔ اصلی برای بررسی در فایل پشتیبان نگه‌داری شد."
            } else {
                "صف عملیات قابل‌خواندن نیست و پشتیبان‌گیری آن ناموفق بود؛ فایل دست‌نخورده باقی ماند."
            }
            null
        }
    }

    fun writeOfflineQueue(file: File, queue: JSONArray): Boolean {
        val temp = File(context.filesDir, "pending-admin-actions.tmp")
        return try {
            temp.writeText(queue.toString(), Charsets.UTF_8)
            if (temp.renameTo(file)) true else {
                temp.delete()
                false
            }
        } catch (_: Exception) {
            temp.delete()
            false
        }
    }

    fun queueOfflineAction(action: JSONObject) {
        synchronized(offlineQueueLock) {
            val file = File(context.filesDir, "pending-admin-actions.json")
            val queue = readOfflineQueue(file) ?: return
            queue.put(action)
            adminMessage = if (writeOfflineQueue(file, queue)) {
                "عملیات در صف ذخیره شد و پس از اتصال سرور اجرا می‌شود."
            } else {
                "ذخیرهٔ عملیات ناموفق بود؛ دوباره تلاش کن. فایل قبلی حفظ شده است."
            }
        }
    }

    fun applyOfflineActions(server: UpdateHttpServer) {
        synchronized(offlineQueueLock) {
            val file = File(context.filesDir, "pending-admin-actions.json")
            if (!file.isFile) return
            val queue = readOfflineQueue(file) ?: return
            val failed = JSONArray()
            for (i in 0 until queue.length()) {
                val raw = queue.opt(i)
                val item = queue.optJSONObject(i)
                if (item == null) {
                    failed.put(raw)
                    continue
                }
                try {
                    var succeeded = true
                    when (item.optString("type")) {
                        "add_endpoint" -> succeeded = server.addOfficialEndpoint(server.adminKey(), item.optString("value")).optBoolean("success")
                        "remove_endpoint" -> succeeded = server.removeOfficialEndpoint(server.adminKey(), item.optString("value")).optBoolean("success")
                        "game_config" -> succeeded = server.updateGameConfig(item.optJSONObject("value") ?: JSONObject()).optBoolean("success")
                        "reward_create" -> succeeded = !server.createReward(item.optInt("coins"), item.optString("code"), item.optInt("maxPeople"), item.optInt("usesPerPerson", 1)).has("error")
                        "reward_deactivate" -> succeeded = server.deactivateReward(item.optString("code")).optBoolean("success")
                        "reward_block" -> succeeded = server.temporarilyBlockReward(item.optString("code"), item.optInt("minutes")).optBoolean("success")
                        "support_message" -> succeeded = server.sendOfficialSupportMessage(server.adminKey(), item.optString("recipient"), item.optString("message")).optBoolean("success")
                        "resolve_report" -> succeeded = server.resolveReport(server.adminKey(), item.optString("id")).optBoolean("success")
                        "ban_player" -> succeeded = server.banPlayer(server.adminKey(), item.optString("username"), item.optBoolean("banned"), item.optString("reason")).optBoolean("success")
                        "warn_player" -> succeeded = server.warnPlayer(server.adminKey(), item.optString("username"), item.optString("message")).optBoolean("success")
                        "grant_coins" -> succeeded = !server.grantCoins(item.optString("username"), item.optInt("amount")).has("error")
                        "grant_gems" -> succeeded = !server.grantGems(item.optString("username"), item.optInt("amount")).has("error")
                        "grant_item" -> succeeded = !server.grantItem(item.optString("username"), item.optString("itemId")).has("error")
                        "reset_leaderboard" -> succeeded = server.resetLeaderboard().optBoolean("success")
                        "reset_purchases" -> succeeded = server.resetPurchases(server.adminKey()).optBoolean("success")
                        "reset_whole_game" -> succeeded = server.resetWholeGame(server.adminKey()).optBoolean("success")
                        else -> succeeded = false
                    }
                    if (!succeeded) failed.put(item)
                } catch (_: Exception) {
                    failed.put(item)
                }
            }
            if (failed.length() == 0) {
                if (!file.delete()) adminMessage = "صف عملیات اجرا شد، اما پاک‌سازی فایل صف انجام نشد."
            } else if (!writeOfflineQueue(file, failed)) {
                adminMessage = "برخی عملیات اجرا نشدند و ذخیرهٔ صف باقی‌مانده ناموفق بود؛ فایل قبلی حفظ شده است."
            } else {
                adminMessage = "${failed.length()} عملیات برای تلاش بعدی در صف باقی ماند."
            }
        }
    }

    LaunchedEffect(page, running, httpServer) {
        if(page=="انتشار نسخه") {
            val updateDir=File(context.filesDir,"updates")
            val manifestFile=File(updateDir,"latest.json")
            if(manifestFile.isFile) try { forceUpdate=JSONObject(manifestFile.readText()).optBoolean("forceUpdate",false) } catch (_:Exception) { forceUpdate=false }
            val history=File(updateDir,"releases.json")
            publishedVersions=try { val arr=if(history.isFile) JSONArray(history.readText()) else JSONArray(); (0 until arr.length()).mapNotNull{arr.optJSONObject(it)}.reversed() } catch(_:Exception){ emptyList() }
        }
        if(page=="اطلاعیه‌ها" && running) {
            val current = httpServer?.publicAnnouncements() ?: JSONObject()
            announcementTitle = current.optString("title", "اطلاعیه PARTY X")
            announcementBody = current.optString("message", "")
            announcementGame = current.optString("game", "همه بازی‌ها")
            announcementEnabled = current.optBoolean("enabled", false)
            announcementOnEntry = current.optBoolean("showOnGameEntry", true)
            shutdownMessage = current.optString("countdownMessage", "سرور بازی به‌زودی خاموش می‌شود.")
            announcementStatus = if(current.optBoolean("countdownActive")) "شمارش معکوس در حال اجراست." else ""
        }
        if(page=="تنظیمات بازی" && running) {
            gameConfig=httpServer?.gameConfig() ?: JSONObject()
            configMessage=""
        }
        if(page=="رویدادها" && running) {
            creatureEventConfig=httpServer?.creatureEventConfig() ?: creatureEventConfig
            creatureEventMessage=""
            creatureEventResetConfirm=false
        }
        if(page=="ربات‌ها" && running) {
            creatureEventConfig=httpServer?.creatureEventConfig() ?: creatureEventConfig
            creatureEventMessage=""
        }
        if(page=="پشتیبانی رسمی" && running) {
            supportInboxRows=httpServer?.supportInbox(httpServer!!.adminKey())?.optJSONArray("messages")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        }
        if(page=="دسته‌بندی اسم‌وفامیل" && running) {
            nameFamilyConfig=httpServer?.nameFamilyAdminConfig(httpServer!!.adminKey()) ?: JSONObject()
            nameFamilyTurnSeconds=nameFamilyConfig.optInt("turnSeconds",35)
            adminMessage=""
        }
        if(page=="گزارش بازی‌ها" && running) {
            reportRows=httpServer?.reports(httpServer!!.adminKey())?.optJSONArray("reports")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("gameReport") } } ?: emptyList()
            adminMessage=""
        }
        if(page=="گزارش‌ها" && running) {
            reportRows=httpServer?.reports(httpServer!!.adminKey())?.optJSONArray("reports")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        }
        if(page=="بازیکنان" && running) {
            allPlayers=httpServer?.adminPlayers()?.optJSONArray("players")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
            recoveryCodeResult=""
            recoveryCodeTarget=""
        }
        if(page=="آدرس‌های رسمی" && running) {
            officialEndpointRows=httpServer?.officialEndpoints()?.optJSONArray("endpoints")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        }
        if(page=="مدیریت فروشگاه" && running) dailyOfferRows=httpServer?.adminDailyOffers(httpServer!!.adminKey())?.optJSONArray("offers")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        if(page=="کدهای جایزه" && running) {
            rewardRows=httpServer?.listRewards()?.optJSONArray("codes")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        adminMessage = if (granted) "اعلان دائمی وضعیت سرور فعال شد."
        else "اجازه اعلان داده نشد؛ سرور ممکن است اجرا شود اما اعلان دائمی در نوار اعلان‌ها دیده نمی‌شود."
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedApk = uri
            selectedName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل APK انتخاب شد"
            publishMessage = ""
        }
    }

    DisposableEffect(running) {
        if (running) {
            val serviceIntent = Intent(context, PartyXServerService::class.java).setAction(PartyXServerService.ACTION_START)
            try {
                context.getSharedPreferences("partyx_server_runtime", android.content.Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
                else context.startService(serviceIntent)
            } catch (e: Exception) {
                publishMessage = "شروع سرور ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                running = false
            }
        } else {
            context.getSharedPreferences("partyx_server_runtime", android.content.Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
            context.stopService(Intent(context, PartyXServerService::class.java))
            httpServer = null
        }
        onDispose { }
    }

    LaunchedEffect(running) {
        while (running) {
            val latestAddress = withContext(Dispatchers.IO) { detectLanAddress() }
            if (latestAddress != lanAddress) lanAddress = latestAddress
            delay(3000)
        }
    }

    LaunchedEffect(page, running, httpServer) {
        if (page == "بازی‌های زنده" && running) {
            while (running && page == "بازی‌های زنده") {
                val server = httpServer
                if (server != null) {
                    liveGamesSnapshot = withContext(Dispatchers.IO) {
                        server.adminLiveGames(server.adminKey())
                    }
                }
                delay(2500)
            }
        }
    }

    LaunchedEffect(running) {
        if (running) {
            var attempts = 0
            while (ServerRuntime.server == null && attempts < 60) {
                delay(250)
                attempts++
            }
            val server = ServerRuntime.server
            if (server != null && running) {
                httpServer = server
                applyOfflineActions(server)
                officialEndpointRows = server.officialEndpoints().optJSONArray("endpoints")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                } ?: officialEndpointRows
            } else if (running) {
                publishMessage = "سرور پس‌زمینه در زمان تعیین‌شده آماده نشد."
                running = false
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF171B22), Deep, Color(0xFF0D1015)))).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Surface(
                color=Color(0xFF171C24),
                shape=RoundedCornerShape(23.dp),
                border=BorderStroke(1.dp,Gold.copy(alpha=.28f)),
                shadowElevation=7.dp,
                modifier=Modifier.fillMaxWidth().padding(top=7.dp,bottom=15.dp)
            ) {
                Row(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF332719),Color(0xFF202630),Color(0xFF171C24)))).padding(horizontal=14.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
                    Surface(color=Gold.copy(alpha=.15f),shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.28f))) {
                        Icon(Icons.Default.Dns,null,tint=Gold,modifier=Modifier.padding(11.dp).size(27.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal=11.dp)) {
                        Text("PARTY X",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Black)
                        Text("مرکز فرماندهی سرور",color=Color(0xFFB7BEC9),fontSize=10.sp)
                    }
                    Column(horizontalAlignment=Alignment.End) {
                        Surface(color=if(running) Color(0xFF173B30) else Color(0xFF482B2B),shape=RoundedCornerShape(50.dp)) {
                            Row(Modifier.padding(horizontal=10.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).background(if(running) Color(0xFF58D69B) else Color(0xFFFF8B78),CircleShape))
                                Text(if(running) "  فعال" else "  خاموش",color=if(running) Color(0xFF75E2AF) else Color(0xFFFFA18D),fontSize=11.sp,fontWeight=FontWeight.Bold)
                            }
                        }
                        Text("SERVER  •  v1.0.3",color=MutedColor,fontSize=9.sp,modifier=Modifier.padding(top=5.dp))
                    }
                }
            }
            if (page != "خانه") {
                Surface(
                    color = Color(0xFF202630),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Gold.copy(alpha = .32f)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { page = "خانه" }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "بازگشت", tint = Gold)
                        Text("  بازگشت به داشبورد", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Text(page, color = MutedColor, fontSize = 10.sp)
                    }
                }
            }
            when(page) {
                "آدرس‌های رسمی" -> OfficialEndpointsPage(
                    officialEndpointInputState, officialEndpointRowsState, adminMessageState,
                    lanAddress, running, httpServer, clipboard, ::queueOfflineAction
                )
                "کدهای جایزه" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("مدیریت کدهای جایزه",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("برای تعداد نفرات، صفر یعنی نامحدود؛ تعداد مصرف برای هر حساب جداگانه محاسبه می‌شود.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=5.dp,bottom=12.dp))
                        OutlinedTextField(value=rewardCode,onValueChange={rewardCode=it.uppercase().filter { c -> c.isLetterOrDigit() }.take(16)},label={Text("کد دلخواه (اختیاری)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=rewardCoins,onValueChange={rewardCoins=it.filter(Char::isDigit)},label={Text("جایزه به سکه")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        OutlinedTextField(value=rewardMaxPeople,onValueChange={rewardMaxPeople=it.filter(Char::isDigit)},label={Text("حداکثر تعداد نفرات؛ ۰ = نامحدود")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        OutlinedTextField(value=rewardUses,onValueChange={rewardUses=it.filter(Char::isDigit)},label={Text("تعداد دفعات مصرف برای هر نفر")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        OutlinedTextField(value=rewardBlockMinutes,onValueChange={rewardBlockMinutes=it.filter(Char::isDigit)},label={Text("مدت مسدودسازی موقت (دقیقه)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        Text("مسدودسازی موقت پس از پایان زمان، خودکار برداشته می‌شود؛ حذف دائمی کد آن را از فهرست و تاریخچه پاک می‌کند.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                        Button(onClick={
                            val amount=rewardCoins.toIntOrNull()
                            val people=rewardMaxPeople.toIntOrNull()
                            val uses=rewardUses.toIntOrNull()
                            if(amount==null || amount<1 || people==null || uses==null || uses<1) adminMessage="مقادیر واردشده معتبر نیستند."
                            else if(!running || httpServer==null) {
                                queueOfflineAction(JSONObject().put("type","reward_create").put("coins",amount).put("code",rewardCode).put("maxPeople",people).put("usesPerPerson",uses))
                                adminMessage="ساخت کد جایزه در صف قرار گرفت؛ با روشن‌شدن سرور ساخته می‌شود."
                                rewardCode=""
                            } else {
                                val result=httpServer!!.createReward(amount,rewardCode,people,uses)
                                adminMessage=if(result.has("error")) "این کد قبلاً وجود دارد." else "کد ${result.optString("code")} ساخته شد."
                                if(!result.has("error")) { rewardCode=""; rewardRows=httpServer!!.listRewards().optJSONArray("codes")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList() }
                            }
                        },modifier=Modifier.fillMaxWidth().padding(top=10.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("＋ ساخت کد جایزه",fontWeight=FontWeight.Bold) }
                        Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("کدهای ثبت‌شده",color=Cream,fontWeight=FontWeight.Bold,fontSize=16.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick={ rewardRows=httpServer?.listRewards()?.optJSONArray("codes")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList() }) { Text("بروزرسانی",color=Gold) }
                        }
                        if(rewardRows.isEmpty()) Text("هنوز کدی ثبت نشده است.",color=MutedColor,fontSize=12.sp)
                        rewardRows.forEach { item ->
                            Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.28f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Text(item.optString("code"),color=Gold,fontWeight=FontWeight.Black,fontSize=16.sp,modifier=Modifier.weight(1f))
                                        val blockedUntil=item.optLong("blockedUntil",0L)
                                        val temporarilyBlocked=blockedUntil>System.currentTimeMillis()
                                        Text(if(temporarilyBlocked) "مسدود موقت" else if(item.optBoolean("active")) "فعال" else "وضعیت نامشخص",color=if(item.optBoolean("active")) Color(0xFF69DDA4) else Color(0xFFFF9A83),fontSize=11.sp)
                                    }
                                    Text("${item.optInt("coins")} سکه • نفرات: ${if(item.optInt("maxPeople")==0) "نامحدود" else item.optInt("maxPeople")} • مصرف هر نفر: ${item.optInt("usesPerPerson")} • استفاده‌کننده: ${item.optInt("peopleUsed")}",color=Cream,fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                                    if(item.optLong("blockedUntil",0L)>System.currentTimeMillis()) {
                                        Text("پایان مسدودسازی: ${java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",java.util.Locale.getDefault()).format(java.util.Date(item.optLong("blockedUntil")))}",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=4.dp))
                                    }
                                    if(item.optBoolean("active")) TextButton(onClick={
                                        val minutes=rewardBlockMinutes.toIntOrNull()
                                        val result=if(minutes==null || minutes<1) null else httpServer?.temporarilyBlockReward(item.optString("code"),minutes)
                                        if(result?.has("success")==true) {
                                            rewardRows=httpServer?.listRewards()?.optJSONArray("codes")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                                            adminMessage="کد برای $minutes دقیقه مسدود شد و سپس خودکار فعال می‌شود."
                                        } else adminMessage="مدت مسدودسازی معتبر نیست یا سرور در دسترس نیست."
                                    }) { Text("مسدودسازی موقت",color=Color(0xFFFFC46B)) }
                                    TextButton(onClick={
                                        val result=httpServer?.deactivateReward(item.optString("code"))
                                        if(result?.has("success")==true) {
                                            rewardRows=httpServer?.listRewards()?.optJSONArray("codes")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                                            adminMessage="کد حذف شد و از تاریخچه هم پاک شد."
                                        }
                                    }) { Text("حذف دائمی از تاریخچه",color=Color(0xFFFF8B79)) }
                                }
                            }
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                        Row(Modifier.fillMaxWidth().padding(top=18.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("پیام‌های دریافتی پشتیبانی",color=Gold,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                            TextButton(onClick={
                                supportInboxRows=httpServer?.supportInbox(httpServer!!.adminKey())?.optJSONArray("messages")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                            }) { Text("تازه‌سازی",color=Gold) }
                        }
                        if(supportInboxRows.isEmpty()) Text("پیام دریافتی‌ای وجود ندارد.",color=MutedColor,fontSize=11.sp)
                        supportInboxRows.takeLast(50).reversed().forEach { message ->
                            Surface(color=Panel,shape=RoundedCornerShape(14.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.22f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp).clickable { supportRecipient=message.optString("sender") }) {
                                Column(Modifier.padding(11.dp)) {
                                    Text("@${message.optString("sender")}  •  برای پاسخ لمس کن",color=Gold,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                    Text(message.optString("text"),color=Cream,fontSize=12.sp,modifier=Modifier.padding(top=5.dp))
                                }
                            }
                        }
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "بازی‌های زنده" -> LiveGamesPage(liveGamesSnapshot, running) { liveGamesSnapshot = httpServer?.adminLiveGames(httpServer!!.adminKey()) ?: JSONObject() }
                "آمار و کلن‌ها" -> ServerStatsPage(
                    dashboardState, allClansState, httpServer, { page = "خانه" }
                )
                "پشتیبانی رسمی" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("ارسال پیام از پشتیبانی رسمی",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("پیام‌ها با هویت رسمی و نشان تأییدشده ارسال می‌شوند. برای ارسال به همه حساب‌ها، در مقصد * وارد کن.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        if(!running || httpServer==null) {
                            Text("برای ارسال پیام، ابتدا سرور را روشن کن.",color=Color(0xFFFF9A83),fontSize=12.sp)
                        } else {
                            OutlinedTextField(value=supportRecipient,onValueChange={supportRecipient=it.take(24)},label={Text("نام کاربری مقصد یا * برای همه")},singleLine=true,modifier=Modifier.fillMaxWidth())
                            OutlinedTextField(value=supportText,onValueChange={supportText=it.take(1000)},label={Text("متن پیام رسمی")},modifier=Modifier.fillMaxWidth().padding(top=8.dp),minLines=4,maxLines=6)
                            Button(onClick={
                                if(supportRecipient.isBlank() || supportText.isBlank()) adminMessage="مقصد و متن پیام را وارد کن."
                                else {
                                    val result=httpServer!!.sendOfficialSupportMessage(httpServer!!.adminKey(),supportRecipient,supportText)
                                    adminMessage=if(result.optBoolean("success")) "پیام رسمی برای ${result.optInt("sentCount")} حساب ارسال شد." else "ارسال ناموفق: ${result.optString("error")}"
                                    if(result.optBoolean("success")) supportText=""
                                }
                            },enabled=supportRecipient.isNotBlank() && supportText.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=10.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ارسال پیام رسمی",fontWeight=FontWeight.Bold) }
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "مدیریت فروشگاه" -> ShopManagementPage(
                    shopAdminRowsState, dailyFreeStockState, dailyFreeHoursState, dailyOfferRowsState,
                    shopAdminItemIdState, shopAdminOriginalState, shopAdminSaleState,
                    shopAdminSaleEnabledState, shopAdminMenuState, adminMessageState,
                    httpServer, running, { page = "خانه" }
                )
                "اطلاعیه‌ها" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("اطلاع‌رسانی به بازیکنان",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("پیام در زمان ورود به بازی نمایش داده می‌شود. برای خاموشی سرور نیز شمارش معکوس زنده برای همه بازیکنان ارسال می‌شود.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        if(!running) Text("برای انتشار اطلاعیه، ابتدا سرور را روشن کن.",color=Color(0xFFFFC46B),fontSize=11.sp)
                        OutlinedTextField(value=announcementTitle,onValueChange={announcementTitle=it.take(70)},label={Text("عنوان اطلاعیه")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=announcementBody,onValueChange={announcementBody=it.take(600)},label={Text("متن اطلاعیه")},minLines=3,maxLines=6,modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        OutlinedTextField(value=announcementGame,onValueChange={announcementGame=it.take(40)},label={Text("محدوده نمایش (همه بازی‌ها یا نام بازی)")},singleLine=true,modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        OutlinedButton(onClick={
                            val server=httpServer
                            if(server==null || !running) announcementStatus="ابتدا سرور را روشن کن."
                            else {
                                val result=server.updateAnnouncements(server.adminKey(),JSONObject().put("enabled",false).put("message",""))
                                announcementEnabled=false
                                announcementBody=""
                                announcementStatus=if(result.optBoolean("success")) "اطلاعیه غیرفعال و حذف شد." else "حذف اطلاعیه ناموفق بود."
                            }
                        },enabled=running,modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFFF8A75))) { Text("حذف کامل اطلاعیه") }
                        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth().padding(top=7.dp)) {
                            Text("فعال بودن اطلاعیه",color=Cream,modifier=Modifier.weight(1f))
                            Switch(checked=announcementEnabled,onCheckedChange={announcementEnabled=it})
                        }
                        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                            Text("نمایش هنگام ورود به بازی",color=Cream,modifier=Modifier.weight(1f))
                            Switch(checked=announcementOnEntry,onCheckedChange={announcementOnEntry=it})
                        }
                        Button(onClick={
                            val server=httpServer
                            if(server==null || !running) announcementStatus="ابتدا سرور را روشن کن."
                            else {
                                val result=server.updateAnnouncements(server.adminKey(),JSONObject()
                                    .put("enabled",announcementEnabled).put("title",announcementTitle)
                                    .put("message",announcementBody).put("game",announcementGame)
                                    .put("showOnGameEntry",announcementOnEntry))
                                announcementStatus=if(result.optBoolean("success")) "اطلاعیه ذخیره و برای بازیکنان منتشر شد." else "ذخیره اطلاعیه ناموفق بود."
                            }
                        },enabled=running,modifier=Modifier.fillMaxWidth().padding(top=9.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ذخیره و انتشار اطلاعیه") }
                        Divider(color=Gold.copy(alpha=.25f),modifier=Modifier.padding(vertical=16.dp))
                        Text("شمارش معکوس خاموشی سرور",color=Gold,fontSize=18.sp,fontWeight=FontWeight.Black)
                        Text("زمان را به ثانیه وارد کن؛ مثلاً ۱۰. پس از پایان شمارش، بازی‌ها وارد حالت تعمیرات می‌شوند. صفر یعنی لغو شمارش.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=5.dp,bottom=8.dp))
                        OutlinedTextField(value=shutdownMessage,onValueChange={shutdownMessage=it.take(180)},label={Text("پیام خاموشی")},minLines=2,maxLines=3,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=shutdownSeconds,onValueChange={shutdownSeconds=it.filter(Char::isDigit).take(5)},label={Text("چند ثانیه تا خاموشی؟ (۰ تا ۸۶۴۰۰)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        Button(onClick={
                            val seconds=shutdownSeconds.toIntOrNull()
                            val server=httpServer
                            if(server==null || !running) announcementStatus="ابتدا سرور را روشن کن."
                            else if(seconds==null || seconds !in 1..86400) announcementStatus="زمان باید بین ۱ تا ۸۶۴۰۰ ثانیه باشد."
                            else {
                                val result=server.updateAnnouncements(server.adminKey(),JSONObject().put("countdownSeconds",seconds).put("countdownMessage",shutdownMessage))
                                announcementStatus=if(result.optBoolean("success")) "شمارش معکوس برای همه بازیکنان فعال شد." else "شروع شمارش معکوس ناموفق بود."
                            }
                        },enabled=running,modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("شروع شمارش معکوس") }
                        OutlinedButton(onClick={
                            val server=httpServer
                            if(server==null || !running) announcementStatus="ابتدا سرور را روشن کن."
                            else {
                                val result=server.updateAnnouncements(server.adminKey(),JSONObject().put("countdownSeconds",0))
                                announcementStatus=if(result.optBoolean("success")) "شمارش معکوس لغو شد." else "لغو شمارش ناموفق بود."
                            }
                        },modifier=Modifier.fillMaxWidth().padding(top=6.dp)) { Text("لغو شمارش / پایان تعمیرات",color=Gold) }
                        if(announcementStatus.isNotBlank()) Text(announcementStatus,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "تنظیمات بازی" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("کنترل قابلیت‌های بازی",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("تغییرات ذخیره‌شده روی سرور اعمال می‌شوند و برای قابلیت‌هایی که در سمت سرور بررسی می‌شوند، نیازی به انتشار APK جدید نیست.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        Text(if(running) "تنظیمات در حالت آنلاین مستقیماً ذخیره می‌شوند." else "در حالت خاموش، تنظیمات در صف می‌مانند و هنگام روشن‌شدن سرور اعمال می‌شوند.",color=if(running) Color(0xFF69DDA4) else Color(0xFFFFC46B),fontSize=11.sp,modifier=Modifier.padding(bottom=8.dp))
                        val flags=listOf(
                                Triple("maintenanceMode","حالت تعمیرات","عملیات اصلی بازی موقتاً متوقف می‌شود."),
                                Triple("newAccountsEnabled","ثبت‌نام حساب جدید","امکان ساخت حساب تازه را کنترل می‌کند."),
                                Triple("publicMatchmaking","بازی عمومی و مسابقه‌یابی","ورود به صف بازی عمومی را فعال یا غیرفعال می‌کند."),
                                Triple("privateRooms","اتاق خصوصی","ساخت اتاق خصوصی را کنترل می‌کند."),
                                Triple("clansEnabled","کلن‌ها","ساخت و عضویت در کلن را کنترل می‌کند."),
                                Triple("chatEnabled","گفت‌وگوها","ارسال پیام کلن و خصوصی را کنترل می‌کند."),
                                Triple("shopEnabled","فروشگاه","خرید آیتم با سکه را کنترل می‌کند."),
                                Triple("rewardsEnabled","کدهای جایزه","استفاده از کدهای جایزه را کنترل می‌کند.")
                            )
                            flags.forEach { (key,title,description) ->
                                Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.22f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(title,color=Cream,fontWeight=FontWeight.Bold,fontSize=13.sp)
                                            Text(description,color=MutedColor,fontSize=10.sp)
                                        }
                                        Switch(checked=gameConfig.optBoolean(key,true),onCheckedChange={ value -> gameConfig=JSONObject(gameConfig.toString()).put(key,value) })
                                    }
                                }
                            }
                            Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.22f)),modifier=Modifier.fillMaxWidth().padding(top=8.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("زمان انتظار بازی عمومی",color=Cream,fontWeight=FontWeight.Bold,fontSize=13.sp)
                                    Text("مقدار فعلی: ${gameConfig.optInt("matchWaitSeconds",20)} ثانیه",color=MutedColor,fontSize=11.sp)
                                    Slider(value=gameConfig.optInt("matchWaitSeconds",20).toFloat(),onValueChange={ v -> gameConfig=JSONObject(gameConfig.toString()).put("matchWaitSeconds",v.toInt()) },valueRange=5f..60f,steps=10)
                                }
                            }
                            Text("پاداش و جریمه هر مسابقه",color=Gold,fontWeight=FontWeight.Black,fontSize=16.sp,modifier=Modifier.padding(top=14.dp,bottom=6.dp))
                            Text("برای هر مورد عدد دقیق دلخواه وارد کن؛ مقدار صفر یعنی هیچ پاداش یا جریمه‌ای اعمال نشود. بازه مجاز: ۰ تا ۱٬۰۰۰٬۰۰۰.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(bottom=6.dp))
                            val economy=listOf(
                                "winCoins" to "سکه برای برد",
                                "lossCoins" to "سکه برای باخت",
                                "winGems" to "جم برای برد",
                                "lossGems" to "جم برای باخت",
                                "winXp" to "XP برای برد",
                                "lossXp" to "XP برای باخت",
                                "winTrophies" to "جام برای برد",
                                "lossTrophies" to "کسر جام برای باخت"
                            )
                            economy.forEach { (key,title) ->
                                Surface(color=Panel,shape=RoundedCornerShape(14.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.18f)),modifier=Modifier.fillMaxWidth().padding(top=6.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Text(title,color=Cream,fontWeight=FontWeight.Bold,fontSize=12.sp,modifier=Modifier.weight(1f))
                                        OutlinedTextField(
                                            value=gameConfig.optInt(key,0).toString(),
                                            onValueChange={ raw ->
                                                val digits=raw.filter { it.isDigit() }.take(7)
                                                val amount=digits.toIntOrNull() ?: 0
                                                gameConfig=JSONObject(gameConfig.toString()).put(key,amount.coerceIn(0,1000000))
                                            },
                                            modifier=Modifier.width(126.dp),
                                            singleLine=true,
                                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                                            textStyle=androidx.compose.ui.text.TextStyle(color=Cream,fontSize=14.sp,fontWeight=FontWeight.Bold),
                                            colors=OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor=Gold,
                                                unfocusedBorderColor=Gold.copy(alpha=.35f),
                                                focusedTextColor=Cream,
                                                unfocusedTextColor=Cream,
                                                cursorColor=Gold
                                            )
                                        )
                                    }
                                }
                            }
                            Button(onClick={
                                val server=httpServer
                                if(server==null || !running) {
                                    queueOfflineAction(JSONObject().put("type","game_config").put("value",JSONObject(gameConfig.toString())))
                                    configMessage="تنظیمات ذخیره و در صف قرار گرفت؛ با روشن‌شدن سرور اعمال می‌شود."
                                } else {
                                    val result=server.updateGameConfig(gameConfig)
                                    if(result.optBoolean("success")) { gameConfig=result; configMessage="تنظیمات با موفقیت روی سرور ذخیره شد." }
                                    else configMessage="ذخیره تنظیمات انجام نشد."
                                }
                            },modifier=Modifier.fillMaxWidth().padding(top=12.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ذخیره تنظیمات سرور",fontWeight=FontWeight.Bold) }
                        if(configMessage.isNotBlank()) Text(configMessage,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "دسته‌بندی اسم‌وفامیل" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("موضوع‌های بازی اسم‌وفامیل",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("موضوع‌های بازی را اضافه یا غیرفعال کن. همهٔ بازیکنان هم‌زمان جواب می‌دهند.",color=MutedColor,fontSize=11.sp)
                        Text("زمان هر دور: " + nameFamilyTurnSeconds + " ثانیه",color=Cream,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=10.dp))
                        Slider(value=nameFamilyTurnSeconds.toFloat(),onValueChange={nameFamilyTurnSeconds=it.toInt()},valueRange=10f..180f,steps=16)
                        Button(onClick={ val res=httpServer?.updateNameFamilyTurnSeconds(httpServer!!.adminKey(),nameFamilyTurnSeconds); adminMessage=if(res?.optBoolean("success")==true) "زمان ذخیره شد." else "ذخیره ناموفق بود." },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("ذخیره زمان")}
                        val categories=nameFamilyConfig.optJSONObject("categories") ?: JSONObject()
                        val categoryKeys=categories.keys()
                        while(categoryKeys.hasNext()) {
                            val id=categoryKeys.next()
                            val item=categories.optJSONObject(id) ?: continue
                            Row(Modifier.fillMaxWidth().padding(vertical=4.dp).background(Panel,RoundedCornerShape(12.dp)).padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(item.optString("title",id),color=Cream,fontWeight=FontWeight.Bold) }
                                Switch(checked=item.optBoolean("enabled"),onCheckedChange={v -> val res=httpServer?.updateNameFamilyCategory(httpServer!!.adminKey(),id,item.optString("title",id),v,item.optBoolean("builtInEnabled",true)); if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories")); adminMessage=if(res?.optBoolean("success")==true) "وضعیت موضوع ذخیره شد." else "خطا در ذخیره." })
                                if(id !in setOf("name","surname","city","country","food","animal")) IconButton(onClick={
                                    val res=httpServer?.removeNameFamilyCategory(httpServer!!.adminKey(),id)
                                    if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories"))
                                    adminMessage=if(res?.optBoolean("success")==true) "موضوع حذف شد." else "حذف موضوع ناموفق بود."
                                }) { Icon(Icons.Default.Delete,null,tint=Color(0xFFFF8B78)) }
                            }
                        }
                        Text("افزودن موضوع تازه",color=Gold,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=12.dp))
                        OutlinedTextField(value=nameFamilyCategoryTitle,onValueChange={nameFamilyCategoryTitle=it.take(32)},label={Text("نام موضوع؛ مثلاً رنگ یا ورزش")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                        Text("کد موضوع به‌صورت خودکار ساخته می‌شود و بازیکنان آن را نمی‌بینند.",color=MutedColor,fontSize=10.sp)
                        Button(onClick={ val categoryId="topic" + System.currentTimeMillis().toString().takeLast(8); val res=httpServer?.updateNameFamilyCategory(httpServer!!.adminKey(),categoryId,nameFamilyCategoryTitle,true); if(res?.optBoolean("success")==true) { nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories")); nameFamilyCategoryId=""; nameFamilyCategoryTitle=""; adminMessage="موضوع اضافه شد." } else adminMessage="افزودن ناموفق بود." },enabled=nameFamilyCategoryTitle.isNotBlank(),modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("افزودن موضوع")}
                        Text("افزودن جواب‌های پذیرفته‌شده",color=Gold,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=14.dp))
                        Text("اگر ربات یک جواب درست را نمی‌شناسد، موضوعش را انتخاب کن و جواب را اضافه کن.",color=MutedColor,fontSize=10.sp)
                        Text("موضوع را انتخاب کن",color=Cream,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=6.dp))
                        Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(12.dp)).padding(6.dp)) {
                            val wordCategoryKeys = categories.keys()
                            while(wordCategoryKeys.hasNext()) {
                                val wordCategoryId = wordCategoryKeys.next()
                                val wordCategory = categories.optJSONObject(wordCategoryId) ?: continue
                                TextButton(onClick={ nameFamilyWordField=wordCategoryId },modifier=Modifier.fillMaxWidth()) {
                                    Text((if(nameFamilyWordField==wordCategoryId) "✓ " else "") + wordCategory.optString("title",wordCategoryId),
                                        color=if(nameFamilyWordField==wordCategoryId) Gold else Cream)
                                }
                            }
                        }
                        val selectedTopic = categories.optJSONObject(nameFamilyWordField) ?: JSONObject()
                        val selectedTopicTitle = selectedTopic.optString("title", nameFamilyWordField)
                        val builtInDictionary = nameFamilyConfig.optJSONObject("builtInDictionary") ?: JSONObject()
                        val builtInWords = builtInDictionary.optJSONArray(nameFamilyWordField) ?: JSONArray()
                        val customWords = nameFamilyConfig.optJSONObject("dictionary")?.optJSONArray(nameFamilyWordField) ?: JSONArray()
                        Row(Modifier.fillMaxWidth().padding(top=8.dp).background(Panel,RoundedCornerShape(12.dp)).padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("واژه‌نامهٔ پیش‌فرض «$selectedTopicTitle»",color=Cream,fontWeight=FontWeight.Bold,fontSize=12.sp)
                                Text(builtInWords.length().toString()+" واژهٔ داخلی",color=MutedColor,fontSize=10.sp)
                            }
                            Switch(checked=selectedTopic.optBoolean("builtInEnabled",true),onCheckedChange={v ->
                                val res=httpServer?.updateNameFamilyCategory(httpServer!!.adminKey(),nameFamilyWordField,selectedTopicTitle,selectedTopic.optBoolean("enabled",false),v)
                                if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories"))
                                adminMessage=if(res?.optBoolean("success")==true) "واژه‌نامهٔ پیش‌فرض به‌روزرسانی شد." else "ذخیره تنظیم انجام نشد."
                            })
                        }
                        if(builtInWords.length()>0) {
                            val disabledBuiltInWords = selectedTopic.optJSONArray("disabledBuiltInWords") ?: JSONArray()
                            val disabledCount = disabledBuiltInWords.length().coerceAtMost(builtInWords.length())
                            val activeCount = (builtInWords.length()-disabledCount).coerceAtLeast(0)
                            Row(Modifier.fillMaxWidth().padding(top=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("فهرست واژه‌های داخلی ("+builtInWords.length()+")",color=Gold,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                    Text("$activeCount فعال  •  $disabledCount غیرفعال",color=MutedColor,fontSize=10.sp)
                                }
                                TextButton(onClick={
                                    val res=httpServer?.resetNameFamilyBuiltInWords(httpServer!!.adminKey(),nameFamilyWordField)
                                    if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories"))
                                    adminMessage=if(res?.optBoolean("success")==true) "همه واژه‌های داخلی این موضوع به حالت پیش‌فرض برگشتند." else "بازنشانی واژه‌ها ناموفق بود."
                                },enabled=disabledCount>0) { Text("بازنشانی",color=Gold) }
                            }
                            OutlinedTextField(value=nameFamilyBuiltInSearch,onValueChange={nameFamilyBuiltInSearch=it.take(40)},label={Text("جست‌وجو در واژه‌ها")},singleLine=true,modifier=Modifier.fillMaxWidth())
                            Column(Modifier.fillMaxWidth().heightIn(max=260.dp).verticalScroll(rememberScrollState()).background(Panel,RoundedCornerShape(10.dp)).padding(8.dp)) {
                                var shownWords = 0
                                for(wordIndex in 0 until builtInWords.length()) {
                                    val builtInWord = builtInWords.optString(wordIndex)
                                    if(nameFamilyBuiltInSearch.isNotBlank() && !builtInWord.contains(nameFamilyBuiltInSearch.trim(),ignoreCase=true)) continue
                                    shownWords++
                                    val wordEnabled = (0 until disabledBuiltInWords.length()).none { disabledBuiltInWords.optString(it).equals(builtInWord, ignoreCase=true) }
                                    Row(Modifier.fillMaxWidth().padding(vertical=1.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Text(builtInWord,color=if(wordEnabled) Cream else MutedColor,fontSize=11.sp,modifier=Modifier.weight(1f))
                                        Switch(checked=wordEnabled,onCheckedChange={v ->
                                            val res=httpServer?.updateNameFamilyBuiltInWord(httpServer!!.adminKey(),nameFamilyWordField,builtInWord,v)
                                            if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("categories",res.optJSONObject("categories"))
                                            adminMessage=if(res?.optBoolean("success")==true) "وضعیت «$builtInWord» ذخیره شد." else "ذخیره وضعیت واژه ناموفق بود."
                                        })
                                    }
                                }
                                if(shownWords==0) Text("واژه‌ای با این عبارت پیدا نشد.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(8.dp))
                            }
                        } else {
                            Text("این موضوع واژهٔ پیش‌فرض ندارد؛ واژه‌های موردنظر را در فهرست اختصاصی اضافه کن.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                        }
                        Text("واژه‌های اختصاصی مدیر ("+customWords.length()+")",color=Gold,fontWeight=FontWeight.Bold,fontSize=11.sp,modifier=Modifier.padding(top=8.dp))
                        if(customWords.length()>0) {
                            Column(Modifier.fillMaxWidth().heightIn(max=220.dp).verticalScroll(rememberScrollState()).background(Panel,RoundedCornerShape(10.dp)).padding(6.dp)) {
                                for(wordIndex in 0 until customWords.length()) {
                                    val savedWord=customWords.optString(wordIndex)
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                        Text(savedWord,color=Cream,fontSize=11.sp,modifier=Modifier.weight(1f))
                                        IconButton(onClick={
                                            val res=httpServer?.updateNameFamilyWord(httpServer!!.adminKey(),nameFamilyWordField,savedWord,true)
                                            if(res?.optBoolean("success")==true) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("dictionary",res.optJSONObject("dictionary"))
                                            adminMessage=if(res?.optBoolean("success")==true) "واژه حذف شد." else "حذف واژه ناموفق بود."
                                        }) { Icon(Icons.Default.Delete,null,tint=Color(0xFFFF8B78)) }
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                nameFamilySuggestionScope.launch {
                                    nameFamilySuggestionLoading = true
                                    nameFamilySuggestionMessage = ""
                                    nameFamilySuggestions = emptyList()
                                    try {
                                        nameFamilySuggestions = searchNameFamilySuggestions(selectedTopicTitle)
                                        nameFamilySuggestionMessage = if (nameFamilySuggestions.isEmpty()) "پیشنهادی پیدا نشد؛ نام موضوع را دقیق‌تر انتخاب کن." else "این‌ها پیشنهادهای جست‌وجوی اینترنتی هستند؛ قبل از ثبت بررسی‌شان کن."
                                    } catch (_: Exception) {
                                        nameFamilySuggestionMessage = "جست‌وجو انجام نشد. اتصال اینترنت را بررسی کن."
                                    } finally {
                                        nameFamilySuggestionLoading = false
                                    }
                                }
                            },
                            enabled = !nameFamilySuggestionLoading && nameFamilyWordField.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (nameFamilySuggestionLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Gold)
                                Spacer(Modifier.width(8.dp))
                                Text("در حال جست‌وجوی اینترنتی…", color = Gold)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Gold)
                                Spacer(Modifier.width(8.dp))
                                Text("پیشنهاد واژه برای «$selectedTopicTitle»", color = Gold)
                            }
                        }
                        if (nameFamilySuggestionMessage.isNotBlank()) {
                            Text(nameFamilySuggestionMessage, color = MutedColor, fontSize = 10.sp, modifier = Modifier.padding(vertical = 5.dp))
                        }
                        if (nameFamilySuggestions.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(8.dp)) {
                                Text("واژه‌های پیشنهادی؛ برای ثبت، دکمهٔ + را بزن", color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                nameFamilySuggestions.forEach { suggestion ->
                                    val currentWords = nameFamilyConfig.optJSONObject("dictionary")?.optJSONArray(nameFamilyWordField) ?: JSONArray()
                                    val alreadyAdded = (0 until currentWords.length()).any { currentWords.optString(it).trim().equals(suggestion.trim(), ignoreCase = true) }
                                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(suggestion, color = Cream, modifier = Modifier.weight(1f), fontSize = 12.sp)
                                        IconButton(
                                            onClick = {
                                                val res = httpServer?.updateNameFamilyWord(httpServer!!.adminKey(), nameFamilyWordField, suggestion, false)
                                                if (res?.optBoolean("success") == true) {
                                                    nameFamilyConfig = JSONObject(nameFamilyConfig.toString()).put("dictionary", res.optJSONObject("dictionary"))
                                                    nameFamilySuggestionMessage = "«$suggestion» به واژه‌نامه اضافه شد."
                                                } else nameFamilySuggestionMessage = "ثبت «$suggestion» ناموفق بود."
                                            },
                                            enabled = !alreadyAdded
                                        ) {
                                            Icon(Icons.Default.AddCircle, contentDescription = "افزودن واژه", tint = if (alreadyAdded) MutedColor else Gold)
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedTextField(value=nameFamilyWord,onValueChange={nameFamilyWord=it.take(80)},label={Text("جواب درست")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                        Text("مدیریت گروهی واژه‌ها",color=Gold,fontWeight=FontWeight.Bold,fontSize=12.sp,modifier=Modifier.padding(top=12.dp))
                        Text("چند واژه را با خط جدید یا ویرگول جدا کن؛ حداکثر ۱۰۰ واژه در هر عملیات.",color=MutedColor,fontSize=10.sp)
                        OutlinedTextField(value=nameFamilyBulkWords,onValueChange={nameFamilyBulkWords=it.take(8000)},label={Text("فهرست واژه‌ها")},placeholder={Text("مثلاً: آرمان، آریا، آیدا")},modifier=Modifier.fillMaxWidth(),minLines=3,maxLines=5)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()) {
                            Button(onClick={
                                val words=nameFamilyBulkWords.split(Regex("[\\n،,;]+")).map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(100)
                                var latest=nameFamilyConfig
                                var completed=0
                                words.forEach { word ->
                                    val res=httpServer?.updateNameFamilyWord(httpServer!!.adminKey(),nameFamilyWordField,word,false)
                                    if(res?.optBoolean("success")==true) { latest=JSONObject(latest.toString()).put("dictionary",res.optJSONObject("dictionary")); completed++ }
                                }
                                nameFamilyConfig=latest
                                nameFamilyBulkWords=""
                                adminMessage="$completed واژه از ${words.size} واژه اضافه شد."
                            },enabled=nameFamilyBulkWords.isNotBlank() && nameFamilyWordField.isNotBlank(),modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("افزودن همه")}
                            OutlinedButton(onClick={
                                val words=nameFamilyBulkWords.split(Regex("[\\n،,;]+")).map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(100)
                                var latest=nameFamilyConfig
                                var completed=0
                                words.forEach { word ->
                                    val res=httpServer?.updateNameFamilyWord(httpServer!!.adminKey(),nameFamilyWordField,word,true)
                                    if(res?.optBoolean("success")==true) { latest=JSONObject(latest.toString()).put("dictionary",res.optJSONObject("dictionary")); completed++ }
                                }
                                nameFamilyConfig=latest
                                nameFamilyBulkWords=""
                                adminMessage="$completed واژه از ${words.size} واژه از فهرست اختصاصی حذف شد."
                            },enabled=nameFamilyBulkWords.isNotBlank() && nameFamilyWordField.isNotBlank(),modifier=Modifier.weight(1f)){Text("حذف همه",color=Gold)}
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick={ val res=httpServer?.updateNameFamilyWord(httpServer!!.adminKey(),nameFamilyWordField,nameFamilyWord,false); if(res?.optBoolean("success")==true) { nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("dictionary",res.optJSONObject("dictionary")); nameFamilyWord=""; adminMessage="واژه اضافه شد." } else adminMessage="افزودن واژه ناموفق بود." },enabled=nameFamilyWordField.isNotBlank() && nameFamilyWord.isNotBlank(),modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("افزودن جواب")}
                            OutlinedButton(onClick={ val res=httpServer?.updateNameFamilyWord(httpServer!!.adminKey(),nameFamilyWordField,nameFamilyWord,true); if(res?.optBoolean("success")==true) { nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("dictionary",res.optJSONObject("dictionary")); nameFamilyWord=""; adminMessage="واژه حذف شد." } else adminMessage="حذف واژه ناموفق بود." },enabled=nameFamilyWord.isNotBlank(),modifier=Modifier.weight(1f)){Text("حذف جواب",color=Gold)}
                        }

                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp)
                    }
                }
                "گزارش بازی‌ها" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("گزارش بازی‌های اسم‌وفامیل",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("همهٔ جواب‌های یک دست را بررسی کن؛ سکه فقط بعد از ثبت بررسی نهایی پرداخت می‌شود.",color=MutedColor,fontSize=11.sp)
                        OutlinedButton(onClick={reportRows=httpServer?.reports(httpServer!!.adminKey())?.optJSONArray("reports")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("gameReport") } } ?: emptyList()},modifier=Modifier.fillMaxWidth()){Text("تازه‌سازی گزارش‌ها",color=Gold)}
                        reportRows.forEach { report ->
                            Surface(color=Panel,shape=RoundedCornerShape(14.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.25f)),modifier=Modifier.fillMaxWidth().padding(vertical=5.dp)) {
                                Column(Modifier.padding(11.dp)) {
                                    Text("مسابقه: " + report.optString("matchId") + " • حرف: " + report.optString("letter"),color=Gold,fontWeight=FontWeight.Bold)
                                    Text("گزارش‌دهنده: @" + report.optString("reporter"),color=MutedColor,fontSize=10.sp)
                                    if(report.optBoolean("gameReport") && report.optString("reportType") != "name_family_round") {
                                        val field = report.optString("field")
                                        val categoryTitle = nameFamilyConfig.optJSONObject("categories")?.optJSONObject(field)?.optString("title", field) ?: field
                                        Text("واژهٔ گزارش‌شده: ${report.optString("answer")}",color=Color(0xFFFFD36A),fontSize=18.sp,fontWeight=FontWeight.Black,modifier=Modifier.padding(top=10.dp))
                                        Text("موضوع: $categoryTitle  •  حرف مرحله: ${report.optString("letter")}",color=Cream,fontSize=11.sp)
                                        Text("گزارش‌دهنده: @${report.optString("reporter")}",color=MutedColor,fontSize=10.sp)
                                        Text("تشخیص ربات: ${when(report.optString("botVerdict")) { "valid" -> "تأیید کرده"; "wrong_letter" -> "به‌خاطر حرف اول رد کرده"; "unknown_meaning" -> "واژه را نشناخته"; else -> "نامشخص" }}",color=MutedColor,fontSize=10.sp)
                                        if(report.optBoolean("reviewed")) {
                                            Text(if(report.optString("decision")=="approved") {
                                                if(report.optBoolean("dictionaryAdded")) "تأیید شد و به لغت‌نامه اضافه شد." else "تأیید شد؛ این واژه از قبل در لغت‌نامه بود."
                                            } else "گزارش رد شد: ${report.optString("reviewReason")}",
                                                color=if(report.optString("decision")=="approved") Color(0xFF69DDA4) else Color(0xFFFF9A83),fontSize=11.sp,fontWeight=FontWeight.Bold)
                                        } else {
                                            var rejectWordReason by remember(report.optString("id")) { mutableStateOf("") }
                                            Button(onClick={
                                                val result=httpServer?.reviewNameFamilyAnswer(httpServer!!.adminKey(),report.optString("id"),true)
                                                if(result?.optBoolean("success")==true) {
                                                    reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","approved").put("dictionaryAdded",result.optBoolean("dictionaryAdded")) else old }
                                                    val config=httpServer?.nameFamilyAdminConfig(httpServer!!.adminKey())
                                                    if(config?.optJSONObject("dictionary")!=null) nameFamilyConfig=JSONObject(nameFamilyConfig.toString()).put("dictionary",config.optJSONObject("dictionary"))
                                                    adminMessage=if(result.optBoolean("dictionaryAdded")) "واژه تأیید و به لغت‌نامه اضافه شد." else "واژه تأیید شد؛ از قبل در لغت‌نامه وجود داشت."
                                                } else adminMessage="تأیید واژه ناموفق بود: ${result?.optString("error") ?: "اتصال برقرار نشد"}"
                                            },modifier=Modifier.fillMaxWidth().padding(top=9.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("✓ تأیید و افزودن به لغت‌نامه") }
                                            OutlinedTextField(value=rejectWordReason,onValueChange={rejectWordReason=it.take(240)},label={Text("دلیل رد واژه")},modifier=Modifier.fillMaxWidth().padding(top=6.dp),singleLine=false,minLines=1,maxLines=2)
                                            OutlinedButton(onClick={
                                                val result=httpServer?.reviewNameFamilyAnswer(httpServer!!.adminKey(),report.optString("id"),false,rejectWordReason)
                                                if(result?.optBoolean("success")==true) {
                                                    reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","rejected").put("reviewReason",rejectWordReason) else old }
                                                    adminMessage="گزارش واژه رد شد."
                                                } else adminMessage="رد واژه ناموفق بود: ${result?.optString("error") ?: "اتصال برقرار نشد"}"
                                            },enabled=rejectWordReason.trim().length>=3,modifier=Modifier.fillMaxWidth().padding(top=5.dp)) { Text("رد گزارش",color=Gold) }
                                        }
                                    } else if(report.optString("reportType") == "name_family_round") {

                                        val all=report.optJSONObject("allAnswers") ?: JSONObject()
                                        var decisions by remember(report.optString("id")) { mutableStateOf<Map<String,Boolean>>(emptyMap()) }
                                        val playerKeys=all.keys()
                                        while(playerKeys.hasNext()) {
                                            val playerName=playerKeys.next()
                                            Text("بازیکن @" + playerName,color=Gold,fontWeight=FontWeight.Bold,fontSize=12.sp,modifier=Modifier.padding(top=8.dp))
                                            val answers=all.optJSONObject(playerName) ?: JSONObject()
                                            val fields=answers.keys()
                                            while(fields.hasNext()) {
                                                val field=fields.next()
                                                val answer=answers.optString(field)
                                                val key="$playerName::$field"
                                                Row(Modifier.fillMaxWidth().padding(vertical=2.dp),verticalAlignment=Alignment.CenterVertically) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(field,color=MutedColor,fontSize=9.sp)
                                                        Text(answer.ifBlank { "بدون پاسخ" },color=Cream,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
                                                    }
                                                    Checkbox(checked=decisions[key] ?: false,onCheckedChange={v -> decisions=decisions+(key to v)})
                                                    Text("درست",color=if(decisions[key]==true) Color(0xFF69DDA4) else MutedColor,fontSize=10.sp)
                                                }
                                                Divider(color=Gold.copy(alpha=.12f))
                                            }
                                        }
                                        if(report.optBoolean("reviewed")) {
                                            if(report.optString("decision")=="rejected") {
                                                Text("تشخیص سیستم تأیید شد؛ پاداش عادی بر اساس پاسخ‌های معتبر پرداخت شده است.",color=Color(0xFFFF9A83),fontSize=11.sp,fontWeight=FontWeight.Bold)
                                                Text("تعداد پاسخ‌های معتبر: " + (report.optJSONObject("automaticCorrectCounts")?.toString() ?: "{}"),color=Cream,fontSize=10.sp)
                                                Text("پاداش سکه: " + (report.optJSONObject("coinRewards")?.toString() ?: "{}"),color=Gold,fontSize=10.sp)
                                                Text("دلیل رد گزارش: " + report.optString("rejectionReason"),color=Cream,fontSize=10.sp)
                                            } else {
                                                Text("بررسی نهایی ثبت شده • برنده: " + report.optString("finalWinner").ifBlank { "مساوی" },color=Color(0xFF69DDA4),fontSize=11.sp,fontWeight=FontWeight.Bold)
                                                Text("تعداد درست: " + (report.optJSONObject("correctCounts")?.toString() ?: "{}"),color=Cream,fontSize=9.sp)
                                                Text("سکه پرداخت‌شده: " + (report.optJSONObject("coinRewards")?.toString() ?: "{}"),color=Gold,fontSize=9.sp)
                                            }
                                        } else {
                                            var rejectReason by remember(report.optString("id")) { mutableStateOf("") }
                                            Button(onClick={
                                                val decisionJson=JSONObject()
                                                val playerKeysNow=all.keys()
                                                while(playerKeysNow.hasNext()) {
                                                    val playerName=playerKeysNow.next()
                                                    val answers=all.optJSONObject(playerName) ?: JSONObject()
                                                    val playerDecision=JSONObject()
                                                    val fields=answers.keys()
                                                    while(fields.hasNext()) {
                                                        val field=fields.next()
                                                        playerDecision.put(field,decisions["$playerName::$field"] ?: false)
                                                    }
                                                    decisionJson.put(playerName,playerDecision)
                                                }
                                                val res=httpServer?.resolveNameFamilyRoundReport(httpServer!!.adminKey(),report.optString("id"),decisionJson)
                                                if(res?.optBoolean("success")==true) {
                                                    reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","round_review").put("finalWinner",res.optString("winner")).put("correctCounts",res.optJSONObject("correctCounts")).put("wrongCounts",res.optJSONObject("wrongCounts")).put("coinRewards",res.optJSONObject("coinRewards")) else old }
                                                    adminMessage="بررسی انجام شد؛ سکه‌ها بر اساس تعداد جواب‌های درست پرداخت شدند."
                                                } else adminMessage="ثبت بررسی ناموفق بود: " + (res?.optString("error") ?: "خطای اتصال")
                                            },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("ثبت بررسی و پرداخت سکه")}
                                            OutlinedTextField(value=rejectReason,onValueChange={rejectReason=it.take(240)},label={Text("دلیل رد گزارش")},modifier=Modifier.fillMaxWidth().padding(top=7.dp),minLines=2,maxLines=3)
                                            OutlinedButton(onClick={
                                                val res=httpServer?.rejectNameFamilyRoundReport(httpServer!!.adminKey(),report.optString("id"),rejectReason)
                                                if(res?.optBoolean("success")==true) {
                                                    reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","rejected").put("rejectionReason",rejectReason).put("automaticCorrectCounts",res.optJSONObject("correctCounts")).put("coinRewards",res.optJSONObject("coinRewards")).put("finalWinner",res.optString("winner")) else old }
                                                    adminMessage="گزارش رد شد؛ تشخیص سیستم تأیید شد و پاداش‌های عادی بر اساس جواب‌های درست پرداخت شدند."
                                                } else adminMessage="رد گزارش ناموفق بود: " + (res?.optString("error") ?: "خطای اتصال")
                                            },enabled=rejectReason.trim().length>=3,modifier=Modifier.fillMaxWidth().padding(top=5.dp)){Text("رد گزارش بدون تغییر امتیاز و سکه",color=Gold)}
                                        }
                                    } else {
                                        Text("برندهٔ قبلی: " + report.optString("originalWinner"),color=Cream,fontSize=10.sp)
                                        val all=report.optJSONObject("allAnswers") ?: JSONObject()
                                        val defaultCounts=mutableMapOf<String,Pair<String,String>>()
                                        val defaultKeys=all.keys()
                                        while(defaultKeys.hasNext()) defaultCounts[defaultKeys.next()]="0" to "0"
                                        var reviewCounts by remember(report.optString("id")) { mutableStateOf(defaultCounts.toMap()) }
                                        val playerKeys=all.keys()
                                        while(playerKeys.hasNext()) {
                                            val playerName=playerKeys.next()
                                            Text("بازیکن @" + playerName,color=Gold,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                            val answers=all.optJSONObject(playerName) ?: JSONObject()
                                            val fields=answers.keys()
                                            while(fields.hasNext()) { val field=fields.next(); Text(field + ": " + answers.optString(field).ifBlank { "—" },color=Cream,fontSize=10.sp) }
                                            val counts=reviewCounts[playerName] ?: ("0" to "0")
                                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp),modifier=Modifier.fillMaxWidth()) {
                                                OutlinedTextField(value=counts.first,onValueChange={v -> reviewCounts=reviewCounts+(playerName to (v.filter { it.isDigit() }.take(4) to counts.second))},label={Text("درست")},modifier=Modifier.weight(1f),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                                                OutlinedTextField(value=counts.second,onValueChange={v -> reviewCounts=reviewCounts+(playerName to (counts.first to v.filter { it.isDigit() }.take(4)))},label={Text("غلط")},modifier=Modifier.weight(1f),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                                            }
                                        }
                                        if(report.optBoolean("reviewed")) Text("نتیجه نهایی: " + report.optString("finalWinner") + " • سکه منتقل‌شده: " + report.optInt("coinTransfer"),color=Color(0xFF69DDA4),fontSize=10.sp)
                                        else {
                                            var finalWinner by remember(report.optString("id")) { mutableStateOf(report.optString("originalWinner")) }
                                            var prize by remember(report.optString("id")) { mutableStateOf("10") }
                                            OutlinedTextField(value=finalWinner,onValueChange={finalWinner=it.take(24)},label={Text("برندهٔ نهایی؛ خالی = مساوی")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                                            OutlinedTextField(value=prize,onValueChange={prize=it.filter { ch -> ch.isDigit() }.take(7)},label={Text("مقدار سکهٔ جایزه")},modifier=Modifier.fillMaxWidth(),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                                            Button(onClick={
                                                val countJson=JSONObject()
                                                reviewCounts.forEach { (playerName,values) -> countJson.put(playerName,JSONObject().put("correct",values.first.toIntOrNull() ?: 0).put("wrong",values.second.toIntOrNull() ?: 0)) }
                                                val res=httpServer?.resolveNameFamilyReport(httpServer!!.adminKey(),report.optString("id"),finalWinner,prize.toIntOrNull() ?: 0,countJson)
                                                if(res?.optBoolean("success")==true) {
                                                    reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("finalWinner",finalWinner).put("coinTransfer",res.optInt("coinTransfer")).put("correctIncorrectCounts",countJson) else old }
                                                    adminMessage="نتیجه اصلاح شد و " + res.optInt("coinTransfer") + " سکه منتقل شد."
                                                } else adminMessage="اصلاح نتیجه ناموفق بود."
                                            },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("ثبت نتیجه و انتقال سکه")}
                                        }
                                    }
                                }
                            }
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp)
                    }
                }
                "گزارش‌ها" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("گزارش‌های بازیکنان",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("گزارش‌ها را بررسی کن و پس از رسیدگی، آن‌ها را مختومه کن.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(vertical=8.dp))
                        OutlinedButton(onClick={reportRows=httpServer?.reports(httpServer!!.adminKey())?.optJSONArray("reports")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()},modifier=Modifier.fillMaxWidth()) { Text("تازه‌سازی فهرست",color=Gold) }
                        val pending=reportRows.filter{!it.optBoolean("reviewed")}
                        Text("گزارش‌های بررسی‌نشده: ${pending.size}",color=Cream,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=8.dp))
                        if(reportRows.isEmpty()) Text("هنوز گزارشی ثبت نشده است.",color=MutedColor)
                        reportRows.forEach { report ->
                            Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,(if(report.optBoolean("reviewed")) MutedColor else Color(0xFFFF9A83)).copy(alpha=.35f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    val drawingReport = report.optString("reportType") == "drawing_cheat"
                                    Text(if(drawingReport) "گزارش تقلب در نقاشی و حدس" else if(report.optBoolean("gameReport")) "گزارش اصلاح ربات اسم‌وفامیل" else "@${report.optString("reporter")} گزارش کرده: @${report.optString("target")}",color=Cream,fontWeight=FontWeight.Bold,fontSize=12.sp)
                                    Text(report.optString("reason"),color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp))
                                    if(drawingReport) {
                                        Text("گزارش‌دهنده: @${report.optString("reporter")}  •  نقاش: @${report.optString("target")}",color=Gold,fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                                        Text("مسابقه: ${report.optString("matchId")}  •  کلمهٔ تعیین‌شده: ${report.optString("word")}",color=Cream,fontSize=10.sp,modifier=Modifier.padding(top=4.dp))
                                        val evidenceStrokes = report.optJSONArray("strokes") ?: JSONArray()
                                        Text("تعداد حرکت‌های ثبت‌شده: ${evidenceStrokes.length()}",color=MutedColor,fontSize=10.sp)
                                        Canvas(Modifier.fillMaxWidth().height(130.dp).padding(top=6.dp).background(Color(0xFFFFFCF3),RoundedCornerShape(10.dp))) {
                                            for (strokeIndex in 0 until evidenceStrokes.length()) {
                                                val stroke=evidenceStrokes.optJSONObject(strokeIndex) ?: continue
                                                val points=stroke.optJSONArray("points") ?: continue
                                                val color=try { Color(android.graphics.Color.parseColor(stroke.optString("color","#172554"))) } catch (_:Exception) { Color(0xFF172554) }
                                                for (pointIndex in 1 until points.length()) {
                                                    val a=points.optJSONObject(pointIndex-1) ?: continue
                                                    val b=points.optJSONObject(pointIndex) ?: continue
                                                    drawLine(color,Offset((a.optDouble("x")*size.width).toFloat(),(a.optDouble("y")*size.height).toFloat()),
                                                        Offset((b.optDouble("x")*size.width).toFloat(),(b.optDouble("y")*size.height).toFloat()),
                                                        strokeWidth=(stroke.optDouble("width",5.0)*density).toFloat(),cap=StrokeCap.Round)
                                                }
                                            }
                                        }
                                    } else if(report.optBoolean("gameReport")) Text("پاسخ: ${report.optString("answer")}  •  موضوع: ${report.optString("field")}  •  حرف: ${report.optString("letter")}  •  مسابقه: ${report.optString("matchId")}",color=Gold,fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                                    Text(when(report.optString("decision")) { "accepted" -> "تأیید مدیر: پاسخ درست است"; "rejected" -> "تأیید مدیر: پاسخ ربات درست است"; else -> if(report.optBoolean("reviewed")) "رسیدگی شده" else "در انتظار بررسی" },color=if(report.optBoolean("reviewed")) Color(0xFF63DDA4) else Color(0xFFFF9A83),fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                                    if(!report.optBoolean("reviewed")) {
                                        if(drawingReport) {
                                            var penaltyCoins by remember(report.optString("id")) { mutableStateOf("100") }
                                            var banHours by remember(report.optString("id")) { mutableStateOf("24") }
                                            Text("پس از بررسی شواهد، یکی از تصمیم‌ها را انتخاب کن. هیچ جریمه‌ای پیش از تأیید مدیر اجرا نمی‌شود.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=7.dp))
                                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(onClick={
                                                    val result=httpServer?.resolveDrawingReport(httpServer!!.adminKey(),report.optString("id"),"reject",0,0)
                                                    if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","reject") else old }
                                                    adminMessage=if(result?.optBoolean("success")==true) "گزارش رد شد؛ جریمه‌ای اعمال نشد." else "ثبت تصمیم ناموفق بود."
                                                },modifier=Modifier.weight(1f)){Text("رد گزارش",color=Gold,fontSize=10.sp)}
                                                OutlinedButton(onClick={
                                                    val result=httpServer?.resolveDrawingReport(httpServer!!.adminKey(),report.optString("id"),"review",0,0)
                                                    if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","review") else old }
                                                    adminMessage=if(result?.optBoolean("success")==true) "گزارش بررسی شد؛ جریمه‌ای اعمال نشد." else "ثبت تصمیم ناموفق بود."
                                                },modifier=Modifier.weight(1f)){Text("تأیید بدون جریمه",color=Gold,fontSize=10.sp)}
                                            }
                                            OutlinedTextField(value=penaltyCoins,onValueChange={penaltyCoins=it.filter(Char::isDigit).take(7)},label={Text("مقدار کسر سکه")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                                            Button(onClick={
                                                val amount=penaltyCoins.toIntOrNull()?.coerceIn(0,1000000) ?: 0
                                                val result=httpServer?.resolveDrawingReport(httpServer!!.adminKey(),report.optString("id"),"deduct",amount,0)
                                                if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","deduct").put("penaltyCoins",result.optInt("penaltyCoins")) else old }
                                                adminMessage=if(result?.optBoolean("success")==true) "تخلف تأیید شد و ${result.optInt("penaltyCoins")} سکه کسر شد." else "کسر سکه انجام نشد."
                                            },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("تأیید تخلف و کسر سکه")}
                                            OutlinedTextField(value=banHours,onValueChange={banHours=it.filter(Char::isDigit).take(5)},label={Text("مدت بن به ساعت (۱ تا ۸۷۶۰)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                                            Button(onClick={
                                                val hours=banHours.toIntOrNull()?.coerceIn(1,8760) ?: 24
                                                val result=httpServer?.resolveDrawingReport(httpServer!!.adminKey(),report.optString("id"),"ban",0,hours)
                                                if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","ban").put("banHours",hours) else old }
                                                adminMessage=if(result?.optBoolean("success")==true) "تخلف تأیید شد و بازیکن برای $hours ساعت بن شد." else "بن بازیکن انجام نشد."
                                            },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8B3C35),contentColor=Color.White)){Text("تأیید تخلف و بن موقت")}
                                        } else if(report.optBoolean("gameReport")) {
                                            Row(Modifier.fillMaxWidth().padding(top=7.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                                Button(onClick={
                                                    val result=httpServer?.resolveReport(httpServer!!.adminKey(),report.optString("id"),"accepted")
                                                    if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","accepted") else old }
                                                    adminMessage=if(result?.optBoolean("success")==true) "گزارش تأیید شد؛ پاسخ درست بوده است." else "ثبت تصمیم ناموفق بود."
                                                },modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF286D4C),contentColor=Color.White)){ Text("پاسخ درست بود",fontSize=10.sp) }
                                                Button(onClick={
                                                    val result=httpServer?.resolveReport(httpServer!!.adminKey(),report.optString("id"),"rejected")
                                                    if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true).put("decision","rejected") else old }
                                                    adminMessage=if(result?.optBoolean("success")==true) "گزارش رد شد؛ پاسخ ربات درست بوده است." else "ثبت تصمیم ناموفق بود."
                                                },modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8B3C35),contentColor=Color.White)){ Text("پاسخ غلط بود",fontSize=10.sp) }
                                            }
                                        } else Button(onClick={
                                            val result=httpServer?.resolveReport(httpServer!!.adminKey(),report.optString("id"))
                                            if(result?.optBoolean("success")==true) reportRows=reportRows.map { old -> if(old.optString("id")==report.optString("id")) JSONObject(old.toString()).put("reviewed",true) else old }
                                            adminMessage=if(result?.optBoolean("success")==true) "گزارش بررسی‌شده علامت خورد." else "ثبت رسیدگی ناموفق بود."
                                        },modifier=Modifier.fillMaxWidth().padding(top=7.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){ Text("علامت‌گذاری به‌عنوان رسیدگی‌شده") }
                                    }
                                }
                            }
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp)
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "ربات‌ها" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        Text("مدیریت ربات‌های نبرد",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("ربات فقط برای رویداد «نبرد موجودات» است و پس از پایان زمان انتظار، در صورت نبود بازیکن دوم وارد مسابقه می‌شود.",color=MutedColor,fontSize=11.sp)
                        Surface(color=Panel,shape=RoundedCornerShape(19.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.30f)),modifier=Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("فعال‌سازی ربات خودکار",color=Cream,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                    Text("در صورت خاموش‌بودن، بازیکن باید منتظر حریف واقعی بماند.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=4.dp))
                                }
                                Switch(checked=creatureEventConfig.optBoolean("botEnabled",true),onCheckedChange={v -> creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("botEnabled",v)})
                            }
                        }
                        Text("درجه سختی ربات",color=Cream,fontSize=15.sp,fontWeight=FontWeight.Bold)
                        listOf("easy" to "آسان","normal" to "معمولی","hard" to "سخت").forEach { (key,label) ->
                            val selected=creatureEventConfig.optString("botDifficulty","normal")==key
                            Surface(color=if(selected) Color(0xFF3A3020) else Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(if(selected) 2.dp else 1.dp,if(selected) Gold else Color.White.copy(alpha=.10f)),modifier=Modifier.fillMaxWidth().clickable { creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("botDifficulty",key) }) {
                                Row(Modifier.padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(label,color=if(selected) Gold else Cream,fontWeight=FontWeight.Bold)
                                        Text(when(key) { "easy" -> "واحدهای ساده‌تر و واکنش آهسته‌تر"; "hard" -> "واکنش سریع‌تر و انتخاب مسیر هوشمندتر"; else -> "سرعت و انتخاب واحد متعادل" },color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=3.dp))
                                    }
                                    RadioButton(selected=selected,onClick={creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("botDifficulty",key)},colors=RadioButtonDefaults.colors(selectedColor=Gold))
                                }
                            }
                        }
                        Button(onClick={
                            val server=httpServer
                            if(server==null || !running) creatureEventMessage="برای ذخیره تنظیمات، سرور را روشن کن."
                            else {
                                val result=server.updateCreatureEvent(JSONObject()
                                    .put("botEnabled",creatureEventConfig.optBoolean("botEnabled",true))
                                    .put("botDifficulty",creatureEventConfig.optString("botDifficulty","normal")))
                                if(result.optBoolean("success")) { creatureEventConfig=result; creatureEventMessage="تنظیمات ربات روی سرور ذخیره شد." }
                                else creatureEventMessage="ذخیره تنظیمات ربات ناموفق بود."
                            }
                        },enabled=running && httpServer!=null,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ذخیره تنظیمات ربات") }
                        if(creatureEventMessage.isNotBlank()) Text(creatureEventMessage,color=Gold,fontSize=11.sp)
                    }
                }
                "رویدادها" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Text("مدیریت رویداد نبرد موجودات",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("تمام تنظیمات، پاداش‌ها، ارز اختصاصی و ریست پیشرفت این بازی فقط از همین بخش کنترل می‌شود.",color=MutedColor,fontSize=11.sp)
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("فعال بودن رویداد",color=Cream,fontWeight=FontWeight.Bold)
                                Text("با خاموش‌کردن، ورود بازیکنان جدید و استفاده از ارتقا متوقف می‌شود.",color=MutedColor,fontSize=10.sp)
                            }
                            Switch(checked=creatureEventConfig.optBoolean("enabled",true),onCheckedChange={v -> creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("enabled",v)})
                        }
                        OutlinedTextField(value=creatureEventConfig.optString("title","نبرد موجودات"),onValueChange={v -> creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("title",v.take(30))},label={Text("نام رویداد")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=creatureEventConfig.optString("currencyName","جوهر"),onValueChange={v -> creatureEventConfig=JSONObject(creatureEventConfig.toString()).put("currencyName",v.take(20))},label={Text("نام پول اختصاصی")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        val eventNumbers=listOf(
                            "winReward" to "پاداش برد با ارز رویداد",
                            "lossReward" to "پاداش حضور/باخت",
                            "upgradeBaseCost" to "هزینه پایه ارتقای موجود",
                            "matchDurationSeconds" to "مدت نبرد (ثانیه)",
                            "unitCap" to "حداکثر واحد هم‌زمان هر بازیکن",
                            "towerHealth" to "سلامت برج",
                            "energyMax" to "حداکثر انرژی نبرد",
                            "energyRegenSeconds" to "زمان بازیابی هر انرژی (ثانیه)",
                            "guardianCost" to "هزینه نگهبان", "guardianHp" to "سلامت نگهبان", "guardianDamage" to "قدرت نگهبان",
                            "archerCost" to "هزینه کماندار", "archerHp" to "سلامت کماندار", "archerDamage" to "قدرت کماندار",
                            "golemCost" to "هزینه غول سنگی", "golemHp" to "سلامت غول سنگی", "golemDamage" to "قدرت غول سنگی",
                            "sparkCost" to "هزینه جرقه", "sparkHp" to "سلامت جرقه", "sparkDamage" to "قدرت جرقه",
                            "assassinCost" to "هزینه آدمکش", "assassinHp" to "سلامت آدمکش", "assassinDamage" to "قدرت آدمکش",
                            "bomberCost" to "هزینه بمب‌انداز", "bomberHp" to "سلامت بمب‌انداز", "bomberDamage" to "قدرت بمب‌انداز"
                        )
                        eventNumbers.forEach { (key,label) ->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text(label,color=Cream,fontSize=11.sp,modifier=Modifier.weight(1f))
                                OutlinedTextField(value=creatureEventConfig.optInt(key,0).toString(),onValueChange={raw ->
                                    val max=if(key=="matchDurationSeconds") 900 else if(key=="unitCap") 20 else if(key=="towerHealth") 5000 else if(key=="energyMax") 20 else if(key=="energyRegenSeconds") 30 else 1000000
                                    val value=(raw.filter{it.isDigit()}.take(7).toIntOrNull() ?: 0).coerceIn(1,max)
                                    creatureEventConfig=JSONObject(creatureEventConfig.toString()).put(key,value)
                                },modifier=Modifier.width(116.dp),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),textStyle=androidx.compose.ui.text.TextStyle(color=Cream,fontSize=13.sp))
                            }
                        }
                        Button(onClick={
                            val server=httpServer
                            if(server==null || !running) creatureEventMessage="برای ذخیره تنظیمات رویداد، سرور را روشن کن."
                            else {
                                val result=server.updateCreatureEvent(creatureEventConfig)
                                if(result.optBoolean("success")) { creatureEventConfig=result; creatureEventMessage="تنظیمات رویداد روی سرور ذخیره شد." }
                                else creatureEventMessage="ذخیره تنظیمات رویداد ناموفق بود."
                            }
                        },enabled=running && httpServer!=null,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ذخیره تنظیمات رویداد") }
                        Surface(color=Color(0xFF2C2116),shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,Color(0xFFFFCF57).copy(alpha=.55f)),modifier=Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(13.dp)) {
                                Text("ریست پیشرفت همین رویداد",color=Color(0xFFFFD98A),fontWeight=FontWeight.Black,fontSize=15.sp)
                                Text("ارز اختصاصی و سطح ارتقای موجودات تمام بازیکنان پاک می‌شود و نبردهای فعال این رویداد بسته می‌شوند. حساب‌ها، سکه‌های اصلی و سایر بخش‌های PARTY X دست‌نخورده می‌مانند.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                                Button(onClick={
                                    if(!creatureEventResetConfirm) creatureEventResetConfirm=true
                                    else {
                                        val server=httpServer
                                        if(server==null || !running) creatureEventMessage="سرور خاموش است."
                                        else {
                                            val result=server.resetCreatureEvent(server.adminKey())
                                            creatureEventMessage=if(result.optBoolean("success")) "ریست رویداد انجام شد؛ " + result.optInt("resetPlayers") + " پروفایل رویداد پاک شد." else "ریست رویداد انجام نشد."
                                        }
                                        creatureEventResetConfirm=false
                                    }
                                },enabled=running && httpServer!=null,modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFB63D32),contentColor=Color.White)) {
                                    Text(if(creatureEventResetConfirm) "تأیید نهایی ریست رویداد" else "بازنشانی ارز و ارتقاهای رویداد")
                                }
                            }
                        }
                        if(creatureEventMessage.isNotBlank()) Text(creatureEventMessage,color=Gold,fontSize=11.sp)
                        TextButton(onClick={creatureEventResetConfirm=false;page="خانه"},modifier=Modifier.fillMaxWidth()) { Text("بازگشت",color=Gold) }
                    }
                }
                "ریست بازی" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("مرکز بازنشانی اطلاعات", color = Gold, fontSize = 21.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                            Surface(color = Color(0xFF3B2818), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Gold.copy(alpha=.35f))) {
                                Text("مدیریت حساس", color = Color(0xFFFFD98A), fontSize = 9.sp, modifier = Modifier.padding(horizontal=9.dp, vertical=6.dp))
                            }
                        }
                        Text("یکی از دو روش را انتخاب کن. تنظیمات خود برنامهٔ سرور، کلید مدیریت و آدرس‌های رسمی حفظ می‌شوند.", color = MutedColor, fontSize = 11.sp)
                        Surface(color = Color(0xFF2C2116), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Color(0xFFFFCF57).copy(alpha=.55f)), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF493018), Color(0xFF251A10)))).padding(15.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.RestartAlt, null, tint = Gold, modifier = Modifier.size(25.dp))
                                    Text("همه‌چیز به‌جز حساب‌ها", color = Cream, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start=9.dp))
                                }
                                Text("پروفایل‌ها، سکه و جم، پیشرفت، خریدها، اتاق‌ها، مسابقه‌ها، کلن‌ها، گروه‌ها، پیام‌ها، کدهای جایزه و نشست‌های فعال پاک می‌شوند. نام کاربری و اطلاعات ورود حساب‌ها باقی می‌ماند.", color = MutedColor, fontSize = 10.sp, modifier = Modifier.padding(top=8.dp))
                                Button(onClick = {
                                    if (resetConfirm != "keep") { resetConfirm = "keep"; resetPhrase = "" }
                                    else {
                                        val server = httpServer
                                        if (!running || server == null) adminMessage = "برای ریست، ابتدا سرور را روشن کن."
                                        else {
                                            val result = server.resetAllData(server.adminKey(), false)
                                            adminMessage = if (result.optBoolean("success")) "اطلاعات بازی پاک شد؛ ${result.optInt("preservedAccounts")} حساب حفظ شد و همه نشست‌ها باطل شدند." else "ریست انجام نشد."
                                            dashboard = server.dashboardStats()
                                            allPlayers = emptyList()
                                        }
                                        resetConfirm = ""
                                    }
                                }, enabled = running && httpServer != null, modifier = Modifier.fillMaxWidth().padding(top=10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor=Gold, contentColor=Deep, disabledContainerColor=Color(0xFF554A38))) {
                                    Text(if (resetConfirm == "keep") "تأیید نهایی: پاک‌کردن اطلاعات بازی" else "بازنشانی بدون حذف حساب‌ها", fontWeight=FontWeight.Black)
                                }
                            }
                        }
                        Surface(color = Color(0xFF281713), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Color(0xFFFF7565).copy(alpha=.72f)), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF51251D), Color(0xFF24130F)))).padding(15.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.DeleteForever, null, tint = Color(0xFFFF9A83), modifier = Modifier.size(25.dp))
                                    Text("حذف همه‌چیز همراه با حساب‌ها", color = Color(0xFFFFC1B5), fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start=9.dp))
                                }
                                Text("تمام حساب‌ها و کدهای بازیابی، نشست‌ها، پروفایل‌ها و همهٔ اطلاعات بازی حذف می‌شوند. این عملیات برگشت‌پذیر نیست.", color = Color(0xFFE0BDB5), fontSize = 10.sp, modifier = Modifier.padding(top=8.dp))
                                if (resetConfirm == "all") {
                                    OutlinedTextField(value = resetPhrase, onValueChange = { resetPhrase = it },
                                        label = { Text("برای تأیید دقیقاً بنویس: حذف کامل") }, singleLine = true,
                                        modifier = Modifier.fillMaxWidth().padding(top=9.dp),
                                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor=Color(0xFFFF9A83), unfocusedBorderColor=Color(0xFF9C6256), focusedLabelColor=Color(0xFFFFB8A8), focusedTextColor=Cream, unfocusedTextColor=Cream))
                                }
                                Button(onClick = {
                                    if (resetConfirm != "all") { resetConfirm = "all"; resetPhrase = "" }
                                    else if (resetPhrase.trim() == "حذف کامل") {
                                        val server = httpServer
                                        if (!running || server == null) adminMessage = "برای حذف کامل، ابتدا سرور را روشن کن."
                                        else {
                                            val result = server.resetAllData(server.adminKey(), true)
                                            adminMessage = if (result.optBoolean("success")) "حذف کامل انجام شد؛ ${result.optInt("deletedAccounts")} حساب و تمام اطلاعات بازی پاک شدند." else "حذف کامل انجام نشد."
                                            dashboard = server.dashboardStats()
                                            allPlayers = emptyList()
                                            recoveryCodeResult = ""
                                            recoveryCodeTarget = ""
                                        }
                                        resetConfirm = ""
                                        resetPhrase = ""
                                    }
                                }, enabled = running && httpServer != null && (resetConfirm != "all" || resetPhrase.trim() == "حذف کامل"),
                                    modifier = Modifier.fillMaxWidth().padding(top=10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor=Color(0xFFB63D32), contentColor=Color.White, disabledContainerColor=Color(0xFF65413B))) {
                                    Text(if (resetConfirm == "all") "حذف غیرقابل‌بازگشت را تأیید کن" else "شروع حذف کامل", fontWeight=FontWeight.Black)
                                }
                            }
                        }
                        if (adminMessage.isNotBlank()) Text(adminMessage, color=Gold, fontSize=11.sp, modifier=Modifier.padding(top=3.dp))
                        TextButton(onClick={ resetConfirm=""; resetPhrase=""; page="خانه" }, modifier=Modifier.fillMaxWidth()) { Text("بازگشت به مدیریت", color=Gold) }
                    }
                }
                "بازیکنان" -> PlayerManagementPage(
                    httpServer = httpServer,
                    running = running,
                    clipboard = clipboard,
                    queueOfflineAction = ::queueOfflineAction,
                    adminMessageState = adminMessageState,
                    onBack = { page = "خانه" },
                    allPlayersState = allPlayersState,
                    playerSearchState = playerSearchState,
                    deletePlayerTargetState = deletePlayerTargetState,
                    recoveryCodeResultState = recoveryCodeResultState,
                    recoveryCodeTargetState = recoveryCodeTargetState,
                    moderationTargetState = moderationTargetState,
                    moderationReasonState = moderationReasonState,
                    warningTextState = warningTextState
                )
                "هدیه به بازیکن" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("ارسال هدیه به بازیکن",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("با نام کاربری دقیق، برای هر حساب سکه یا آیتم فروشگاه ارسال کن.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=5.dp,bottom=12.dp))
                        OutlinedTextField(value=giftTarget,onValueChange={giftTarget=it.filter { ch -> ch.isLetterOrDigit() || ch=='_' }.take(20)},label={Text("نام کاربری بازیکن")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(top=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            listOf("coins" to "سکه","gems" to "جم","item" to "آیتم").forEach { (mode,label) ->
                                Button(onClick={giftMode=mode},modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=4.dp,vertical=8.dp),colors=ButtonDefaults.buttonColors(containerColor=if(giftMode==mode) Gold else Panel,contentColor=if(giftMode==mode) Deep else Cream)) { Text("ارسال $label",fontSize=10.sp) }
                            }
                        }
                        if(giftMode=="coins") {
                            OutlinedTextField(value=giftCoins,onValueChange={giftCoins=it.filter(Char::isDigit).take(7)},label={Text("مقدار سکه (۱ تا ۱٬۰۰۰٬۰۰۰)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                        } else {
                            val giftOptions=listOf("frame_gold" to "قاب طلایی","frame_neon" to "قاب نئون","badge_champion" to "نشان قهرمان","badge_veteran" to "نشان بازیکن باسابقه","sticker_crown" to "تاج طلایی","sticker_dragon" to "اژدهای آتشین","sticker_rocket" to "موشک فضایی","sticker_ghost" to "روح بامزه","sticker_trophy" to "جام افسانه‌ای","sticker_unicorn" to "تک‌شاخ رنگین","sticker_robot" to "ربات نئون","sticker_diamond" to "الماس درخشان")
                            Box(Modifier.fillMaxWidth().padding(top=8.dp)) {
                                OutlinedButton(onClick={giftMenuExpanded=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                                    Text(giftOptions.firstOrNull{it.first==giftItem}?.second ?: giftItem)
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Default.ArrowDropDown,null)
                                }
                                DropdownMenu(expanded=giftMenuExpanded,onDismissRequest={giftMenuExpanded=false}) {
                                    giftOptions.forEach { option ->
                                        DropdownMenuItem(text={Text(option.second)},onClick={giftItem=option.first;giftMenuExpanded=false})
                                    }
                                }
                            }
                        }
                        Button(onClick={
                            val server=httpServer
                            val amount=giftCoins.toIntOrNull()
                            if(!running || server==null) adminMessage="ابتدا سرور را روشن کن."
                            else if(giftTarget.trim().length<3) adminMessage="نام کاربری معتبر وارد کن."
                            else if((giftMode=="coins" && (amount==null || amount !in 1..1000000)) || (giftMode=="gems" && (amount==null || amount !in 1..100000))) adminMessage=if(giftMode=="coins") "مقدار سکه باید بین ۱ تا ۱٬۰۰۰٬۰۰۰ باشد." else "مقدار جم باید بین ۱ تا ۱۰۰٬۰۰۰ باشد."
                            else {
                                val result=when(giftMode) { "coins" -> server.grantCoins(giftTarget.trim(),amount!!); "gems" -> server.grantGems(giftTarget.trim(),amount!!); else -> server.grantItem(giftTarget.trim(),giftItem) }
                                adminMessage=when(result.optString("error")) {
                                    "user_not_found" -> "این نام کاربری در سرور وجود ندارد."
                                    "already_owned" -> "این بازیکن این آیتم را قبلاً دارد."
                                    "shop_item_not_found" -> "آیتم انتخاب‌شده پیدا نشد."
                                    "invalid_amount" -> "مقدار واردشده معتبر نیست."
                                    else -> if(result.optBoolean("success")) {
                                        if(giftMode=="coins") "${amount} سکه به @${result.optString("username")} داده شد. موجودی جدید: ${result.optInt("coins")}"
                                        else if(giftMode=="gems") "${amount} جم به @${result.optString("username")} داده شد. موجودی جدید: ${result.optInt("gems")}"
                                        else "آیتم ${result.optJSONObject("item")?.optString("name")} به @${result.optString("username")} داده شد."
                                    } else "ارسال هدیه انجام نشد."
                                }
                            }
                        },modifier=Modifier.fillMaxWidth().padding(top=14.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) {
                            Icon(Icons.Default.CardGiftcard,null)
                            Text("  تأیید و ارسال هدیه",fontWeight=FontWeight.Bold)
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=12.dp))
                        Text("هدیه فقط به حسابی ارسال می‌شود که قبلاً ثبت‌نام کرده باشد. آیتم تکراری دوباره به موجودی اضافه نمی‌شود.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=10.dp))
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "لیدربورد" -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("مدیریت لیدربورد",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("این عملیات فقط رتبه‌بندی، بردها و جام‌ها را ریست می‌کند و هیچ کد جایزه‌ای را تغییر نمی‌دهد.",color=MutedColor,fontSize=12.sp,modifier=Modifier.padding(vertical=12.dp))
                        Button(onClick={
                            val server=httpServer
                            if(server==null || !running) {
                                queueOfflineAction(JSONObject().put("type","reset_leaderboard"))
                                adminMessage="ریست لیدربورد در صف قرار گرفت؛ با روشن‌شدن سرور اجرا می‌شود."
                            } else { server.resetLeaderboard(); adminMessage="لیدربورد و تمام جام‌های بازیکنان ریست شدند." }
                        },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF9D3027),contentColor=Color.White)) { Text("ریست لیدربورد و تمام جام‌ها") }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=12.sp,modifier=Modifier.padding(top=12.dp))
                        TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                    }
                }
                "انتشار نسخه" -> {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(bottom=12.dp)) {
                    Text("انتشار فایل بازی", color=Gold, fontSize=23.sp, fontWeight=FontWeight.Bold)
                    Text("فایل APK امضاشدهٔ PARTY X را انتخاب کن، نسخه و توضیحات را وارد کن و آن را برای دریافت بازیکنان منتشر کن.", color=Cream.copy(alpha=.8f), fontSize=12.sp, modifier=Modifier.padding(top=6.dp,bottom=14.dp))
                    Surface(color=Color(0xFF202B35),shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.55f)),modifier=Modifier.fillMaxWidth().padding(bottom=12.dp)) {
                        Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
                            Icon(Icons.Default.History,null,tint=Gold,modifier=Modifier.size(25.dp))
                            Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                                Text("تاریخچه نسخه‌های منتشرشده",color=Cream,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                Text(publishedVersions.size.toString()+" نسخه ثبت‌شده • مدیریت فعال‌سازی و سیاست آپدیت در همین صفحه",color=MutedColor,fontSize=10.sp)
                            }
                            Surface(color=Gold.copy(alpha=.15f),shape=RoundedCornerShape(50.dp)) {
                                Text(publishedVersions.size.toString(),color=Gold,fontWeight=FontWeight.Black,modifier=Modifier.padding(horizontal=11.dp,vertical=6.dp))
                            }
                        }
                    }
                    OutlinedButton(onClick={ apkPicker.launch(arrayOf("application/vnd.android.package-archive","application/octet-stream")) }, modifier=Modifier.fillMaxWidth(), colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                        Text("انتخاب فایل APK")
                    }
                    Text(selectedName, color=Cream, fontSize=12.sp, modifier=Modifier.padding(vertical=8.dp))
                    OutlinedTextField(versionName,{versionName=it},label={Text("شماره نسخه، مثلاً 1.0.1")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(releaseTopic,{releaseTopic=it.take(80)},label={Text("موضوع آپدیت (عنوانی که بازیکن می‌بیند)")},singleLine=true,modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    OutlinedTextField(versionCode,{versionCode=it.filter(Char::isDigit)},label={Text("کد نسخه (باید از قبلی بیشتر باشد)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    OutlinedTextField(notes,{notes=it},label={Text("توضیحات تغییرات")},modifier=Modifier.fillMaxWidth().padding(top=8.dp),minLines=2)
                    Surface(color=Panel,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.35f)),modifier=Modifier.fillMaxWidth().padding(top=10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=13.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("اجباری بودن این آپدیت",color=Cream,fontWeight=FontWeight.Bold,fontSize=13.sp)
                                Text(if(forceUpdate) "بازیکن باید آپدیت کند تا وارد بازی شود." else "بازیکن می‌تواند فعلاً با نسخه فعلی ادامه دهد.",color=MutedColor,fontSize=10.sp)
                            }
                            Switch(checked=forceUpdate,onCheckedChange={forceUpdate=it},colors=SwitchDefaults.colors(checkedThumbColor=Color.White,checkedTrackColor=Color(0xFF27845F)))
                        }
                    }
                    OutlinedButton(onClick={
                        try {
                            val manifestFile=File(context.filesDir,"updates/latest.json")
                            if(!manifestFile.isFile) publishMessage="هنوز نسخه‌ای برای تغییر سیاست آپدیت منتشر نشده است."
                            else {
                                val current=JSONObject(manifestFile.readText()).put("forceUpdate",forceUpdate)
                                manifestFile.writeText(current.toString(),Charsets.UTF_8)
                                publishMessage=if(forceUpdate) "سیاست ذخیره شد: آپدیت اجباری است." else "سیاست ذخیره شد: آپدیت اختیاری است."
                            }
                        } catch(e:Exception) { publishMessage="ذخیره سیاست ناموفق بود: " + (e.message ?: "خطای ناشناخته") }
                    },modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) { Text("ذخیره سیاست برای نسخه منتشرشده") }
                    Button(onClick={
                        val uri = selectedApk
                        val code = versionCode.toIntOrNull()
                        if(uri==null) publishMessage="ابتدا فایل APK را انتخاب کن."
                        else if(code==null || code<1 || versionName.isBlank()) publishMessage="شماره نسخه معتبر نیست."
                        else if(!running) publishMessage="ابتدا سرور را روشن کن تا انتشار روی آدرس به‌روزرسانی فعال شود."
                        else {
                            val dir=File(context.filesDir,"updates").apply{mkdirs()}
                            val temp=File(dir,"release-upload.tmp.apk")
                            try {
                                context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output -> input.copyTo(output) } } ?: error("فایل قابل خواندن نیست")
                                if(!temp.isFile || temp.length()<1024L) error("فایل انتخاب‌شده APK معتبر یا کامل نیست.")
                                val packageInfo=context.packageManager.getPackageArchiveInfo(temp.absolutePath,0) ?: error("اندروید نتوانست اطلاعات APK را بخواند.")
                                if(packageInfo.packageName!="com.partyx.app") error("این فایل متعلق به برنامه PARTY X نیست.")
                                val apkCode=if(android.os.Build.VERSION.SDK_INT>=28) packageInfo.longVersionCode.toInt() else packageInfo.versionCode
                                val apkName=packageInfo.versionName.orEmpty()
                                if(apkCode!=code) error("کد نسخهٔ داخل APK ($apkCode) با کد واردشده ($code) یکسان نیست.")
                                if(apkName.isNotBlank() && apkName!=versionName.trim()) error("نام نسخهٔ داخل APK ($apkName) با نام واردشده یکسان نیست.")
                                val historyFile=File(dir,"releases.json")
                                val history=try{if(historyFile.isFile) JSONArray(historyFile.readText()) else JSONArray()}catch(_:Exception){JSONArray()}
                                val highest=(0 until history.length()).mapNotNull{history.optJSONObject(it)?.optInt("versionCode")}.maxOrNull() ?: 0
                                if(code<=highest) error("کد نسخه باید از آخرین نسخهٔ ثبت‌شده ($highest) بزرگ‌تر باشد.")
                                val digest=java.security.MessageDigest.getInstance("SHA-256")
                                temp.inputStream().use { input -> val buffer=ByteArray(8192); while(true){val count=input.read(buffer); if(count<0) break; digest.update(buffer,0,count)} }
                                val sha256=digest.digest().joinToString("") { "%02x".format(it) }
                                val archive=File(dir,"release-"+code+".apk")
                                if(archive.exists()) error("آرشیو این کد نسخه از قبل وجود دارد؛ کد نسخهٔ تازه انتخاب کن.")
                                temp.copyTo(archive,overwrite=false)
                                val latest=File(dir,"latest.apk")
                                val staged=File(dir,"latest.apk.new")
                                archive.copyTo(staged,overwrite=true)
                                val backup=File(dir,"latest.apk.previous")
                                if(backup.exists()) backup.delete()
                                if(latest.exists() && !latest.renameTo(backup)) error("نسخهٔ فعال فعلی قابل پشتیبان‌گیری نیست.")
                                if(!staged.renameTo(latest)) {
                                    if(backup.exists()) backup.renameTo(latest)
                                    error("جایگزینی فایل فعال ناموفق بود؛ نسخهٔ قبلی بازیابی شد.")
                                }
                                val manifest=JSONObject().put("versionName",apkName.ifBlank{versionName.trim()}).put("versionCode",apkCode).put("packageName",packageInfo.packageName).put("topic",releaseTopic.trim()).put("notes",notes.trim()).put("forceUpdate",forceUpdate).put("apkPath","/update/latest.apk").put("sha256",sha256).put("sizeBytes",archive.length()).put("publishedAt",System.currentTimeMillis())
                                val manifestTemp=File(dir,"latest.json.new")
                                val manifestTarget=File(dir,"latest.json")
                                val manifestBackup=File(dir,"latest.json.previous")
                                manifestTemp.writeText(manifest.toString(),Charsets.UTF_8)
                                if(manifestBackup.exists()) manifestBackup.delete()
                                if(manifestTarget.exists() && !manifestTarget.renameTo(manifestBackup)) error("اطلاعات نسخهٔ فعال فعلی قابل پشتیبان‌گیری نیست.")
                                if(!manifestTemp.renameTo(manifestTarget)) {
                                    if(manifestBackup.exists()) manifestBackup.renameTo(manifestTarget)
                                    error("ثبت اطلاعات نسخهٔ جدید ناموفق بود؛ اطلاعات قبلی بازیابی شد.")
                                }
                                val updated=JSONArray()
                                for(i in 0 until history.length()){
                                    val row=history.optJSONObject(i)?:continue
                                    row.put("active",false)
                                    updated.put(row)
                                }
                                updated.put(JSONObject().put("versionName",apkName.ifBlank{versionName.trim()}).put("versionCode",apkCode).put("topic",releaseTopic.trim()).put("notes",notes.trim()).put("forceUpdate",forceUpdate).put("active",true).put("apkFile",archive.name).put("sha256",sha256).put("sizeBytes",archive.length()).put("publishedAt",System.currentTimeMillis()))
                                val historyTemp=File(dir,"releases.json.new")
                                historyTemp.writeText(updated.toString(),Charsets.UTF_8)
                                val historyTarget=File(dir,"releases.json")
                                if(historyTarget.exists() && !historyTarget.delete()) error("تاریخچهٔ نسخه‌ها قابل جایگزینی نیست.")
                                if(!historyTemp.renameTo(historyTarget)) error("ذخیرهٔ تاریخچهٔ نسخه‌ها ناموفق بود.")
                                if(backup.exists()) backup.delete()
                                if(manifestBackup.exists()) manifestBackup.delete()
                                publishedVersions=(0 until updated.length()).mapNotNull{updated.optJSONObject(it)}.reversed()
                                selectedApk=null
                                selectedName="فایلی انتخاب نشده"
                                publishMessage="نسخه $apkName (کد $apkCode) روی سرور منتشر شد؛ SHA-256 ثبت شد."
                            } catch(e:Exception) {
                                temp.delete()
                                publishMessage="انتشار ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                            }
                        }
                    },modifier=Modifier.fillMaxWidth().padding(top=14.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("بررسی و انتشار روی سرور",fontWeight=FontWeight.Bold) }
                    Text("تاریخچه نسخه‌های منتشرشده",color=Gold,fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=22.dp,bottom=8.dp))
                    if(publishedVersions.isEmpty()) Text("هنوز نسخه‌ای در تاریخچه ثبت نشده است.",color=MutedColor,fontSize=11.sp)
                    publishedVersions.forEach { release ->
                        val code=release.optInt("versionCode")
                        val active=release.optBoolean("active",false)
                        Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,if(active) Color(0xFF52C995) else Gold.copy(alpha=.25f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(release.optString("topic").ifBlank { "به‌روزرسانی PARTY X" },color=Gold,fontWeight=FontWeight.Bold,fontSize=13.sp)
                                        Text("نسخه "+release.optString("versionName")+"  •  کد "+code,color=Cream,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                        Text(if(active) "فعال برای دریافت کاربران" else "غیرفعال",color=if(active) Color(0xFF63D69A) else MutedColor,fontSize=10.sp)
                                    }
                                    TextButton(onClick={
                                        try {
                                            val dir=File(context.filesDir,"updates")
                                            val archive=File(dir,release.optString("apkFile","release-"+code+".apk"))
                                            if(active) {
                                                val current=File(dir,"latest.json")
                                                if(current.isFile && JSONObject(current.readText()).optInt("versionCode")==code) {
                                                    val latestApk=File(dir,"latest.apk")
                                                    if(latestApk.exists() && !latestApk.delete()) error("حذف فایل نسخه فعال ناموفق بود.")
                                                    if(!current.delete()) error("حذف اطلاعات نسخه فعال ناموفق بود.")
                                                }
                                                release.put("active",false).put("forceUpdate",false)
                                                publishMessage="نسخه "+release.optString("versionName")+" غیرفعال شد؛ فایل به‌روزرسانی فعال نیست و هیچ اجباری برای نصب آن وجود ندارد."
                                            } else {
                                                if(!archive.isFile) error("فایل APK آرشیو این نسخه پیدا نشد.")
                                                val latestApk=File(dir,"latest.apk")
                                                val tempApk=File(dir,"latest.apk.tmp")
                                                archive.copyTo(tempApk,overwrite=true)
                                                if(latestApk.exists() && !latestApk.delete()) error("جایگزینی فایل نسخه فعال ناموفق بود.")
                                                if(!tempApk.renameTo(latestApk)) error("آماده‌سازی فایل نسخه فعال ناموفق بود.")
                                                val manifest=JSONObject().put("versionName",release.optString("versionName")).put("versionCode",code).put("topic",release.optString("topic","به‌روزرسانی PARTY X")).put("notes",release.optString("notes")).put("forceUpdate",release.optBoolean("forceUpdate",false)).put("apkPath","/update/latest.apk")
                                                val tempManifest=File(dir,"latest.json.tmp")
                                                tempManifest.writeText(manifest.toString(),Charsets.UTF_8)
                                                val currentManifest=File(dir,"latest.json")
                                                if(currentManifest.exists() && !currentManifest.delete()) error("جایگزینی اطلاعات نسخه فعال ناموفق بود.")
                                                if(!tempManifest.renameTo(currentManifest)) error("ثبت اطلاعات نسخه فعال ناموفق بود.")
                                                publishedVersions.forEach { item -> item.put("active",item.optInt("versionCode")==code) }
                                                release.put("active",true)
                                                publishMessage="نسخه "+release.optString("versionName")+" فعال شد؛ سیاست آپدیت آن "+(if(release.optBoolean("forceUpdate",false)) "اجباری" else "اختیاری")+" است."
                                            }
                                            val all=JSONArray(); publishedVersions.forEach{all.put(it)}
                                            File(dir,"releases.json").writeText(all.toString(),Charsets.UTF_8)
                                            publishedVersions=publishedVersions.map{JSONObject(it.toString())}
                                        } catch(e:Exception) { publishMessage="تغییر وضعیت ناموفق بود: "+(e.message?: "خطا") }
                                    }) { Text(if(active) "غیرفعال‌سازی" else "فعال‌سازی",color=if(active) Color(0xFFFF987F) else Gold) }
                                    TextButton(onClick={
                                        try {
                                            val required=!release.optBoolean("forceUpdate",false)
                                            release.put("forceUpdate",required)
                                            val dir=File(context.filesDir,"updates")
                                            val current=File(dir,"latest.json")
                                            if(active && current.isFile && JSONObject(current.readText()).optInt("versionCode")==code) {
                                                val manifest=JSONObject(current.readText()).put("forceUpdate",required)
                                                current.writeText(manifest.toString(),Charsets.UTF_8)
                                            }
                                            val all=JSONArray(); publishedVersions.forEach{all.put(it)}
                                            File(dir,"releases.json").writeText(all.toString(),Charsets.UTF_8)
                                            publishedVersions=publishedVersions.map{JSONObject(it.toString())}
                                            publishMessage=if(required) "آپدیت نسخه "+release.optString("versionName")+" اجباری شد." else "آپدیت نسخه "+release.optString("versionName")+" اختیاری شد."
                                        } catch(e:Exception) { publishMessage="تغییر سیاست آپدیت ناموفق بود: "+(e.message?: "خطا") }
                                    },enabled=active || !release.optBoolean("active",false)) { Text(if(release.optBoolean("forceUpdate",false)) "اجباری • تغییر به اختیاری" else "اختیاری • تغییر به اجباری",color=if(release.optBoolean("forceUpdate",false)) Color(0xFFFFC46B) else Gold,fontSize=10.sp) }
                                }
                                Text(release.optString("notes"),color=MutedColor,fontSize=10.sp,maxLines=2)
                                TextButton(onClick={
                                    try {
                                        val dir=File(context.filesDir,"updates")
                                        if(active) {
                                            val latest=File(dir,"latest.apk")
                                            val manifest=File(dir,"latest.json")
                                            if(latest.exists() && !latest.delete()) error("حذف فایل فعال ناموفق بود")
                                            if(manifest.exists() && !manifest.delete()) error("حذف اطلاعات انتشار ناموفق بود")
                                        }
                                        val archive=File(dir,release.optString("apkFile","release-"+code+".apk"))
                                        if(archive.exists() && !archive.delete()) error("حذف فایل آرشیو ناموفق بود")
                                        publishedVersions=publishedVersions.filterNot { it.optInt("versionCode")==code }
                                        val all=JSONArray(); publishedVersions.forEach{all.put(it)}
                                        File(dir,"releases.json").writeText(all.toString(),Charsets.UTF_8)
                                        publishMessage="رکورد و فایل نسخه "+release.optString("versionName")+" حذف شد."
                                    } catch(e:Exception) { publishMessage="حذف نسخه ناموفق بود: "+(e.message?: "خطا") }
                                },colors=ButtonDefaults.textButtonColors(contentColor=Color(0xFFFF8A75))) { Text("حذف این نسخه") }
                                Text(if(!active) "وضعیت: غیرفعال؛ آپدیت لازم نیست" else if(release.optBoolean("forceUpdate",false)) "سیاست: نصب اجباری" else "سیاست: اختیاری",color=MutedColor,fontSize=9.sp)
                            }
                        }
                    }
                    OutlinedButton(onClick={
                        try {
                            val dir=File(context.filesDir,"updates")
                            val apk=File(dir,"latest.apk")
                            val manifest=File(dir,"latest.json")
                            val existed=apk.exists() || manifest.exists()
                            if(apk.exists() && !apk.delete()) error("حذف فایل APK ناموفق بود")
                            if(manifest.exists() && !manifest.delete()) error("حذف اطلاعات انتشار ناموفق بود")
                            publishMessage=if(existed) "انتشار نسخه حذف شد؛ بازی دیگر این آپدیت را پیشنهاد نمی‌کند." else "نسخه‌ای برای حذف منتشر نشده است."
                            selectedApk=null
                        } catch(e:Exception) { publishMessage="حذف انتشار ناموفق بود: " + (e.message ?: "خطای ناشناخته") }
                    },modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFFF8A75))) { Text("حذف کامل نسخهٔ منتشرشده") }
                    if(publishMessage.isNotBlank()) Text(publishMessage,color=if(publishMessage.startsWith("نسخه")) Color(0xFF63D68A) else Color(0xFFFF9C80),fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                    Text("نشانی دریافت در شبکه محلی: http://IP-گوشی:8787/update/latest.json",color=Cream.copy(alpha=.65f),fontSize=11.sp,modifier=Modifier.padding(top=16.dp))
                    Text("با روشن‌بودن کلید سرور، سرویس پیش‌زمینه پس از خروج از صفحه و قفل گوشی نیز اجرا می‌ماند و اعلان دائمی نشان می‌دهد. برای پایداری بیشتر، محدودیت باتری برنامه را بردار. خاموش‌کردن کلید، سرویس را متوقف می‌کند. دسترسی خارج از Wi‑Fi به مسیر عمومی امن نیاز دارد.",color=Cream.copy(alpha=.65f),fontSize=10.sp,modifier=Modifier.padding(top=8.dp))
                    }
                    TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                }
                else -> {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Surface(color=Color(0xFF1B2028),shape=RoundedCornerShape(26.dp),border=BorderStroke(1.dp,Color(0xFF343B46)),modifier=Modifier.fillMaxWidth()) {
                            Box(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF34291B),Color(0xFF222832),Color(0xFF1B2028))))) {
                                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Surface(color=if(running) Color(0xFF1D4B3A) else Color(0xFF4A302D),shape=RoundedCornerShape(15.dp)) {
                                            Icon(if(running) Icons.Default.Dns else Icons.Default.CloudOff,null,tint=if(running) Color(0xFF67D6A0) else Color(0xFFFF9A83),modifier=Modifier.padding(12.dp).size(27.dp))
                                        }
                                        Column(Modifier.weight(1f).padding(horizontal=11.dp)) {
                                            Text("PARTY X",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Black)
                                            Text("پنل مدیریت سرور",color=Color(0xFFC5C9D0),fontSize=11.sp)
                                        }
                                        Surface(color=if(running) Color(0xFF1D4B3A) else Color(0xFF4A302D),shape=RoundedCornerShape(50)) {
                                            Text(if(running) "● فعال" else "● خاموش",color=if(running) Color(0xFF76E0AD) else Color(0xFFFFA18D),fontSize=11.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(horizontal=11.dp,vertical=7.dp))
                                        }
                                    }
                                    Text(if(running) "سرویس محلی در حال اجراست" else "سرور هنوز اجرا نشده است",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=19.dp))
                                    Text(if(running) "بازیکن‌ها می‌توانند از شبکهٔ متصل به این گوشی وصل شوند." else "برای فعال‌کردن بازی، کلید زیر را روشن کن.",color=Color(0xFFB8BEC8),fontSize=11.sp,modifier=Modifier.padding(top=5.dp))
                                    Row(Modifier.fillMaxWidth().padding(top=13.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Text("اجرای سرور در پس‌زمینه",color=Color.White,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                                        Spacer(Modifier.weight(1f))
                                        Switch(checked=running,onCheckedChange={enabled ->
                                            if (enabled && android.os.Build.VERSION.SDK_INT >= 33 &&
                                                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            running=enabled
                                        },colors=SwitchDefaults.colors(checkedThumbColor=Color.White,checkedTrackColor=Color(0xFF27845F)))
                                    }
                                    Text(
                                        if(running) "سرور با اعلان دائمی و سرویس پیش‌زمینه فعال می‌ماند؛ می‌توانی از برنامه خارج شوی یا صفحه را قفل کنی."
                                        else "برای ادامهٔ کار پس از خروج از برنامه، سرور را روشن کن.",
                                        color=Color(0xFFB8BEC8),fontSize=10.sp,modifier=Modifier.padding(top=7.dp)
                                    )
                                    OutlinedButton(onClick={
                                        try {
                                            context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:${context.packageName}")))
                                        } catch (_:Exception) {
                                            adminMessage="تنظیمات برنامه در این گوشی باز نشد."
                                        }
                                    },modifier=Modifier.fillMaxWidth().padding(top=9.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                                        Text("تنظیم باتری برای پایداری بیشتر سرور")
                                    }
                                    Text("در صفحهٔ اطلاعات برنامه، بخش باتری را روی «بدون محدودیت» یا «اجازهٔ فعالیت در پس‌زمینه» بگذار. برای توقف کامل، کلید سرور را خاموش کن.",
                                        color=MutedColor,fontSize=9.sp,modifier=Modifier.padding(top=4.dp))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top=11.dp),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.Router,"درگاه","8787","سرویس محلی")
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.Storage,"ذخیره‌سازی",if(running) "آماده" else "متوقف","داده‌های بازی")
                        }
                        Surface(color=Color(0xFF1B2028),shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth().padding(top=11.dp),border=BorderStroke(1.dp,Color(0xFF343B46))) {
                            Column(Modifier.padding(15.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Icon(Icons.Default.Link,null,tint=Gold,modifier=Modifier.size(20.dp))
                                    Text("آدرس اتصال",color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp,modifier=Modifier.padding(start=8.dp))
                                    Spacer(Modifier.weight(1f))
                                    Text(if(running) "آماده" else "در انتظار",color=if(running) Color(0xFF69DDA4) else Color(0xFFFFA18D),fontSize=10.sp)
                                }
                                Text("همین گوشی",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=13.dp))
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text("127.0.0.1:8787",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
                                    IconButton(onClick={clipboard.setText(AnnotatedString("http://127.0.0.1:8787"))}) { Icon(Icons.Default.ContentCopy,null,tint=Gold) }
                                }
                                Divider(color=Color.White.copy(alpha=.09f))
                                Text("گوشی‌های دیگر در همین Wi-Fi",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=10.dp))
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text("$lanAddress:8787",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
                                    IconButton(onClick={clipboard.setText(AnnotatedString("http://$lanAddress:8787"))}) { Icon(Icons.Default.ContentCopy,null,tint=Gold) }
                                    IconButton(onClick={
                                        val send=Intent(Intent.ACTION_SEND).apply { type="text/plain"; putExtra(Intent.EXTRA_TEXT,"آدرس سرور PARTY X: http://$lanAddress:8787") }
                                        context.startActivity(Intent.createChooser(send,"اشتراک آدرس سرور"))
                                    }) { Icon(Icons.Default.Share,null,tint=Gold) }
                                }
                                Text("برای اتصال محلی، هر دو گوشی باید روی یک Wi-Fi باشند. روشن‌بودن سرور در پس‌زمینه به بازماندن صفحهٔ برنامه نیاز ندارد.",color=MutedColor,fontSize=10.sp)
                                Button(onClick={
                                    val launch=context.packageManager.getLaunchIntentForPackage("com.partyx.app")
                                    if(launch!=null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    else adminMessage="ابتدا بازی PARTY X را روی همین گوشی نصب کن."
                                },modifier=Modifier.fillMaxWidth().padding(top=13.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) {
                                    Icon(Icons.Default.SportsEsports,null,modifier=Modifier.size(18.dp))
                                    Text("  باز کردن بازی",fontWeight=FontWeight.Bold)
                                }
                                OutlinedButton(onClick={page="انتشار نسخه"},modifier=Modifier.fillMaxWidth().padding(top=8.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                                    Icon(Icons.Default.SystemUpdate,null,modifier=Modifier.size(18.dp))
                                    Text("  انتشار فایل بازی (APK)",fontWeight=FontWeight.Bold)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top=23.dp,bottom=3.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column {
                                Text("مرکز مدیریت",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Black)
                                Text("همه ابزارهای کنترل PARTY X در یک‌جا",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=3.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(color=Gold.copy(alpha=.10f),shape=RoundedCornerShape(50.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.18f))) {
                                Text("۱۰ ابزار",color=Gold,fontSize=10.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(horizontal=11.dp,vertical=7.dp))
                            }
                        }
                        Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.LocalOffer,"مدیریت فروشگاه",Color(0xFFFFC857)) {
                                    shopAdminRows=httpServer?.shopCatalog()?.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
                                    shopAdminRows.firstOrNull()?.let { item ->
                                        shopAdminItemId=item.optString("id")
                                        val gem=item.optInt("originalGemPrice")>0
                                        shopAdminOriginal=(if(gem)item.optInt("originalGemPrice") else item.optInt("originalPrice",item.optInt("price"))).toString()
                                        shopAdminSale=(if(gem)item.optInt("saleGemPrice") else item.optInt("salePrice")).let { if(it>0) it.toString() else "" }
                                        shopAdminSaleEnabled=item.optBoolean("saleEnabled",false)
                                    }
                                    page="مدیریت فروشگاه"
                                }
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.Visibility,"بازی‌های زنده",Color(0xFF4DD0C8)){ liveGamesSnapshot=httpServer?.adminLiveGames(httpServer!!.adminKey()) ?: JSONObject(); page="بازی‌های زنده" }
                                ServerTile(Icons.Default.People,"بازیکنان",Color(0xFF58B89A)){page="بازیکنان"}
                                ServerTile(Icons.Default.Analytics,"آمار و کلن‌ها",Color(0xFF65A7D8)){page="آمار و کلن‌ها"}
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.CardGiftcard,"کدهای جایزه",Color(0xFFC49AE8)){page="کدهای جایزه"}
                                ServerTile(Icons.Default.CardGiftcard,"هدیه به بازیکن",Color(0xFFE0B75C)){page="هدیه به بازیکن"}
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.EmojiEvents,"لیدربورد",Color(0xFFE5BD65)){page="لیدربورد"}
                                ServerTile(Icons.Default.SystemUpdate,"انتشار فایل بازی",Color(0xFF68A9D6)){page="انتشار نسخه"}
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.Tune,"تنظیمات بازی",Color(0xFFB9A1E8)){page="تنظیمات بازی"}
                                ServerTile(Icons.Default.Campaign,"اطلاعیه‌ها",Color(0xFFFFC857)){page="اطلاعیه‌ها"}
                                ServerTile(Icons.Default.Chat,"پشتیبانی رسمی",Color(0xFF72B8D8)){page="پشتیبانی رسمی"}
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.Router,"آدرس‌های رسمی",Color(0xFF42A5F5)){page="آدرس‌های رسمی"}
                                ServerTile(Icons.Default.EmojiEvents,"رویدادها",Color(0xFFB58BFF)){page="رویدادها"}
                                ServerTile(Icons.Default.Settings,"ربات‌ها",Color(0xFF69C9E8)){page="ربات‌ها"}
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                ServerTile(Icons.Default.Flag,"گزارش‌ها",Color(0xFFE28B7A)){page="گزارش‌ها"}
                                ServerTile(Icons.Default.AssignmentTurnedIn,"گزارش بازی‌ها",Color(0xFF63C6D8)){page="گزارش بازی‌ها"}
                                ServerTile(Icons.Default.Category,"دسته‌بندی اسم‌وفامیل",Color(0xFFDB8BC7)){page="دسته‌بندی اسم‌وفامیل"}
                                ServerTile(Icons.Default.RestartAlt,"ریست بازی",Color(0xFFE0A36A)){page="ریست بازی"}
                            }
                        }
                        if(adminMessage.isNotBlank()) {
                            Surface(color=Color(0xFF29251F),shape=RoundedCornerShape(13.dp),modifier=Modifier.fillMaxWidth().padding(top=12.dp)) {
                                Text(adminMessage,color=Gold,fontSize=11.sp,modifier=Modifier.padding(12.dp))
                            }
                        }
                        Text("PARTY X SERVER  •  کنترل و مدیریت",color=MutedColor,fontSize=10.sp,modifier=Modifier.fillMaxWidth().padding(vertical=18.dp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}



@Composable private fun ServerStatsPage(
    dashboardState: androidx.compose.runtime.MutableState<JSONObject?>,
    allClansState: androidx.compose.runtime.MutableState<List<JSONObject>>,
    httpServer: UpdateHttpServer?,
    onBack: () -> Unit
) {
    var dashboard by dashboardState
    var allClans by allClansState

                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("آمار سرور و کلن‌ها",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("کاربران آنلاین با ضربان اتصال ۹۰ ثانیه‌ای محاسبه می‌شوند؛ این عدد با تعداد حساب‌های ثبت‌نام‌شده فرق دارد.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.People,"ثبت‌نام‌شده‌ها",dashboard?.optInt("registeredUsers")?.toString() ?: "—","کل حساب‌های ساخته‌شده")
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.Wifi,"آنلاین",dashboard?.optInt("onlineUsers")?.toString() ?: "—","فعال در ۹۰ ثانیه اخیر")
                        }
                        Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.Groups,"کلن‌ها",dashboard?.optInt("clanCount")?.toString() ?: "—","کل کلن‌های ساخته‌شده")
                            DashboardInfoCard(Modifier.weight(1f),Icons.Default.MeetingRoom,"اتاق‌ها",dashboard?.optInt("roomCount")?.toString() ?: "—","اتاق‌های ثبت‌شده")
                        }
                        Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.End) {
                            TextButton(onClick={ dashboard=httpServer?.dashboardStats(); allClans=httpServer?.allClans()?.optJSONArray("clans")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList() }) { Text("به‌روزرسانی آمار",color=Gold) }
                        }
                        Text("کلن‌های ساخته‌شده (${allClans.size})",color=Gold,fontSize=17.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=8.dp,bottom=6.dp))
                        if(allClans.isEmpty()) Text("هنوز کلنی ساخته نشده است.",color=MutedColor,fontSize=12.sp)
                        allClans.forEach { clan ->
                            Surface(color=Panel,shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.28f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Icon(Icons.Default.Shield,null,tint=Gold)
                                        Text(clan.optString("name"),color=Cream,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f).padding(start=8.dp))
                                        Text("${clan.optInt("memberCount")} عضو",color=Gold,fontSize=11.sp)
                                    }
                                    Text("مالک: ${clan.optString("owner")}  •  کد دعوت: ${clan.optString("id")}",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                                }
                            }
                        }
                        TextButton(onClick={onBack()}) { Text("بازگشت",color=Gold) }
                    }
}

@Composable private fun OfficialEndpointsPage(
    officialEndpointInputState: androidx.compose.runtime.MutableState<String>,
    officialEndpointRowsState: androidx.compose.runtime.MutableState<List<String>>,
    adminMessageState: androidx.compose.runtime.MutableState<String>,
    lanAddress: String,
    running: Boolean,
    httpServer: UpdateHttpServer?,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    queueOfflineAction: (JSONObject) -> Unit
) {
    var officialEndpointInput by officialEndpointInputState
    var officialEndpointRows by officialEndpointRowsState
    var adminMessage by adminMessageState

                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("مدیریت IPهای رسمی",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("این آدرس‌ها از طرف مدیر سرور به بازی ارسال می‌شوند و بازیکن عادی نمی‌تواند آن‌ها را حذف کند. آدرس فعال فعلی را هم می‌توانی اضافه کنی.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        OutlinedTextField(value=officialEndpointInput,onValueChange={officialEndpointInput=it.trim().take(200)},label={Text("آدرس رسمی سرور")},placeholder={Text("http://192.168.1.10:8787")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        Button(onClick={
                            val value = officialEndpointInput.trim()
                            if (value.startsWith("http://") || value.startsWith("https://")) {
                                val server = httpServer
                                if (server == null || !running) {
                                    queueOfflineAction(JSONObject().put("type", "add_endpoint").put("value", value))
                                    officialEndpointRows = (officialEndpointRows + value).distinct()
                                    officialEndpointInput = ""
                                    adminMessage = "آدرس در صف عملیات ذخیره شد؛ با روشن‌شدن سرور ثبت و به بازی‌ها اعلام می‌شود."
                                } else {
                                    val result = server.addOfficialEndpoint(server.adminKey(), value)
                                    if (result.optBoolean("success")) {
                                        officialEndpointInput = ""
                                        officialEndpointRows = result.optJSONArray("endpoints")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
                                        adminMessage = "آدرس رسمی ذخیره شد و به بازی‌ها اعلام می‌شود."
                                    } else adminMessage = "ذخیره آدرس انجام نشد."
                                }
                            } else adminMessage = "آدرس معتبر نیست؛ http:// یا https:// وارد کن."
                        },enabled=officialEndpointInput.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) {
                            Icon(Icons.Default.Add,null); Text("  افزودن IP رسمی")
                        }
                        Button(onClick={
                            val current="http://$lanAddress:8787"
                            val server=httpServer
                            if(server==null || !running) {
                                queueOfflineAction(JSONObject().put("type","add_endpoint").put("value",current))
                                officialEndpointRows=(officialEndpointRows+current).distinct()
                                adminMessage="IP گوشی در صف ثبت قرار گرفت؛ با روشن‌شدن سرور اعمال می‌شود."
                            } else {
                                val result=server.addOfficialEndpoint(server.adminKey(),current)
                                officialEndpointRows=result.optJSONArray("endpoints")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: officialEndpointRows
                                adminMessage=if(result.optBoolean("success")) "آدرس شبکه محلی اضافه شد." else "افزودن آدرس انجام نشد."
                            }
                        },modifier=Modifier.fillMaxWidth().padding(top=6.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                            Icon(Icons.Default.Wifi,null); Text("  افزودن IP همین گوشی ($lanAddress)")
                        }
                        Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("IPهای ثبت‌شده برای همه بازیکنان",color=Cream,fontSize=15.sp,fontWeight=FontWeight.Bold)
                                Text("${officialEndpointRows.size} آدرس رسمی",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=3.dp))
                            }
                            TextButton(onClick={
                                val server=httpServer
                                if(server==null || !running) {
                                    adminMessage="برای دریافت فهرست به‌روز، سرور را روشن کن؛ فهرست ذخیره‌شده همچنان نمایش داده می‌شود."
                                } else {
                                    val result=server.officialEndpoints()
                                    officialEndpointRows=result.optJSONArray("endpoints")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
                                    adminMessage="فهرست IPهای رسمی به‌روزرسانی شد."
                                }
                            }) { Icon(Icons.Default.Refresh,null,tint=Gold); Text("  تازه‌سازی",color=Gold) }
                        }
                        Text("حذف هر آدرس از این فهرست، آن را از فهرست رسمی مرکزی حذف می‌کند؛ بازی‌ها پس از دریافت فهرست تازه دیگر آن را به‌عنوان IP رسمی پیشنهاد نمی‌کنند.",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(bottom=8.dp))
                        if(officialEndpointRows.isEmpty()) {
                            Text("هنوز IP رسمی ثبت نشده است.",color=MutedColor,fontSize=12.sp,modifier=Modifier.padding(top=8.dp))
                        }
                        officialEndpointRows.forEach { endpoint ->
                            Surface(color=Panel,shape=RoundedCornerShape(14.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.25f)),modifier=Modifier.fillMaxWidth().padding(top=8.dp)) {
                                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(endpoint,color=Color.White,fontSize=11.sp,fontWeight=FontWeight.Bold)
                                        Text("IP رسمی • مدیریت‌شده توسط سرور",color=Color(0xFF42A5F5),fontSize=10.sp,modifier=Modifier.padding(top=4.dp))
                                    }
                                    IconButton(onClick={
                                        clipboard.setText(AnnotatedString(endpoint))
                                        adminMessage="آدرس کپی شد."
                                    }) { Icon(Icons.Default.ContentCopy,null,tint=Gold) }
                                    IconButton(onClick={
                                        val server=httpServer
                                        if(server==null || !running) {
                                            queueOfflineAction(JSONObject().put("type","remove_endpoint").put("value",endpoint))
                                            officialEndpointRows=officialEndpointRows.filterNot { it==endpoint }
                                            adminMessage="حذف IP در صف عملیات قرار گرفت؛ با روشن‌شدن سرور انجام می‌شود."
                                        } else {
                                            val result=server.removeOfficialEndpoint(server.adminKey(),endpoint)
                                            officialEndpointRows=result.optJSONArray("endpoints")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
                                            adminMessage=if(result.optBoolean("success")) "آدرس رسمی حذف شد." else "حذف آدرس انجام نشد."
                                        }
                                    }) { Icon(Icons.Default.Delete,null,tint=Color(0xFFFF8A80)) }
                                }
                            }
                        }
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp,modifier=Modifier.padding(top=12.dp))
                    }
}

@Composable private fun RowScope.ServerTile(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,color:Color,onClick:()->Unit) {
    Surface(
        color=Color(0xFF1A2029),
        shape=RoundedCornerShape(21.dp),
        modifier=Modifier.weight(1f).height(104.dp).clickable(onClick=onClick),
        border=BorderStroke(1.dp,Color.White.copy(alpha=.075f)),
        shadowElevation=5.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(Brush.horizontalGradient(listOf(color.copy(alpha=.05f),color,color.copy(alpha=.05f)))))
            Column(Modifier.fillMaxSize().padding(horizontal=14.dp,vertical=12.dp),verticalArrangement=Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Surface(
                        color=color.copy(alpha=.13f),
                        shape=RoundedCornerShape(14.dp),
                        border=BorderStroke(1.dp,color.copy(alpha=.22f))
                    ) {
                        Icon(icon,null,tint=color,modifier=Modifier.padding(10.dp).size(23.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(color=Color(0xFF252D38),shape=CircleShape) {
                        Icon(Icons.Default.ChevronLeft,null,tint=Color(0xFF9BA7B7),modifier=Modifier.padding(5.dp).size(15.dp))
                    }
                }
                Text(title,color=Color(0xFFF4F6F9),fontWeight=FontWeight.Bold,fontSize=13.sp,maxLines=1)
            }
        }
    }
}
@Composable private fun DashboardInfoCard(modifier:Modifier,icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,value:String,subtitle:String) {
    Surface(
        color=Color(0xFF1A2029),
        shape=RoundedCornerShape(21.dp),
        modifier=modifier,
        border=BorderStroke(1.dp,Color.White.copy(alpha=.08f)),
        shadowElevation=4.dp
    ) {
        Box(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF232B36),Color(0xFF171C24))))) {
            Column(Modifier.padding(15.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Surface(color=Gold.copy(alpha=.13f),shape=RoundedCornerShape(11.dp)) {
                        Icon(icon,null,tint=Gold,modifier=Modifier.padding(7.dp).size(17.dp))
                    }
                    Text("  $title",color=Color(0xFFD8DEE8),fontWeight=FontWeight.SemiBold,fontSize=11.sp)
                }
                Text(value,color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Black,modifier=Modifier.padding(top=11.dp))
                Text(subtitle,color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=3.dp))
            }
        }
    }
}


@Composable private fun ShopManagementPage(
    shopAdminRowsState: androidx.compose.runtime.MutableState<List<JSONObject>>,
    dailyFreeStockState: androidx.compose.runtime.MutableState<String>,
    dailyFreeHoursState: androidx.compose.runtime.MutableState<String>,
    dailyOfferRowsState: androidx.compose.runtime.MutableState<List<JSONObject>>,
    shopAdminItemIdState: androidx.compose.runtime.MutableState<String>,
    shopAdminOriginalState: androidx.compose.runtime.MutableState<String>,
    shopAdminSaleState: androidx.compose.runtime.MutableState<String>,
    shopAdminSaleEnabledState: androidx.compose.runtime.MutableState<Boolean>,
    shopAdminMenuState: androidx.compose.runtime.MutableState<Boolean>,
    adminMessageState: androidx.compose.runtime.MutableState<String>,
    httpServer: UpdateHttpServer?,
    running: Boolean,
    onBack: () -> Unit
) {
    var shopAdminRows by shopAdminRowsState
    var dailyFreeStock by dailyFreeStockState
    var dailyFreeHours by dailyFreeHoursState
    var dailyOfferRows by dailyOfferRowsState
    var shopAdminItemId by shopAdminItemIdState
    var shopAdminOriginal by shopAdminOriginalState
    var shopAdminSale by shopAdminSaleState
    var shopAdminSaleEnabled by shopAdminSaleEnabledState
    var shopAdminMenu by shopAdminMenuState
    var adminMessage by adminMessageState

                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text("مدیریت قیمت و تخفیف فروشگاه",color=Gold,fontSize=21.sp,fontWeight=FontWeight.Black)
                        Text("قیمت اصلی جدا ذخیره می‌شود؛ با حذف تخفیف، همان قیمت اصلی برمی‌گردد.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        val selectedShopItem=shopAdminRows.firstOrNull { it.optString("id")==shopAdminItemId }
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick={shopAdminMenu=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                                Text(selectedShopItem?.optString("name") ?: "انتخاب آیتم فروشگاه")
                                Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown,null)
                            }
                            DropdownMenu(expanded=shopAdminMenu,onDismissRequest={shopAdminMenu=false}) {
                                shopAdminRows.forEach { item ->
                                    DropdownMenuItem(text={Text(item.optString("name"))},onClick={
                                        shopAdminItemId=item.optString("id")
                                        val gem=item.optInt("originalGemPrice")>0
                                        shopAdminOriginal=(if(gem)item.optInt("originalGemPrice") else item.optInt("originalPrice",item.optInt("price"))).toString()
                                        shopAdminSale=(if(gem)item.optInt("saleGemPrice") else item.optInt("salePrice")).let { if(it>0) it.toString() else "" }
                                        shopAdminSaleEnabled=item.optBoolean("saleEnabled",false)
                                        shopAdminMenu=false
                                    })
                                }
                            }
                        }
                        if(selectedShopItem!=null) {
                            val gem=selectedShopItem.optInt("originalGemPrice")>0
                            val currency=if(gem) "جم" else "سکه"
                            val original=shopAdminOriginal.toIntOrNull() ?: 0
                            val sale=shopAdminSale.toIntOrNull() ?: 0
                            OutlinedTextField(value=shopAdminOriginal,onValueChange={shopAdminOriginal=it.filter(Char::isDigit).take(9)},label={Text("قیمت اصلی ($currency)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=10.dp))
                            OutlinedTextField(value=shopAdminSale,onValueChange={shopAdminSale=it.filter(Char::isDigit).take(9)},label={Text("قیمت تخفیفی ($currency)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text("فعال‌سازی تخفیف",color=Cream,fontWeight=FontWeight.Bold); Text("با خاموش‌کردن، قیمت اصلی برمی‌گردد.",color=MutedColor,fontSize=10.sp) }
                                Switch(checked=shopAdminSaleEnabled,onCheckedChange={shopAdminSaleEnabled=it})
                            }
                            if(shopAdminSaleEnabled && original>sale && sale>0) {
                                Surface(color=Color(0xFF3B2D18),shape=RoundedCornerShape(13.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.5f)),modifier=Modifier.fillMaxWidth().padding(top=8.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text("پیش‌نمایش پیام تخفیف",color=Gold,fontWeight=FontWeight.Bold,fontSize=12.sp)
                                        Text("تخفیف ویژه! قیمت ${selectedShopItem.optString("name")} از $original $currency به $sale $currency کاهش یافت!",color=Cream,fontSize=11.sp,modifier=Modifier.padding(top=5.dp))
                                    }
                                }
                            }
                            Button(onClick={
                                val server=httpServer
                                if(!running || server==null) adminMessage="ابتدا سرور را روشن کن."
                                else if(original<=0 || (shopAdminSaleEnabled && (sale<=0 || sale>=original))) adminMessage="قیمت تخفیفی باید بیشتر از صفر و کمتر از قیمت اصلی باشد."
                                else {
                                    val result=server.updateShopPrice(server.adminKey(),shopAdminItemId,original,sale,shopAdminSaleEnabled)
                                    if(result.optBoolean("success")) {
                                        shopAdminRows=server.shopCatalog().optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: shopAdminRows
                                        adminMessage=if(shopAdminSaleEnabled) "تخفیف ذخیره شد و در فروشگاه نمایش داده می‌شود." else "قیمت اصلی ذخیره شد."
                                    } else adminMessage=if(result.optString("error")=="invalid_price") "قیمت‌ها معتبر نیستند." else "ذخیره قیمت ناموفق بود."
                                }
                            },modifier=Modifier.fillMaxWidth().padding(top=12.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ذخیره قیمت و اعمال تخفیف",fontWeight=FontWeight.Bold) }
                            OutlinedButton(onClick={
                                shopAdminSaleEnabled=false
                                val server=httpServer
                                if(!running || server==null) adminMessage="ابتدا سرور را روشن کن."
                                else {
                                    val result=server.updateShopPrice(server.adminKey(),shopAdminItemId,original,0,false)
                                    if(result.optBoolean("success")) {
                                        shopAdminRows=server.shopCatalog().optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: shopAdminRows
                                        shopAdminSale=""
                                        adminMessage="تخفیف حذف شد؛ قیمت اصلی برگشت."
                                    } else adminMessage="بازگرداندن قیمت ناموفق بود."
                                }
                            },modifier=Modifier.fillMaxWidth().padding(top=7.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) { Text("حذف تخفیف و بازگرداندن قیمت اصلی") }
                        }

                        Divider(color=Gold.copy(alpha=.25f),modifier=Modifier.padding(vertical=16.dp))
                        Text("آیتم رایگان روزانه",color=Gold,fontSize=18.sp,fontWeight=FontWeight.Black)
                        Text("از فهرست بالا یک آیتم انتخاب کن. موجودی صفر یعنی نامحدود؛ هر بازیکن هر آیتم را روزی یک‌بار می‌تواند بگیرد.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=5.dp,bottom=8.dp))
                        OutlinedTextField(value=dailyFreeStock,onValueChange={dailyFreeStock=it.filter(Char::isDigit).take(7)},label={Text("موجودی کل (۰ = نامحدود)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=dailyFreeHours,onValueChange={dailyFreeHours=it.filter(Char::isDigit).take(3)},label={Text("مدت فعال‌بودن به ساعت")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=7.dp))
                        Button(onClick={
                            val server=httpServer;val stock=dailyFreeStock.toIntOrNull();val hours=dailyFreeHours.toIntOrNull()
                            if(!running||server==null)adminMessage="ابتدا سرور را روشن کن."
                            else if(shopAdminItemId.isBlank()||stock==null||hours==null||hours !in 1..720||stock !in 0..100000)adminMessage="آیتم، موجودی یا مدت معتبر نیست."
                            else{val result=server.setDailyFreeItem(server.adminKey(),shopAdminItemId,stock,hours)
                                adminMessage=if(result.optBoolean("success"))"آیتم رایگان روزانه فعال شد." else "ثبت آیتم روزانه ناموفق بود: "+result.optString("error")
                                dailyOfferRows=server.adminDailyOffers(server.adminKey()).optJSONArray("offers")?.let{a->(0 until a.length()).map{a.getJSONObject(it)}}?:dailyOfferRows}
                        },modifier=Modifier.fillMaxWidth().padding(top=9.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)){Text("افزودن به آیتم‌های روزانه")}
                        Text("آیتم‌های روزانه فعال",color=Cream,fontWeight=FontWeight.Bold,fontSize=14.sp,modifier=Modifier.padding(top=15.dp,bottom=5.dp))
                        if(dailyOfferRows.isEmpty())Text("هنوز آیتم رایگان روزانه‌ای تنظیم نشده است.",color=MutedColor,fontSize=11.sp)
                        dailyOfferRows.forEach{offer->
                            Surface(color=Panel,shape=RoundedCornerShape(13.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.2f)),modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)){
                                Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f)){
                                        Text(offer.optString("id"),color=Cream,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                        Text("موجودی باقی‌مانده: "+offer.optInt("remaining")+" • پایان: "+java.text.SimpleDateFormat("MM/dd HH:mm",java.util.Locale.getDefault()).format(java.util.Date(offer.optLong("expiresAt"))),color=MutedColor,fontSize=9.sp)
                                    }
                                    IconButton(onClick={val result=httpServer?.removeDailyFreeItem(httpServer!!.adminKey(),offer.optString("id"))
                                        if(result?.optBoolean("success")==true){dailyOfferRows=dailyOfferRows.filterNot{it.optString("id")==offer.optString("id")};adminMessage="آیتم رایگان از ویترین روزانه حذف شد."}
                                    }){Icon(Icons.Default.Delete,null,tint=Color(0xFFFF8A80))}
                                }
                            }
                        }

                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp,modifier=Modifier.padding(top=10.dp))
                        TextButton(onClick=onBack) { Text("بازگشت",color=Gold) }
                    }
}


@Composable
private fun PlayerManagementPage(
    httpServer: UpdateHttpServer?,
    running: Boolean,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    queueOfflineAction: (JSONObject) -> Unit,
    adminMessageState: MutableState<String>,
    onBack: () -> Unit,
    allPlayersState: MutableState<List<JSONObject>>,
    playerSearchState: MutableState<String>,
    deletePlayerTargetState: MutableState<String>,
    recoveryCodeResultState: MutableState<String>,
    recoveryCodeTargetState: MutableState<String>,
    moderationTargetState: MutableState<String>,
    moderationReasonState: MutableState<String>,
    warningTextState: MutableState<String>
) {
    var adminMessage by adminMessageState
    var allPlayers by allPlayersState
    var playerSearch by playerSearchState
    var deletePlayerTarget by deletePlayerTargetState
    var recoveryCodeResult by recoveryCodeResultState
    var recoveryCodeTarget by recoveryCodeTargetState
    var moderationTarget by moderationTargetState
    var moderationReason by moderationReasonState
    var warningText by warningTextState
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {

                        Text("مدیریت تمام بازیکنان",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Black)
                        Text("فهرست حساب‌های ثبت‌شده، وضعیت اتصال و اطلاعات بازی. کد بازیابی قبلی نمایش داده نمی‌شود؛ در صورت نیاز برای بازیکن کد تازه صادر کن.",color=MutedColor,fontSize=11.sp,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        OutlinedTextField(value=playerSearch,onValueChange={playerSearch=it},label={Text("جست‌وجو با نام یا @نام‌کاربری")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("تعداد کل حساب‌ها: ${allPlayers.size}",color=Cream,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                            TextButton(onClick={allPlayers=httpServer?.adminPlayers()?.optJSONArray("players")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()}) { Text("تازه‌سازی",color=Gold) }
                        }
                        if(recoveryCodeResult.isNotBlank()) {
                            Surface(color=Color(0xFF173B2E),shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Color(0xFF55D99A)),modifier=Modifier.fillMaxWidth().padding(bottom=10.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("کد بازیابی جدید برای @${recoveryCodeTarget}",color=Color(0xFF8BF0B8),fontWeight=FontWeight.Bold,fontSize=13.sp)
                                    Text(recoveryCodeResult,color=Color.White,fontWeight=FontWeight.Black,fontSize=17.sp,modifier=Modifier.padding(top=8.dp))
                                    Text("این کد فقط اکنون نمایش داده می‌شود. نشست‌های قبلی این حساب باطل شده‌اند؛ کد را فقط به صاحب حساب تحویل بده.",color=Cream,fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                                    TextButton(onClick={clipboard.setText(AnnotatedString(recoveryCodeResult))}) { Icon(Icons.Default.ContentCopy,null,tint=Gold); Text("  کپی کد",color=Gold) }
                                }
                            }
                        }
                        val filteredPlayers=allPlayers.filter {
                            val q=playerSearch.trim().removePrefix("@")
                            q.isBlank() || it.optString("username").contains(q,true) || it.optString("displayName").contains(q,true)
                        }
                        if(filteredPlayers.isEmpty()) Text("بازیکنی با این مشخصات پیدا نشد.",color=MutedColor,fontSize=12.sp,modifier=Modifier.padding(vertical=12.dp))
                        filteredPlayers.forEach { player ->
                            Surface(color=Panel,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,(if(player.optBoolean("online")) Color(0xFF43D18B) else Gold).copy(alpha=.35f)),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Box(Modifier.size(9.dp).background(if(player.optBoolean("online")) Color(0xFF43D18B) else MutedColor,RoundedCornerShape(50)))
                                        Column(Modifier.weight(1f).padding(start=9.dp)) {
                                            Text(player.optString("displayName"),color=Cream,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                            Text("@${player.optString("username")}",color=Gold,fontSize=11.sp)
                                        }
                                        Text(if(player.optBoolean("banned")) "مسدود" else if(player.optBoolean("online")) "آنلاین" else "آفلاین",color=if(player.optBoolean("banned")) Color(0xFFFF766A) else if(player.optBoolean("online")) Color(0xFF69DDA4) else MutedColor,fontSize=10.sp)
                                    }
                                    Text("لول ${player.optInt("level",1)}  •  ${player.optInt("coins")} سکه  •  ${player.optInt("gems")} جم  •  ${player.optInt("trophies")} جام",color=Cream,fontSize=11.sp,modifier=Modifier.padding(top=8.dp))
                                    Text("برد: ${player.optInt("wins")}  •  باخت: ${player.optInt("losses")}  •  ${if(player.optBoolean("twoFactorEnabled")) "تأیید دومرحله‌ای فعال" else "تأیید دومرحله‌ای غیرفعال"}",color=MutedColor,fontSize=10.sp,modifier=Modifier.padding(top=3.dp))
                                    if(player.optBoolean("banned")) Text("دلیل بن: ${player.optString("banReason","ثبت نشده")}",color=Color(0xFFFF9A83),fontSize=10.sp)
                                    Text("اخطارهای ثبت‌شده: ${player.optInt("warningCount")}",color=MutedColor,fontSize=10.sp)
                                    OutlinedTextField(value=moderationReason,onValueChange={moderationReason=it.take(240)},label={Text("دلیل بن (اختیاری)")},modifier=Modifier.fillMaxWidth().padding(top=8.dp),minLines=1,maxLines=2)
                                    Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Button(onClick={
                                            moderationTarget=player.optString("username")
                                            val server=httpServer
                                            if(server==null || !running) {
                                                queueOfflineAction(JSONObject().put("type","ban_player").put("username",moderationTarget).put("banned",true).put("reason",moderationReason))
                                                adminMessage="بن کاربر در صف قرار گرفت؛ با روشن‌شدن سرور اعمال می‌شود."
                                            } else {
                                                val r=server.banPlayer(server.adminKey(),moderationTarget,true,moderationReason)
                                                adminMessage=if(r.optBoolean("success")) "حساب @${moderationTarget} مسدود شد." else "مسدودسازی ناموفق بود."
                                            }
                                            if(running) allPlayers=httpServer?.adminPlayers()?.optJSONArray("players")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                                        },modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF9D3027))) { Text("بن کاربر") }
                                        OutlinedButton(onClick={
                                            moderationTarget=player.optString("username")
                                            val server=httpServer
                                            if(server==null || !running) {
                                                queueOfflineAction(JSONObject().put("type","ban_player").put("username",moderationTarget).put("banned",false).put("reason",""))
                                                adminMessage="رفع بن در صف قرار گرفت؛ با روشن‌شدن سرور اعمال می‌شود."
                                            } else {
                                                val r=server.banPlayer(server.adminKey(),moderationTarget,false,"")
                                                adminMessage=if(r.optBoolean("success")) "بن کاربر برداشته شد." else "رفع بن ناموفق بود."
                                            }
                                            if(running) allPlayers=httpServer?.adminPlayers()?.optJSONArray("players")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                                        },modifier=Modifier.weight(1f),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) { Text("رفع بن") }
                                    }
                                    OutlinedTextField(value=warningText,onValueChange={warningText=it.take(300)},label={Text("متن اخطار به بازیکن")},modifier=Modifier.fillMaxWidth().padding(top=7.dp),minLines=2,maxLines=3)
                                    OutlinedButton(onClick={
                                        val r=httpServer?.warnPlayer(httpServer!!.adminKey(),player.optString("username"),warningText)
                                        adminMessage=if(r?.optBoolean("success")==true) "اخطار برای @${player.optString("username")} ثبت شد." else "ثبت اخطار ناموفق بود."
                                        if(r?.optBoolean("success")==true) warningText=""
                                    },enabled=warningText.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=5.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)){ Text("ارسال اخطار به بازیکن") }
                                    OutlinedButton(onClick={deletePlayerTarget=player.optString("username")},modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFFF766A))) { Icon(Icons.Default.DeleteForever,null); Text("  حذف کامل حساب") }
                                    OutlinedButton(onClick={
                                        val result=httpServer?.regeneratePlayerRecoveryCode(httpServer!!.adminKey(),player.optString("username"))
                                        if(result?.optBoolean("success")==true) {
                                            recoveryCodeTarget=result.optString("username")
                                            recoveryCodeResult=result.optString("recoveryCode")
                                            adminMessage="کد تازه صادر شد و نشست‌های قبلی باطل شدند."
                                        } else adminMessage=if(result?.optString("error")=="user_not_found") "حساب پیدا نشد." else "صدور کد جدید ناموفق بود."
                                    },modifier=Modifier.fillMaxWidth().padding(top=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                                        Icon(Icons.Default.VpnKey,null)
                                        Text("  صدور کد بازیابی جدید")
                                    }
                                }
                            }
                        }
                        if(deletePlayerTarget.isNotBlank()) AlertDialog(
                            onDismissRequest={deletePlayerTarget=""},
                            title={Text("حذف دائمی حساب")},
                            text={Text("حساب @" + deletePlayerTarget + " و اطلاعات اصلی آن حذف و نشست‌های ورودش باطل می‌شود. این کار قابل بازگشت نیست. مطمئنی؟")},
                            confirmButton={TextButton(onClick={
                                val target=deletePlayerTarget
                                val server=httpServer
                                val result=if(server!=null && running) server.deletePlayer(server.adminKey(),target) else JSONObject().put("error","server_offline")
                                adminMessage=if(result.optBoolean("success")) "حساب @" + target + " برای همیشه حذف شد." else "حذف حساب انجام نشد؛ سرور را روشن و دوباره تلاش کن."
                                deletePlayerTarget=""
                                allPlayers=httpServer?.adminPlayers()?.optJSONArray("players")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                            }) { Text("حذف دائمی",color=Color(0xFFFF766A)) }},
                            dismissButton={TextButton(onClick={deletePlayerTarget=""}) { Text("انصراف") }}
                        )
                        if(adminMessage.isNotBlank()) Text(adminMessage,color=Gold,fontSize=11.sp,modifier=Modifier.padding(top=8.dp))
                        TextButton(onClick=onBack) { Text("بازگشت",color=Gold) }
                    }
                
}


@Composable
private fun LiveGamesPage(snapshot: JSONObject, running: Boolean, onRefresh: () -> Unit) {
    var selectedMatchId by remember { mutableStateOf("") }
    val matches = snapshot.optJSONArray("matches")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    val queues = snapshot.optJSONArray("queues")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    val selected = matches.firstOrNull { it.optString("matchId") == selectedMatchId }
    val liveCount = snapshot.optInt("activeCount", matches.count { it.optString("status") == "live" })
    val accent = Color(0xFF4DD0C8)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF172D32),
            border = BorderStroke(1.dp, accent.copy(alpha = .55f)),
            shadowElevation = 12.dp
        ) {
            Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF21464A), Color(0xFF17242F), Color(0xFF211B2C)))).padding(17.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = accent.copy(alpha = .17f), shape = RoundedCornerShape(15.dp)) {
                        Icon(Icons.Default.Visibility, null, tint = accent, modifier = Modifier.padding(12.dp).size(27.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        Text("مرکز نظارت زنده", color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp)
                        Text("پایش مسابقه‌ها و وضعیت بازیکنان", color = Color(0xFFB6D1D1), fontSize = 10.sp)
                    }
                    Surface(color = Color(0xFF164C3A), shape = RoundedCornerShape(50.dp)) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Color(0xFF59E3A4), CircleShape))
                            Text("  LIVE", color = Color(0xFF8FF0BF), fontWeight = FontWeight.Black, fontSize = 10.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveMetric(Modifier.weight(1f), "مسابقه فعال", liveCount.toString(), accent)
                    LiveMetric(Modifier.weight(1f), "کل مسابقه‌ها", snapshot.optInt("totalMatches").toString(), Color(0xFFFFC857))
                    LiveMetric(Modifier.weight(1f), "صف انتظار", queues.size.toString(), Color(0xFFB69CFF))
                }
                Row(Modifier.fillMaxWidth().padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (running) "به‌روزرسانی خودکار هر ۲٫۵ ثانیه" else "برای مشاهده، سرور را روشن کن",
                        color = Color(0xFFB6D1D1), fontSize = 9.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null, tint = accent); Text(" تازه‌سازی", color = accent) }
                }
            }
        }
        if (!running) {
            LiveEmptyState("سرور خاموش است", "ابتدا سرور PARTY X را روشن کن تا مسابقه‌های زنده نمایش داده شوند.")
        } else if (selected != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { selectedMatchId = "" }) {
                    Icon(Icons.Default.ArrowForward, null, tint = accent)
                    Text(" بازگشت به فهرست", color = accent)
                }
                Spacer(Modifier.weight(1f))
                Text("جزئیات مسابقه", color = Color.White, fontWeight = FontWeight.Bold)
            }
            LiveMatchDetail(selected, accent)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("مسابقه‌های سرور", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                Text("${matches.size} مورد", color = MutedColor, fontSize = 10.sp)
            }
            if (matches.isEmpty()) {
                LiveEmptyState("فعلاً مسابقه‌ای ثبت نشده", "به محض شروع بازی، کارت مسابقه همراه نام بازیکنان اینجا ظاهر می‌شود.")
            } else {
                matches.sortedByDescending { it.optLong("lastActivityAt") }.forEach { match ->
                    val players = match.optJSONArray("players") ?: JSONArray()
                    val names = (0 until players.length()).map { players.optString(it) }
                    val status = match.optString("status")
                    val statusColor = when(status) { "live" -> Color(0xFF62D99A); "finished" -> Color(0xFFFFC857); else -> Color(0xFF9AA5B4) }
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { selectedMatchId = match.optString("matchId") },
                        color = Color(0xFF202630),
                        shape = RoundedCornerShape(19.dp),
                        border = BorderStroke(1.dp, if(status == "live") accent.copy(alpha = .42f) else Color.White.copy(alpha = .10f)),
                        shadowElevation = if(status == "live") 7.dp else 2.dp
                    ) {
                        Column(Modifier.padding(13.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = accent.copy(alpha = .15f), shape = RoundedCornerShape(12.dp)) {
                                    Icon(gameIcon(match.optString("game")), null, tint = accent, modifier = Modifier.padding(9.dp).size(22.dp))
                                }
                                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                    Text(match.optString("game", "بازی"), color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
                                    Text("شناسه: ${match.optString("matchId").take(12)}", color = MutedColor, fontSize = 9.sp)
                                }
                                Surface(color = statusColor.copy(alpha = .14f), shape = RoundedCornerShape(50.dp)) {
                                    Text(when(status) { "live" -> "در حال اجرا"; "finished" -> "پایان‌یافته"; else -> "بدون فعالیت" },
                                        color = statusColor, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
                                }
                            }
                            Surface(color = Color(0xFF151B23), shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                Column(Modifier.padding(11.dp)) {
                                    Text(if(names.size >= 2) names.joinToString("  مقابل  ") else names.firstOrNull() ?: "بازیکنی ثبت نشده",
                                        color = Color(0xFFFFD36B), fontWeight = FontWeight.Black, fontSize = 13.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                    Text("${names.size} بازیکن • ${match.optJSONArray("onlinePlayers")?.length() ?: 0} آنلاین",
                                        color = MutedColor, fontSize = 9.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if(match.optString("privateRoomCode").isNotBlank()) "اتاق خصوصی: ${match.optString("privateRoomCode")}" else "مسابقه عمومی",
                                    color = MutedColor, fontSize = 9.sp, modifier = Modifier.weight(1f))
                                Text("مشاهده زنده  ←", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            if (queues.isNotEmpty()) {
                Text("صف‌های در انتظار", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 7.dp))
                queues.forEach { queue ->
                    Surface(color = Color(0xFF202630), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, Color(0xFFB69CFF).copy(alpha = .28f)), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.HourglassTop, null, tint = Color(0xFFB69CFF))
                            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                Text(queue.optString("game"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text((queue.optJSONArray("players")?.let { a -> (0 until a.length()).joinToString("، ") { a.optString(it) } } ?: "بدون بازیکن"),
                                    color = MutedColor, fontSize = 10.sp)
                            }
                            Text("${queue.optInt("playerCount")} نفر", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMetric(modifier: Modifier, label: String, value: String, tint: Color) {
    Surface(modifier, color = Color.Black.copy(alpha = .18f), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, tint.copy(alpha = .25f))) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = tint, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Text(label, color = Color(0xFFCAD5D8), fontSize = 8.sp)
        }
    }
}

@Composable
private fun LiveEmptyState(title: String, description: String) {
    Surface(color = Color(0xFF202630), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = .10f)), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(23.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.SportsEsports, null, tint = MutedColor, modifier = Modifier.size(31.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 9.dp))
            Text(description, color = MutedColor, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

private fun gameIcon(game: String): androidx.compose.ui.graphics.vector.ImageVector = when(game) {
    "اونو" -> Icons.Default.Style
    "منچ" -> Icons.Default.Casino
    "نقاشی و حدس" -> Icons.Default.Brush
    "اسم و فامیل" -> Icons.Default.EditNote
    "مافیا" -> Icons.Default.Groups
    "دوز" -> Icons.Default.Grid3x3
    "چهار در یک خط" -> Icons.Default.ViewModule
    "نبرد موجودات" -> Icons.Default.Shield
    else -> Icons.Default.SportsEsports
}

@Composable
private fun LiveMatchDetail(match: JSONObject, accent: Color) {
    val game = match.optString("game")
    val players = match.optJSONArray("players") ?: JSONArray()
    val online = match.optJSONArray("onlinePlayers") ?: JSONArray()
    val state = match.optJSONObject("gameState") ?: JSONObject()
    val result = state.optString("result")
    val names = (0 until players.length()).map { players.optString(it) }
    Surface(color = Color(0xFF202630), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, accent.copy(alpha = .35f)), shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(game, color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Text(if(names.size >= 2) names.joinToString("  مقابل  ") else names.joinToString("، "),
                color = Color(0xFFFFD36B), fontWeight = FontWeight.Black, fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiveMetric(Modifier.weight(1f), "بازیکنان", names.size.toString(), accent)
                LiveMetric(Modifier.weight(1f), "آنلاین", online.length().toString(), Color(0xFF62D99A))
                LiveMetric(Modifier.weight(1f), "نوبت/دور", (state.optInt("turnIndex", state.optInt("drawerIndex", 0)) + 1).toString(), Color(0xFFFFC857))
            }
            names.forEach { name ->
                val isOnline = (0 until online.length()).any { online.optString(it) == name }
                Surface(color = Color(0xFF151B23), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if(isOnline) Color(0xFF62D99A) else Color(0xFF7C8794), CircleShape))
                        Text("@$name", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        Text(if(isOnline) "متصل" else "قطع اتصال", color = if(isOnline) Color(0xFF62D99A) else MutedColor, fontSize = 9.sp)
                    }
                }
            }
            Divider(color = Color.White.copy(alpha = .10f))
            Text("وضعیت لحظه‌ای بازی", color = accent, fontWeight = FontWeight.Black, fontSize = 14.sp)
            when(game) {
                "دوز", "چهار در یک خط" -> {
                    val board = state.optJSONArray("board") ?: JSONArray()
                    val columns = if(game == "چهار در یک خط") 7 else 3
                    val rows = if(game == "چهار در یک خط") 6 else 3
                    if(board.length() >= rows * columns) {
                        Column(Modifier.fillMaxWidth().background(Color(0xFF111923), RoundedCornerShape(15.dp)).padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(rows) { r ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    repeat(columns) { col ->
                                        val mark = board.optString(r * columns + col)
                                        val tint = when(mark) { "X" -> Color(0xFFFFC857); "O" -> Color(0xFF63C6D8); else -> Color(0xFF344150) }
                                        Box(Modifier.weight(1f).aspectRatio(1f).background(tint.copy(alpha = if(mark.isBlank()) .45f else 1f), RoundedCornerShape(7.dp)),
                                            contentAlignment = Alignment.Center) {
                                            Text(mark, color = Color(0xFF121820), fontWeight = FontWeight.Black, fontSize = if(columns == 3) 24.sp else 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text("نوبت: ${state.optString("turn", names.getOrNull(state.optInt("turnIndex",0)) ?: "—")}", color = Color.White, fontSize = 11.sp)
                }
                "اونو" -> {
                    Surface(color = Color(0xFF111923), shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("کارت روی میز", color = MutedColor, fontSize = 10.sp)
                            Surface(color = when(state.optString("currentColor")) { "قرمز" -> Color(0xFFB63D45); "آبی" -> Color(0xFF3477C8); "سبز" -> Color(0xFF31966B); else -> Color(0xFFE0B52F) },
                                shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(top = 7.dp)) {
                                Text(state.optString("topCard").substringAfter("|", state.optString("topCard")), color = Color.White, fontWeight = FontWeight.Black, fontSize = 25.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
                            }
                            Text("رنگ فعال: ${state.optString("currentColor")} • کارت‌های باقی‌مانده: ${state.optJSONArray("drawPile")?.length() ?: 0}",
                                color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                    val hands = state.optJSONObject("hands") ?: JSONObject()
                    names.forEach { name ->
                        Text("$name  •  ${hands.optJSONArray(name)?.length() ?: 0} کارت", color = Color.White, fontSize = 11.sp)
                    }
                }
                "نقاشی و حدس" -> {
                    Text("نقاش فعلی: @${state.optString("drawer", "—")}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("دسته: ${state.optString("categoryHint", "—")} • تعداد حرکت‌ها: ${state.optJSONArray("strokes")?.length() ?: 0}",
                        color = MutedColor, fontSize = 10.sp)
                    Text("زمان باقی‌مانده: ${(state.optLong("turnRemainingMs", 0L) / 1000L).coerceAtLeast(0L)} ثانیه",
                        color = Color(0xFFFFC857), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("حدس‌های درست: ${state.optJSONArray("correctGuessers")?.let { a -> (0 until a.length()).joinToString("، ") { a.optString(it) } } ?: "—"}",
                        color = Color(0xFF62D99A), fontSize = 10.sp)
                }
                "دار کلمات" -> {
                    Text("کلمه: ${state.optString("masked", "—")}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 24.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Text("تلاش باقی‌مانده: ${state.optInt("attemptsLeft", 0)}", color = Color(0xFFFFC857), fontSize = 12.sp)
                }
                "اسم و فامیل" -> {
                    Text("حرف این دور: ${state.optString("letter", "—")}", color = Color(0xFFFFC857), fontWeight = FontWeight.Black, fontSize = 26.sp)
                    Text("ارسال‌شده‌ها: ${state.optJSONObject("submissions")?.length() ?: 0} از ${names.size}", color = Color.White, fontSize = 11.sp)
                    val scores = state.optJSONObject("scores") ?: JSONObject()
                    names.forEach { name -> Text("@$name  •  امتیاز: ${scores.optInt(name, 0)}", color = Color.White, fontSize = 10.sp) }
                }
                "منچ" -> {
                    Text("تاس: ${state.optInt("dice", 0)} • نوبت بازیکن: ${names.getOrNull(state.optInt("turnIndex", 0)) ?: "—"}",
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    val pieces = state.optJSONObject("pieces") ?: JSONObject()
                    names.forEach { name ->
                        val arr = pieces.optJSONArray(name) ?: JSONArray()
                        Text("@$name  •  مهره‌های خارج از خانه: ${(0 until arr.length()).count { arr.optInt(it) >= 0 }} از ۴",
                            color = MutedColor, fontSize = 10.sp)
                    }
                }
                "نبرد موجودات" -> {
                    val towers = state.optJSONObject("towers") ?: JSONObject()
                    names.forEach { name -> Text("@$name  •  سلامت برج: ${towers.optInt(name, 0)}", color = Color.White, fontSize = 11.sp) }
                    Text("واحدهای روی میدان: ${state.optJSONArray("units")?.length() ?: 0}", color = accent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                else -> {
                    Text("مرحله: ${state.optString("phase", if(result.isNotBlank()) "پایان" else "در جریان")}", color = Color.White, fontSize = 12.sp)
                    Text("رویدادهای ثبت‌شده: ${state.optJSONArray("events")?.length() ?: 0}", color = MutedColor, fontSize = 10.sp)
                    state.optJSONArray("events")?.let { events ->
                        (maxOf(0, events.length() - 5) until events.length()).forEach { index ->
                            Text(events.optJSONObject(index)?.toString() ?: events.optString(index), color = MutedColor, fontSize = 9.sp)
                        }
                    }
                }
            }
            if(result.isNotBlank()) {
                Surface(color = Color(0xFF4B3719), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(if(state.optString("winner").isNotBlank()) "برنده: @${state.optString("winner")}" else "وضعیت نهایی: $result",
                        color = Color(0xFFFFD36B), fontWeight = FontWeight.Bold, modifier = Modifier.padding(11.dp))
                }
            }
            Text("شناسه مسابقه: ${match.optString("matchId")}", color = MutedColor, fontSize = 9.sp)
        }
    }
}
