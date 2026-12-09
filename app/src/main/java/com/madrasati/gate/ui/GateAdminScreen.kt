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
        val steps = remember { com.madrasati.gate.biometric.FacePoseStep.values().toList() }
        val captured = remember(enrollTarget.id) { mutableStateListOf<FloatArray>() }
        var completed by remember(enrollTarget.id) { mutableStateOf(emptySet<com.madrasati.gate.biometric.FacePoseStep>()) }
        var stepIdx by remember(enrollTarget.id) { mutableIntStateOf(0) }
        var holdFrames by remember(enrollTarget.id) { mutableIntStateOf(0) }
        var liveYaw by remember { mutableFloatStateOf(0f) }
        var livePitch by remember { mutableFloatStateOf(0f) }
        var faceSeen by remember { mutableStateOf(false) }
        var hint by remember(enrollTarget.id) { mutableStateOf(steps[0].hint) }
        var saving by remember(enrollTarget.id) { mutableStateOf(false) }
        val haptic = LocalHapticFeedback.current
        val curStep = steps[stepIdx.coerceIn(0, steps.lastIndex)]
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("تسجيل بصمة الوجه (5 زوايا): ${enrollTarget.fullName}", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center)
            Text(if (saving) "جارٍ حفظ البصمة في السحابة..." else "${curStep.title} • ${curStep.hint}", fontSize = 13.5.sp, color = if (saving) Color(0xFF4ADE80) else Color(0xFF7DD3FC), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                steps.forEach { st -> Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(6.dp)).background(when { st in completed -> Color(0xFF22C55E); st == curStep -> Color(0xFF38BDF8); else -> Color(0xFF1E293B) })) }
            }
            Text(hint, fontSize = 12.sp, color = if (holdFrames > 0) Color(0xFF4ADE80) else GoldAccent, textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).border(2.5.dp, if (holdFrames > 0) Color(0xFF22C55E) else Color(0xFF38BDF8), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                if (hasCameraPerm) FaceCameraAnalyzer(true, forEnrollment = true) { res ->
                    if (saving) return@FaceCameraAnalyzer
                    faceSeen = res.faceDetected; liveYaw = res.screenYaw; livePitch = res.pitch
                    if (!res.faceDetected) { holdFrames = 0; hint = "ضع الوجه داخل الدائرة" }
                    else if (com.madrasati.gate.biometric.FaceRecognitionEngine.matchesPose(res, curStep) && res.vector != null) {
                        holdFrames += 1; hint = "ممتاز! اثبت لحظة..."
                        if (holdFrames >= 2) {
                            captured.add(res.vector); completed = completed + curStep; holdFrames = 0
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (stepIdx + 1 >= steps.size) {
                                saving = true; com.madrasati.gate.GateSoundPlayer.playSuccess()
                                onSaveFaceVectors(enrollTarget, captured.toList())
                            } else {
                                com.madrasati.gate.GateSoundPlayer.playStepTick()
                                stepIdx += 1; hint = steps[stepIdx].hint
                            }
                        }
                    } else { holdFrames = 0; hint = curStep.hint }
                } else Button(onClick = onRequestCamera) { Text("منح إذن الكاميرا") }
                FaceEnrollGuideOverlay(curStep, completed, (holdFrames / 2f).coerceIn(0f, 1f), liveYaw, livePitch, faceSeen)
            }
            OutlinedButton(onClick = onCancelEnrollFace, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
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
