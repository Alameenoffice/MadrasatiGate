package com.madrasati.gate.ui
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.madrasati.gate.biometric.FaceRecognitionEngine
import com.madrasati.gate.data.*
import kotlinx.coroutines.delay
@Composable
fun KioskGateScreen(config: GateConfig, roster: List<GatePerson>, profiles: Map<String, BiometricProfile>, recentEvents: List<GateCheckInEvent>, bannerEvent: GateCheckInEvent?, usbLabel: String, usbConnected: Boolean, pendingOffline: Int, isSyncing: Boolean, hasCameraPerm: Boolean, onRequestCamera: () -> Unit, onFaceMatched: (GatePerson) -> Unit, onOpenFingerprintTest: () -> Unit, onSyncNow: () -> Unit, onOpenAdmin: () -> Unit, onDismissBanner: () -> Unit) {
    var liveHint by remember { mutableStateOf("قف أمام الكاميرا لتسجيل حضورك") }
    var ringState by remember { mutableStateOf("IDLE") }
    var holdUntil by remember { mutableLongStateOf(0L) }
    val haptic = LocalHapticFeedback.current
    val rosterById = remember(roster) { roster.associateBy { it.id } }
    val ringColor by animateColorAsState(when (ringState) { "SCAN" -> Color(0xFF38BDF8); "MATCH" -> Color(0xFF22C55E); "WARN" -> GoldAccent; "UNKNOWN" -> Color(0xFFF87171); else -> Color.White.copy(0.65f) }, label = "ring")
    LaunchedEffect(bannerEvent?.id) {
        if (bannerEvent != null) {
            ringState = if (bannerEvent.statusCode in setOf("ALREADY_IN", "ALREADY_DONE")) "WARN" else "MATCH"
            holdUntil = System.currentTimeMillis() + 3000L; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(3500L); onDismissBanner()
        }
    }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF0E3B2E))) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(config.schoolName.ifBlank { config.schoolId }, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
                    Text("وجوه: ${profiles.values.count { it.faceVectors.isNotEmpty() }}/${roster.size} • الدوام: ${config.shiftStart}-${config.shiftEnd} • أوفلاين: $pendingOffline", fontSize = 11.sp, color = Color(0xFFA7F3D0))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSyncNow, enabled = !isSyncing) { if (isSyncing) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Icon(Icons.Filled.Sync, "مزامنة", tint = Color.White) }
                    FilledTonalButton(onClick = onOpenAdmin, shape = RoundedCornerShape(12.dp)) { Icon(Icons.Filled.AdminPanelSettings, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("الإدارة", fontSize = 12.sp) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1.1f).clip(RoundedCornerShape(24.dp)).border(3.dp, ringColor, RoundedCornerShape(24.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            if (hasCameraPerm) FaceCameraAnalyzer(true) { res ->
                val now = System.currentTimeMillis(); if (now < holdUntil) return@FaceCameraAnalyzer
                if (!res.faceDetected) { ringState = "IDLE"; liveHint = "قف أمام الكاميرا لتسجيل حضورك" }
                else if (!res.isLiveAndCentered || res.vector == null) { ringState = "SCAN"; liveHint = "تم رصد وجه • ${res.statusHint}" }
                else {
                    val m = FaceRecognitionEngine.findBestMatch(res.vector, profiles.values); val person = m?.let { rosterById[it.profile.personId] }
                    if (person != null) { ringState = "MATCH"; liveHint = "مرحباً ${person.fullName} ✓"; holdUntil = now + 2200L; onFaceMatched(person) }
                    else { ringState = "UNKNOWN"; liveHint = "وجه جديد غير مسجّل — فعّله من الإدارة"; holdUntil = now + 2200L; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
            } else Button(onClick = onRequestCamera) { Text("تفعيل الكاميرا لبصمة الوجه") }
            Box(Modifier.size(215.dp).border(4.dp, ringColor, CircleShape))
            Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(14.dp), color = Color.Black.copy(0.74f)) {
                Text(liveHint, Modifier.padding(horizontal = 14.dp, vertical = 7.dp), color = if (ringState == "UNKNOWN") Color(0xFFFCA5A5) else if (ringState == "SCAN") Color(0xFF7DD3FC) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            bannerEvent?.let { ev ->
                val isWarn = ev.statusCode in setOf("ALREADY_IN", "ALREADY_DONE")
                Card(Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = if (isWarn) Color(0xFFB45309) else EmeraldMain)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isWarn) Icons.Filled.Warning else Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(10.dp))
                        Column { Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White); Text("${ev.statusArabic} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 12.sp, color = Color(0xFFFEF3C7)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Usb, null, tint = if (usbConnected) Color(0xFF4ADE80) else Color(0xFF94A3B8)); Spacer(Modifier.width(6.dp))
                    Text(usbLabel, fontSize = 11.sp, color = Color.White, maxLines = 2)
                }
            }
            Button(onClick = onOpenFingerprintTest, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black), modifier = Modifier.height(54.dp)) {
                Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(6.dp)); Text("بصمة تلقائية", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Text("آخر حركات البوابة اليوم", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF94A3B8))
        LazyColumn(Modifier.weight(0.55f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (recentEvents.isEmpty()) item { Text("لا توجد حركات مسجّلة في هذه الجلسة بعد", fontSize = 12.sp, color = Color(0xFF64748B)) }
            items(recentEvents) { ev ->
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White); Text("${ev.person.roleLabel} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 11.sp, color = Color(0xFF94A3B8)) }
                        Surface(shape = RoundedCornerShape(10.dp), color = if (ev.statusCode == "LATE") Color(0xFFB45309) else EmeraldMain) { Text(ev.statusArabic, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
