package com.madrasati.gate.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

@Composable
fun ModernStatusGlyph(kind: String, size: Dp = 36.dp) {
    val bg = when (kind) { "WARN" -> listOf(Color(0xFFF59E0B), Color(0xFFD97706)); "ERROR" -> listOf(Color(0xFFEF4444), Color(0xFFB91C1C)); else -> listOf(Color(0xFF10B981), Color(0xFF047857)) }
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.34f)).background(Brush.linearGradient(bg)).border(1.dp, Color.White.copy(0.32f), RoundedCornerShape(size * 0.34f)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.24f)) {
            val w = this.size.width; val h = this.size.height; val sw = (w * 0.14f).coerceAtLeast(2.2.dp.toPx())
            when (kind) {
                "WARN" -> {
                    drawArc(Color.White.copy(0.45f), 210f, 300f, false, style = Stroke(sw * 0.85f, cap = StrokeCap.Round))
                    drawLine(Color.White, Offset(w * 0.5f, h * 0.24f), Offset(w * 0.5f, h * 0.54f), sw, StrokeCap.Round)
                    drawCircle(Color.White, sw * 0.62f, Offset(w * 0.5f, h * 0.76f))
                }
                "ERROR" -> {
                    drawLine(Color.White, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), sw, StrokeCap.Round)
                    drawLine(Color.White, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), sw, StrokeCap.Round)
                }
                else -> {
                    val p = Path().apply { moveTo(w * 0.16f, h * 0.54f); lineTo(w * 0.42f, h * 0.78f); lineTo(w * 0.86f, h * 0.26f) }
                    drawPath(p, Color.White, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

@Composable
fun ModernSyncGlyph(tint: Color, spinning: Boolean, size: Dp = 18.dp) {
    val inf = rememberInfiniteTransition(label = "syncSpin")
    val deg by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "d")
    Canvas(Modifier.size(size)) {
        rotate(if (spinning) deg else 0f) {
            val r = this.size.minDimension * 0.40f; val cx = this.size.width / 2f; val cy = this.size.height / 2f
            val sw = 2.dp.toPx(); val tl = Offset(cx - r, cy - r); val sz = Size(r * 2f, r * 2f)
            drawArc(tint, 20f, 135f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(tint.copy(0.75f), 200f, 135f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            drawCircle(tint, sw * 0.85f, Offset(cx + r * 0.94f, cy + r * 0.34f))
            drawCircle(tint.copy(0.75f), sw * 0.85f, Offset(cx - r * 0.94f, cy - r * 0.34f))
        }
    }
}

@Composable
fun ModernAdminGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height; val sw = 1.9.dp.toPx()
        listOf(0.24f to 0.34f, 0.50f to 0.70f, 0.76f to 0.42f).forEach { (yf, kf) ->
            val y = h * yf; val kx = w * kf
            drawLine(tint.copy(0.55f), Offset(w * 0.1f, y), Offset(w * 0.9f, y), sw, StrokeCap.Round)
            drawCircle(Color(0xFF0B141A), 3.2.dp.toPx(), Offset(kx, y))
            drawCircle(tint, 2.5.dp.toPx(), Offset(kx, y))
        }
    }
}

@Composable
fun NoInternetBlockingScreen(onRetry: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "netPulse")
    val pulse by inf.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071318), Color(0xFF0B141A), Color(0xFF06211B)))).padding(24.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF102028)), border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(0.45f))) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(76.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFFEF4444).copy(0.14f)).border(1.2.dp, Color(0xFFF87171).copy(pulse), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(38.dp)) {
                        val w = size.width; val h = size.height; val sw = 2.6.dp.toPx(); val c = Color(0xFFFCA5A5)
                        drawArc(c.copy(0.45f), 215f, 110f, false, Offset(w * 0.08f, h * 0.16f), Size(w * 0.84f, h * 0.84f), style = Stroke(sw, cap = StrokeCap.Round))
                        drawArc(c.copy(0.75f), 220f, 100f, false, Offset(w * 0.24f, h * 0.34f), Size(w * 0.52f, h * 0.52f), style = Stroke(sw, cap = StrokeCap.Round))
                        drawCircle(c, 3.2.dp.toPx(), Offset(w * 0.5f, h * 0.78f))
                        drawLine(Color(0xFFEF4444), Offset(w * 0.18f, h * 0.18f), Offset(w * 0.82f, h * 0.82f), 3.dp.toPx(), StrokeCap.Round)
                    }
                }
                Text("يلزم اتصال نشط بالإنترنت", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center)
                Text("تعمل «بوابة مدرستي» بالمزامنة السحابية اللحظية فقط لضمان تحديث سجل الدوام والوجوه فورياً. أعد الاتصال بالإنترنت وستفتح البوابة تلقائياً.", fontSize = 13.sp, lineHeight = 21.sp, color = Color(0xFFCBD5E1), textAlign = TextAlign.Center)
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = EmeraldMain)) {
                    Text("إعادة التحقق من الاتصال", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}
