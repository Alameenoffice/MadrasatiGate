package com.madrasati.gate.ui
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.madrasati.gate.data.*
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminEnrollmentScreen(config: GateConfig, roster: List<GatePerson>, profiles: Map<String, BiometricProfile>, enrollTarget: GatePerson?, hasCameraPerm: Boolean, onRequestCamera: () -> Unit, onStartEnrollFace: (GatePerson) -> Unit, onCancelEnrollFace: () -> Unit, onSaveFaceVectors: (GatePerson, List<FloatArray>) -> Unit, onEnrollDeviceFingerprint: (GatePerson) -> Unit, onSaveShift: (String, String) -> Unit, onChangeSchool: () -> Unit, onBackToKiosk: () -> Unit) {
    if (enrollTarget != null) {
        val captured = remember(enrollTarget.id) { mutableStateListOf<FloatArray>() }
        var hint by remember { mutableStateOf("ضع وجه ${enrollTarget.fullName} داخل الدائرة لبدء الالتقاط") }
        var mode by remember { mutableStateOf("IDLE") }
        var lastCap by remember { mutableLongStateOf(0L) }
        val haptic = LocalHapticFeedback.current
        val ringColor by animateColorAsState(when (mode) { "CAPTURED" -> Color(0xFF22C55E); "DETECTED" -> Color(0xFF38BDF8); else -> GoldAccent }, label = "enRing")
        val step = when (captured.size) { 0 -> "اللقطة 1/3: انظر مباشرةً إلى الكاميرا"; 1 -> "اللقطة 2/3: أمل رأسك قليلاً لليمين أو اليسار"; else -> "اللقطة 3/3: ثبّت وجهك لإتمام التسجيل" }
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("تسجيل بصمة الوجه: ${enrollTarget.fullName}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
            Text(step, fontSize = 13.sp, color = Color(0xFF7DD3FC), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B))) {
                Box(Modifier.fillMaxWidth((captured.size / 3f).coerceIn(0.06f, 1f)).fillMaxHeight().background(Color(0xFF22C55E)))
            }
            Text("العينات: ${captured.size}/3 • $hint", fontSize = 12.sp, color = ringColor, textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).border(3.dp, ringColor, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                if (hasCameraPerm) FaceCameraAnalyzer(true) { res ->
                    val now = System.currentTimeMillis(); if (now - lastCap < 550L) { mode = "CAPTURED"; return@FaceCameraAnalyzer }
                    if (!res.faceDetected) { mode = "IDLE"; hint = "لم يتم رصد وجه — قف أمام الكاميرا" }
                    else if (!res.isLiveAndCentered || res.vector == null) { mode = "DETECTED"; hint = "تم رصد الوجه • ${res.statusHint}" }
                    else if (captured.size < 3 && now - lastCap > 1000L) {
                        lastCap = now; mode = "CAPTURED"; captured.add(res.vector); haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        hint = "تم التقاط العينة ${captured.size} من 3 ✓"
                        if (captured.size >= 3) onSaveFaceVectors(enrollTarget, captured.toList())
                    }
                } else Button(onClick = onRequestCamera) { Text("منح إذن الكاميرا") }
                GateScannerOverlay(ringColor, mode == "DETECTED")
            }
            OutlinedButton(onClick = onCancelEnrollFace, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
        }
        return
    }
    var search by remember { mutableStateOf("") }; var filterTab by remember { mutableIntStateOf(0) }; var showShiftDlg by remember { mutableStateOf(false) }
    val filtered = remember(roster, search, filterTab) { roster.filter { p -> (filterTab == 0 || (filterTab == 1 && p.type == PersonType.STUDENT) || (filterTab == 2 && p.type == PersonType.STAFF)) && (search.isBlank() || p.fullName.contains(search, true) || p.gradeClass.contains(search, true)) } }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("إدارة الوجوه والبصمات", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TextButton(onClick = onChangeSchool) { Text("تغيير المدرسة", fontSize = 12.sp) }; Button(onClick = onBackToKiosk) { Text("البوابة") } }
        }
        val faceCnt = profiles.values.count { it.faceVectors.isNotEmpty() }
        val fpCnt = profiles.values.count { it.hasDeviceFingerprint || it.usbTemplateHex.isNotBlank() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("الوجوه المفعّلة" to "$faceCnt / ${roster.size}", "بصمة الإصبع" to "$fpCnt / ${roster.size}", "إجمالي القوائم" to "${roster.size}").forEach { (lbl, v) ->
                Card(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF4ADE80))
                        Text(lbl, fontSize = 10.sp, color = Color(0xFF94A3B8))
                    }
                }
            }
        }
        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF0E3B2E))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Schedule, null, tint = GoldAccent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("الدوام: ${config.shiftStart} إلى ${config.shiftEnd}", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = { showShiftDlg = true }) { Text("تعديل الوقت", color = GoldAccent, fontSize = 12.sp) }
            }
        }
        OutlinedTextField(search, { search = it }, label = { Text("ابحث بالاسم أو الصف...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("الكل (${roster.size})", "الطلاب", "الكادر").forEachIndexed { idx, l -> FilterChip(selected = filterTab == idx, onClick = { filterTab = idx }, label = { Text(l) }) } }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { person ->
                val prof = profiles[person.id]; val hasFace = prof?.faceVectors?.isNotEmpty() == true; val hasFp = prof?.hasDeviceFingerprint == true || prof?.usbTemplateHex?.isNotBlank() == true
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(person.fullName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                            Text("${person.roleLabel} ${person.gradeClass} ${person.sectionName}".trim(), fontSize = 11.sp, color = Color(0xFF94A3B8))
                            Text("الوجه: ${if (hasFace) "مفعّل ✓" else "غير مسجّل"} • الإصبع: ${if (hasFp) "مفعّل ✓" else "غير مسجّل"}", fontSize = 11.sp, color = if (hasFace || hasFp) Color(0xFF4ADE80) else Color(0xFFFBBF24))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalIconButton(onClick = { onStartEnrollFace(person) }) { Icon(Icons.Filled.FaceRetouchingNatural, "الوجه", tint = if (hasFace) Color(0xFF4ADE80) else Color.White) }
                            FilledTonalIconButton(onClick = { onEnrollDeviceFingerprint(person) }) { Icon(Icons.Filled.Fingerprint, "الإصبع", tint = if (hasFp) Color(0xFF4ADE80) else GoldAccent) }
                        }
                    }
                }
            }
        }
    }
    if (showShiftDlg) {
        var st by remember { mutableStateOf(config.shiftStart) }; var en by remember { mutableStateOf(config.shiftEnd) }
        AlertDialog(onDismissRequest = { showShiftDlg = false }, title = { Text("ضبط وقت الدوام اليومي") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(st, { st = it }, label = { Text("بداية الدوام (مثال 08:00)") }, singleLine = true); OutlinedTextField(en, { en = it }, label = { Text("بداية الانصراف (مثال 13:00)") }, singleLine = true) } },
            confirmButton = { Button(onClick = { showShiftDlg = false; onSaveShift(st, en) }) { Text("حفظ") } },
            dismissButton = { TextButton(onClick = { showShiftDlg = false }) { Text("إلغاء") } })
    }
}
