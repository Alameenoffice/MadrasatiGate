package com.madrasati.gate.ui
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FlipCameraAndroid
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
fun KioskGateScreen(config: GateConfig, roster: List<GatePerson>, profiles: Map<String, BiometricProfile>, recentEvents: List<GateCheckInEvent>, bannerEvent: GateCheckInEvent?, usbLabel: String, usbConnected: Boolean, pendingOffline: Int, isSyncing: Boolean, hasCameraPerm: Boolean, onRequestCamera: () -> Unit, onFaceMatched: (GatePerson) -> Unit, onOpenFingerprintTest: () -> Unit, onSyncNow: () -> Unit, onOpenAdmin: () -> Unit, onDismissBanner: () -> Unit, onAdaptProfile: (BiometricProfile) -> Unit = {}) {
  var liveHint by remember { mutableStateOf("قف أمام الكاميرا لتسجيل حضورك") }
  var ringState by remember { mutableStateOf("IDLE") }; var holdUntil by remember { mutableLongStateOf(0L) }
  var candId by remember { mutableStateOf("") }; var unknownStreak by remember { mutableIntStateOf(0) }
  var useFrontCam by remember { mutableStateOf(true) }
  var nowClock by remember { mutableStateOf("") }; val haptic = LocalHapticFeedback.current
  val rosterById = remember(roster) { roster.associateBy { it.id } }
  val todayIso = remember(nowClock) { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
  val (winState, winMsg) = remember(nowClock, config) { GateDailyLedger.resolveGateWindow(config, todayIso) }
  val gateLocked = winState == GateWindowState.HOLIDAY || winState == GateWindowState.BEFORE_SHIFT || winState == GateWindowState.AFTER_SHIFT
  val ringColor by animateColorAsState(when (ringState) { "SCAN" -> Color(0xFF38BDF8); "MATCH" -> Color(0xFF22C55E); "WARN" -> GoldAccent; "UNKNOWN" -> Color(0xFFF87171); else -> Color(0xFF34D399) }, label = "ring")
  LaunchedEffect(Unit) { val fmt = SimpleDateFormat("HH:mm:ss", Locale.US); while (true) { nowClock = fmt.format(Date()); delay(1000L) } }
  LaunchedEffect(bannerEvent?.id) {
    if (bannerEvent != null) {
      ringState = when (bannerEvent.statusCode) { "OFFLINE_ERROR", "ABSENT", "HOLIDAY_BLOCK", "OUTSIDE_SHIFT" -> "UNKNOWN"; "ALREADY_IN", "ALREADY_DONE", "LATE" -> "WARN"; else -> "MATCH" }
      holdUntil = System.currentTimeMillis() + 3000L; haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(3500L); onDismissBanner()
    }
  }
  Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071318), BgDark))).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF064E3B), Color(0xFF0D2A33)))).border(1.dp, Color(0xFF10B981).copy(0.32f), RoundedCornerShape(20.dp)).padding(12.dp)) {
      Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(config.schoolName.ifBlank { config.schoolId }, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF4ADE80)))
              Text("مزامنة سحابية لحظية", fontSize = 10.5.sp, color = Color(0xFFA7F3D0), fontWeight = FontWeight.Medium)
            }
          }
          Surface(onClick = onSyncNow, enabled = !isSyncing, shape = RoundedCornerShape(12.dp), color = Color.White.copy(0.11f), border = BorderStroke(1.dp, Color.White.copy(0.16f))) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { ModernSyncGlyph(Color(0xFFE2E8F0), isSyncing) }
          }
          Surface(onClick = onOpenAdmin, shape = RoundedCornerShape(12.dp), color = Color(0xFFF59E0B).copy(0.16f), border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(0.42f))) {
            Row(Modifier.height(38.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              ModernAdminGlyph(Color(0xFFFBBF24), 16.dp)
              Text("الإدارة", fontSize = 12.5.sp, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
          }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(0.24f)).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("دوام ${config.shiftTypeArabic} • ${config.shiftStart} - ${config.shiftEnd}", fontSize = 11.5.sp, color = Color(0xFFD1FAE5), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (nowClock.isNotBlank()) Text(nowClock, fontSize = 12.sp, color = Color(0xFFFDE68A), fontWeight = FontWeight.ExtraBold)
        }
      }
    }
    Box(Modifier.fillMaxWidth().weight(1.15f).clip(RoundedCornerShape(26.dp)).border(2.dp, ringColor.copy(0.75f), RoundedCornerShape(26.dp)).background(Color(0xFF040A0D)), contentAlignment = Alignment.Center) {
      if (gateLocked) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
          ModernStatusGlyph(if (winState == GateWindowState.HOLIDAY) "WARN" else "ERROR", 56.dp)
          Spacer(Modifier.height(14.dp))
          Text(if (winState == GateWindowState.HOLIDAY) "يوم عطلة — البوابة مغلقة" else "خارج أوقات الدوام الرسمي", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Color.White, textAlign = TextAlign.Center)
          Spacer(Modifier.height(6.dp))
          Text(winMsg, fontSize = 13.sp, color = Color(0xFFFDE68A), textAlign = TextAlign.Center, lineHeight = 20.sp)
          Spacer(Modifier.height(10.dp))
          Text("الدوام المعتمد (${config.shiftTypeArabic}): ${config.shiftStart} - ${config.shiftEnd}", fontSize = 11.5.sp, color = Color(0xFF94A3B8), textAlign = TextAlign.Center)
        }
      } else if (hasCameraPerm) FaceCameraAnalyzer(useFrontCam) { res ->
        val now = System.currentTimeMillis(); if (now < holdUntil) return@FaceCameraAnalyzer
        if (!res.faceDetected) { ringState = "IDLE"; liveHint = "قف أمام الكاميرا لتسجيل حضورك" }
        else if (!res.isLiveAndCentered || res.vector == null) { ringState = "SCAN"; liveHint = "جارٍ التحليل • ${res.statusHint}" }
        else {
          val m = FaceRecognitionEngine.findBestMatch(res.vector, profiles.values); val person = m?.let { rosterById[it.profile.personId] }
          if (person != null && m != null) {
            unknownStreak = 0
            if (m.similarity >= 0.70f || candId == person.id) { candId = ""; ringState = "MATCH"; liveHint = "مرحباً ${person.fullName}"; holdUntil = now + 2200L; FaceRecognitionEngine.adaptProfileIfNeeded(m.profile, res.vector, m.similarity)?.let(onAdaptProfile); onFaceMatched(person) }
            else { candId = person.id; ringState = "SCAN"; liveHint = "جارٍ التحقق من الهوية..." }
          } else {
            candId = ""; unknownStreak += 1
            if (unknownStreak >= 4) { unknownStreak = 0; ringState = "UNKNOWN"; com.madrasati.gate.GateSoundPlayer.playError(); liveHint = if (profiles.values.any { it.faceVectors.isNotEmpty() } && profiles.values.none { it.isNeuralV2 }) "حدّث بصمات الوجوه للجيل الجديد من الإدارة" else "وجه غير مسجّل — فعّله من الإدارة"; holdUntil = now + 2200L; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            else { ringState = "SCAN"; liveHint = "جارٍ مطابقة الملامح..." }
          }
        }
      } else Button(onClick = onRequestCamera) { Text("تفعيل الكاميرا لبصمة الوجه") }
      if (!gateLocked) GateScannerOverlay(ringColor, ringState == "SCAN")
      if (!gateLocked && hasCameraPerm) Surface(onClick = { useFrontCam = !useFrontCam; candId = ""; unknownStreak = 0 }, modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp), shape = CircleShape, color = Color.Black.copy(0.62f), border = BorderStroke(1.dp, Color.White.copy(0.28f))) { Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.FlipCameraAndroid, "تبديل الكاميرا", tint = Color.White, modifier = Modifier.size(20.dp)) } }
      if (!gateLocked && bannerEvent == null) Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), shape = RoundedCornerShape(20.dp), color = Color.Black.copy(0.62f), border = BorderStroke(1.dp, (when (winState) { GateWindowState.CHECKOUT_WINDOW -> Color(0xFF38BDF8); GateWindowState.LATE -> GoldAccent; GateWindowState.ABSENT_CUTOFF -> Color(0xFFF87171); else -> Color(0xFF34D399) }).copy(0.55f))) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Box(Modifier.size(7.dp).clip(CircleShape).background(when (winState) { GateWindowState.CHECKOUT_WINDOW -> Color(0xFF38BDF8); GateWindowState.LATE -> GoldAccent; GateWindowState.ABSENT_CUTOFF -> Color(0xFFF87171); else -> Color(0xFF4ADE80) }))
          Text(winMsg, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      androidx.compose.animation.AnimatedVisibility(bannerEvent != null, Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(), enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut() + slideOutVertically { -it / 2 }) {
        bannerEvent?.let { ev ->
          val k = when (ev.statusCode) { "OFFLINE_ERROR", "ABSENT", "HOLIDAY_BLOCK", "OUTSIDE_SHIFT" -> "ERROR"; "ALREADY_IN", "ALREADY_DONE", "LATE" -> "WARN"; else -> "SUCCESS" }
          val bg = when (k) { "ERROR" -> Color(0xFF7F1D1D); "WARN" -> Color(0xFF78350F); else -> Color(0xFF065F46) }
          val br = when (k) { "ERROR" -> Color(0xFFF87171); "WARN" -> Color(0xFFFBBF24); else -> Color(0xFF34D399) }
          Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = bg.copy(0.95f)), border = BorderStroke(1.dp, br.copy(0.65f))) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              ModernStatusGlyph(k, 38.dp)
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ev.person.fullName, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color.White)
                Text("${ev.statusArabic} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 11.5.sp, color = Color(0xFFFEF3C7))
              }
            }
          }
        }
      }
      if (!gateLocked) Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(16.dp), color = Color.Black.copy(0.76f), border = BorderStroke(1.dp, ringColor.copy(0.45f))) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (ringState == "MATCH") ModernStatusGlyph("SUCCESS", 20.dp)
          else if (ringState == "UNKNOWN") ModernStatusGlyph("ERROR", 20.dp)
          else Box(Modifier.size(8.dp).clip(CircleShape).background(ringColor))
          Text(liveHint, color = if (ringState == "UNKNOWN") Color(0xFFFCA5A5) else if (ringState == "SCAN") Color(0xFF7DD3FC) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
      }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Surface(onClick = onOpenFingerprintTest, modifier = Modifier.weight(1.1f).height(66.dp), shape = RoundedCornerShape(18.dp), color = GoldAccent) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(0.14f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Fingerprint, null, tint = Color(0xFF0F172A), modifier = Modifier.size(22.dp)) }
          Column { Text("بصمة تلقائية", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFF0F172A)); Text("اضغط للمسح الفوري", fontSize = 10.5.sp, color = Color(0xFF1E293B)) }
        }
      }
      Surface(modifier = Modifier.weight(1f).height(66.dp), shape = RoundedCornerShape(18.dp), color = Color(0xFF13222B), border = BorderStroke(1.dp, if (usbConnected) Color(0xFF4ADE80) else Color.White.copy(0.14f))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Box(Modifier.size(9.dp).clip(CircleShape).background(if (usbConnected) Color(0xFF4ADE80) else Color(0xFF64748B)))
          Text(usbLabel, fontSize = 11.sp, color = if (usbConnected) Color(0xFFD1FAE5) else Color(0xFFCBD5E1), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    Text("آخر حركات البوابة اليوم", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF94A3B8))
    if (recentEvents.isEmpty()) {
      Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
        Text("بانتظار أول عملية حضور أو انصراف اليوم...", Modifier.fillMaxWidth().padding(18.dp), color = Color(0xFF64748B), fontSize = 12.5.sp, textAlign = TextAlign.Center)
      }
    } else {
      LazyColumn(Modifier.weight(0.55f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(recentEvents, key = { it.id }) { ev ->
          Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
            Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              ModernStatusGlyph(when (ev.statusCode) { "ABSENT" -> "ERROR"; "LATE" -> "WARN"; else -> "SUCCESS" }, 32.dp)
              Column(Modifier.weight(1f)) {
                Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Color.White)
                Text("${ev.statusArabic} • ${ev.methodLabel}", fontSize = 11.sp, color = Color(0xFF94A3B8))
              }
              Text(ev.timeText, fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = Color(0xFF6EE7B7))
            }
          }
        }
      }
    }
  }
}
