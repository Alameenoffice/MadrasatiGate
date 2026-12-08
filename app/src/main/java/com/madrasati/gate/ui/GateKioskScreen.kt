package com.madrasati.gate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.madrasati.gate.biometric.FaceRecognitionEngine
import com.madrasati.gate.data.*
import kotlinx.coroutines.delay

@Composable
fun KioskGateScreen(
    config: GateConfig,
    roster: List<GatePerson>,
    profiles: Map<String, BiometricProfile>,
    recentEvents: List<GateCheckInEvent>,
    bannerEvent: GateCheckInEvent?,
    usbLabel: String,
    usbConnected: Boolean,
    pendingOffline: Int,
    isSyncing: Boolean,
    hasCameraPerm: Boolean,
    onRequestCamera: () -> Unit,
    onFaceMatched: (GatePerson) -> Unit,
    onOpenFingerprintTest: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenAdmin: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var liveHint by remember { mutableStateOf("قف أمام الكاميرا للتعرّف التلقائي على الوجه") }
    val rosterById = remember(roster) { roster.associateBy { it.id } }
    val enrolledFaces = remember(profiles) { profiles.values.filter { it.faceVectors.isNotEmpty() } }

    LaunchedEffect(bannerEvent?.id) {
        if (bannerEvent != null) { delay(4000L); onDismissBanner() }
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = EmeraldDark)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(config.schoolName.ifBlank { "بوابة مدرستي الذكية" }, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
                    Text("وجوه مفعّلة: ${enrolledFaces.size} / ${roster.size} • دوام: ${config.shiftStart} • أوفلاين: $pendingOffline", fontSize = 11.sp, color = Color(0xFFA7F3D0))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onSyncNow) {
                        if (isSyncing) CircularProgressIndicator(Modifier.size(20.dp), color = GoldAccent, strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Sync, "مزامنة", tint = Color.White)
                    }
                    FilledTonalButton(onClick = onOpenAdmin, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                        Icon(Icons.Filled.AdminPanelSettings, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("الإدارة", fontSize = 12.sp)
                    }
                }
            }
        }

        Box(
            Modifier.fillMaxWidth().weight(1.3f).clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF0F172A)).border(2.dp, if (bannerEvent != null) Color(0xFF22C55E) else EmeraldMain, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (hasCameraPerm) {
                FaceCameraAnalyzer(isFrontCamera = true) { vec, hint ->
                    liveHint = hint
                    if (vec != null && enrolledFaces.isNotEmpty()) {
                        FaceRecognitionEngine.findBestMatch(vec, enrolledFaces)?.let { hit ->
                            val p = rosterById[hit.profile.personId] ?: GatePerson(hit.profile.personId, hit.profile.personName, hit.profile.personType, hit.profile.personType.arabicLabel)
                            onFaceMatched(p)
                        }
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.CameraFront, null, tint = GoldAccent, modifier = Modifier.size(48.dp))
                    Text("مطلوب إذن الكاميرا لتشغيل بصمة الوجه", color = Color.White)
                    Button(onClick = onRequestCamera) { Text("منح إذن الكاميرا") }
                }
            }
            Box(Modifier.size(205.dp).border(2.5.dp, Color.White.copy(alpha = 0.65f), CircleShape))
            Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.72f)) {
                Text(if (enrolledFaces.isEmpty()) "أضف وجوه الطلاب والكادر من زر (الإدارة) للبدء" else liveHint, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
            }
            if (bannerEvent != null) {
                Card(Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF15803D))) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("أهلاً بك: ${bannerEvent.person.fullName}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                            Text("${bannerEvent.statusArabic} • ${bannerEvent.methodLabel} • ${bannerEvent.timeText}", fontSize = 12.sp, color = Color(0xFFDCFCE7))
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Card(Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF16252E))) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Usb, null, tint = if (usbConnected) Color(0xFF4ADE80) else Color(0xFF94A3B8))
                    Spacer(Modifier.width(8.dp)); Text(usbLabel, fontSize = 11.sp, color = Color(0xFFE2E8F0), maxLines = 2)
                }
            }
            Button(onClick = onOpenFingerprintTest, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black), modifier = Modifier.height(50.dp)) {
                Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(6.dp)); Text("بصمة الإصبع", fontWeight = FontWeight.Bold)
            }
        }

        Text("آخر حركات البوابة اليوم", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFCBD5E1))
        LazyColumn(Modifier.fillMaxWidth().weight(0.65f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (recentEvents.isEmpty()) item { Text("لا توجد حركات مسجّلة في هذه الجلسة بعد", fontSize = 12.sp, color = Color(0xFF64748B)) }
            items(recentEvents) { ev ->
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(ev.person.fullName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
                            Text("${ev.person.roleLabel} • ${ev.methodLabel} • ${ev.timeText}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                        Surface(shape = RoundedCornerShape(50), color = if (ev.statusCode == "LATE") Color(0xFFEA580C) else EmeraldMain) {
                            Text("${ev.statusArabic} ${if (ev.syncedToCloud) "✓" else "⏳"}", fontSize = 11.sp, color = Color.White, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
