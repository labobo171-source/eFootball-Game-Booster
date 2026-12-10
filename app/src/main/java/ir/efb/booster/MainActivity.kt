package ir.efb.booster

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetAddress

private val Background = Color(0xFF080D18)
private val Panel = Color(0xFF121C2D)
private val Cyan = Color(0xFF38D9FF)
private val Green = Color(0xFF58E6A5)
private val Muted = Color(0xFF9AAAC0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BoosterDashboard() }
    }
}

private data class DiagnosticReport(
    val average: Long?,
    val jitter: Long?,
    val lossPercent: Int,
    val minimum: Long?,
    val maximum: Long?,
    val rating: String
)

private data class DeviceStats(
    val network: String = "در حال بررسی",
    val down: Int = 0,
    val up: Int = 0,
    val latency: String = "—",
    val ram: String = "—",
    val batteryTemp: String = "—",
    val refreshRate: String = "—",
    val connection: String = "در حال بررسی"
)

@androidx.compose.runtime.Composable
private fun BoosterDashboard() {
    val context = LocalContext.current
    var stats by remember { mutableStateOf(DeviceStats()) }
    var mode by remember { mutableStateOf("متعادل") }
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var testResult by remember { mutableStateOf<DiagnosticReport?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            stats = withContext(Dispatchers.IO) { readStats(context) }
            delay(4000)
        }
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("eFOOTBALL", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("GAME BOOSTER  •  نسخه آزمایشی ۱.۰", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("وضعیت اتصال", color = Muted, fontSize = 13.sp)
                        Text(stats.network, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text(stats.connection, color = Green, fontSize = 13.sp)
                        Text("تأخیر آزمایشی TCP به 1.1.1.1:443", color = Muted, fontSize = 11.sp)
                        Text(stats.latency, color = Cyan, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                        Text("این عدد پینگ سرور مسابقه eFootball نیست.", color = Muted, fontSize = 11.sp)
                    }
                }
                GameDnsCard()
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("آمادگی پیش از مسابقه", color = Green, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("آزمون چندمرحله‌ای تأخیر، نوسان و قطع اتصال", color = Muted, fontSize = 12.sp)
                        Button(
                            onClick = {
                                if (!testing) scope.launch {
                                    testing = true
                                    progress = 0
                                    testResult = null
                                    val values = mutableListOf<Long>()
                                    repeat(8) { index ->
                                        val sample = withContext(Dispatchers.IO) { probeLatency() }
                                        if (sample != null) values.add(sample)
                                        progress = index + 1
                                        if (index < 7) delay(300)
                                    }
                                    val loss = ((8 - values.size) * 100) / 8
                                    val avg = if (values.isEmpty()) null else values.average().toLong()
                                    val jitter = if (values.size < 2) null else values.zipWithNext { a, b -> abs(a - b) }.average().toLong()
                                    val rating = when {
                                        values.isEmpty() -> "اتصال ناموفق"
                                        loss > 10 || (jitter ?: 0) > 40 -> "ناپایدار"
                                        (avg ?: 999) > 150 || loss > 0 || (jitter ?: 0) > 25 -> "متوسط"
                                        else -> "اتصال آزمایشی پایدار"
                                    }
                                    testResult = DiagnosticReport(avg, jitter, loss, values.minOrNull(), values.maxOrNull(), rating)
                                    testing = false
                                }
                            },
                            enabled = !testing,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Background)
                        ) {
                            Text(if (testing) "در حال آزمایش " + progress + " از ۸" else "شروع تست اتصال قبل از مسابقه")
                        }
                        testResult?.let { result ->
                            Text(result.rating, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("میانگین تأخیر: " + (result.average?.toString() ?: "—") + " ms", color = Cyan)
                            Text("نوسان Jitter: " + (result.jitter?.toString() ?: "—") + " ms", color = Color.White)
                            Text("تلاش ناموفق: " + result.lossPercent + "%", color = Color.White)
                            Text("کمترین/بیشترین: " + (result.minimum?.toString() ?: "—") + " / " + (result.maximum?.toString() ?: "—") + " ms", color = Color.White)
                            Text("این آزمون TCP به 1.1.1.1 است؛ پینگ یا Packet Loss سرور eFootball را اندازه نمی‌گیرد.", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard("دانلود لینک", "${stats.down} Mbps", Modifier.weight(1f))
                    MetricCard("آپلود لینک", "${stats.up} Mbps", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard("RAM آزاد", stats.ram, Modifier.weight(1f))
                    MetricCard("دمای باتری", stats.batteryTemp, Modifier.weight(1f))
                }
                MetricCard("نرخ نوسازی نمایشگر", stats.refreshRate, Modifier.fillMaxWidth())
                Text("حالت بازی", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("متعادل", "عملکرد", "خنک").forEach { item ->
                        Button(
                            onClick = { mode = item },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (mode == item) Cyan else Panel,
                                contentColor = if (mode == item) Background else Color.White
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(item, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("پیشنهاد برای مسابقه روان‌تر", color = Green, fontWeight = FontWeight.Bold)
                        Text(
                            when (mode) {
                                "عملکرد" -> "روشنایی و نرخ نوسازی مناسب را دستی تنظیم کن، برنامه‌های سنگین پس‌زمینه را ببند و هنگام شارژ سنگین بازی نکن."
                                "خنک" -> "قاب ضخیم را جدا کن، از نور مستقیم دور شو و اگر گوشی داغ شد بازی را متوقف کن تا خنک شود."
                                else -> "برای پایداری، از اتصال ثابت استفاده کن، دانلودهای پس‌زمینه را متوقف کن و گوشی را خنک نگه دار."
                            },
                            color = Color.White, fontSize = 13.sp, lineHeight = 20.sp
                        )
                    }
                }
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF203B55)),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("تنظیمات نمایشگر گوشی", color = Color.White) }
                Text(
                    "این نسخه ابزار تشخیص و راهنمایی است؛ اندروید اجازه افزایش اجباری FPS یا تغییر قدرت GPU و پینگ سرور بازی را به برنامه معمولی نمی‌دهد.",
                    color = Muted, fontSize = 11.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}


@androidx.compose.runtime.Composable
private fun GameDnsCard() {
    val context = LocalContext.current
    val servers = listOf("Cloudflare" to "1.1.1.1", "Google" to "8.8.8.8", "Quad9" to "9.9.9.9")
    var selected by remember { mutableStateOf("1.1.1.1") }
    var testingDns by remember { mutableStateOf(false) }
    var dnsResult by remember { mutableStateOf("هنوز آزمایش نشده") }
    var vpnActive by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("DNS فقط برای eFootball اعمال می‌شود.") }
    val scope = rememberCoroutineScope()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val intent = Intent(context, GameDnsVpnService::class.java).apply {
                action = GameDnsVpnService.ACTION_START
                putExtra(GameDnsVpnService.EXTRA_DNS, selected)
            }
            context.startService(intent)
            vpnActive = true
            status = "DNS انتخاب‌شده برای eFootball فعال شد."
        } else status = "اجازه VPN داده نشد؛ DNS فعال نشد."
    }
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Game DNS • فقط برای eFootball", color = Green, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("DNS را آزمایش کن و فقط درخواست‌های DNS بازی را از سرویس انتخابی عبور بده.", color = Muted, fontSize = 12.sp)
            servers.forEach { server ->
                Button(onClick = { selected = server.second }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selected == server.second) Cyan else Color(0xFF203047),
                        contentColor = if (selected == server.second) Background else Color.White),
                    shape = RoundedCornerShape(12.dp)) {
                    Text("${server.first}  •  ${server.second}", fontWeight = FontWeight.Bold)
                }
            }
            Button(onClick = {
                if (!testingDns) scope.launch {
                    testingDns = true
                    dnsResult = "در حال آزمایش سه DNS…"
                    val results = withContext(Dispatchers.IO) {
                        servers.mapNotNull { item -> dnsProbe(item.second)?.let { Triple(item.first, item.second, it) } }
                    }
                    if (results.isEmpty()) dnsResult = "پاسخی دریافت نشد؛ شبکه یا فایروال را بررسی کن."
                    else {
                        val best = results.minBy { it.third }
                        selected = best.second
                        dnsResult = "بهترین پاسخ آزمایشی: ${best.first} — ${best.third} ms"
                    }
                    testingDns = false
                }
            }, enabled = !testingDns && !vpnActive, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF29445D))) {
                Text(if (testingDns) "در حال آزمایش…" else "آزمایش و انتخاب سریع‌ترین DNS", color = Color.White)
            }
            Text(dnsResult, color = Cyan, fontSize = 13.sp)
            Button(onClick = {
                if (vpnActive) {
                    context.stopService(Intent(context, GameDnsVpnService::class.java))
                    vpnActive = false
                    status = "DNS بازی غیرفعال شد."
                } else {
                    try {
                        context.packageManager.getPackageInfo("jp.konami.pesam", 0)
                        val prepareIntent = VpnService.prepare(context)
                        if (prepareIntent == null) {
                            val intent = Intent(context, GameDnsVpnService::class.java).apply {
                                action = GameDnsVpnService.ACTION_START
                                putExtra(GameDnsVpnService.EXTRA_DNS, selected)
                            }
                            context.startService(intent)
                            vpnActive = true
                            status = "DNS انتخاب‌شده برای eFootball فعال شد."
                        } else permissionLauncher.launch(prepareIntent)
                    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                        status = "بازی eFootball روی گوشی پیدا نشد."
                    }
                }
            }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = if (vpnActive) Color(0xFF9A3C48) else Green, contentColor = Background)) {
                Text(if (vpnActive) "خاموش کردن Game DNS" else "فعال‌سازی DNS برای بازی", fontWeight = FontWeight.Bold)
            }
            Text(status, color = if (vpnActive) Green else Muted, fontSize = 12.sp)
            Text("این قابلیت فقط درخواست‌های DNS بازی را هدایت می‌کند؛ مسیر بسته‌های مسابقه و پینگ سرور Konami را تغییر نمی‌دهد.",
                color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

private fun dnsProbe(server: String): Long? {
    return try {
        val name = byteArrayOf(0x07,0x65,0x78,0x61,0x6d,0x70,0x6c,0x65,0x03,0x63,0x6f,0x6d,0x00,0x00,0x01,0x00,0x01)
        val query = ByteArray(12 + name.size)
        query[0] = 0x51
        query[1] = 0x7A
        query[2] = 0x01
        query[5] = 0x01
        System.arraycopy(name, 0, query, 12, name.size)
        DatagramSocket().use { socket ->
            socket.soTimeout = 1600
            val start = System.nanoTime()
            socket.send(DatagramPacket(query, query.size, InetAddress.getByName(server), 53))
            val buffer = ByteArray(1500)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            if (response.length < 12) null else (System.nanoTime() - start) / 1_000_000
        }
    } catch (_: Exception) { null }
}

@androidx.compose.runtime.Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Text(value, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun readStats(context: Context): DeviceStats {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
    val network = when {
        caps == null -> "بدون اتصال"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "اینترنت سیم‌کارت"
        else -> "شبکه دیگر"
    }
    val down = caps?.linkDownstreamBandwidthKbps?.div(1000) ?: 0
    val up = caps?.linkUpstreamBandwidthKbps?.div(1000) ?: 0
    val latency = probeLatency()
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(memory)
    val freeRam = memory.availMem / (1024L * 1024L)
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    val temp = if (tempTenths > 0) "${tempTenths / 10.0} °C" else "نامشخص"
    val hz = if (android.os.Build.VERSION.SDK_INT >= 30) {
        context.display?.refreshRate?.let { "${it.toInt()} Hz" } ?: "نامشخص"
    } else "در دسترس نیست"
    val quality = when {
        latency == null -> "آزمون اتصال ناموفق بود"
        latency < 100 -> "پاسخ‌گویی مسیر آزمایشی خوب"
        latency < 220 -> "تأخیر متوسط؛ پایداری را بررسی کن"
        else -> "تأخیر بالا؛ شبکه را بررسی کن"
    }
    return DeviceStats(
        network = network,
        down = down,
        up = up,
        latency = latency?.let { "$it ms" } ?: "ناموفق",
        ram = "$freeRam MB",
        batteryTemp = temp,
        refreshRate = hz,
        connection = quality
    )
}

private fun probeLatency(): Long? {
    return try {
        val start = System.nanoTime()
        Socket().use { socket -> socket.connect(InetSocketAddress("1.1.1.1", 443), 1800) }
        (System.nanoTime() - start) / 1_000_000
    } catch (_: Exception) { null }
}
