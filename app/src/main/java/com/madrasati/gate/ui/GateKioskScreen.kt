package com.madrasati.gate.ui
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.madrasati.gate.biometric.FaceRecognitionEngine
import com.madrasati.gate.data.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
@Composable
fun KioskGateScreen(config: GateConfig, roster: List<GatePerson>, profiles: Map<String, BiometricProfile>, recentEvents: List<GateCheckInEvent>, bannerEvent: GateCheckInEvent?, usbLabel: String, usbConnected: Boolean, pendingOffline: Int, isSyncing: Boolean, hasCameraPerm: Boolean, onRequestCamera: () -> Unit, onFaceMatched: (GatePerson) -> Unit, onOpenFingerprintTest: () -> Unit, onSyncNow: () -> Unit, onOpenAdmin: () -> Unit, onDismissBanner: () -> Unit) {
    var liveHint by remember { mutableStateOf("قف أمام الكاميرا لتسجيل حضورك") }
    var ringState by remember { mutableStateOf("IDLE") }
    var holdUntil by remember { mutableLongStateOf(0L) }
    var candId by remember { mutableStateOf("") }; var unknownStreak by remember { mutableIntStateOf(0) }
    var nowClock by remember { mutableStateOf("") }
    val haptic = LocalHapticFeedback.current
    val rosterById = remember(roster) { roster.associateBy { it.id } }
    val checkoutOpen = remember(nowClock, config) { GateDailyLedger.isCheckoutOpen(config) }
    val ringColor by animateColorAsState(when (ringState) { "SCAN" -> Color(0xFF38BDF8); "MATCH" -> Color(0xFF22C55E); "WARN" -> GoldAccent; "UNKNOWN" -> Color(0xFFF87171); else -> Color(0xFF34D399) }, label = "ring")
    LaunchedEffect(Unit) { val fmt = SimpleDateFormat("HH:mm:ss", Locale.US); while (true) { nowClock = fmt.format(Date()); delay(1000L) } }
    LaunchedEffect(bannerEvent?.id) {
        if (bannerEvent != null) {
            ringState = if (bannerEvent.statusCode in setOf("ALREADY_IN", "ALREADY_DONE")) "WARN" else "MATCH"
            holdUntil = System.currentTimeMillis() + 3000L; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(3500L); onDismissBanner()
        }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071318), BgDark))).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF064E3B), Color(0xFF0F2933)))).border(1.dp, Color(0xFF10B981).copy(0.3f), RoundedCornerShape(20.dp)).padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(config.schoolName.ifBlank { config.schoolId }, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (pendingOffline == 0) Color(0xFF4ADE80) else GoldAccent))
                        Text("دوام ${config.shiftTypeArabic} • ${config.shiftStart} - ${config.shiftEnd}", fontSize = 11.sp, color = Color(0xFFA7F3D0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (nowClock.isNotBlank()) Surface(shape = RoundedCornerShape(6.dp), color = Color.Black.copy(0.28f)) { Text(nowClock, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                        if (pendingOffline > 0) Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFB45309)) { Text("أوفلاين $pendingOffline", Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp, color = Color.White) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSyncNow, enabled = !isSyncing, modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(0.1f))) {
                        if (isSyncing) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Icon(Icons.Filled.Sync, "مزامنة", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Surface(onClick = onOpenAdmin, shape = RoundedCornerShape(12.dp), color = Color.White.copy(0.14f), border = BorderStroke(1.dp, Color.White.copy(0.18f))) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.AdminPanelSettings, null, tint = GoldAccent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("الإدارة", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1.15f).clip(RoundedCornerShape(26.dp)).border(2.dp, ringColor.copy(0.75f), RoundedCornerShape(26.dp)).background(Color(0xFF040A0D)), contentAlignment = Alignment.Center) {
            if (hasCameraPerm) FaceCameraAnalyzer(true) { res ->
                val now = System.currentTimeMillis(); if (now < holdUntil) return@FaceCameraAnalyzer
                if (!res.faceDetected) { ringState = "IDLE"; liveHint = "قف أمام الكاميرا لتسجيل حضورك" }
                else if (!res.isLiveAndCentered || res.vector == null) { ringState = "SCAN"; liveHint = "جارٍ التحليل • ${res.statusHint}" }
                else {
                    val m = FaceRecognitionEngine.findBestMatch(res.vector, profiles.values); val person = m?.let { rosterById[it.profile.personId] }
                    if (person != null && m != null) {
                        unknownStreak = 0
                        if (m.similarity >= 0.68f || candId == person.id) { candId = ""; ringState = "MATCH"; liveHint = "مرحباً ${person.fullName} ✓"; holdUntil = now + 2200L; onFaceMatched(person) }
                        else { candId = person.id; ringState = "SCAN"; liveHint = "جارٍ التحقق من الهوية..." }
                    } else {
                        candId = ""; unknownStreak += 1
                        if (unknownStreak >= 3) { unknownStreak = 0; ringState = "UNKNOWN"; com.madrasati.gate.GateSoundPlayer.playError(); liveHint = "وجه غير مسجّل — فعّله من الإدارة"; holdUntil = now + 2200L; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        else { ringState = "SCAN"; liveHint = "جارٍ مطابقة الملامح..." }
                    }
                }
            } else Button(onClick = onRequestCamera) { Text("تفعيل الكاميرا لبصمة الوجه") }
            GateScannerOverlay(ringColor, ringState == "SCAN")
            if (bannerEvent == null) Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), shape = RoundedCornerShape(20.dp), color = Color.Black.copy(0.6f), border = BorderStroke(1.dp, (if (checkoutOpen) Color(0xFF38BDF8) else Color(0xFF34D399)).copy(0.5f))) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (checkoutOpen) Color(0xFF38BDF8) else Color(0xFF4ADE80))); Spacer(Modifier.width(6.dp))
                    Text(if (checkoutOpen) "بوابة الانصراف مفتوحة" else "بوابة الحضور الذكية • التعرّف التلقائي", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            androidx.compose.animation.AnimatedVisibility(bannerEvent != null, Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(), enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut() + slideOutVertically { -it / 2 }) {
                bannerEvent?.let { ev ->
                    val isWarn = ev.statusCode in setOf("ALREADY_IN", "ALREADY_DONE")
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = if (isWarn) Color(0xFFB45309) else EmeraldMain)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (isWarn) Icons.Filled.Warning else Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(10.dp))
                            Column { Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White); Text("${ev.statusArabic} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 12.sp, color = Color(0xFFFEF3C7)) }
                        }
                    }
                }
            }
            Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(16.dp), color = Color.Black.copy(0.75f), border = BorderStroke(1.dp, ringColor.copy(0.45f))) {
                Text(liveHint, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = if (ringState == "UNKNOWN") Color(0xFFFCA5A5) else if (ringState == "SCAN") Color(0xFF7DD3FC) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1.05f).height(58.dp).clip(RoundedCornerShape(16.dp)).background(Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFD97706)))).clickable { onOpenFingerprintTest() }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(Icons.Filled.Fingerprint, null, tint = Color.Black, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(8.dp))
                    Column { Text("بصمة تلقائية", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color.Black); Text("اضغط للمسح الفوري", fontSize = 10.sp, color = Color.Black.copy(0.75f)) }
                }
            }
            Surface(Modifier.weight(0.95f).height(58.dp), shape = RoundedCornerShape(16.dp), color = Color(0xFF102029), border = BorderStroke(1.dp, (if (usbConnected) Color(0xFF22C55E) else Color.White).copy(0.15f))) {
                Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (usbConnected) Color(0xFF4ADE80) else Color(0xFF475569))); Spacer(Modifier.width(8.dp))
                    Text(usbLabel, fontSize = 11.sp, color = Color(0xFFCBD5E1), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("آخر حركات البوابة اليوم", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFCBD5E1))
            if (recentEvents.isNotEmpty()) Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF132A33)) { Text("${recentEvents.size} حركة", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp, color = Color(0xFF34D399)) }
        }
        LazyColumn(Modifier.weight(0.55f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (recentEvents.isEmpty()) item { Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Color(0xFF101E26)) { Text("بانتظار أول عملية حضور أو انصراف اليوم...", Modifier.padding(14.dp), fontSize = 12.sp, color = Color(0xFF64748B), textAlign = TextAlign.Center) } }
            items(recentEvents) { ev ->
                val badgeBg = when (ev.statusCode) { "CHECK_OUT" -> Color(0xFF0369A1); "LATE" -> Color(0xFFB45309); else -> EmeraldMain }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Color(0xFF102029), border = BorderStroke(1.dp, Color.White.copy(0.06f))) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(badgeBg.copy(0.22f)), contentAlignment = Alignment.Center) { Text(ev.person.fullName.take(1).ifBlank { "م" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                            Spacer(Modifier.width(10.dp))
                            Column { Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${ev.person.roleLabel} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 11.sp, color = Color(0xFF94A3B8)) }
                        }
                        Surface(shape = RoundedCornerShape(10.dp), color = badgeBg) { Text(ev.statusArabic, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
