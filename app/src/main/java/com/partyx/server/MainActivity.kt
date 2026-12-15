package com.partyx.server

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val Gold = Color(0xFFFFC400)
private val Deep = Color(0xFF160D05)
private val Panel = Color(0xFF2A190A)
private val Cream = Color(0xFFFFF2D2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold, background=Deep, surface=Panel)) { ServerApp() } } }
}

@Composable fun ServerApp() {
    var running by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("خانه") }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B2107), Deep, Color(0xFF090603)))).padding(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically, modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=18.dp)) {
                Text("♛", color=Gold, fontSize=38.sp)
                Column(Modifier.weight(1f).padding(horizontal=10.dp)) { Text("PARTY X SERVER", color=Color.White, fontSize=21.sp, fontWeight=FontWeight.Black); Text("مدیریت سرور بازی", color=Cream, fontSize=12.sp) }
                Text("v1.0.0", color=Gold, fontSize=12.sp)
            }
            Surface(color=Panel, shape=RoundedCornerShape(22.dp), modifier=Modifier.fillMaxWidth(), border=androidx.compose.foundation.BorderStroke(1.dp,Gold)) {
                Column(Modifier.padding(18.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(if(running) "● سرور روشن است" else "● سرور خاموش است", color=if(running) Color(0xFF43D17A) else Color(0xFFFF6B55), fontSize=20.sp, fontWeight=FontWeight.Bold)
                    Text(if(running) "در حال انتظار برای اتصال کاربران" else "برای شروع، دکمه زیر را بزن", color=Cream, fontSize=12.sp, modifier=Modifier.padding(8.dp))
                    Button(onClick={running=!running}, colors=ButtonDefaults.buttonColors(containerColor=if(running) Color(0xFFB63B24) else Color(0xFF198A43)), shape=RoundedCornerShape(50.dp), modifier=Modifier.fillMaxWidth().height(58.dp)) { Text(if(running) "خاموش کردن سرور" else "روشن کردن سرور", fontSize=17.sp, fontWeight=FontWeight.Bold) }
                    Text("وضعیت نمایشی رابط کاربری؛ موتور سرور هنوز پیاده‌سازی نشده است.", color=Cream.copy(alpha=.55f), fontSize=10.sp, modifier=Modifier.padding(top=8.dp))
                }
            }
            Text("مدیریت سریع", color=Cream, fontSize=18.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=20.dp,bottom=10.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                ServerTile("🎁","ساخت کد جایزه",Color(0xFF7924B5)){page="کد جایزه"}
                ServerTile("↻","بازیابی حساب",Color(0xFF0864A8)){page="بازیابی حساب"}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.padding(top=8.dp)) {
                ServerTile("▤","گزارش‌ها",Color(0xFFB4770A)){page="گزارش‌ها"}
                ServerTile("⛔","مدیریت کاربران",Color(0xFF9D2D20)){page="مدیریت کاربران"}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.padding(top=8.dp)) {
                ServerTile("⚙","مدیریت امکانات",Color(0xFF665019)){page="مدیریت امکانات"}
                ServerTile("💎","بسته‌های خرید",Color(0xFF4D3B83)){page="بسته‌های خرید"}
            }
            Text("آمار سرور", color=Cream, fontSize=18.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=20.dp,bottom=8.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                StatCard("کاربران آنلاین","۰")
                StatCard("تعداد کل حساب‌ها","۰")
                StatCard("گزارش‌های باز","۰")
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceAround) {
                listOf("خانه","کاربران","پیام‌ها","تنظیمات").forEach { item -> Column(Modifier.clickable { page=item }, horizontalAlignment=Alignment.CenterHorizontally) { Text(when(item){"خانه"->"⌂";"کاربران"->"♟";"پیام‌ها"->"▤";else->"⚙"},color=if(page==item) Gold else Cream,fontSize=20.sp); Text(item,color=if(page==item) Gold else Cream,fontSize=11.sp) } }
            }
            if(page!="خانه") AlertDialog(onDismissRequest={page="خانه"},title={Text(page,color=Gold)},text={Text("این بخش در مرحله بعد به سرویس واقعی سرور متصل می‌شود.",color=Cream)},confirmButton={TextButton(onClick={page="خانه"}){Text("باشه",color=Gold)}},containerColor=Panel)
        }
    }
}

@Composable private fun RowScope.ServerTile(icon:String,title:String,color:Color,onClick:()->Unit) { Surface(color=color,shape=RoundedCornerShape(16.dp),modifier=Modifier.weight(1f).height(88.dp).clickable(onClick=onClick),border=androidx.compose.foundation.BorderStroke(1.dp,Gold.copy(alpha=.55f))) { Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Text(icon,fontSize=24.sp); Text(title,color=Color.White,fontWeight=FontWeight.Bold,fontSize=12.sp) } } }
@Composable private fun RowScope.StatCard(title:String,value:String) { Surface(color=Panel,shape=RoundedCornerShape(14.dp),modifier=Modifier.weight(1f),border=androidx.compose.foundation.BorderStroke(1.dp,Gold.copy(alpha=.3f))) { Column(Modifier.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally) { Text(value,color=Gold,fontSize=22.sp,fontWeight=FontWeight.Bold); Text(title,color=Cream,fontSize=10.sp) } } }
