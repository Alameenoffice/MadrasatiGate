package com.madrasati.gate
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.madrasati.gate.biometric.FingerprintGateManager
import com.madrasati.gate.data.*
import com.madrasati.gate.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
class MainActivity : FragmentActivity() {
    private lateinit var repo: GateCloudRepository; private lateinit var fpManager: FingerprintGateManager; private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); repo = GateCloudRepository(this); fpManager = FingerprintGateManager(this).also { it.startMonitoringUsb() }
        tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale("ar") }
        setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MaterialTheme(colorScheme = darkColorScheme(primary = EmeraldMain, secondary = GoldAccent, background = BgDark, surface = Color(0xFF13222B))) { MadrasatiGateRoot(repo, fpManager) { msg -> tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "g_${System.currentTimeMillis()}") } } } }
    }
    override fun onDestroy() { fpManager.stopMonitoringUsb(); tts?.stop(); tts?.shutdown(); super.onDestroy() }
}
private enum class GateScreen { SETUP, KIOSK, ENROLL }
@Composable
private fun MadrasatiGateRoot(repo: GateCloudRepository, fpManager: FingerprintGateManager, onSpeak: (String) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(repo.store.loadConfig()) }
    var screen by remember { mutableStateOf(if (config.schoolId.isBlank()) GateScreen.SETUP else GateScreen.KIOSK) }
    var roster by remember { mutableStateOf(repo.store.loadCachedRoster()) }
    var profiles by remember { mutableStateOf(repo.store.loadCachedProfiles()) }
    var recentEvents by remember { mutableStateOf<List<GateCheckInEvent>>(emptyList()) }
    var pendingOffline by remember { mutableIntStateOf(repo.attendanceService.pendingOfflineCount()) }
    var isSyncing by remember { mutableStateOf(false) }; var enrollTarget by remember { mutableStateOf<GatePerson?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }; var showFpPicker by remember { mutableStateOf(false) }; var bannerEvent by remember { mutableStateOf<GateCheckInEvent?>(null) }
    val cooldownMap = remember { mutableMapOf<String, Long>() }; val usbState by fpManager.usbState.collectAsState()
    var hasCameraPerm by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCameraPerm = it }
    fun triggerSync() {
        if (config.schoolId.isBlank()) return
        scope.launch {
            isSyncing = true; repo.attendanceService.flushOfflineQueue(config)
            val (r, p, sh) = repo.rosterService.syncAllFromCloud(config.schoolId); roster = r; profiles = p
            if (sh != null) { config = config.copy(shiftStart = sh.first, shiftEnd = sh.second); repo.store.saveConfig(config) }
            pendingOffline = repo.attendanceService.pendingOfflineCount(); isSyncing = false
        }
    }
    fun registerCheckIn(person: GatePerson, method: String) {
        val now = System.currentTimeMillis(); if (now - (cooldownMap[person.id] ?: 0L) < 6_000L) return
        cooldownMap[person.id] = now
        scope.launch {
            val ev = repo.attendanceService.recordGateAttendance(config, person, method)
            if (ev.statusCode !in setOf("ALREADY_IN", "ALREADY_DONE")) recentEvents = (listOf(ev) + recentEvents).take(25)
            bannerEvent = ev; pendingOffline = repo.attendanceService.pendingOfflineCount()
            onSpeak(when (ev.statusCode) {
                "CHECK_OUT" -> "وداعاً يا ${person.fullName}، تم تسجيل انصرافك بنجاح"
                "LATE" -> "أهلاً بك يا ${person.fullName}، تم تسجيل حضورك متأخراً"
                "ALREADY_IN" -> "يا ${person.fullName}، حضورك مسجّل مسبقاً. الانصراف الساعة ${config.shiftEnd}"
                "ALREADY_DONE" -> "يا ${person.fullName}، اكتمل دوامك لهذا اليوم"
                else -> "أهلاً بك يا ${person.fullName}، تم تسجيل حضورك بنجاح"
            })
        }
    }
    fun triggerDirectFingerprint() {
        val fpList = roster.filter { profiles[it.id]?.hasDeviceFingerprint == true }
        val single = fpList.singleOrNull() ?: if (fpList.isEmpty()) roster.singleOrNull() else null
        if (single != null) fpManager.authenticateBuiltIn("البصمة التلقائية", "ضع إصبعك لتسجيل الحضور أو الانصراف فوراً", { registerCheckIn(single, "بصمة الإصبع") }, { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() })
        else if (fpList.size > 1) showFpPicker = true
        else Toast.makeText(context, "فعّل بصمة الإصبع من الإدارة أولاً أو وصّل قارئ USB", Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(config.schoolId) { if (config.schoolId.isNotBlank()) triggerSync() }
    Surface(Modifier.fillMaxSize(), color = BgDark) {
        when (screen) {
            GateScreen.SETUP -> SetupSchoolScreen(config, repo) { c, r -> config = c; roster = r; screen = GateScreen.KIOSK; triggerSync() }
            GateScreen.KIOSK -> KioskGateScreen(config, roster, profiles, recentEvents, bannerEvent, usbState.vendorLabel, usbState.connected, pendingOffline, isSyncing, hasCameraPerm, { camLauncher.launch(Manifest.permission.CAMERA) }, { registerCheckIn(it, "بصمة الوجه") }, { triggerDirectFingerprint() }, { triggerSync() }, { showPinDialog = true }, { bannerEvent = null })
            GateScreen.ENROLL -> AdminEnrollmentScreen(config, roster, profiles, enrollTarget, hasCameraPerm, { camLauncher.launch(Manifest.permission.CAMERA) }, { enrollTarget = it }, { enrollTarget = null }, { p, vecs -> scope.launch { val ex = profiles[p.id]; profiles = repo.rosterService.saveBiometricProfile(config.schoolId, BiometricProfile(p.id, p.fullName, p.type, vecs, ex?.hasDeviceFingerprint ?: false, ex?.usbTemplateHex ?: "")); enrollTarget = null; Toast.makeText(context, "تم تفعيل بصمة الوجه لـ ${p.fullName}", Toast.LENGTH_SHORT).show() } }, { p -> fpManager.authenticateBuiltIn("تفعيل بصمة الإصبع", "ربط البصمة بحساب: ${p.fullName}", { scope.launch { val ex = profiles[p.id]; profiles = repo.rosterService.saveBiometricProfile(config.schoolId, BiometricProfile(p.id, p.fullName, p.type, ex?.faceVectors ?: emptyList(), true, ex?.usbTemplateHex ?: "")); Toast.makeText(context, "تم ربط بصمة الإصبع لـ ${p.fullName}", Toast.LENGTH_SHORT).show() } }, { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }) }, { st, en -> val u = config.copy(shiftStart = st.trim(), shiftEnd = en.trim()); config = u; repo.store.saveConfig(u); scope.launch(Dispatchers.IO) { val sid = repo.store.sanitizeSchoolId(u.schoolId); if (sid.isNotBlank()) repo.store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/school_shift_schedule.json", "PUT", JSONObject().put("shiftStart", u.shiftStart).put("shiftEnd", u.shiftEnd).put("updatedAt", System.currentTimeMillis()).toString()) }; Toast.makeText(context, "تم حفظ الدوام (${u.shiftStart} - ${u.shiftEnd})", Toast.LENGTH_SHORT).show() }, { screen = GateScreen.SETUP }, { screen = GateScreen.KIOSK })
        }
    }
    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { showPinDialog = false }, title = { Text("دخول إدارة البوابة", fontWeight = FontWeight.Bold) }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(pin, { pin = it; err = "" }, label = { Text("رمز PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true); if (err.isNotEmpty()) Text(err, color = Color(0xFFF87171), fontSize = 12.sp) } }, confirmButton = { Button(onClick = { if (pin.trim() == config.adminPin) { showPinDialog = false; screen = GateScreen.ENROLL } else err = "رمز PIN غير صحيح" }) { Text("دخول") } }, dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("إلغاء") } })
    }
    if (showFpPicker) {
        val fpList = remember(roster, profiles) { roster.filter { profiles[it.id]?.hasDeviceFingerprint == true } }
        AlertDialog(onDismissRequest = { showFpPicker = false }, title = { Text("اختر الاسم (عدة بصمات على حساس الهاتف)") }, text = { Column(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("للتعرّف التلقائي لعدة أشخاص بدون قائمة وصّل قارئ USB OTG", fontSize = 11.sp, color = GoldAccent); LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) { items(fpList) { p -> Card(Modifier.fillMaxWidth().clickable { showFpPicker = false; fpManager.authenticateBuiltIn("بصمة ${p.fullName}", p.roleLabel, { registerCheckIn(p, "بصمة الإصبع") }, { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }) }, colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))) { Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Fingerprint, null, tint = GoldAccent); Spacer(Modifier.width(8.dp)); Text(p.fullName, fontWeight = FontWeight.Bold) } } } } } }, confirmButton = { TextButton(onClick = { showFpPicker = false }) { Text("إغلاق") } })
    }
}
