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
    val inf = rememberInfiniteTransition(label = "ghostFace")
    val pulse by inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    val move by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mv")
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width / 2f; val cy = size.height / 2f; val r = min(size.width, size.height) * 0.36f
        val mask = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(0f, 0f, size.width, size.height)); addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
        drawPath(mask, Color(0xBD040A0D))
        val locked = holdProgress > 0f
        val guideCol = if (locked) Color(0xFF4ADE80) else Color(0xFF7DD3FC)
        drawCircle(if (locked) Color(0xFF22C55E) else Color.White.copy(0.26f), r, Offset(cx, cy), style = Stroke(if (locked) 3.5.dp.toPx() else 2.dp.toPx()))
        for (i in 0 until 60) {
            val deg = i * 6f
            val sector = when {
                deg in 225f..315f -> com.madrasati.gate.biometric.FacePoseStep.UP
                deg >= 315f || deg < 45f -> com.madrasati.gate.biometric.FacePoseStep.RIGHT
                deg in 45f..135f -> com.madrasati.gate.biometric.FacePoseStep.DOWN
                else -> com.madrasati.gate.biometric.FacePoseStep.LEFT
            }
            val done = sector in completed; val active = sector == step
            val col = when { done -> Color(0xFF22C55E); active -> guideCol.copy(0.45f + 0.55f * pulse); else -> Color.White.copy(0.18f) }
            val len = when { done -> 15.dp.toPx(); active -> (11f + 7f * holdProgress).dp.toPx(); else -> 9.dp.toPx() }
            val rad = Math.toRadians(deg.toDouble())
            val p0 = Offset(cx + (r + 5.dp.toPx()) * kotlin.math.cos(rad).toFloat(), cy + (r + 5.dp.toPx()) * kotlin.math.sin(rad).toFloat())
            val p1 = Offset(cx + (r + 5.dp.toPx() + len) * kotlin.math.cos(rad).toFloat(), cy + (r + 5.dp.toPx() + len) * kotlin.math.sin(rad).toFloat())
            drawLine(col, p0, p1, if (done || active) 3.dp.toPx() else 2.dp.toPx(), StrokeCap.Round)
        }
        val (dx, dy) = when (step) {
            com.madrasati.gate.biometric.FacePoseStep.FRONT -> 0f to 0f
            com.madrasati.gate.biometric.FacePoseStep.RIGHT -> move to 0f
            com.madrasati.gate.biometric.FacePoseStep.LEFT -> -move to 0f
            com.madrasati.gate.biometric.FacePoseStep.UP -> 0f to -move
            com.madrasati.gate.biometric.FacePoseStep.DOWN -> 0f to move
        }
        val fw = r * 0.68f; val fh = r * 0.86f
        val fx = cx + dx * r * 0.14f; val fy = cy + dy * r * 0.12f
        val ox = dx * fw * 0.25f; val oy = dy * fh * 0.17f
        val headPath = Path().apply {
            moveTo(fx, fy - fh * 0.50f)
            cubicTo(fx + fw * 0.54f, fy - fh * 0.50f, fx + fw * 0.52f, fy + fh * 0.08f, fx + fw * 0.34f, fy + fh * 0.34f)
            cubicTo(fx + fw * 0.18f, fy + fh * 0.52f, fx - fw * 0.18f, fy + fh * 0.52f, fx - fw * 0.34f, fy + fh * 0.34f)
            cubicTo(fx - fw * 0.52f, fy + fh * 0.08f, fx - fw * 0.54f, fy - fh * 0.50f, fx, fy - fh * 0.50f)
            close()
        }
        drawPath(headPath, guideCol.copy(if (locked) 0.16f else 0.09f))
        drawPath(headPath, guideCol.copy(if (locked) 0.85f else 0.52f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lScale = (1f + dx * 0.22f).coerceIn(0.62f, 1.15f)
        val rScale = (1f - dx * 0.22f).coerceIn(0.62f, 1.15f)
        val ey = fy - fh * 0.07f + oy
        val lEx = fx - fw * 0.20f + ox; val rEx = fx + fw * 0.20f + ox
        val ew = fw * 0.11f; val eh = fh * 0.045f
        val featCol = guideCol.copy(if (locked) 0.92f else 0.65f)
        drawOval(featCol, Offset(lEx - ew * lScale, ey - eh), Size(ew * 2f * lScale, eh * 2f), style = Stroke(2.dp.toPx()))
        drawOval(featCol, Offset(rEx - ew * rScale, ey - eh), Size(ew * 2f * rScale, eh * 2f), style = Stroke(2.dp.toPx()))
        drawLine(featCol.copy(0.7f), Offset(lEx - ew * lScale, ey - eh * 2.6f), Offset(lEx + ew * lScale, ey - eh * 2.9f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(featCol.copy(0.7f), Offset(rEx - ew * rScale, ey - eh * 2.9f), Offset(rEx + ew * rScale, ey - eh * 2.6f), 2.dp.toPx(), StrokeCap.Round)
        val nose = Path().apply {
            moveTo(fx + ox * 0.85f, ey + eh * 0.5f)
            quadraticBezierTo(fx + ox * 1.18f + dx * fw * 0.06f, fy + fh * 0.05f + oy, fx + ox * 1.05f, fy + fh * 0.12f + oy)
        }
        drawPath(nose, featCol, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        val mouth = Path().apply {
            val mw = fw * 0.16f; val my = fy + fh * 0.25f + oy; val mx = fx + ox * 0.95f
            moveTo(mx - mw, my)
            quadraticBezierTo(mx, my + fh * 0.07f, mx + mw, my)
        }
        drawPath(mouth, featCol, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        if (step != com.madrasati.gate.biometric.FacePoseStep.FRONT) {
            val ax = cx + (when (step) { com.madrasati.gate.biometric.FacePoseStep.RIGHT -> 1f; com.madrasati.gate.biometric.FacePoseStep.LEFT -> -1f; else -> 0f }) * (r * 0.58f + move * 10.dp.toPx())
            val ay = cy + (when (step) { com.madrasati.gate.biometric.FacePoseStep.DOWN -> 1f; com.madrasati.gate.biometric.FacePoseStep.UP -> -1f; else -> 0f }) * (r * 0.58f + move * 10.dp.toPx())
            val s = 10.dp.toPx(); val ac = Color(0xFFFBBF24).copy(0.45f + 0.55f * move)
            val arr = Path().apply {
                when (step) {
                    com.madrasati.gate.biometric.FacePoseStep.RIGHT -> { moveTo(ax - s, ay - s); lineTo(ax, ay); lineTo(ax - s, ay + s) }
                    com.madrasati.gate.biometric.FacePoseStep.LEFT -> { moveTo(ax + s, ay - s); lineTo(ax, ay); lineTo(ax + s, ay + s) }
                    com.madrasati.gate.biometric.FacePoseStep.UP -> { moveTo(ax - s, ay + s); lineTo(ax, ay); lineTo(ax + s, ay + s) }
                    com.madrasati.gate.biometric.FacePoseStep.DOWN -> { moveTo(ax - s, ay - s); lineTo(ax, ay); lineTo(ax + s, ay - s) }
                    else -> {}
                }
            }
            drawPath(arr, ac, style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
