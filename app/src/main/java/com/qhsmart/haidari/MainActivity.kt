package com.qhsmart.haidari

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.view.Surface
import android.view.TextureView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val Night = Color(0xFF080B12)
private val Panel = Color(0xFF121A27)
private val Silver = Color(0xFFD8E1EC)
private val Blue = Color(0xFF43B8FF)
private val Muted = Color(0xFF91A2B7)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechCallback: ((Boolean, Float) -> Unit)? = null
    private var speechText = ""
    private var rangeSeen = false
    private val handler = Handler(Looper.getMainLooper())
    private var tick: Runnable? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent { HaidariApp(onSpeak = ::speak, onStopSpeak = ::stopSpeaking, onListen = ::listen) }
    }
    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            val result = tts?.setLanguage(Locale("fa", "IR"))
            tts?.setSpeechRate(0.92f)
            // Voice gender and Afghan Dari accent depend on the installed TTS engine.
        }
    }
    private fun mouthFor(ch: Char): Float = when {
        ch.isWhitespace() -> 0.05f
        ch in "اآوؤ" -> 1f
        ch in "یيېەه" -> 0.55f
        ch in "بپم" -> 0.08f
        ch in "ف" -> 0.25f
        else -> 0.45f
    }
    private fun stopTicks() { tick?.let { handler.removeCallbacks(it) }; tick = null }
    private fun speak(text: String, callback: (Boolean, Float) -> Unit) {
        speechCallback = callback; speechText = text; rangeSeen = false; stopTicks()
        if (!ttsReady) { callback(false, 0f); return }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                runOnUiThread {
                    callback(true, 0.5f)
                    // Fallback timing (~13 chars/sec) if engine sends no range events.
                    var i = 0
                    val r = object : Runnable {
                        override fun run() {
                            if (!rangeSeen && speechText.isNotEmpty()) {
                                val ch = speechText[i % speechText.length]
                                callback(true, mouthFor(ch)); i++
                            }
                            handler.postDelayed(this, 75)
                        }
                    }
                    tick = r; handler.post(r)
                }
            }
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                rangeSeen = true
                val ch = speechText.getOrNull(start) ?: ' '
                runOnUiThread { callback(true, mouthFor(ch)) }
            }
            override fun onDone(id: String?) { runOnUiThread { stopTicks(); callback(false, 0f) } }
            @Deprecated("deprecated") override fun onError(id: String?) { runOnUiThread { stopTicks(); callback(false, 0f) } }
            override fun onError(id: String?, code: Int) { runOnUiThread { stopTicks(); callback(false, 0f) } }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "qh_reply")
    }
    private fun stopSpeaking() { tts?.stop(); stopTicks(); speechCallback?.invoke(false, 0f) }
    private fun listen(onResult: (String) -> Unit, onError: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            onError("تشخیص گفتار در این دستگاه در دسترس نیست.")
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { recognizer.destroy(); onError("شنیدن صدا موفق نشد. دوباره کوشش کنید.") }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                recognizer.destroy()
                if (text.isNotBlank()) onResult(text) else onError("گفتار تشخیص داده نشد.")
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "لطفاً صحبت کنید")
        }
        recognizer.startListening(intent)
    }
    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun HaidariApp(
    onSpeak: (String, (Boolean, Float) -> Unit) -> Unit,
    onStopSpeak: () -> Unit,
    onListen: (onResult: (String) -> Unit, onError: (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val store = remember { LocalStore(context) }
    val scope = rememberCoroutineScope()
    var unlocked by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(!store.hasPin()) }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf("") }
    var page by remember { mutableStateOf("home") }
    var avatar by remember { mutableStateOf(store.avatar()) }
    var endpoint by remember { mutableStateOf(store.endpoint()) }
    var model by remember { mutableStateOf(store.model()) }
    var apiKey by remember { mutableStateOf(store.apiKey()) }
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("سلام! من دستیار هوشمند شما هستم. برای آغاز، دکمهٔ تماس یا میکروفون را لمس کنید.") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("آماده") }
    var history by remember { mutableStateOf(store.history()) }
    var showPinChange by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var mouth by remember { mutableStateOf(0f) }
    var listening by remember { mutableStateOf(false) }
    val speakCb: (Boolean, Float) -> Unit = { sp, m -> speaking = sp; mouth = m }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            avatar = uri.toString()
            store.saveAvatar(uri.toString())
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { listening = true; onListen({ prompt = it; listening = false; status = "گفتار دریافت شد" }, { listening = false; status = it }) }
        else status = "اجازهٔ میکروفون داده نشد."
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Night, surface = Panel, primary = Blue, onPrimary = Night,
        onBackground = Silver, onSurface = Silver, secondary = Silver
    )) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            if (!unlocked) {
                LockScreen(
                    setup = setup, pin = pin, pin2 = pin2, error = pinError,
                    onPin = { pin = it }, onPin2 = { pin2 = it },
                    onSubmit = {
                        if (setup) {
                            if (pin.length < 4) pinError = "رمز باید دست‌کم ۴ رقم یا نویسه داشته باشد."
                            else if (pin != pin2) pinError = "دو رمز یکسان نیستند."
                            else { store.setPin(pin); setup = false; unlocked = true; pin = ""; pin2 = ""; pinError = "" }
                        } else {
                            if (store.verifyPin(pin)) { unlocked = true; pin = ""; pinError = "" }
                            else { pinError = "رمز نادرست است."; pin = "" }
                        }
                    }
                )
            } else {
                Column(Modifier.fillMaxSize().background(Night)) {
                    TopBar(page, onHome = { page = "home" }, onHistory = { page = "history" }, onSettings = { page = "settings" })
                    when (page) {
                        "history" -> HistoryPage(history, onClear = { history = emptyList(); store.clearHistory() })
                        "settings" -> SettingsPage(
                            endpoint, model, apiKey,
                            onEndpoint = { endpoint = it }, onModel = { model = it }, onKey = { apiKey = it },
                            onSave = {
                                store.saveEndpoint(endpoint); store.saveModel(model); store.saveApiKey(apiKey)
                                status = "تنظیمات ذخیره شد."
                            },
                            onChangePin = { showPinChange = true }
                        )
                        "call" -> CallPage(
                            avatar = avatar, answer = answer, speaking = speaking, mouth = mouth,
                            listening = listening, status = status,
                            onMic = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    listening = true
                                    onListen({ prompt = it; listening = false; status = "گفتار دریافت شد: $it" },
                                             { listening = false; status = it })
                                } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onRepeat = { onSpeak(answer, speakCb) },
                            onEnd = { onStopSpeak(); speaking = false; mouth = 0f; page = "home"; status = "تماس پایان یافت" }
                        )
                        else -> HomePage(
                            avatar = avatar, answer = answer, prompt = prompt, busy = busy, status = status,
                            onPrompt = { prompt = it },
                            onPickAvatar = { photoPicker.launch(arrayOf("image/*")) },
                            onCall = {
                                val greeting = "سلام و عرض ادب! من دستیار هوشمند قیس حیدری هستم. خوش آمدید. آماده‌ام تا با احترام به پرسش‌های شما پاسخ بدهم. بفرمایید، چگونه می‌توانم کمک‌تان کنم؟"
                                answer = greeting; page = "call"; onSpeak(greeting, speakCb); status = "در حال صحبت"
                                history = (history + "دستیار: $greeting").takeLast(100); store.saveHistory(history)
                            },
                            onMic = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    listening = true; onListen({ prompt = it; listening = false; status = "گفتار دریافت شد" }, { listening = false; status = it })
                                } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onSend = {
                                val q = prompt.trim()
                                if (q.isNotEmpty()) {
                                    busy = true; status = "در حال دریافت پاسخ..."
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { AiClient.ask(endpoint, model, apiKey, q) }
                                        }
                                        result.onSuccess {
                                            answer = it; onSpeak(it, speakCb)
                                            history = (history + "شما: $q" + "دستیار: $it").takeLast(100)
                                            store.saveHistory(history)
                                            status = "پاسخ آماده است"
                                        }.onFailure { status = it.message ?: "خطا در اتصال" }
                                        busy = false
                                    }
                                }
                            },
                            onSpeak = { onSpeak(answer, speakCb); status = "در حال پخش صدا" }
                        )
                    }
                    if (showPinChange) {
                        var oldPin by remember { mutableStateOf("") }
                        var newPin by remember { mutableStateOf("") }
                        AlertDialog(
                            onDismissRequest = { showPinChange = false },
                            title = { Text("تغییر رمز") },
                            text = {
                                Column {
                                    OutlinedTextField(oldPin, { oldPin = it }, label = { Text("رمز فعلی") }, visualTransformation = PasswordVisualTransformation())
                                    OutlinedTextField(newPin, { newPin = it }, label = { Text("رمز جدید (حداقل ۴ نویسه)") }, visualTransformation = PasswordVisualTransformation())
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    if (store.verifyPin(oldPin) && newPin.length >= 4) {
                                        store.setPin(newPin); showPinChange = false; status = "رمز تغییر کرد."
                                    } else status = "رمز فعلی یا رمز جدید معتبر نیست."
                                }) { Text("ذخیره") }
                            },
                            dismissButton = { TextButton(onClick = { showPinChange = false }) { Text("انصراف") } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LockScreen(
    setup: Boolean, pin: String, pin2: String, error: String,
    onPin: (String) -> Unit, onPin2: (String) -> Unit, onSubmit: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("QH", color = Blue, fontSize = 48.sp, fontWeight = FontWeight.Black)
        Text("HAIDARI SMART AI", color = Silver, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("نسخهٔ ۱٫۰٫۰", color = Blue, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Text(if (setup) "برای حساب محلی QH SMART رمز بسازید" else "ورود به دستیار هوشمند", color = Muted)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(pin, onPin, label = { Text(if (setup) "رمز جدید" else "رمز") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        if (setup) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pin2, onPin2, label = { Text("تکرار رمز") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF7B7B), modifier = Modifier.padding(8.dp))
        Spacer(Modifier.height(16.dp))
        Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth()) { Text(if (setup) "ساخت حساب" else "ورود") }
        Text("اطلاعات ورود در همین دستگاه ذخیره می‌شود.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun TopBar(page: String, onHome: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("QH", color = Blue, fontWeight = FontWeight.Black, fontSize = 23.sp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("HAIDARI SMART AI", color = Silver, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("دستیار بصری هوشمند", color = Muted, fontSize = 11.sp)
        }
        IconButton(onClick = onHome) { Text("⌂", color = if (page == "home") Blue else Silver, fontSize = 22.sp) }
        IconButton(onClick = onHistory) { Icon(Icons.Default.History, null, tint = if (page == "history") Blue else Silver) }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, null, tint = if (page == "settings") Blue else Silver) }
    }
}

@Composable
private fun HomePage(
    avatar: String?, answer: String, prompt: String, busy: Boolean, status: String,
    onPrompt: (String) -> Unit, onPickAvatar: () -> Unit, onCall: () -> Unit,
    onMic: () -> Unit, onSend: () -> Unit, onSpeak: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "avatar")
    val pulse by transition.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxSize().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        Text("دستیار شخصی شما", color = Silver, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("با صدا صحبت کنید؛ پاسخ را بشنوید.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.size(220.dp).scale(pulse).border(2.dp, Blue, CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF233F5A), Panel, Night)), CircleShape)
                .padding(8.dp), contentAlignment = Alignment.Center
        ) {
            if (avatar != null) {
                AsyncImage(model = avatar, contentDescription = "تصویر آواتار", modifier = Modifier.fillMaxSize().border(2.dp, Silver, CircleShape))
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("QH", color = Blue, fontSize = 52.sp, fontWeight = FontWeight.Black)
                    Text("SMART AI", color = Silver, fontSize = 13.sp)
                }
            }
        }
        Text(status, color = Blue, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onPickAvatar) {
                Icon(Icons.Default.Photo, null); Spacer(Modifier.width(6.dp)); Text("انتخاب چهره")
            }
            Button(onClick = onCall) {
                Icon(Icons.Default.Call, null); Spacer(Modifier.width(6.dp)); Text("تماس")
            }
        }
        Spacer(Modifier.height(14.dp))
        Card(Modifier.fillMaxWidth().weight(1f, fill = false), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("پاسخ دستیار", color = Blue, fontWeight = FontWeight.Bold)
                Text(answer, color = Silver, modifier = Modifier.padding(top = 8.dp))
                TextButton(onClick = onSpeak) { Text("شنیدن پاسخ") }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = prompt, onValueChange = onPrompt, modifier = Modifier.fillMaxWidth(),
            label = { Text("پرسش شما (روش جایگزین)") }, maxLines = 3
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onMic, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Mic, null); Spacer(Modifier.width(4.dp)); Text("گفتار")
            }
            Button(onClick = onSend, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Send, null); Spacer(Modifier.width(4.dp)); Text(if (busy) "منتظر..." else "ارسال")
            }
        }
        Text("در تماس تصویری، لب آواتار با صدای پاسخ حرکت مکنه؛ کمره فقط پیش‌نمایش خودت در همین گوشی است.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun HistoryPage(history: List<String>, onClear: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("تاریخچهٔ مکالمات", color = Silver, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("پاک‌کردن") }
        }
        if (history.isEmpty()) Text("هنوز مکالمه‌ای ذخیره نشده است.", color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(history.reversed()) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Text(item, color = Silver, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    endpoint: String, model: String, apiKey: String,
    onEndpoint: (String) -> Unit, onModel: (String) -> Unit, onKey: (String) -> Unit,
    onSave: () -> Unit, onChangePin: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("تنظیمات", color = Silver, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("برای اتصال هوش مصنوعی آنلاین، مشخصات ارائه‌دهندهٔ سازگار را وارد کنید.", color = Muted, fontSize = 12.sp)
        OutlinedTextField(endpoint, onEndpoint, modifier = Modifier.fillMaxWidth(), label = { Text("HTTPS API Base URL") }, singleLine = true)
        OutlinedTextField(model, onModel, modifier = Modifier.fillMaxWidth(), label = { Text("نام مدل") }, singleLine = true)
        OutlinedTextField(apiKey, onKey, modifier = Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text("ذخیرهٔ تنظیمات") }
        OutlinedButton(onClick = onChangePin, modifier = Modifier.fillMaxWidth()) { Text("تغییر رمز ورود") }
        Text("کلید API با Android Keystore رمزگذاری می‌شود؛ با این حال برای انتشار عمومی، کلید دائمی باید در سرور امن نگهداری شود.", color = Muted, fontSize = 11.sp)
        Text("کیفیت صدای دری و جنسیت صدا وابسته به موتور گفتاری نصب‌شده در گوشی است.", color = Muted, fontSize = 11.sp)
    }
}


@Composable
private fun CallPage(
    avatar: String?, answer: String, speaking: Boolean, mouth: Float,
    listening: Boolean, status: String,
    onMic: () -> Unit, onRepeat: () -> Unit, onEnd: () -> Unit
) {
    val context = LocalContext.current
    var camGranted by remember { mutableStateOf(
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camGranted = it }
    val mouthAnim by animateFloatAsState(if (speaking) mouth else 0f, tween(70), label = "mouth")
    val transition = rememberInfiniteTransition(label = "wave")
    val wave by transition.animateFloat(0f, 6.28f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "wave")
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("تماس تصویری با آواتار", color = Silver, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("در همین گوشی است؛ تماس با شخص دیگر یا سرور نیست. لب آواتار با صدای پاسخ حرکت مکنه.",
            color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().weight(1f).background(Panel, RoundedCornerShape(22.dp))
            .border(2.dp, if (speaking) Blue else Muted, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                    if (avatar != null) {
                        AsyncImage(model = avatar, contentDescription = "آواتار",
                            modifier = Modifier.fillMaxSize().border(3.dp, Blue, CircleShape))
                    } else {
                        Canvas(Modifier.fillMaxSize()) {
                            drawCircle(Color(0xFF233F5A), radius = size.minDimension / 2)
                            drawCircle(Blue, radius = size.minDimension / 2, style = Stroke(5f))
                            // eyes
                            drawCircle(Silver, 11f, Offset(size.width * 0.38f, size.height * 0.40f))
                            drawCircle(Silver, 11f, Offset(size.width * 0.62f, size.height * 0.40f))
                        }
                    }
                    // Animated mouth synced to TTS (vowel/consonant openness + timing)
                    Canvas(Modifier.size(240.dp)) {
                        val open = 6f + mouthAnim * 34f
                        drawOval(Color(0xFF7A2436),
                            topLeft = Offset(size.width * 0.40f, size.height * 0.68f - open / 2),
                            size = Size(size.width * 0.20f, open))
                        drawOval(Color(0xFFFF8FA3),
                            topLeft = Offset(size.width * 0.44f, size.height * 0.68f - open / 4),
                            size = Size(size.width * 0.12f, open / 2))
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Voice waveform
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (i in 0 until 15) {
                        val h = if (speaking || listening)
                            8 + (kotlin.math.abs(kotlin.math.sin(wave + i * 0.7f)) * (10 + mouthAnim * 26)).toInt()
                        else 8
                        Box(Modifier.width(5.dp).height(h.dp)
                            .background(if (listening) Color(0xFF4ADE80) else Blue, RoundedCornerShape(3.dp)))
                    }
                }
                Text(when { speaking -> "🗣 در حال صحبت…"; listening -> "🎧 در حال شنیدن…"; else -> status },
                    color = Blue, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            // Camera PiP (your own preview only, nothing is sent anywhere)
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(width = 92.dp, height = 124.dp)
                .background(Night, RoundedCornerShape(14.dp)).border(2.dp, Silver, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) {
                if (camGranted) CameraPreview(Modifier.fillMaxSize())
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📷", fontSize = 22.sp)
                    TextButton(onClick = { camPerm.launch(Manifest.permission.CAMERA) }) {
                        Text("کمرهٔ من", color = Blue, fontSize = 11.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(16.dp)) {
            Text(answer, color = Silver, modifier = Modifier.padding(12.dp), fontSize = 14.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onMic) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(5.dp)); Text("صحبت کو") }
            FilledTonalButton(onClick = onRepeat) { Text("🔁 دوباره بگو") }
            Button(onClick = onEnd, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))) {
                Text("📞 پایان تماس", color = Color.White)
            }
        }
    }
}

@Composable
private fun CameraPreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var device by remember { mutableStateOf<CameraDevice?>(null) }
    DisposableEffect(Unit) { onDispose { device?.close() } }
    AndroidView(factory = { ctx ->
        TextureView(ctx).apply {
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    val cm = ctx.getSystemService(android.content.Context.CAMERA_SERVICE) as CameraManager
                    val front = cm.cameraIdList.firstOrNull { id ->
                        cm.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
                    } ?: cm.cameraIdList.firstOrNull() ?: return
                    try {
                        cm.openCamera(front, object : CameraDevice.StateCallback() {
                            override fun onOpened(cam: CameraDevice) {
                                device = cam
                                st.setDefaultBufferSize(640, 480)
                                val surface = Surface(st)
                                cam.createCaptureSession(listOf(surface),
                                    object : CameraCaptureSession.StateCallback() {
                                        override fun onConfigured(session: CameraCaptureSession) {
                                            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                                            req.addTarget(surface)
                                            session.setRepeatingRequest(req.build(), null, null)
                                        }
                                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                                    }, null)
                            }
                            override fun onDisconnected(cam: CameraDevice) { cam.close() }
                            override fun onError(cam: CameraDevice, error: Int) { cam.close() }
                        }, null)
                    } catch (_: SecurityException) { }
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { device?.close(); return true }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }
    }, modifier = modifier)
}
