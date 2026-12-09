package com.madrasati.gate.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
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
            ringState = when (bannerEvent.statusCode) { "OFFLINE_ERROR" -> "UNKNOWN"; "ALREADY_IN", "ALREADY_DONE" -> "WARN"; else -> "MATCH" }
            holdUntil = System.currentTimeMillis() + 3000L; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(3500L); onDismissBanner()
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
