package com.alisadeghi.tradingpro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PriceChart(
    candles: List<MarketCandle>,
    result: IndicatorResult?,
    settings: IndicatorSettings,
    digits: Int,
    showLinReg: Boolean,
    showZones: Boolean,
    showSR: Boolean,
    showTrails: Boolean,
    showMarkers: Boolean,
    hideMainCandles: Boolean,
    modifier: Modifier = Modifier,
    visibleCount: Int = 80,
    panOffset: Int = 0,
    onTransform: (Int, Int) -> Unit = { _, _ -> },
    onTap: (Int?) -> Unit = {}
) {
    val axisW = 68.dp
    val density = LocalDensity.current
    val textPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#8B93A5")
            textSize = with(density) { 10.dp.toPx() }
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.LEFT
        }
    }
    val lastPricePaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 10.dp.toPx() }
            isAntiAlias = true
            isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.LEFT
        }
    }
    val buyTextPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#22C55E")
            textSize = with(density) { 9.dp.toPx() }
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val sellTextPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#EF4444")
            textSize = with(density) { 9.dp.toPx() }
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    val bars by rememberUpdatedState(result?.candles ?: candles)
    val curVisible by rememberUpdatedState(visibleCount)
    val curPan by rememberUpdatedState(panOffset)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(bars.size) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (bars.isEmpty()) return@detectTransformGestures
                    val plotW = size.width - axisW.toPx()
                    val newVis = if (zoom != 1f) {
                        (curVisible / zoom).roundToInt().coerceIn(15, max(bars.size, 20))
                    } else curVisible
                    val barW = plotW / max(newVis, 1)
                    val deltaBars = (pan.x / barW).roundToInt()
                    val newPan = (curPan + deltaBars).coerceIn(0, max(0, bars.size - newVis))
                    onTransform(newVis, newPan)
                }
            }
            .pointerInput(bars.size, result, visibleCount, panOffset) {
                detectTapGestures { offset ->
                    if (bars.isEmpty()) { onTap(null); return@detectTapGestures }
                    val plotW = size.width - axisW.toPx()
                    val vis = visibleCount.coerceIn(1, bars.size)
                    val pan = panOffset.coerceIn(0, max(0, bars.size - vis))
                    val startIdx = bars.size - vis - pan
                    val barW = plotW / vis
                    val idx = startIdx + (offset.x / barW).toInt()
                    onTap(if (idx in bars.indices) idx else null)
                }
            }
    ) {
        if (bars.isEmpty()) return@Canvas
        val plotW = size.width - axisW.toPx()
        val plotH = size.height * 0.85f
        val vis = visibleCount.coerceIn(min(15, bars.size), max(bars.size, 1))
        val pan = panOffset.coerceIn(0, max(0, bars.size - vis))
        val startIdx = (bars.size - vis - pan).coerceAtLeast(0)
        val endIdx = min(bars.size, startIdx + vis)
        val view = bars.subList(startIdx, endIdx)
        val offsetBars = startIdx

        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE

        if (!hideMainCandles || !showLinReg) {
            lo = min(lo, view.minOf { it.low })
            hi = max(hi, view.maxOf { it.high })
        }
        result?.let { r ->
            if (showLinReg) {
                val lcSlice = r.linregCandles.subList(startIdx, min(endIdx, r.linregCandles.size))
                lcSlice.forEach { lc ->
                    lc?.let { lo = min(lo, it.low); hi = max(hi, it.high) }
                }
                val sl = r.signalLine.sliceArray(startIdx until min(endIdx, r.signalLine.size))
                sl.forEach { v ->
                    if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
                }
            }
            if (showTrails) {
                val bSlice = r.buyTrail.sliceArray(startIdx until min(endIdx, r.buyTrail.size))
                val sSlice = r.sellTrail.sliceArray(startIdx until min(endIdx, r.sellTrail.size))
                bSlice.forEach { v -> if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) } }
                sSlice.forEach { v -> if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) } }
            }
            if (showSR) r.srLevels.forEach { (_, p) ->
                if (p > lo * 0.5 && p < hi * 1.5) { lo = min(lo, p); hi = max(hi, p) }
            }
            if (showZones) {
                (r.zonesUpper + r.zonesLower).forEach { (_, a, b) ->
                    lo = min(lo, min(a, b)); hi = max(hi, max(a, b))
                }
            }
        }
        if (!lo.isFinite() || !hi.isFinite() || hi <= lo) {
            lo = view.minOfOrNull { it.low } ?: 0.0
            hi = view.maxOfOrNull { it.high } ?: 1.0
        }
        val pad = (hi - lo) * 0.06f
        lo -= pad; hi += pad
        val range = max(hi - lo, 1e-10)

        fun yOf(p: Double): Float = (plotH - ((p - lo) / range * plotH)).toFloat()
        val barW = plotW / max(view.size, 1)
        val bodyW = (barW * 0.62f).coerceAtLeast(1f)
        fun xOf(i: Int): Float = ((i - offsetBars) + 0.5f) * barW

        val axisTicks = 6
        val gridColor = Color(0xFF262C3A)
        for (t in 0..axisTicks) {
            val price = lo + range * t / axisTicks
            val y = yOf(price)
            drawLine(gridColor, Offset(0f, y), Offset(plotW, y), 1f)
            drawIntoCanvas {
                it.nativeCanvas.drawText(
                    Formats.price(price, digits),
                    plotW + 6.dp.toPx(),
                    y + 3.dp.toPx(),
                    textPaint
                )
            }
        }

        result?.let { r ->
            if (showZones) {
                fun drawZone(z: Triple<Int, Double, Double>, col: Color) {
                    if (z.first >= bars.size) return
                    val x1 = if (z.first < offsetBars) 0f else xOf(z.first) - barW / 2
                    drawLine(col, Offset(x1, yOf(z.second)), Offset(plotW, yOf(z.second)), 8.dp.toPx())
                    drawLine(col, Offset(x1, yOf(z.third)), Offset(plotW, yOf(z.third)), 8.dp.toPx())
                }
                r.zonesUpper.forEach { drawZone(it, Color(0x55EF4444)) }
                r.zonesLower.forEach { drawZone(it, Color(0x5522C55E)) }
            }
            if (showSR) {
                val lastClose = bars.last().close
                r.srLevels.forEach { (label, p) ->
                    if (p > lo && p < hi) {
                        val y = yOf(p)
                        val col = if (lastClose > p) Color(0xAA22C55E) else Color(0xAAEF4444)
                        drawLine(col, Offset(0f, y), Offset(plotW, y), 1.5f)
                        drawIntoCanvas {
                            it.nativeCanvas.drawText(label, 4.dp.toPx(), y - 3.dp.toPx(), textPaint)
                        }
                    }
                }
            }
        }

        if (!hideMainCandles) {
            view.forEachIndexed { vi, c ->
                val x = (vi + 0.5f) * barW
                val up = c.close >= c.open
                val col = if (up) Green else Red
                drawLine(col, Offset(x, yOf(c.high)), Offset(x, yOf(c.low)), 2f)
                val top = yOf(max(c.open, c.close))
                val bot = yOf(min(c.open, c.close))
                drawRect(col, Offset(x - bodyW / 2, top), Size(bodyW, max(bot - top, 1f)))
            }
        }

        result?.let { r ->
            if (showLinReg) {
                view.forEachIndexed { vi, _ ->
                    val i = vi + offsetBars
                    val lc = r.linregCandles.getOrNull(i)
                    if (lc != null) {
                        val x = (vi + 0.5f) * barW
                        val pos = r.positionState.getOrElse(i) { 0 }
                        val dirUp = lc.close >= lc.open
                        val upColor = when {
                            pos == 1 -> Green
                            pos == -1 -> Red
                            dirUp -> Green
                            else -> Red
                        }
                        val alpha = if (hideMainCandles) 0xFF else 0x88
                        val lcCol = upColor.copy(alpha = alpha / 255f)
                        drawLine(lcCol, Offset(x, yOf(lc.high)), Offset(x, yOf(lc.low)), if (hideMainCandles) 2f else 1.5f)
                        val lTop = yOf(max(lc.open, lc.close))
                        val lBot = yOf(min(lc.open, lc.close))
                        drawRect(lcCol, Offset(x - bodyW / 2, lTop), Size(bodyW, max(lBot - lTop, 1f)))
                    }
                }
            }

            fun pathOf(arr: DoubleArray, col: Color, width: Float) {
                val p = Path()
                var started = false
                for (i in offsetBars until min(offsetBars + view.size, arr.size)) {
                    val v = arr[i]
                    if (!v.isFinite()) { started = false; continue }
                    val x = xOf(i)
                    val y = yOf(v)
                    if (!started) { p.moveTo(x, y); started = true } else p.lineTo(x, y)
                }
                drawPath(p, col, style = Stroke(width))
            }
            if (showLinReg) pathOf(r.signalLine, Blue, 2.5f)
            if (showTrails) {
                pathOf(r.buyTrail, Color(0xCC22C55E), 1.5f)
                pathOf(r.sellTrail, Color(0xCCEF4444), 1.5f)
            }
            if (showMarkers) {
                val tp = android.graphics.Paint(buyTextPaint)
                r.buyMarkers.forEach { i ->
                    if (i in offsetBars until (offsetBars + view.size)) {
                        val y = yOf(bars[i].low) + 14.dp.toPx()
                        drawIntoCanvas { it.nativeCanvas.drawText("▲BUY", xOf(i), y, tp) }
                    }
                }
                val sp = android.graphics.Paint(sellTextPaint)
                r.sellMarkers.forEach { i ->
                    if (i in offsetBars until (offsetBars + view.size)) {
                        val y = yOf(bars[i].high) - 6.dp.toPx()
                        drawIntoCanvas { it.nativeCanvas.drawText("▼SELL", xOf(i), y, sp) }
                    }
                }
            }
        }

        val last = bars.last()
        val lastY = yOf(last.close)
        drawIntoCanvas {
            it.nativeCanvas.drawText(
                Formats.price(last.close, digits),
                plotW + 6.dp.toPx(),
                lastY.coerceIn(10f, max(plotH, 12f)),
                lastPricePaint
            )
        }
        drawLine(White, Offset(0f, lastY), Offset(plotW, lastY), 1f)

        val vols = view.map { it.volume }
        val vMax = max(vols.maxOrNull() ?: 1e-10, 1e-10)
        view.forEachIndexed { vi, c ->
            val h = (c.volume / vMax * (size.height - plotH) * 0.9f).toFloat()
            drawRect(
                if (c.close >= c.open) Color(0x4422C55E) else Color(0x44EF4444),
                Offset((vi + 0.15f) * barW, size.height - h),
                Size(bodyW, h)
            )
        }

        // Fixed overlay elements for sample look
        val overlayX = 8.dp.toPx()
        val overlayY = 12.dp.toPx()
        drawIntoCanvas {
            it.nativeCanvas.drawText(
                "MARKET STATUS",
                overlayX,
                overlayY,
                textPaint
            )
        }
    }
}
