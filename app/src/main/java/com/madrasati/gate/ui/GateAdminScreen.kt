package com.madrasati.gate.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.madrasati.gate.data.BiometricProfile
import com.madrasati.gate.data.GatePerson
import com.madrasati.gate.data.PersonType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminEnrollmentScreen(
    roster: List<GatePerson>,
    profiles: Map<String, BiometricProfile>,
    enrollTarget: GatePerson?,
    hasCameraPerm: Boolean,
    onRequestCamera: () -> Unit,
    onStartEnrollFace: (GatePerson) -> Unit,
    onCancelEnrollFace: () -> Unit,
    onSaveFaceVectors: (GatePerson, List<FloatArray>) -> Unit,
    onEnrollDeviceFingerprint: (GatePerson) -> Unit,
    onChangeSchool: () -> Unit,
    onBackToKiosk: () -> Unit
) {
    if (enrollTarget != null) {
        val captured = remember(enrollTarget.id) { mutableStateListOf<FloatArray>() }
        var hint by remember { mutableStateOf("ثبّت وجه ${enrollTarget.fullName} داخل الدائرة لالتقاط 3 عينات") }
        var lastCap by remember { mutableLongStateOf(0L) }
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("تسجيل بصمة الوجه: ${enrollTarget.fullName}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
            Text("العينات الملتقطة: ${captured.size} / 3 • $hint", fontSize = 13.sp, color = GoldAccent, textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).border(2.dp, GoldAccent, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                if (hasCameraPerm) {
                    FaceCameraAnalyzer(isFrontCamera = true) { vec, h ->
                        hint = h
                        val now = System.currentTimeMillis()
                        if (vec != null && captured.size < 3 && now - lastCap > 900L) {
                            lastCap = now; captured.add(vec)
                            if (captured.size >= 3) onSaveFaceVectors(enrollTarget, captured.toList())
                        }
                    }
                } else Button(onClick = onRequestCamera) { Text("منح إذن الكاميرا") }
                Box(Modifier.size(215.dp).border(3.dp, GoldAccent, CircleShape))
            }
            OutlinedButton(onClick = onCancelEnrollFace, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
        }
        return
    }

    var search by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) }
    val filtered = remember(roster, search, filterTab) {
        roster.filter { p ->
            (filterTab == 0 || (filterTab == 1 && p.type == PersonType.STUDENT) || (filterTab == 2 && p.type == PersonType.STAFF)) &&
                (search.isBlank() || p.fullName.contains(search, true) || p.gradeClass.contains(search, true))
        }
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("تسجيل وربط الوجوه والبصمات", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onChangeSchool) { Text("تغيير المدرسة", fontSize = 12.sp) }
                Button(onClick = onBackToKiosk) { Text("شاشة البوابة") }
            }
        }
        OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("ابحث بالاسم أو الصف...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("الكل (${roster.size})", "الطلاب", "الكادر").forEachIndexed { idx, label ->
                FilterChip(selected = filterTab == idx, onClick = { filterTab = idx }, label = { Text(label) })
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { person ->
                val prof = profiles[person.id]
                val hasFace = prof?.faceVectors?.isNotEmpty() == true
                val hasFp = prof?.hasDeviceFingerprint == true || prof?.usbTemplateHex?.isNotBlank() == true
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF13222B))) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(person.fullName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                            Text("${person.roleLabel} ${person.gradeClass} ${person.sectionName}".trim(), fontSize = 11.sp, color = Color(0xFF94A3B8))
                            Text("الوجه: ${if (hasFace) "مفعّل ✓" else "غير مسجّل"} • الإصبع: ${if (hasFp) "مفعّل ✓" else "غير مسجّل"}", fontSize = 11.sp, color = if (hasFace || hasFp) Color(0xFF4ADE80) else Color(0xFFFBBF24))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalIconButton(onClick = { onStartEnrollFace(person) }) {
                                Icon(Icons.Filled.FaceRetouchingNatural, "تسجيل الوجه", tint = if (hasFace) Color(0xFF4ADE80) else Color.White)
                            }
                            FilledTonalIconButton(onClick = { onEnrollDeviceFingerprint(person) }) {
                                Icon(Icons.Filled.Fingerprint, "تسجيل الإصبع", tint = if (hasFp) Color(0xFF4ADE80) else GoldAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}
