package com.qhsmart.haidari

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private val Ink = Color(0xFF070A10)
private val Panel = Color(0xFF111925)
private val Silver = Color(0xFFD6E0EB)
private val Blue = Color(0xFF39A9FF)
private val Muted = Color(0xFF91A1B5)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(
            background = Ink, surface = Panel, primary = Blue, onPrimary = Ink,
            onBackground = Silver, onSurface = Silver
        )) { HaidariApp(::speak) } }
    }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            // Persian is a fallback locale; installed engines determine actual voice/accent.
            tts.language = Locale("fa", "IR")
            // Prefer a Persian voice whose engine name suggests female, if one is installed.
            val femaleFaVoice = tts.voices?.firstOrNull {
                it.locale.language == "fa" &&
                    listOf("female", "woman", "fem").any { token ->
                        it.name.lowercase(Locale.ROOT).contains(token)
                    }
            }
            if (femaleFaVoice != null) tts.voice = femaleFaVoice
        }
    }
    private fun speak(text: String) {
        if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "qh-${System.currentTimeMillis()}")
    }
    override fun onDestroy() {
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}

@Composable
private fun HaidariApp(speak: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { LocalStore(context) }
    val vault = remember { SecureVault() }
    val scope = rememberCoroutineScope()
    var configured by remember { mutableStateOf(store.isConfigured()) }
    var unlocked by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf(store.avatar()) }
    var page by remember { mutableStateOf("home") }
    var status by remember { mutableStateOf("آماده") }
    var transcript by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(store.history()) }
    var baseUrl by remember { mutableStateOf(store.baseUrl()) }
    var model by remember { mutableStateOf(store.model()) }
    var apiKey by remember { mutableStateOf(vault.decrypt(context.getSharedPreferences("vault_ref", 0).getString("api_key", "") ?: "") ?: "") }
    var busy by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            avatar = it.toString()
            store.saveAvatar(it.toString())
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startSpeech(context) { recognized ->
            transcript = recognized
            busy = true
            scope.launch {
                val answer = askAi(store.baseUrl(), store.model(), vault.decrypt(
                    context.getSharedPreferences("vault_ref", 0).getString("api_key", "") ?: ""
                ) ?: "", history, recognized)
                reply = answer
                status = if (answer.startsWith("خطا:")) "نیاز به تنظیم سرویس" else "پاسخ آماده است"
                speak(answer)
                val entry = "\nشما: $recognized\nدستیار: $answer\n"
                history = (history + entry).takeLast(30000)
                store.saveHistory(history)
                busy = false
            }
        } else status = "اجازهٔ میکروفون داده نشد"
    }

    if (!configured || !unlocked) {
        AuthScreen(
            firstRun = !configured,
            pin = pin, onPin = { pin = it },
            confirm = confirm, onConfirm = { confirm = it },
            error = loginError,
            onSubmit = {
                if (!configured) {
                    if (pin.length < 6) loginError = "رمز باید دست‌کم ۶ رقم باشد."
                    else if (pin != confirm) loginError = "رمزها یکسان نیستند."
                    else {
                        store.createPin(pin.toCharArray()); configured = true; unlocked = true
                        pin = ""; confirm = ""; loginError = ""
                    }
                } else {
                    if (store.verifyPin(pin.toCharArray())) { unlocked = true; loginError = "" }
                    else loginError = "رمز نادرست است."
                    pin = ""
                }
            }
        )
        return
    }

    Scaffold(containerColor = Ink, bottomBar = {
        NavigationBar(containerColor = Panel) {
            NavigationBarItem(selected = page == "home", onClick = { page = "home" },
                icon = { Icon(Icons.Default.Home, null) }, label = { Text("خانه") })
            NavigationBarItem(selected = page == "settings", onClick = { page = "settings" },
                icon = { Icon(Icons.Default.Settings, null) }, label = { Text("تنظیمات") })
            NavigationBarItem(selected = page == "history", onClick = { page = "history" },
                icon = { Icon(Icons.Default.History, null) }, label = { Text("تاریخچه") })
        }
    }) { padding ->
        when (page) {
            "settings" -> SettingsScreen(
                modifier = Modifier.padding(padding), baseUrl = baseUrl, onBaseUrl = { baseUrl = it },
                model = model, onModel = { model = it }, apiKey = apiKey, onApiKey = { apiKey = it },
                onSave = {
                    store.saveBaseUrl(baseUrl); store.saveModel(model)
                    val encrypted = if (apiKey.isNotBlank()) vault.encrypt(apiKey) else ""
                    context.getSharedPreferences("vault_ref", 0).edit().putString("api_key", encrypted).apply()
                    status = "تنظیمات ذخیره شد"
                },
                onPick = { photoPicker.launch(arrayOf("image/*")) }, avatar = avatar
            )
            "history" -> HistoryScreen(Modifier.padding(padding), history, onClear = {
                store.clearHistory(); history = ""
            })
            else -> HomeScreen(
                modifier = Modifier.padding(padding), avatar = avatar, status = status,
                transcript = transcript, reply = reply, busy = busy,
                onPick = { photoPicker.launch(arrayOf("image/*")) },
                onCall = {
                    status = "تماس آغاز شد"
                    val greeting = "سلام و عرض ادب! من دستیار هوشمند قیس حیدری هستم. خوش آمدید. آماده‌ام تا با احترام به پرسش‌های شما پاسخ بدهم. بفرمایید، چگونه می‌توانم کمک‌تان کنم؟"
                    reply = greeting; speak(greeting)
                },
                onListen = {
                    status = "در حال شنیدن"
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startSpeech(context) { recognized ->
                            transcript = recognized
                            busy = true
                            scope.launch {
                                val answer = askAi(store.baseUrl(), store.model(), vault.decrypt(
                                    context.getSharedPreferences("vault_ref", 0).getString("api_key", "") ?: ""
                                ) ?: "", history, recognized)
                                reply = answer
                                status = if (answer.startsWith("خطا:")) "نیاز به تنظیم سرویس" else "پاسخ آماده است"
                                speak(answer)
                                val entry = "\nشما: $recognized\nدستیار: $answer\n"
                                history = (history + entry).takeLast(30000)
                                store.saveHistory(history)
                                busy = false
                            }
                        }
                    } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onSpeak = { if (reply.isNotBlank()) speak(reply) }
            )
        }
    }
}

@Composable
private fun AuthScreen(
    firstRun: Boolean, pin: String, onPin: (String) -> Unit,
    confirm: String, onConfirm: (String) -> Unit, error: String, onSubmit: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Ink).padding(26.dp), verticalArrangement = Arrangement.Center) {
        BrandMark()
        Spacer(Modifier.height(28.dp))
        Text(if (firstRun) "راه‌اندازی امن QH SMART" else "خوش آمدید", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text(if (firstRun) "برای حساب محلی خود یک رمز حداقل ۶ رقمی بسازید." else "برای ورود رمز خود را وارد کنید.", color = Muted)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(pin, onPin, label = { Text("رمز شخصی") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth())
        if (firstRun) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(confirm, onConfirm, label = { Text("تکرار رمز") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth())
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF7777), modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text(if (firstRun) "ایجاد حساب و ورود" else "ورود به دستیار")
        }
        Text("شناسهٔ نمایشی: QH SMART", color = Muted, modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun BrandMark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(
            Brush.linearGradient(listOf(Color(0xFF193B5A), Color(0xFF10151F)))
        ).border(1.dp, Blue.copy(alpha = .7f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Text("QH", color = Silver, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("HAIDARI SMART AI", fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("PERSONAL VISUAL ASSISTANT", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier, avatar: String?, status: String, transcript: String, reply: String, busy: Boolean,
    onPick: () -> Unit, onCall: () -> Unit, onListen: () -> Unit, onSpeak: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "avatar")
    val pulse by transition.animateFloat(initialValue = 1f, targetValue = 1.035f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BrandMark()
            Surface(color = Color(0xFF102A22), shape = CircleShape) {
                Text("● آنلاین محلی", color = Color(0xFF75D6A5), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF172638), Color(0xFF080D15))))
            .border(1.dp, Blue.copy(alpha = .35f), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Box(Modifier.size(248.dp).scale(if (busy) pulse else 1f).clip(CircleShape)
                    .background(Color(0xFF0B1420)).border(2.dp, Blue.copy(alpha = .8f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (avatar != null) {
                        AsyncImage(model = avatar, contentDescription = "تصویر چهرهٔ دستیار",
                            modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Default.Person, null, tint = Silver, modifier = Modifier.size(120.dp))
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC07111E))))
                    )
                    if (busy) {
                        Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            color = Blue, shape = CircleShape) {
                            Text("در حال صحبت", color = Ink, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text("دستیار هوشمند قیس حیدری", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(status, color = Blue, fontSize = 13.sp)
                if (transcript.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text("شما گفتید: $transcript", color = Muted, fontSize = 12.sp)
                }
                if (reply.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(reply, color = Silver, fontSize = 13.sp, lineHeight = 21.sp)
                }
                Spacer(Modifier.height(14.dp))
                OutlinedButton(onClick = onPick, border = BorderStroke(1.dp, Blue.copy(alpha = .7f))) {
                    Icon(Icons.Default.Image, null); Spacer(Modifier.width(8.dp)); Text("انتخاب یا تغییر چهره")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onCall, modifier = Modifier.weight(1f).height(58.dp)) {
                Icon(Icons.Default.Videocam, null); Spacer(Modifier.width(6.dp)); Text("تماس")
            }
            OutlinedButton(onClick = onListen, modifier = Modifier.weight(1f).height(58.dp),
                border = BorderStroke(1.dp, Blue)) {
                Icon(Icons.Default.Mic, null); Spacer(Modifier.width(6.dp)); Text("صحبت کنید")
            }
            IconButton(onClick = onSpeak, modifier = Modifier.size(56.dp).background(Panel, CircleShape)) {
                Icon(Icons.Default.VolumeUp, "پخش پاسخ", tint = Blue)
            }
        }
        Text("نسخهٔ آزمایشی ۰٫۱٫۰ • QH VisionX", color = Muted, fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier, baseUrl: String, onBaseUrl: (String) -> Unit, model: String, onModel: (String) -> Unit,
    apiKey: String, onApiKey: (String) -> Unit, onSave: () -> Unit, onPick: () -> Unit, avatar: String?
) {
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Text("تنظیمات دستیار", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("اتصال هوش مصنوعی اختیاری است.", color = Muted)
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (avatar != null) AsyncImage(avatar, null, Modifier.size(64.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else Icon(Icons.Default.AccountCircle, null, modifier = Modifier.size(64.dp), tint = Muted)
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = onPick) { Text("تغییر عکس دستیار") }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(baseUrl, onBaseUrl, modifier = Modifier.fillMaxWidth(),
            label = { Text("نشانی پایهٔ API (HTTPS)") }, placeholder = { Text("https://your-server.example/v1") }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(model, onModel, modifier = Modifier.fillMaxWidth(), label = { Text("نام مدل") }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(apiKey, onApiKey, modifier = Modifier.fillMaxWidth(),
            label = { Text("کلید API (اختیاری)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Save, null); Text("ذخیرهٔ تنظیمات") }
        Spacer(Modifier.height(14.dp))
        Text("امنیت: از کلید آزمایشی یا کلید دارای محدودیت استفاده کنید. برای انتشار عمومی، کلید را در سرور خود نگه دارید.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun HistoryScreen(modifier: Modifier, history: String, onClear: () -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("تاریخچهٔ مکالمات", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onClear) { Text("پاک‌کردن") }
        }
        if (history.isBlank()) Text("هنوز مکالمه‌ای ثبت نشده است.", color = Muted)
        else LazyColumn { items(history.split("\n").filter { it.isNotBlank() }) { line ->
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(line, modifier = Modifier.padding(12.dp), color = Silver, fontSize = 13.sp)
            }
        } }
    }
}

private fun startSpeech(context: android.content.Context, onText: (String) -> Unit) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
        putExtra(RecognizerIntent.EXTRA_PROMPT, "لطفاً صحبت کنید")
    }
    recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) { recognizer.destroy() }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) onText(text)
            recognizer.destroy()
        }
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    recognizer.startListening(intent)
}

private suspend fun askAi(baseUrl: String, model: String, apiKey: String, history: String, prompt: String): String =
    withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || apiKey.isBlank()) {
            return@withContext "برای دریافت پاسخ هوش مصنوعی، نشانی HTTPS و کلید API را در تنظیمات وارد کنید. فعلاً می‌توانم صدای معرفی و رابط تماس را اجرا کنم."
        }
        if (!baseUrl.startsWith("https://")) return@withContext "خطا: فقط نشانی امن HTTPS پذیرفته می‌شود."
        runCatching {
            val url = URL(baseUrl.trimEnd('/') + "/chat/completions")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content",
                "شما دستیار هوشمند قیس حیدری هستید. به زبان دری افغانستان، رسمی، مؤدبانه و دقیق پاسخ دهید."))
            if (history.isNotBlank()) {
                messages.put(JSONObject().put("role", "user").put("content", "خلاصهٔ سابقهٔ مکالمه:\n" + history.takeLast(5000)))
            }
            messages.put(JSONObject().put("role", "user").put("content", prompt))
            val body = JSONObject().put("model", model).put("messages", messages).put("temperature", 0.5)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}: ${response.take(500)}")
            JSONObject(response).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
        }.getOrElse { "خطا: اتصال به سرویس هوش مصنوعی موفق نشد. ${it.message ?: "خطای نامشخص"}" }
    }
