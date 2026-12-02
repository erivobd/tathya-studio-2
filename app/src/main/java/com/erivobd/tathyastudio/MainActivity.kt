package com.erivobd.tathyastudio

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.util.Base64

private val lightThemeState = mutableStateOf(false)
private val AppBg get() = if (lightThemeState.value) Color(0xFFF4F7FC) else Color(0xFF080D18)
private val Panel get() = if (lightThemeState.value) Color(0xFFFFFFFF) else Color(0xA61B2B45)
private val PanelBlue get() = if (lightThemeState.value) Color(0xFFE3EDFC) else Color(0xB3335790)
private val Accent get() = if (lightThemeState.value) Color(0xFF245CB5) else Color(0xFF8AB4FF)
private val Muted get() = if (lightThemeState.value) Color(0xFF53647A) else Color(0xFFAAB8CC)
enum class TransferSpeed(val label: String, val parallelUploads: Int, val bufferBytes: Int) {
    FAST("Fast", 3, 1024 * 1024), LOW("Low", 1, 64 * 1024)
}

private enum class AppTab(val title: String) {
    HOME("হোম"), LIBRARY("লাইব্রেরি"), SETTINGS("সেটিংস")
}

private data class LocalProject(val name: String, val uri: String, val addedAt: Long)

class MainActivity : ComponentActivity() {
    private val projects = mutableStateListOf<LocalProject>()
    private var selectedZipUri by mutableStateOf<Uri?>(null)
    private var activeTab by mutableStateOf(AppTab.HOME)
    private var githubConnected by mutableStateOf(false)
    private var githubAuthMessage by mutableStateOf("GitHub সংযোগ করা হয়নি")
    private var githubAuthBusy by mutableStateOf(false)
    private lateinit var githubClient: GitHubStudioClient
    private var isUnlocked by mutableStateOf(false)
    private var lightTheme by mutableStateOf(false)
    private var transferSpeed by mutableStateOf(TransferSpeed.FAST)
    private var updateDialog by mutableStateOf<StudioUpdate?>(null)
    private var updateStatus by mutableStateOf("আপডেট পরীক্ষা করা হয়নি")
    private var updateBusy by mutableStateOf(false)
    private lateinit var updateManager: AppUpdateManager


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.rgb(9, 11, 16)
        window.navigationBarColor = android.graphics.Color.rgb(17, 23, 34)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        loadProjects()
        val appearancePrefs = getSharedPreferences("studio_preferences", MODE_PRIVATE)
        lightTheme = appearancePrefs.getBoolean("light_theme", false)
        transferSpeed = runCatching { TransferSpeed.valueOf(appearancePrefs.getString("transfer_speed", "FAST") ?: "FAST") }.getOrDefault(TransferSpeed.FAST)
        lightThemeState.value = lightTheme
        window.statusBarColor = if (lightTheme) android.graphics.Color.rgb(244, 247, 252) else android.graphics.Color.rgb(9, 11, 16)
        window.navigationBarColor = if (lightTheme) android.graphics.Color.rgb(232, 238, 247) else android.graphics.Color.rgb(17, 23, 34)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightTheme
            isAppearanceLightNavigationBars = lightTheme
        }
        githubClient = GitHubStudioClient(this)
        githubConnected = githubClient.accessToken() != null
        updateManager = AppUpdateManager(this) { status -> runOnUiThread { updateStatus = status } }
        UpdateNotificationWorker.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7211)
        }

        val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                try { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "নতুন প্রজেক্ট.zip"
                selectedZipUri = uri
                projects.add(0, LocalProject(name, uri.toString(), System.currentTimeMillis()))
                saveProjects()
                activeTab = AppTab.HOME
                Toast.makeText(this, "ZIP ফাইল নির্বাচন করা হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        setContent {
            StudioTheme(lightTheme) {
                if (!isUnlocked) {
                    PinGateScreen(
                        onUnlock = { isUnlocked = true },
                        onVerifyPin = { pin -> verifyAppPin(pin) }
                    )
                } else Scaffold(
                    containerColor = AppBg,
                    bottomBar = {
                        NavigationBar(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .border(BorderStroke(1.dp, Color.White.copy(alpha = .18f)), RoundedCornerShape(26.dp)), 
                            containerColor = Color(0xB3192A43), tonalElevation = 0.dp
                        ) {
                            AppTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            when (tab) {
                                                AppTab.HOME -> Icons.Rounded.Home
                                                AppTab.LIBRARY -> Icons.Rounded.VideoLibrary
                                                AppTab.SETTINGS -> Icons.Rounded.Settings
                                            },
                                            contentDescription = tab.title
                                        )
                                    },
                                    label = { Text(tab.title) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Accent,
                                        selectedTextColor = Accent,
                                        indicatorColor = Accent.copy(alpha = .14f),
                                        unselectedIconColor = Muted,
                                        unselectedTextColor = Muted
                                    )
                                )
                            }
                        }
                    }
                ) { insets ->
                    Crossfade(targetState = activeTab, label = "tab-transition") { tab ->
                        when (tab) {
                        AppTab.HOME -> UploadScreen(
                            modifier = Modifier.padding(insets),
                            onChoose = { filePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            projectCount = projects.size,
                            selectedUri = selectedZipUri,
                            githubConnected = githubConnected,
                            transferSpeed = transferSpeed
                        )
                        AppTab.LIBRARY -> ProjectsScreen(
                            modifier = Modifier.padding(insets),
                            projects = projects,
                            onAdd = { filePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            modifier = Modifier.padding(insets),
                            githubConnected = githubConnected,
                            githubAuthMessage = githubAuthMessage,
                            githubAuthBusy = githubAuthBusy,
                            onSaveGitHubToken = { token -> saveGitHubToken(token) },
                            onDisconnectGitHub = { githubClient.clearToken(); githubConnected = false; githubAuthMessage = "GitHub সংযোগ বিচ্ছিন্ন করা হয়েছে" },
                            updateStatus = updateStatus,
                            updateBusy = updateBusy,
                            onCheckUpdates = { checkAppUpdates() },
                            lightTheme = lightTheme,
                            transferSpeed = transferSpeed,
                            onThemeChange = { enabled ->
                                lightTheme = enabled
                                lightThemeState.value = enabled
                                getSharedPreferences("studio_preferences", MODE_PRIVATE).edit().putBoolean("light_theme", enabled).apply()
                                window.statusBarColor = if (enabled) android.graphics.Color.rgb(244, 247, 252) else android.graphics.Color.rgb(9, 11, 16)
                                window.navigationBarColor = if (enabled) android.graphics.Color.rgb(232, 238, 247) else android.graphics.Color.rgb(17, 23, 34)
                                WindowCompat.getInsetsController(window, window.decorView).apply {
                                    isAppearanceLightStatusBars = enabled
                                    isAppearanceLightNavigationBars = enabled
                                }
                            },
                            onSpeedChange = { speed ->
                                transferSpeed = speed
                                getSharedPreferences("studio_preferences", MODE_PRIVATE).edit().putString("transfer_speed", speed.name).apply()
                            }
                        )
                        }
                    }
                    updateDialog?.let { update ->
                        AlertDialog(
                            onDismissRequest = { updateDialog = null },
                            title = { Text("নতুন আপডেট পাওয়া গেছে") },
                            text = { Text("Tathya Studio ${update.versionName}\n\n${update.releaseNotes}") },
                            confirmButton = { TextButton(onClick = { updateDialog = null; updateManager.downloadAndInstall() }) { Text("Update Now") } },
                            dismissButton = { TextButton(onClick = { updateDialog = null }) { Text("পরে") } }
                        )
                    }
                }
            }
        }
        if (githubConnected) lifecycleScope.launch { checkAppUpdates(silent = true) }
    }

    private fun checkAppUpdates(silent: Boolean = false) {
        if (updateBusy) return
        updateBusy = true
        lifecycleScope.launch {
            val update = updateManager.checkForUpdate()
            updateBusy = false
            updateDialog = update
            if (update == null && !silent) Toast.makeText(this@MainActivity, updateStatus, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveGitHubToken(token: String) {
        if (githubAuthBusy) return
        githubAuthBusy = true
        githubAuthMessage = "Access Token যাচাই করা হচ্ছে..."
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { githubClient.validateAndSaveToken(token) }
                githubConnected = true
                githubAuthMessage = "GitHub Access Token সফলভাবে যাচাই ও সংরক্ষণ হয়েছে।"
                Toast.makeText(this@MainActivity, "GitHub Token সংযুক্ত হয়েছে", Toast.LENGTH_LONG).show()
                checkAppUpdates(silent = true)
            } catch (e: Exception) {
                githubAuthMessage = e.localizedMessage ?: "Token যাচাই ব্যর্থ"
            } finally { githubAuthBusy = false }
        }
    }

    override fun onDestroy() {
        if (::updateManager.isInitialized) updateManager.release()
        super.onDestroy()
    }

    private fun verifyAppPin(pin: String): Boolean {
        // Fixed owner PIN is stored only as a salted PBKDF2 hash, not as plaintext.
        val salt = Base64.decode("pMF+K51gNfjCcUpuC5PVLw==", Base64.NO_WRAP)
        val expected = Base64.decode("6h6YLzGY4xTuxr5zxVfaPXvJ67eBWQVe3gK3lNVvdEU=", Base64.NO_WRAP)
        return try {
            MessageDigest.isEqual(expected, derivePinHash(pin, salt))
        } catch (_: Exception) { false }
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 160_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun loadProjects() {
        val raw = getSharedPreferences("local_projects", MODE_PRIVATE).getString("items", "") ?: ""
        raw.lines().filter { it.contains("|") }.forEach { line ->
            val parts = line.split("|", limit = 3)
            if (parts.size == 3) projects.add(LocalProject(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L))
        }
    }

    private fun saveProjects() {
        val raw = projects.joinToString("\n") { "${it.name}|${it.uri}|${it.addedAt}" }
        getSharedPreferences("local_projects", MODE_PRIVATE).edit().putString("items", raw).apply()
    }
}

private fun securePreferences(context: Context) =
    EncryptedSharedPreferences.create(
        context,
        "tathya_secure_settings",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )


@Composable
private fun PinGateScreen(
    onUnlock: () -> Unit,
    onVerifyPin: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    fun enterDigit(value: String) {
        if (pin.length < 8) {
            pin += value
            error = ""
        }
    }
    fun submitPin() {
        if (pin.length != 8) {
            error = "৮ সংখ্যার PIN সম্পূর্ণ করো।"
            return
        }
        if (onVerifyPin(pin)) onUnlock()
        else {
            pin = ""
            error = "PIN সঠিক নয়। আবার চেষ্টা করো।"
        }
    }

    Column(
        Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 30.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = PanelBlue, shape = RoundedCornerShape(24.dp)) {
            Icon(Icons.Rounded.Lock, null, tint = Accent, modifier = Modifier.padding(20.dp).size(38.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("TATHYA STUDIO", color = Muted, fontSize = 12.sp, letterSpacing = 2.sp)
        Text("নিরাপদ প্রবেশ", fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Text("প্রবেশ করতে তোমার PIN দাও", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(8) { index ->
                Box(
                    Modifier.size(11.dp).clip(CircleShape)
                        .background(if (index < pin.length) Accent else Color(0xFF34445D))
                )
            }
        }
        if (error.isNotBlank()) {
            Text(error, color = Color(0xFFFF8A8A), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        } else {
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(12.dp))

        @Composable
        fun KeyRow(keys: List<String>) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                keys.forEach { key ->
                    val isAction = key == "⌫" || key == "✓"
                    Button(
                        onClick = {
                            when (key) {
                                "⌫" -> { if (pin.isNotEmpty()) pin = pin.dropLast(1); error = "" }
                                "✓" -> submitPin()
                                else -> enterDigit(key)
                            }
                        },
                        modifier = Modifier.weight(1f).height(58.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isAction) PanelBlue else Color(0xFF1A2940),
                            contentColor = if (isAction) Accent else Color.White
                        ),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(key, fontSize = if (key == "✓" || key == "⌫") 22.sp else 23.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        KeyRow(listOf("1", "2", "3"))
        Spacer(Modifier.height(10.dp))
        KeyRow(listOf("4", "5", "6"))
        Spacer(Modifier.height(10.dp))
        KeyRow(listOf("7", "8", "9"))
        Spacer(Modifier.height(10.dp))
        KeyRow(listOf("⌫", "0", "✓"))
        Spacer(Modifier.height(18.dp))
        Text("Tathya Studio 2.0 • Private Workspace", color = Color(0xFF667184), fontSize = 10.sp, letterSpacing = .5.sp)
    }
}

@Composable
private fun CatCompanion(message: String, face: String) {
    val motion = rememberInfiniteTransition(label = "cat-float")
    val floatY by motion.animateFloat(0f, -9f, infiniteRepeatable(tween(760, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "cat-bounce")
    val blink by motion.animateFloat(1f, .18f, infiniteRepeatable(tween(140, delayMillis = 2400), RepeatMode.Reverse), label = "cat-blink")
    Surface(
        modifier = Modifier.fillMaxWidth().offset(y = floatY.dp),
        color = Color.White.copy(alpha = .075f), contentColor = Color.White,
        shape = RoundedCornerShape(25.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = .22f)),
        shadowElevation = 12.dp
    ) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(62.dp)) {
                val w = size.width; val h = size.height
                val head = Path().apply {
                    moveTo(w*.16f,h*.42f); lineTo(w*.12f,h*.08f); lineTo(w*.39f,h*.25f)
                    quadraticTo(w*.5f,h*.19f,w*.61f,h*.25f); lineTo(w*.88f,h*.08f); lineTo(w*.84f,h*.43f)
                    quadraticTo(w*.96f,h*.82f,w*.5f,h*.91f); quadraticTo(w*.04f,h*.82f,w*.16f,h*.42f); close()
                }
                drawPath(head, Color(0xFFFFD58A))
                drawCircle(Color(0xFFFFA9A0), w*.105f, androidx.compose.ui.geometry.Offset(w*.25f,h*.25f))
                drawCircle(Color(0xFFFFA9A0), w*.105f, androidx.compose.ui.geometry.Offset(w*.75f,h*.25f))
                drawCircle(Color(0xFF24344E), w*.045f*blink, androidx.compose.ui.geometry.Offset(w*.36f,h*.55f))
                drawCircle(Color(0xFF24344E), w*.045f*blink, androidx.compose.ui.geometry.Offset(w*.64f,h*.55f))
                drawCircle(Color(0xFFE88791), w*.045f, androidx.compose.ui.geometry.Offset(w*.5f,h*.67f))
                drawLine(Color(0xFF8B5960), androidx.compose.ui.geometry.Offset(w*.5f,h*.70f), androidx.compose.ui.geometry.Offset(w*.5f,h*.76f), 2.dp.toPx())
                drawLine(Color(0xFF8B5960), androidx.compose.ui.geometry.Offset(w*.5f,h*.76f), androidx.compose.ui.geometry.Offset(w*.43f,h*.79f), 2.dp.toPx())
                drawLine(Color(0xFF8B5960), androidx.compose.ui.geometry.Offset(w*.5f,h*.76f), androidx.compose.ui.geometry.Offset(w*.57f,h*.79f), 2.dp.toPx())
                drawLine(Color(0xFFB77B69), androidx.compose.ui.geometry.Offset(w*.12f,h*.64f), androidx.compose.ui.geometry.Offset(w*.32f,h*.66f), 1.5.dp.toPx())
                drawLine(Color(0xFFB77B69), androidx.compose.ui.geometry.Offset(w*.68f,h*.66f), androidx.compose.ui.geometry.Offset(w*.88f,h*.64f), 1.5.dp.toPx())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("মিনি ক্যাট  •  তোমার সহকারী", color = Color(0xFFB8D0FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(message, color = Color(0xFFF0F5FF), fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }
}

@Composable
private fun StudioTheme(light: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (light) lightColorScheme(
            primary = Color(0xFF245CB5), onPrimary = Color.White,
            background = Color(0xFFF4F7FC), surface = Color.White,
            onBackground = Color(0xFF152238), onSurface = Color(0xFF152238)
        ) else darkColorScheme(
            primary = Color(0xFF8AB4FF), onPrimary = Color.White,
            background = Color(0xFF080D18), surface = Color(0xFF1B2B45),
            onBackground = Color(0xFFF4F6FA), onSurface = Color(0xFFF4F6FA)
        ),
        content = content
    )
}

@Composable
private fun ScreenFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(Brush.linearGradient(if (lightThemeState.value) listOf(Color(0xFFEAF1FB), Color(0xFFF5F8FD), Color(0xFFE8EFF8)) else listOf(Color(0xFF152B4A), Color(0xFF0A1222), Color(0xFF070B13))))) {
        Box(Modifier.align(Alignment.TopEnd).size(310.dp).offset(x = 115.dp, y = (-75).dp).background(Brush.radialGradient(listOf(Color(0x665B9BFF), Color.Transparent)), CircleShape))
        Box(Modifier.align(Alignment.BottomStart).size(270.dp).offset(x = (-110).dp, y = 80.dp).background(Brush.radialGradient(listOf(Color(0x443C70C8), Color.Transparent)), CircleShape))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 19.dp, vertical = 17.dp), content = content)
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier,
    projectCount: Int,
    onNewProject: () -> Unit,
    onProjects: () -> Unit,
    onSettings: () -> Unit
) {
    ScreenFrame(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("TATHYA STUDIO", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
                Text("ভিডিও প্রোডাকশন স্টুডিও", fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onSettings) {
                Surface(color = Panel, shape = CircleShape) {
                    Icon(Icons.Rounded.Settings, "সেটিংস", Modifier.padding(12.dp), tint = Color.White)
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        Text("স্বাগতম 👋", color = Muted, fontSize = 14.sp)
        Text("আপনার পরবর্তী ভিডিও তৈরি করুন", fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(20.dp))
        Card(colors = CardDefaults.cardColors(containerColor = PanelBlue), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Accent, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(15.dp))
                Text("নতুন ভিডিও প্রজেক্ট", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("প্রজেক্ট ZIP নির্বাচন করে আপনার কাজ শুরু করুন।", color = Color(0xFFB8C4D8), fontSize = 13.sp, modifier = Modifier.padding(top = 7.dp))
                Spacer(Modifier.height(18.dp))
                Button(onClick = onNewProject, shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Rounded.Add, null)
                    Text("  প্রজেক্ট তৈরি করুন")
                }
            }
        }
        Spacer(Modifier.height(25.dp))
        Text("ওয়ার্কস্পেস", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("সংরক্ষিত প্রজেক্ট", projectCount.toString(), Modifier.weight(1f))
            StatCard("প্ল্যাটফর্ম", "Android", Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = onProjects, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Rounded.FolderOpen, null)
            Text("  প্রজেক্ট তালিকা দেখুন")
        }
        Spacer(Modifier.weight(1f))
        Text("TATHYA STUDIO 2.0  •  BETA", color = Color(0xFF667184), fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

@Composable
private fun ProjectsScreen(modifier: Modifier, projects: List<LocalProject>, onAdd: () -> Unit) {
    ScreenFrame(modifier) {
        CatCompanion("তোমার সব প্রজেক্ট এক জায়গায় গুছিয়ে রাখছি। নতুন ZIP যোগ করতে পারো।", "😺")
        Spacer(Modifier.height(18.dp))
        Text("লাইব্রেরি", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("এই ডিভাইসে যোগ করা প্রজেক্ট ফাইল", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
            Icon(Icons.Rounded.Add, null)
            Text("  নতুন প্রজেক্ট যোগ করুন")
        }
        Spacer(Modifier.height(18.dp))
        if (projects.isEmpty()) {
            EmptyState(Icons.Rounded.VideoLibrary, "এখনো কোনো প্রজেক্ট নেই", "নতুন প্রজেক্ট যোগ করলে এখানে দেখা যাবে।")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(projects) { project ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = .13f))) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FolderZip, null, tint = Accent, modifier = Modifier.size(28.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(project.name, fontWeight = FontWeight.SemiBold)
                                Text("ডিভাইসে সংরক্ষিত", color = Muted, fontSize = 12.sp)
                            }
                            Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF69C995))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadScreen(
    modifier: Modifier,
    onChoose: () -> Unit,
    projectCount: Int,
    selectedUri: Uri?,
    githubConnected: Boolean,
    transferSpeed: TransferSpeed
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf<ZipChunker.Result?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("প্রথমে একটি Remotion ZIP নির্বাচন করো।") }
    var jobId by remember { mutableStateOf<String?>(null) }
    var canDownload by remember { mutableStateOf(false) }
    var downloadBusy by remember { mutableStateOf(false) }

    ScreenFrame(modifier) {
        val catMessages = when {
            canDownload -> listOf("ইয়েহ! ভিডিও তৈরি হয়ে গেছে। এবার MP4 ডাউনলোড করো! 🎉", "দেখলে? আমরা পেরেছি! 😻")
            busy -> listOf("আমি পাশে আছি! কাজ শেষ না হওয়া পর্যন্ত অপেক্ষা করি 😸", "রেন্ডার চলছে, একটু ধৈর্য ধরো! 🐾", "সব ঠিকঠাক এগোচ্ছে, আমি নজর রাখছি!")
            selectedUri != null -> listOf("দারুণ! ZIP বেছে নিয়েছো। এবার RENDER চাপলেই শুরু হবে।", "আমি রেডি! তুমি কি RENDER চাপবে? 😺")
            else -> listOf("হ্যালো! ZIP প্রজেক্ট বেছে নাও, বাকিটা আমরা সামলে নেব। 🐾", "তোমার পরের ভিডিও বানাতে আমি একদম প্রস্তুত!", "ZIP নির্বাচন করলেই আমরা শুরু করতে পারব।")
        }
        var catLine by remember { mutableIntStateOf(0) }
        LaunchedEffect(busy, canDownload, selectedUri) {
            catLine = 0
            while (true) {
                delay(6200)
                catLine++
            }
        }
        CatCompanion(
            message = catMessages[catLine % catMessages.size],
            face = when { canDownload -> "😻"; busy -> "😺"; selectedUri != null -> "😸"; else -> "🐱" }
        )
        Spacer(Modifier.height(18.dp))
        Text("নতুন ভিডিও তৈরি করুন", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("একটি Remotion ZIP নির্বাচন করে RENDER চাপো।", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = .14f)), elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(color = Accent.copy(alpha = .15f), shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Rounded.CloudUpload, null, tint = Accent, modifier = Modifier.padding(20.dp).size(36.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(selectedUri?.lastPathSegment?.substringAfterLast('/') ?: "ZIP ফাইল নির্বাচন", fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onChoose, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null)
                    Text("  ZIP প্রজেক্ট নির্বাচন")
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        if (!githubConnected) {
                            status = "আগে Settings থেকে GitHub Connect করো।"
                            return@Button
                        }
                        busy = true
                        canDownload = false
                        jobId = null
                        progress = 0f
                        status = "ZIP ২০ MB অংশে ভাগ করা হচ্ছে..."
                        scope.launch {
                            var result: ZipChunker.Result? = null
                            try {
                                val chunkResult = withContext(Dispatchers.IO) { ZipChunker.split(context, uri) { read, total ->
                                    if (total > 0) progress = (read.toFloat() / total).coerceIn(0f, 1f) * .15f
                                } }
                                result = chunkResult
                                prepared?.let { ZipChunker.delete(it) }
                                prepared = chunkResult
                                status = "${chunkResult.chunks.size}টি অংশ তৈরি। GitHub-এ আপলোড হচ্ছে..."
                                val client = GitHubStudioClient(context)
                                val id = withContext(Dispatchers.IO) { client.createRenderJob(chunkResult.chunks, transferSpeed) { done, total ->
                                    progress = .15f + (.65f * done / total)
                                    status = "Chunk $done/$total GitHub-এ আপলোড সম্পন্ন"
                                } }
                                jobId = id
                                progress = .82f
                                status = "GitHub Actions-এ রেন্ডার শুরু হয়েছে..."
                                while (true) {
                                    val state = client.jobStatus(id)
                                    val pct = state.optInt("percent", 0).coerceIn(0, 100)
                                    progress = maxOf(progress, .82f + pct / 100f * .18f)
                                    status = state.optString("stage", "রেন্ডার চলছে") + " • " + state.optString("detail", "")
                                    when (state.optString("status")) {
                                        "success" -> { progress = 1f; canDownload = true; status = "রেন্ডার সম্পন্ন! MP4 ডাউনলোড করা যাবে।"; break }
                                        "failed", "cancelled" -> { status = "রেন্ডার ব্যর্থ: " + state.optString("detail"); break }
                                    }
                                    delay(8000)
                                }
                            } catch (e: Exception) {
                                status = "কাজ সম্পন্ন হয়নি: ${e.localizedMessage ?: "GitHub সমস্যা"}"
                            } finally {
                                busy = false
                                result?.let { ZipChunker.delete(it) }
                                prepared = null
                            }
                        }
                    },
                    enabled = selectedUri != null && !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.PlayArrow, null)
                    Text(if (busy) "  কাজ চলছে..." else "  RENDER")
                }
            }
        }
        if (busy || progress > 0f) {
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(status, color = if (canDownload) Color(0xFF73D49D) else Muted, fontSize = 13.sp)
        if (canDownload && jobId != null) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val id = jobId ?: return@Button
                    downloadBusy = true
                    scope.launch {
                        try {
                            val temp = withContext(Dispatchers.IO) {
                                val file = java.io.File(context.cacheDir, "TathyaStudio-$id.mp4")
                                GitHubStudioClient(context).downloadRenderedVideo(id, file, transferSpeed)
                                file
                            }
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "TathyaStudio-$id.mp4")
                                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                            }
                            val dest = context.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                                ?: error("ডাউনলোড ফোল্ডার তৈরি করা যায়নি")
                            context.contentResolver.openOutputStream(dest)?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                                ?: error("ফাইল সংরক্ষণ করা যায়নি")
                            temp.delete()
                            status = "MP4 ফোনের Downloads ফোল্ডারে সংরক্ষিত হয়েছে।"
                        } catch (e: Exception) {
                            status = "ডাউনলোড ব্যর্থ: ${e.localizedMessage}"
                        } finally { downloadBusy = false }
                    }
                },
                enabled = !downloadBusy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(13.dp)
            ) {
                if (downloadBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Download, null)
                Text("  MP4 ডাউনলোড")
            }
        }
        Text("ডিভাইসে যোগ করা প্রজেক্ট: $projectCount", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    githubConnected: Boolean,
    githubAuthMessage: String,
    githubAuthBusy: Boolean,
    onSaveGitHubToken: (String) -> Unit,
    onDisconnectGitHub: () -> Unit,
    updateStatus: String,
    updateBusy: Boolean,
    onCheckUpdates: () -> Unit,
    lightTheme: Boolean,
    transferSpeed: TransferSpeed,
    onThemeChange: (Boolean) -> Unit,
    onSpeedChange: (TransferSpeed) -> Unit
) {
    ScreenFrame(modifier) {
        CatCompanion("সেটিংস থেকে স্টুডিওর পছন্দ ও সংযোগ নিয়ন্ত্রণ করতে পারো।", "😸")
        Spacer(Modifier.height(18.dp))
        Text("সেটিংস", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("অ্যাপের সংযোগ ও পছন্দসমূহ", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(13.dp)) {
            item {
                Text("চেহারা", fontWeight = FontWeight.SemiBold)
                Text("অ্যাপের আলো বা অন্ধকার থিম বেছে নাও।", color = Muted, fontSize = 12.sp)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !lightTheme, onClick = { onThemeChange(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Icon(Icons.Rounded.DarkMode, null); Text(" Dark") }
                    SegmentedButton(selected = lightTheme, onClick = { onThemeChange(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Icon(Icons.Rounded.LightMode, null); Text(" Light") }
                }
            }
            item {
                HorizontalDivider(color = Color(0xFF273143), modifier = Modifier.padding(vertical = 8.dp))
                Text("আপলোড ও ডাউনলোডের গতি", fontWeight = FontWeight.SemiBold)
                Text("Fast মোডে একসঙ্গে একাধিক অংশ আপলোড হবে। Low মোডে কম ডেটা/রিসোর্স ব্যবহার করে ধীরে স্থানান্তর হবে।", color = Muted, fontSize = 12.sp)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = transferSpeed == TransferSpeed.FAST, onClick = { onSpeedChange(TransferSpeed.FAST) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Icon(Icons.Rounded.Speed, null); Text(" Fast") }
                    SegmentedButton(selected = transferSpeed == TransferSpeed.LOW, onClick = { onSpeedChange(TransferSpeed.LOW) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Icon(Icons.Rounded.SlowMotionVideo, null); Text(" Low") }
                }
            }
            item {
                var tokenInput by remember { mutableStateOf("") }
                Text("GitHub Access Token (PAT)", fontWeight = FontWeight.SemiBold)
                Text("Fine-grained বা Classic Personal Access Token এখানে দাও। Token ফোনে এনক্রিপ্টেডভাবে রাখা হবে, APK বা সোর্স কোডে নয়।", color = Muted, fontSize = 12.sp)
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("GitHub Access Token") },
                    placeholder = { Text("github_pat_...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Text(githubAuthMessage, color = if (githubConnected) Color(0xFF73D49D) else Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Button(onClick = { onSaveGitHubToken(tokenInput) }, enabled = !githubAuthBusy && tokenInput.isNotBlank(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    if (githubAuthBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Key, null)
                    Text(if (githubAuthBusy) "  Token যাচাই হচ্ছে..." else "  Token যাচাই ও সংরক্ষণ")
                }
                if (githubConnected) OutlinedButton(onClick = onDisconnectGitHub, modifier = Modifier.fillMaxWidth()) { Text("Token মুছে ফেলো / Disconnect") }
            }
            item {
                HorizontalDivider(color = Color(0xFF273143), modifier = Modifier.padding(vertical = 8.dp))
                Text("অ্যাপ আপডেট", fontWeight = FontWeight.SemiBold)
                Text(updateStatus, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                OutlinedButton(onClick = onCheckUpdates, enabled = !updateBusy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    if (updateBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.SystemUpdate, null)
                    Text("  আপডেট পরীক্ষা করুন")
                }
            }
            item {
                HorizontalDivider(color = Color(0xFF273143), modifier = Modifier.padding(vertical = 8.dp))
                Text("অ্যাপ তথ্য", fontWeight = FontWeight.SemiBold)
                Text("Tathya Studio 2.0 Beta\nNative Android • Kotlin • Jetpack Compose", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 7.dp))
            }
        }
    }
}

@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Muted, modifier = Modifier.size(42.dp))
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Text(subtitle, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
    }
}
