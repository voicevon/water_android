package com.water.von.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import com.water.von.data.ThermalChannelPoint
import com.water.von.data.ThermalCyclePoint
import com.water.von.data.ThermalState
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 周期特征三联对齐图表（共享同一脉冲周期横轴 #1..#N，支持点击/拖动竖向准星查历史）：
 *  - 上图 (38%)：关键温度曲线 T0(灰) / T_start(红) / T_mid(橙) / T_end(青) (℃)
 *  - 中图 (31%)：冷却温降曲线 ΔT1(青绿) / ΔT2(紫) (℃)
 *  - 下图 (31%)：冷却衰减比 cool_ratio(金黄) (%) + 有液/空管迟滞阈值虚线 + 状态底色
 */
@Composable
fun ThermalCycleTripleChart(
    cycles: List<ThermalCyclePoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (cycles.isEmpty()) return

    // 1. 计算上图温度纵轴范围
    var rawTMin = Float.MAX_VALUE
    var rawTMax = -Float.MAX_VALUE
    for (c in cycles) {
        for (t in listOf(c.t0, c.tStart, c.tMid, c.tEnd)) {
            if (t != null) {
                rawTMin = min(rawTMin, t)
                rawTMax = max(rawTMax, t)
            }
        }
    }
    if (rawTMin == Float.MAX_VALUE) {
        rawTMin = 20f; rawTMax = 35f
    }
    val tPad = ((rawTMax - rawTMin) * 0.15f).coerceAtLeast(1.0f)
    val tMin = rawTMin - tPad
    val tMax = rawTMax + tPad
    val tRange = (tMax - tMin).coerceAtLeast(1f)

    // 2. 计算中图温降纵轴范围
    var rawDMax = 1.0f
    for (c in cycles) {
        rawDMax = max(rawDMax, max(c.dropMid, c.dropEnd))
    }
    val dMin = 0f
    val dMax = rawDMax * 1.15f
    val dRange = (dMax - dMin).coerceAtLeast(1f)

    val refCycle = selectedIndex?.let { cycles.getOrNull(it) } ?: cycles.last()
    val ratioLiquidPct = refCycle.ratioLiquid * 100f
    val ratioEmptyPct = refCycle.ratioEmpty * 100f

    val labelPaint = remember {
        Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = 22f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.RIGHT
        }
    }
    val xAxisPaint = remember {
        Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = 21f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
    }
    val titlePaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    val padLeft = 104f
    val padRight = 22f

    fun xToIndex(x: Float): Int {
        val n = cycles.size
        if (n <= 1) return 0
        val chartW = (canvasWidthPx - padLeft - padRight).coerceAtLeast(1f)
        val frac = ((x - padLeft) / chartW).coerceIn(0f, 1f)
        return (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(cycles.size) {
                detectTapGestures { offset ->
                    onSelectIndex(xToIndex(offset.x))
                }
            }
            .pointerInput(cycles.size) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSelectIndex(xToIndex(change.position.x))
                }
            }
    ) {
        canvasWidthPx = size.width
        val width = size.width
        val height = size.height
        val padTop = 28f
        val padBottom = 30f
        val gap = 36f

        val usableH = (height - padTop - padBottom - gap * 2f).coerceAtLeast(180f)
        val topH = usableH * 0.38f
        val midTop = padTop + topH + gap
        val midH = usableH * 0.31f
        val botTop = midTop + midH + gap
        val botH = usableH * 0.31f
        val chartW = (width - padLeft - padRight).coerceAtLeast(1f)

        val n = cycles.size
        fun xOf(idx: Int): Float =
            if (n <= 1) padLeft + chartW / 2f else padLeft + idx * (chartW / (n - 1))

        // ── 上图：关键温度 T0 / T_start / T_mid / T_end (℃) ──────────
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawText(
                "温度(℃)  T0灰 · T_start红 · T_mid橙 · T_end青",
                padLeft, padTop - 7f, titlePaint
            )
            for (i in 0..3) {
                val frac = i / 3f
                val y = padTop + topH - frac * topH
                val v = tMin + frac * tRange
                drawLine(Color(0xFF2E3440), Offset(padLeft, y), Offset(width - padRight, y), strokeWidth = 1f)
                canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f", v), padLeft - 10f, y + 7f, labelPaint)
            }
        }

        drawSeries(n, ::xOf, { cycles[it].t0 }, tMin, tRange, padTop, topH, Color(0xFF94A3B8), 2.5f)
        drawSeries(n, ::xOf, { cycles[it].tStart }, tMin, tRange, padTop, topH, Color(0xFFF87171), 3.2f)
        drawSeries(n, ::xOf, { cycles[it].tMid }, tMin, tRange, padTop, topH, Color(0xFFFB923C), 3.0f)
        drawSeries(n, ::xOf, { cycles[it].tEnd }, tMin, tRange, padTop, topH, Color(0xFF38BDF8), 3.0f)

        // ── 中图：冷却温降 ΔT1 / ΔT2 (℃) ─────────────────────────────
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawText(
                "温降(℃)  ΔT1(前段)绿 · ΔT2(总段)紫",
                padLeft, midTop - 7f, titlePaint
            )
            for (i in 0..2) {
                val frac = i / 2f
                val y = midTop + midH - frac * midH
                val v = dMin + frac * dRange
                drawLine(Color(0xFF2E3440), Offset(padLeft, y), Offset(width - padRight, y), strokeWidth = 1f)
                canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f", v), padLeft - 10f, y + 7f, labelPaint)
            }
        }

        drawSeries(n, ::xOf, { cycles[it].dropMid }, dMin, dRange, midTop, midH, Color(0xFF2DD4BF), 3.2f)
        drawSeries(n, ::xOf, { cycles[it].dropEnd }, dMin, dRange, midTop, midH, Color(0xFFC084FC), 3.2f)

        // ── 下图：冷却衰减比 (%) + 迟滞阈值虚线 + 状态底条 ────────────
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawText(
                String.format(Locale.US, "衰减比(%%) = ΔT1/ΔT2   有液>%.0f%% / 空管<%.0f%%", ratioLiquidPct, ratioEmptyPct),
                padLeft, botTop - 7f, titlePaint
            )
            for (pct in listOf(0f, 50f, 100f)) {
                val y = botTop + botH - (pct / 100f) * botH
                drawLine(Color(0xFF2E3440), Offset(padLeft, y), Offset(width - padRight, y), strokeWidth = 1f)
                canvas.nativeCanvas.drawText(String.format(Locale.US, "%.0f%%", pct), padLeft - 10f, y + 7f, labelPaint)
            }
        }

        // 状态底条
        val barW = if (n > 1) (chartW / (n - 1)).coerceAtLeast(3f) else 16f
        for (i in 0 until n) {
            val barColor = when (cycles[i].state) {
                ThermalState.LIQUID -> Color(0x3322C55E)
                ThermalState.FAULT -> Color(0x44EF4444)
                else -> null
            }
            if (barColor != null) {
                val cx = xOf(i)
                drawRect(barColor, Offset((cx - barW / 2f).coerceAtLeast(padLeft), botTop), Size(barW, botH))
            }
        }

        // 迟滞阈值虚线
        val yLiq = botTop + botH - (ratioLiquidPct.coerceIn(0f, 100f) / 100f) * botH
        val yEmp = botTop + botH - (ratioEmptyPct.coerceIn(0f, 100f) / 100f) * botH
        drawLine(Color(0xFF22C55E), Offset(padLeft, yLiq), Offset(width - padRight, yLiq), strokeWidth = 2f, pathEffect = dashEffect)
        drawLine(Color(0xFF94A3B8), Offset(padLeft, yEmp), Offset(width - padRight, yEmp), strokeWidth = 2f, pathEffect = dashEffect)

        drawSeries(
            n, ::xOf,
            { cycles[it].coolRatio?.let { r -> (r * 100f).coerceIn(0f, 100f) } },
            0f, 100f, botTop, botH, Color(0xFFFACC15), 3.5f
        )

        // X 轴周期编号刻度
        drawIntoCanvas { canvas ->
            val yLbl = botTop + botH + 22f
            if (n == 1) {
                canvas.nativeCanvas.drawText("#1", xOf(0), yLbl, xAxisPaint)
            } else {
                val indices = listOf(0, n / 2, n - 1).distinct()
                for (idx in indices) {
                    canvas.nativeCanvas.drawText("#${idx + 1}", xOf(idx), yLbl, xAxisPaint)
                }
            }
        }

        // ── 竖向准星线与三联图高亮圆点 ──────────────────────────────
        val activeIdx = selectedIndex?.coerceIn(0, n - 1)
        if (activeIdx != null) {
            val cx = xOf(activeIdx)
            val sel = cycles[activeIdx]
            drawLine(
                color = Color(0xCCFFFFFF),
                start = Offset(cx, padTop),
                end = Offset(cx, botTop + botH),
                strokeWidth = 2f,
                pathEffect = dashEffect
            )

            fun dot(v: Float?, minV: Float, rangeV: Float, pTop: Float, pH: Float, color: Color) {
                if (v == null) return
                val y = pTop + pH - ((v - minV) / rangeV * pH)
                drawCircle(Color.White, radius = 6.5f, center = Offset(cx, y))
                drawCircle(color, radius = 4.5f, center = Offset(cx, y))
            }

            dot(sel.t0, tMin, tRange, padTop, topH, Color(0xFF94A3B8))
            dot(sel.tStart, tMin, tRange, padTop, topH, Color(0xFFF87171))
            dot(sel.tMid, tMin, tRange, padTop, topH, Color(0xFFFB923C))
            dot(sel.tEnd, tMin, tRange, padTop, topH, Color(0xFF38BDF8))
            dot(sel.dropMid, dMin, dRange, midTop, midH, Color(0xFF2DD4BF))
            dot(sel.dropEnd, dMin, dRange, midTop, midH, Color(0xFFC084FC))
            dot(sel.coolRatio?.let { (it * 100f).coerceIn(0f, 100f) }, 0f, 100f, botTop, botH, Color(0xFFFACC15))
        }
    }
}

private fun DrawScope.drawSeries(
    n: Int,
    xOf: (Int) -> Float,
    valueAt: (Int) -> Float?,
    minVal: Float,
    rangeVal: Float,
    panelTop: Float,
    panelH: Float,
    color: Color,
    strokeWidth: Float
) {
    if (n == 1) {
        val v = valueAt(0) ?: return
        val y = panelTop + panelH - ((v - minVal) / rangeVal * panelH)
        drawCircle(color = color, radius = 5f, center = Offset(xOf(0), y))
        return
    }
    val path = Path()
    var inSeg = false
    for (i in 0 until n) {
        val v = valueAt(i)
        if (v != null) {
            val x = xOf(i)
            val y = panelTop + panelH - ((v - minVal) / rangeVal * panelH)
            if (!inSeg) {
                path.moveTo(x, y)
                inSeg = true
            } else {
                path.lineTo(x, y)
            }
        } else {
            inSeg = false
        }
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth))
}

/**
 * BLE 1Hz 实时双联波形图（仅依赖 0xFFFF 主广播数据）：
 *  - 上图 (52%)：1Hz 实时温度曲线 (青色，加热脉冲点以橙红高亮)
 *  - 下图 (48%)：冷却衰减比 cool_ratio (%) + 有液/空管迟滞阈值虚线 + 状态底色
 */
@Composable
fun BleLiveDualChart(
    points: List<ThermalChannelPoint>,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return

    var rawTMin = Float.MAX_VALUE
    var rawTMax = -Float.MAX_VALUE
    for (p in points) {
        val t = p.tempC
        if (t != null) {
            rawTMin = min(rawTMin, t)
            rawTMax = max(rawTMax, t)
        }
    }
    if (rawTMin == Float.MAX_VALUE) {
        rawTMin = 20f; rawTMax = 35f
    }
    val tPad = ((rawTMax - rawTMin) * 0.15f).coerceAtLeast(1.0f)
    val tMin = rawTMin - tPad
    val tMax = rawTMax + tPad
    val tRange = (tMax - tMin).coerceAtLeast(1f)

    val refPt = points.last()
    val ratioLiquidPct = refPt.ratioLiquid * 100f
    val ratioEmptyPct = refPt.ratioEmpty * 100f

    val labelPaint = remember {
        Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = 22f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.RIGHT
        }
    }
    val xAxisPaint = remember {
        Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = 21f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
    }
    val titlePaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    val padLeft = 104f
    val padRight = 22f

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val padTop = 30f
        val padBottom = 34f
        val panelGap = 32f
        val usableH = (height - padTop - padBottom - panelGap).coerceAtLeast(60f)
        val topH = usableH * 0.52f
        val botH = usableH * 0.48f
        val botTop = padTop + topH + panelGap

        val chartW = (width - padLeft - padRight).coerceAtLeast(1f)
        val n = points.size
        fun xOf(i: Int): Float = if (n <= 1) padLeft + chartW / 2f else padLeft + chartW * (i.toFloat() / (n - 1))

        val gridColor = Color(0xFF334155)

        // ── 上图：1Hz 实时温度 ────────────────────────────────────
        for (i in 0..2) {
            val frac = i / 2f
            val y = padTop + topH * frac
            drawLine(gridColor, Offset(padLeft, y), Offset(width - padRight, y), strokeWidth = 1f)
            val v = tMax - (tRange * frac)
            drawIntoCanvas {
                it.nativeCanvas.drawText(String.format(Locale.US, "%.1f℃", v), padLeft - 8f, y + 7f, labelPaint)
            }
        }
        drawIntoCanvas {
            it.nativeCanvas.drawText("1Hz 实时温度 (🔥 橙红=加热中)", padLeft, padTop - 8f, titlePaint)
        }

        // 加热状态浅色背景条
        val stepW = if (n <= 1) chartW else chartW / (n - 1)
        for (i in 0 until n) {
            if (points[i].heating) {
                val x0 = (xOf(i) - stepW / 2f).coerceAtLeast(padLeft)
                val x1 = (xOf(i) + stepW / 2f).coerceAtMost(width - padRight)
                drawRect(
                    color = Color(0x28F97316),
                    topLeft = Offset(x0, padTop),
                    size = Size((x1 - x0).coerceAtLeast(1f), topH)
                )
            }
        }

        drawSeries(n, ::xOf, { points[it].tempC }, tMin, tRange, padTop, topH, Color(0xFF38BDF8), 3f)
        for (i in 0 until n) {
            val pt = points[i]
            val t = pt.tempC
            if (pt.heating && t != null) {
                val y = padTop + topH - ((t - tMin) / tRange * topH)
                drawCircle(Color(0xFFF97316), radius = 4f, center = Offset(xOf(i), y))
            }
        }

        // ── 下图：冷却衰减比 & 状态底色 ───────────────────────────
        for (i in 0 until n) {
            val bg = when (points[i].state) {
                ThermalState.LIQUID -> Color(0x22DC2626)
                ThermalState.EMPTY -> Color(0x1816A34A)
                ThermalState.FAULT -> Color(0x289333EA)
                ThermalState.WAIT -> Color(0x14D97706)
            }
            val x0 = (xOf(i) - stepW / 2f).coerceAtLeast(padLeft)
            val x1 = (xOf(i) + stepW / 2f).coerceAtMost(width - padRight)
            drawRect(bg, topLeft = Offset(x0, botTop), size = Size((x1 - x0).coerceAtLeast(1f), botH))
        }

        for (i in 0..2) {
            val frac = i / 2f
            val y = botTop + botH * frac
            drawLine(gridColor, Offset(padLeft, y), Offset(width - padRight, y), strokeWidth = 1f)
            val v = 100f * (1f - frac)
            drawIntoCanvas {
                it.nativeCanvas.drawText("${v.roundToInt()}%", padLeft - 8f, y + 7f, labelPaint)
            }
        }
        drawIntoCanvas {
            it.nativeCanvas.drawText(
                String.format(Locale.US, "冷却衰减比(%%)  红有液>%.0f%% · 绿空管<%.0f%%", ratioLiquidPct, ratioEmptyPct),
                padLeft, botTop - 8f, titlePaint
            )
        }

        val yLiq = botTop + botH - (ratioLiquidPct.coerceIn(0f, 100f) / 100f) * botH
        val yEmp = botTop + botH - (ratioEmptyPct.coerceIn(0f, 100f) / 100f) * botH
        drawLine(Color(0xFFF87171), Offset(padLeft, yLiq), Offset(width - padRight, yLiq), strokeWidth = 2f, pathEffect = dashEffect)
        drawLine(Color(0xFF4ADE80), Offset(padLeft, yEmp), Offset(width - padRight, yEmp), strokeWidth = 2f, pathEffect = dashEffect)

        drawSeries(
            n, ::xOf,
            { points[it].coolRatio?.let { r -> (r * 100f).coerceIn(0f, 100f) } },
            0f, 100f, botTop, botH, Color(0xFFFACC15), 3.5f
        )

        drawIntoCanvas { canvas ->
            val yLbl = botTop + botH + 22f
            if (n == 1) {
                canvas.nativeCanvas.drawText("1s", xOf(0), yLbl, xAxisPaint)
            } else {
                val indices = listOf(0, n / 2, n - 1).distinct()
                for (idx in indices) {
                    canvas.nativeCanvas.drawText("${idx + 1}s", xOf(idx), yLbl, xAxisPaint)
                }
            }
        }
    }
}
