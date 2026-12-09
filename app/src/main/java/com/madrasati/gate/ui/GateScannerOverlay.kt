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
