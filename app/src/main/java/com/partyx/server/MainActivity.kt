package com.partyx.server

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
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
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONObject

private val Gold = Color(0xFFFFC400)
private val Deep = Color(0xFF160D05)
private val Panel = Color(0xFF2A190A)
private val Cream = Color(0xFFFFF2D2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold, background=Deep, surface=Panel)) { ServerApp() } }
    }
}

@Composable fun ServerApp() {
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("خانه") }
    var selectedApk by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("فایلی انتخاب نشده") }
    var versionName by remember { mutableStateOf("1.0.1") }
    var versionCode by remember { mutableStateOf("2") }
    var notes by remember { mutableStateOf("بهبود عملکرد و رفع مشکلات") }
    var publishMessage by remember { mutableStateOf("") }
    var httpServer by remember { mutableStateOf<UpdateHttpServer?>(null) }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedApk = uri
            selectedName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل APK انتخاب شد"
            publishMessage = ""
        }
    }

    DisposableEffect(running) {
        if (running) {
            val root = File(context.filesDir, "updates").apply { mkdirs() }
            val server = UpdateHttpServer(root)
            try {
                server.start()
                httpServer = server
            } catch (e: Exception) {
                publishMessage = "شروع سرویس انتشار ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                running = false
            }
        } else {
            httpServer?.stop()
            httpServer = null
        }
        onDispose {
            httpServer?.stop()
            httpServer = null
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B2107), Deep, Color(0xFF090603)))).padding(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically, modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=18.dp)) {
                Text("♛", color=Gold, fontSize=38.sp)
                Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                    Text("PARTY X SERVER", color=Color.White, fontSize=21.sp, fontWeight=FontWeight.Black)
                    Text("مدیریت سرور بازی", color=Cream, fontSize=12.sp)
                }
                Text("v1.0.0", color=Gold, fontSize=12.sp)
            }
            when(page) {
                "انتشار نسخه" -> {
                    Text("انتشار نسخه جدید بازی", color=Gold, fontSize=23.sp, fontWeight=FontWeight.Bold)
                    Text("فایل APK امضاشده PARTY X را انتخاب و اطلاعات نسخه را ثبت کن.", color=Cream.copy(alpha=.8f), fontSize=12.sp, modifier=Modifier.padding(top=6.dp,bottom=14.dp))
                    OutlinedButton(onClick={ apkPicker.launch(arrayOf("application/vnd.android.package-archive","application/octet-stream")) }, modifier=Modifier.fillMaxWidth(), colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) {
                        Text("انتخاب فایل APK")
                    }
                    Text(selectedName, color=Cream, fontSize=12.sp, modifier=Modifier.padding(vertical=8.dp))
                    OutlinedTextField(versionName,{versionName=it},label={Text("شماره نسخه، مثلاً 1.0.1")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(versionCode,{versionCode=it.filter(Char::isDigit)},label={Text("کد نسخه (باید از قبلی بیشتر باشد)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    OutlinedTextField(notes,{notes=it},label={Text("توضیحات تغییرات")},modifier=Modifier.fillMaxWidth().padding(top=8.dp),minLines=2)
                    Button(onClick={
                        val uri = selectedApk
                        val code = versionCode.toIntOrNull()
                        if(uri==null) publishMessage="ابتدا فایل APK را انتخاب کن."
                        else if(code==null || code<1 || versionName.isBlank()) publishMessage="شماره نسخه معتبر نیست."
                        else {
                            try {
                                val dir=File(context.filesDir,"updates").apply{mkdirs()}
                                val temp=File(dir,"latest.apk.tmp")
                                context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output -> input.copyTo(output) } } ?: error("فایل قابل خواندن نیست")
                                val target=File(dir,"latest.apk")
                                if(target.exists()) target.delete()
                                if(!temp.renameTo(target)) error("ذخیره فایل APK ناموفق بود")
                                val manifest=JSONObject().put("versionName",versionName.trim()).put("versionCode",code).put("notes",notes.trim()).put("apkPath","/update/latest.apk")
                                File(dir,"latest.json").writeText(manifest.toString(),Charsets.UTF_8)
                                publishMessage="نسخه ${versionName.trim()} ذخیره شد. برای دریافت کاربران، سرور را روشن نگه دار."
                            } catch(e:Exception) {
                                publishMessage="انتشار ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                            }
                        }
                    },modifier=Modifier.fillMaxWidth().padding(top=14.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Deep)) { Text("ثبت و انتشار نسخه",fontWeight=FontWeight.Bold) }
                    if(publishMessage.isNotBlank()) Text(publishMessage,color=if(publishMessage.startsWith("نسخه")) Color(0xFF63D68A) else Color(0xFFFF9C80),fontSize=12.sp,modifier=Modifier.padding(top=10.dp))
                    Text("نشانی دریافت در شبکه محلی: http://IP-گوشی:8787/update/latest.json",color=Cream.copy(alpha=.65f),fontSize=11.sp,modifier=Modifier.padding(top=16.dp))
                    Text("این سرویس فعلاً تا وقتی برنامه سرور باز و روشن است فعال می‌ماند. برای دسترسی اینترنتی خارج از Wi‑Fi باید تونل یا مسیر عمومی امن تنظیم شود.",color=Cream.copy(alpha=.55f),fontSize=10.sp,modifier=Modifier.padding(top=8.dp))
                    TextButton(onClick={page="خانه"}) { Text("بازگشت",color=Gold) }
                }
                else -> {
                    Surface(color=Panel, shape=RoundedCornerShape(22.dp), modifier=Modifier.fillMaxWidth(), border=BorderStroke(1.dp,Gold)) {
                        Column(Modifier.padding(18.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                            Text(if(running) "● سرویس سرور روشن است" else "● سرور خاموش است", color=if(running) Color(0xFF43D17A) else Color(0xFFFF6B55), fontSize=20.sp, fontWeight=FontWeight.Bold)
                            Text(if(running) "در حال ارائه فایل‌های انتشار در پورت 8787" else "برای شروع سرویس محلی، دکمه زیر را بزن", color=Cream, fontSize=12.sp, modifier=Modifier.padding(8.dp))
                            Button(onClick={running=!running}, colors=ButtonDefaults.buttonColors(containerColor=if(running) Color(0xFFB63B24) else Color(0xFF198A43)), shape=RoundedCornerShape(50.dp), modifier=Modifier.fillMaxWidth().height(58.dp)) { Text(if(running) "خاموش کردن سرور" else "روشن کردن سرور", fontSize=17.sp, fontWeight=FontWeight.Bold) }
                        }
                    }
                    Text("مدیریت سریع", color=Cream, fontSize=18.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=20.dp,bottom=10.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        ServerTile("🚀","انتشار نسخه",Color(0xFF0864A8)){page="انتشار نسخه"}
                        ServerTile("🎁","ساخت کد جایزه",Color(0xFF7924B5)){page="کد جایزه"}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.padding(top=8.dp)) {
                        ServerTile("▤","گزارش‌ها",Color(0xFFB4770A)){page="گزارش‌ها"}
                        ServerTile("⛔","مدیریت کاربران",Color(0xFF9D2D20)){page="مدیریت کاربران"}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.padding(top=8.dp)) {
                        ServerTile("↻","بازیابی حساب",Color(0xFF0864A8)){page="بازیابی حساب"}
                        ServerTile("⚙","مدیریت امکانات",Color(0xFF665019)){page="مدیریت امکانات"}
                    }
                    Spacer(Modifier.weight(1f))
                    Text("PARTY X SERVER  •  مدیریت نسخه و بازی",color=Gold,fontSize=11.sp,modifier=Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

@Composable private fun RowScope.ServerTile(icon:String,title:String,color:Color,onClick:()->Unit) {
    Surface(color=color,shape=RoundedCornerShape(16.dp),modifier=Modifier.weight(1f).height(88.dp).clickable(onClick=onClick),border=BorderStroke(1.dp,Gold.copy(alpha=.55f))) {
        Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Text(icon,fontSize=24.sp); Text(title,color=Color.White,fontWeight=FontWeight.Bold,fontSize=12.sp) }
    }
}
