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
import androidx.compose.foundation.background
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
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.util.Base64

private val AppBg = Color(0xFF090B10)
private val Panel = Color(0xFF151B27)
private val PanelBlue = Color(0xFF192744)
private val Accent = Color(0xFF6392FF)
private val Muted = Color(0xFF9AA5B7)

private enum class AppTab(val title: String) {
    HOME("হোম"), PROJECTS("প্রজেক্ট"), UPLOAD("আপলোড"), SETTINGS("সেটিংস")
}

private data class LocalProject(val name: String, val uri: String, val addedAt: Long)

class MainActivity : ComponentActivity() {
    private val projects = mutableStateListOf<LocalProject>()
    private var selectedZipUri by mutableStateOf<Uri?>(null)
    private var activeTab by mutableStateOf(AppTab.HOME)
    private var githubOwner by mutableStateOf("")
    private var githubRepo by mutableStateOf("")
    private var githubToken by mutableStateOf("")
    private var connectionMessage by mutableStateOf("")
    private var connectionBusy by mutableStateOf(false)
    private var isUnlocked by mutableStateOf(false)
    private var updateDialog by mutableStateOf<StudioUpdate?>(null)
    private var updateStatus by mutableStateOf("আপডেট পরীক্ষা করা হয়নি")
    private var updateBusy by mutableStateOf(false)
    private lateinit var updateManager: AppUpdateManager

    private val prefs by lazy { securePreferences(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.rgb(9, 11, 16)
        window.navigationBarColor = android.graphics.Color.rgb(17, 23, 34)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        loadSettings()
        loadProjects()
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
                activeTab = AppTab.UPLOAD
                Toast.makeText(this, "ZIP ফাইল নির্বাচন করা হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        setContent {
            StudioTheme {
                if (!isUnlocked) {
                    PinGateScreen(
                        hasPin = prefs.contains("pin_hash"),
                        onUnlock = { isUnlocked = true },
                        onSavePin = { pin -> saveAppPin(pin); isUnlocked = true },
                        onVerifyPin = { pin -> verifyAppPin(pin) }
                    )
                } else Scaffold(
                    containerColor = AppBg,
                    bottomBar = {
                        NavigationBar(containerColor = Color(0xFF111722), tonalElevation = 0.dp) {
                            AppTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            when (tab) {
                                                AppTab.HOME -> Icons.Rounded.Home
                                                AppTab.PROJECTS -> Icons.Rounded.VideoLibrary
                                                AppTab.UPLOAD -> Icons.Rounded.CloudUpload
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
                    when (activeTab) {
                        AppTab.HOME -> HomeScreen(
                            modifier = Modifier.padding(insets),
                            projectCount = projects.size,
                            onNewProject = { activeTab = AppTab.UPLOAD },
                            onProjects = { activeTab = AppTab.PROJECTS },
                            onSettings = { activeTab = AppTab.SETTINGS }
                        )
                        AppTab.PROJECTS -> ProjectsScreen(
                            modifier = Modifier.padding(insets),
                            projects = projects,
                            onAdd = { activeTab = AppTab.UPLOAD }
                        )
                        AppTab.UPLOAD -> UploadScreen(
                            modifier = Modifier.padding(insets),
                            onChoose = { filePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            projectCount = projects.size,
                            selectedUri = selectedZipUri
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            modifier = Modifier.padding(insets),
                            owner = githubOwner,
                            repo = githubRepo,
                            token = githubToken,
                            message = connectionMessage,
                            busy = connectionBusy,
                            onOwnerChange = { githubOwner = it },
                            onRepoChange = { githubRepo = it },
                            onTokenChange = { githubToken = it },
                            onSave = { saveSettings(); connectionMessage = "সেটিংস নিরাপদে সংরক্ষণ করা হয়েছে" },
                            onTest = { testGitHubConnection() },
                            updateStatus = updateStatus,
                            updateBusy = updateBusy,
                            onCheckUpdates = { checkAppUpdates() }
                        )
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
        lifecycleScope.launch { checkAppUpdates(silent = true) }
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

    override fun onDestroy() {
        if (::updateManager.isInitialized) updateManager.release()
        super.onDestroy()
    }

    private fun saveAppPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derivePinHash(pin, salt)
        prefs.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    private fun verifyAppPin(pin: String): Boolean {
        val saltText = prefs.getString("pin_salt", null) ?: return false
        val hashText = prefs.getString("pin_hash", null) ?: return false
        return try {
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val expected = Base64.decode(hashText, Base64.NO_WRAP)
            MessageDigest.isEqual(expected, derivePinHash(pin, salt))
        } catch (_: Exception) { false }
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 160_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun loadSettings() {
        githubOwner = prefs.getString("owner", "") ?: ""
        githubRepo = prefs.getString("repo", "") ?: ""
        githubToken = prefs.getString("token", "") ?: ""
    }

    private fun saveSettings() {
        prefs.edit().putString("owner", githubOwner.trim())
            .putString("repo", githubRepo.trim())
            .putString("token", githubToken.trim()).apply()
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

    private fun testGitHubConnection() {
        if (githubOwner.isBlank() || githubRepo.isBlank() || githubToken.isBlank()) {
            connectionMessage = "প্রথমে GitHub ব্যবহারকারী, রিপোজিটরি ও টোকেন পূরণ করো"
            return
        }
        connectionBusy = true
        connectionMessage = "GitHub সংযোগ পরীক্ষা করা হচ্ছে..."
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val conn = (URL("https://api.github.com/repos/${githubOwner.trim()}/${githubRepo.trim()}").openConnection() as HttpURLConnection)
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("Authorization", "Bearer ${githubToken.trim()}")
                    conn.setRequestProperty("Accept", "application/vnd.github+json")
                    conn.connectTimeout = 12000
                    conn.readTimeout = 12000
                    val code = conn.responseCode
                    conn.disconnect()
                    when (code) {
                        200 -> "সংযোগ সফল! GitHub রিপোজিটরি পাওয়া গেছে।"
                        401 -> "টোকেন সঠিক নয় অথবা মেয়াদ শেষ হয়েছে (401)।"
                        403 -> "GitHub অনুমতি দেয়নি। টোকেনের পারমিশন পরীক্ষা করো (403)।"
                        404 -> "রিপোজিটরি পাওয়া যায়নি। মালিক ও রিপোজিটরির নাম পরীক্ষা করো (404)।"
                        else -> "GitHub উত্তর দিয়েছে: HTTP $code"
                    }
                } catch (e: Exception) {
                    "সংযোগ করা যায়নি: ${e.localizedMessage ?: "নেটওয়ার্ক সমস্যা"}"
                }
            }
            connectionMessage = result
            connectionBusy = false
        }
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
    hasPin: Boolean,
    onUnlock: () -> Unit,
    onSavePin: (String) -> Unit,
    onVerifyPin: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding().padding(26.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = PanelBlue, shape = RoundedCornerShape(24.dp)) {
            Icon(Icons.Rounded.Lock, null, tint = Accent, modifier = Modifier.padding(22.dp).size(42.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text("TATHYA STUDIO", color = Muted, fontSize = 12.sp, letterSpacing = 2.sp)
        Text(if (hasPin) "নিরাপদ প্রবেশ" else "অ্যাপের PIN তৈরি করুন", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Text(if (hasPin) "আপনার নির্ধারিত PIN দিয়ে প্রবেশ করুন" else "শুধু তুমি জানবে এমন ৪ থেকে ৮ সংখ্যার PIN দাও", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = pin, onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it; error = "" },
            modifier = Modifier.fillMaxWidth(), label = { Text(if (hasPin) "PIN" else "নতুন PIN") },
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        if (!hasPin) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirmPin, onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPin = it; error = "" },
                modifier = Modifier.fillMaxWidth(), label = { Text("PIN আবার লিখুন") },
                singleLine = true, visualTransformation = PasswordVisualTransformation()
            )
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A8A), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (hasPin) {
                    if (onVerifyPin(pin)) onUnlock() else error = "PIN সঠিক নয়। আবার চেষ্টা করো।"
                } else {
                    if (pin.length < 4) error = "কমপক্ষে ৪ সংখ্যার PIN দাও।"
                    else if (pin != confirmPin) error = "দুটি PIN মিলছে না।"
                    else onSavePin(pin)
                }
            },
            enabled = pin.length >= 4 && (hasPin || confirmPin.length >= 4),
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        ) { Text(if (hasPin) "অ্যাপ খুলুন" else "PIN সংরক্ষণ করুন") }
        Spacer(Modifier.height(14.dp))
        Text("PIN ডিভাইসের এনক্রিপ্টেড স্টোরেজে হ্যাশ আকারে সংরক্ষিত থাকে।", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = AppBg,
            surface = Panel,
            onBackground = Color(0xFFF4F6FA),
            onSurface = Color(0xFFF4F6FA)
        ),
        content = content
    )
}

@Composable
private fun ScreenFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().statusBarsPadding().background(AppBg).padding(horizontal = 20.dp, vertical = 18.dp),
        content = content
    )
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
        Text("প্রজেক্টসমূহ", fontSize = 25.sp, fontWeight = FontWeight.Bold)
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
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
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
private fun UploadScreen(modifier: Modifier, onChoose: () -> Unit, projectCount: Int, selectedUri: Uri?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf<ZipChunker.Result?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("প্রথমে একটি ZIP ফাইল নির্বাচন করো।") }
    ScreenFrame(modifier) {
        Text("প্রজেক্ট আপলোড", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Remotion ZIP ফাইল ২০ MB করে ভাগ করে আপলোডের জন্য প্রস্তুত হবে।", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(color = Accent.copy(alpha = .15f), shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Rounded.CloudUpload, null, tint = Accent, modifier = Modifier.padding(20.dp).size(36.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(selectedUri?.lastPathSegment?.substringAfterLast('/') ?: "ZIP ফাইল নির্বাচন", fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onChoose, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null)
                    Text("  ফোন থেকে ZIP বেছে নাও")
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        preparing = true
                        prepared?.let { ZipChunker.delete(it) }
                        prepared = null
                        progress = 0f
                        status = "২০ MB Chunk তৈরি হচ্ছে..."
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    ZipChunker.split(context, uri) { read, total ->
                                        if (total > 0) progress = (read.toFloat() / total).coerceIn(0f, 1f)
                                    }
                                }
                                prepared = result
                                progress = 1f
                                status = "${result.chunks.size}টি Chunk প্রস্তুত • ${"%.1f".format(result.totalBytes / 1048576.0)} MB"
                            } catch (e: Exception) {
                                status = "প্রস্তুত করা যায়নি: ${e.localizedMessage ?: "ফাইল সমস্যা"}"
                            } finally { preparing = false }
                        }
                    },
                    enabled = selectedUri != null && !preparing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    if (preparing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.FolderZip, null)
                    Text(if (preparing) "  Chunk তৈরি হচ্ছে..." else "  ২০ MB Chunk তৈরি করো")
                }
            }
        }
        if (preparing || prepared != null) {
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(status, color = if (prepared != null) Color(0xFF73D49D) else Muted, fontSize = 13.sp)
        Text("প্রজেক্ট তালিকায়: $projectCount", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        Text("এখন ZIP-কে ২০ MB অংশে ভাগ করার ব্যবস্থা যুক্ত হয়েছে। নেটওয়ার্ক আপলোড ও Render চালু করতে নিরাপদ সার্ভার গেটওয়ে সংযোগের কাজ বাকি।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    owner: String,
    repo: String,
    token: String,
    message: String,
    busy: Boolean,
    onOwnerChange: (String) -> Unit,
    onRepoChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    updateStatus: String,
    updateBusy: Boolean,
    onCheckUpdates: () -> Unit
) {
    ScreenFrame(modifier) {
        Text("সেটিংস", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("GitHub সংযোগ ও অ্যাপ কনফিগারেশন", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(13.dp)) {
            item {
                Text("GitHub রিপোজিটরি", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(owner, onOwnerChange, modifier = Modifier.fillMaxWidth(), label = { Text("ব্যবহারকারীর নাম / Owner") }, singleLine = true)
            }
            item {
                OutlinedTextField(repo, onRepoChange, modifier = Modifier.fillMaxWidth(), label = { Text("রিপোজিটরির নাম") }, singleLine = true)
            }
            item {
                OutlinedTextField(token, onTokenChange, modifier = Modifier.fillMaxWidth(), label = { Text("GitHub Personal Access Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("টোকেনটি Android Keystore-ভিত্তিক এনক্রিপ্টেড স্টোরেজে রাখা হয়। APK-এর ভেতরে রাখা হয় না।", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
            item {
                Button(onClick = onSave, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Save, null)
                    Text("  সেটিংস সংরক্ষণ")
                }
            }
            item {
                OutlinedButton(onClick = onTest, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.CloudDone, null)
                    Text("  GitHub সংযোগ পরীক্ষা")
                }
            }
            if (message.isNotBlank()) item { Text(message, color = if (message.contains("সফল")) Color(0xFF73D49D) else Muted, fontSize = 12.sp) }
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
