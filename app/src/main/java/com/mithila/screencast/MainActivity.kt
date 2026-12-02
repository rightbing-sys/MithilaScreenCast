package com.mithila.screencast

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val CharcoalBg = Color(0xFF101820)
val SurfaceDark = Color(0xFF182430)
val ChampagneGold = Color(0xFFD7B56D)
val ElectricTeal = Color(0xFF00E5FF)

data class DiscoveredTvDevice(
    val name: String,
    val hostAddress: String,
    val port: Int
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MithilaScreenCastApp()
        }
    }
}

@Composable
fun MithilaScreenCastApp() {
    var showSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(2200)
        showSplash = false
    }

    if (showSplash) {
        FullScreenMithilaBanner()
    } else {
        MainCastDashboard()
    }
}

@Composable
fun FullScreenMithilaBanner() {
    val context = LocalContext.current
    val bannerResId = remember {
        context.resources.getIdentifier("mithila_full_banner", "drawable", context.packageName)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CharcoalBg),
        contentAlignment = Alignment.Center
    ) {
        if (bannerResId != 0) {
            Image(
                painter = painterResource(id = bannerResId),
                contentDescription = "Mithila Screen Cast Banner",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CastConnected,
                    contentDescription = null,
                    tint = ChampagneGold,
                    modifier = Modifier.size(84.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "MITHILA SCREEN CAST",
                    color = ChampagneGold,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Birpur • Mithila Stream Studio",
                    color = ElectricTeal,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainCastDashboard() {
    val context = LocalContext.current
    var isScanning by remember { mutableStateOf(false) }
    var isCastingLive by remember { mutableStateOf(ScreenCastService.isStreaming.get()) }
    val discoveredDevices = remember { mutableStateListOf<DiscoveredTvDevice>() }
    var isWifiConnected by remember { mutableStateOf(checkWifiConnected(context)) }
    val localIp = remember(isWifiConnected) { getDeviceWifiIp(context) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(context, ScreenCastService::class.java).apply {
                action = ScreenCastService.ACTION_START
                putExtra(ScreenCastService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCastService.EXTRA_RESULT_DATA, result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            isCastingLive = true
            Toast.makeText(context, "Live Screen Cast Started!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Screen Capture Permission Cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // Auto-Discovery for Mithila TV Receiver
    DisposableEffect(isScanning) {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        var discoveryListener: NsdManager.DiscoveryListener? = null

        if (isScanning && nsdManager != null) {
            discoveredDevices.clear()
            discoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceType.contains("_mithilacast._tcp")) {
                        nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                val host = serviceInfo.host?.hostAddress ?: return
                                val device = DiscoveredTvDevice(
                                    name = serviceInfo.serviceName,
                                    hostAddress = host,
                                    port = serviceInfo.port
                                )
                                if (discoveredDevices.none { it.hostAddress == host }) {
                                    discoveredDevices.add(device)
                                }
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { isScanning = false }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { isScanning = false }
            }
            try {
                nsdManager.discoverServices("_mithilacast._tcp.", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            } catch (_: Exception) {
                isScanning = false
            }
        }

        onDispose {
            try {
                if (discoveryListener != null) {
                    nsdManager?.stopServiceDiscovery(discoveryListener)
                }
            } catch (_: Exception) {}
        }
    }

    Scaffold(
        containerColor = CharcoalBg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MITHILA SCREEN CAST",
                            color = ChampagneGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Fire TV Stick & Smart TV Mirroring",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Wi-Fi Status Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChampagneGold.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isWifiConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = if (isWifiConnected) ElectricTeal else Color.Red,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (isWifiConnected) "Wi-Fi Connected ($localIp)" else "Wi-Fi Disconnected",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Phone & Fire Stick must be on same Wi-Fi",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                    }
                    TextButton(onClick = {
                        isWifiConnected = checkWifiConnected(context)
                        if (!isWifiConnected) {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        }
                    }) {
                        Text("Refresh", color = ChampagneGold)
                    }
                }
            }

            // Feature 1: Live Wi-Fi Screen Streamer (Works on ALL Fire Stick Models)
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isCastingLive) 2.dp else 1.dp,
                        color = if (isCastingLive) ElectricTeal else Color.Transparent,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(ElectricTeal.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.LiveTv, contentDescription = null, tint = ElectricTeal, modifier = Modifier.size(26.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live Wi-Fi Screen Stream",
                                color = ElectricTeal,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "सभी Fire Stick मॉडल्स (Receiver App या Browser) के लिए",
                                color = Color.LightGray,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            if (!isCastingLive) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
                            } else {
                                val stopIntent = Intent(context, ScreenCastService::class.java).apply {
                                    action = ScreenCastService.ACTION_STOP
                                }
                                context.startService(stopIntent)
                                isCastingLive = false
                                Toast.makeText(context, "Screen Cast Stopped", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCastingLive) Color(0xFFD32F2F) else ChampagneGold,
                            contentColor = if (isCastingLive) Color.White else CharcoalBg
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isCastingLive) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isCastingLive) "STOP LIVE CAST" else "START LIVE SCREEN CAST",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    if (isCastingLive) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(CharcoalBg)
                                .padding(12.dp)
                        ) {
                            Column {
                                Text(
                                    text = "Fire Stick / TV Stream URL:",
                                    color = ChampagneGold,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "http://$localIp:${ScreenCastService.STREAM_PORT}",
                                    color = ElectricTeal,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Feature 2: Direct Miracast System Cast
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { openSystemCastSettings(context) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.horizontalGradient(listOf(SurfaceDark, Color(0xFF1F3142))))
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(ChampagneGold.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Cast, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(26.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Direct Miracast (Wireless Display)",
                            color = ChampagneGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Fire Stick में 'Display Mirroring' ऑन करके सीधे कनेक्ट करें",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                    }
                    Icon(Icons.Default.ArrowForwardIos, contentDescription = null, tint = ElectricTeal, modifier = Modifier.size(18.dp))
                }
            }

            // Feature 3: Mithila TV Receiver Scan
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mithila TV Receiver Auto-Scan",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "टीवी पर Mithila Receiver ऐप खोलकर स्कैन करें",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                        Button(
                            onClick = { isScanning = !isScanning },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isScanning) Color.DarkGray else ElectricTeal,
                                contentColor = CharcoalBg
                            )
                        ) {
                            Text(if (isScanning) "Stop" else "Scan TV", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (isScanning) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ElectricTeal,
                            trackColor = CharcoalBg
                        )
                    }

                    if (discoveredDevices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        discoveredDevices.forEach { device ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CharcoalBg)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(device.name, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(device.hostAddress, color = ElectricTeal, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun checkWifiConnected(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}

@Suppress("DEPRECATION")
fun getDeviceWifiIp(context: Context): String {
    return try {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        Formatter.formatIpAddress(wifiManager.connectionInfo.ipAddress)
    } catch (_: Exception) {
        "192.168.1.x"
    }
}

fun openSystemCastSettings(context: Context) {
    try {
        val castIntent = Intent("android.settings.CAST_SETTINGS").apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(castIntent)
    } catch (_: Exception) {
        try {
            val wifiDisplayIntent = Intent("android.settings.WIFI_DISPLAY_SETTINGS").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(wifiDisplayIntent)
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
        }
    }
}
