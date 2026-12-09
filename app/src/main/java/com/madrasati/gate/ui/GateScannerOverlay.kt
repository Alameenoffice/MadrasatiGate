package com.madrasati.gate.ui
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.min

@Composable
fun GateScannerOverlay(ringColor: Color, activeScan: Boolean) {
    val inf = rememberInfiniteTransition(label = "scan")
    val angle by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(if (activeScan) 1300 else 3600, easing = LinearEasing)), label = "ang")
    val sweep by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(if (activeScan) 1200 else 2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sw")
    val pulse by inf.animateFloat(0.96f, 1.05f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pls")
    Canvas(Modifier.fillMaxSize()) {
        val r = min(size.width, size.height) * 0.34f; val cx = size.width / 2f; val cy = size.height / 2f
        val tl = Offset(cx - r, cy - r); val sz = Size(r * 2f, r * 2f)
        drawCircle(ringColor.copy(0.14f), r * pulse, Offset(cx, cy), style = Stroke(8.dp.toPx()))
        drawCircle(ringColor.copy(0.32f), r, Offset(cx, cy), style = Stroke(2.dp.toPx()))
        drawArc(ringColor, angle, 95f, false, tl, sz, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round))
        drawArc(ringColor.copy(0.55f), angle + 180f, 55f, false, tl, sz, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        val sy = cy - r * 0.72f + (r * 1.44f * sweep)
        drawLine(Brush.horizontalGradient(listOf(Color.Transparent, ringColor.copy(0.85f), Color.Transparent), cx - r * 0.8f, cx + r * 0.8f), Offset(cx - r * 0.8f, sy), Offset(cx + r * 0.8f, sy), 2.5.dp.toPx())
        val p = 20.dp.toPx(); val l = 24.dp.toPx(); val w = 3.dp.toPx(); val c = ringColor.copy(0.75f)
        listOf(Offset(p, p) to Pair(1f, 1f), Offset(size.width - p, p) to Pair(-1f, 1f), Offset(p, size.height - p) to Pair(1f, -1f), Offset(size.width - p, size.height - p) to Pair(-1f, -1f)).forEach { (o, d) ->
            drawLine(c, o, Offset(o.x + l * d.first, o.y), w, StrokeCap.Round); drawLine(c, o, Offset(o.x, o.y + l * d.second), w, StrokeCap.Round)
        }
    }
}

@Composable
fun FaceEnrollGuideOverlay(
    step: com.madrasati.gate.biometric.FacePoseStep,
    completed: Set<com.madrasati.gate.biometric.FacePoseStep>,
    holdProgress: Float,
    screenYaw: Float,
    pitch: Float,
    faceDetected: Boolean
) {
    val inf = rememberInfiniteTransition(label = "fid")
    val pulse by inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width / 2f; val cy = size.height / 2f; val r = min(size.width, size.height) * 0.36f
        val mask = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(0f, 0f, size.width, size.height)); addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
        drawPath(mask, Color(0xBD040A0D))
        val frontDone = com.madrasati.gate.biometric.FacePoseStep.FRONT in completed
        val frontActive = step == com.madrasati.gate.biometric.FacePoseStep.FRONT
        drawCircle(when { frontDone -> Color(0xFF22C55E); frontActive -> Color(0xFF38BDF8).copy(pulse); else -> Color.White.copy(0.25f) }, r, Offset(cx, cy), style = Stroke(if (frontActive) 3.5.dp.toPx() else 2.dp.toPx()))
        for (i in 0 until 60) {
            val deg = i * 6f
            val sector = when {
                deg in 225f..315f -> com.madrasati.gate.biometric.FacePoseStep.UP
                deg >= 315f || deg < 45f -> com.madrasati.gate.biometric.FacePoseStep.RIGHT
                deg in 45f..135f -> com.madrasati.gate.biometric.FacePoseStep.DOWN
                else -> com.madrasati.gate.biometric.FacePoseStep.LEFT
            }
            val done = sector in completed
            val active = sector == step
            val col = when { done -> Color(0xFF22C55E); active -> Color(0xFF38BDF8).copy(0.45f + 0.55f * pulse); else -> Color.White.copy(0.18f) }
            val len = when { done -> 15.dp.toPx(); active -> (11f + 7f * holdProgress).dp.toPx(); else -> 9.dp.toPx() }
            val rad = Math.toRadians(deg.toDouble())
            val p0 = Offset(cx + (r + 5.dp.toPx()) * kotlin.math.cos(rad).toFloat(), cy + (r + 5.dp.toPx()) * kotlin.math.sin(rad).toFloat())
            val p1 = Offset(cx + (r + 5.dp.toPx() + len) * kotlin.math.cos(rad).toFloat(), cy + (r + 5.dp.toPx() + len) * kotlin.math.sin(rad).toFloat())
            drawLine(col, p0, p1, if (done || active) 3.dp.toPx() else 2.dp.toPx(), StrokeCap.Round)
        }
        val (tx, ty) = when (step) {
            com.madrasati.gate.biometric.FacePoseStep.FRONT -> 0f to 0f
            com.madrasati.gate.biometric.FacePoseStep.RIGHT -> r * 0.65f to 0f
            com.madrasati.gate.biometric.FacePoseStep.LEFT -> -r * 0.65f to 0f
            com.madrasati.gate.biometric.FacePoseStep.UP -> 0f to -r * 0.65f
            com.madrasati.gate.biometric.FacePoseStep.DOWN -> 0f to r * 0.65f
        }
        drawCircle(Color(0xFFF59E0B).copy(0.28f * pulse), 18.dp.toPx(), Offset(cx + tx, cy + ty))
        drawCircle(Color(0xFFFBBF24), 10.dp.toPx(), Offset(cx + tx, cy + ty), style = Stroke(2.dp.toPx()))
        if (faceDetected) {
            val ux = (screenYaw / 26f).coerceIn(-1f, 1f) * r * 0.65f
            val uy = (-pitch / 24f).coerceIn(-1f, 1f) * r * 0.65f
            drawCircle(if (holdProgress > 0f) Color(0xFF22C55E) else Color(0xFF38BDF8), 7.dp.toPx(), Offset(cx + ux, cy + uy))
        }
    }
}
