package com.batteryscout.app.ui.components

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.ui.theme.color
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.ui.theme.BatteryScoutColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** 健康度圆环（`ringHTML`）：106dp 容器 + 104 viewBox，进度平滑动画。 */
@Composable
fun HealthRing(
    pct: Double,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val target = (pct / 100.0).toFloat().coerceIn(0f, 1f)
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "healthRing",
    )
    Box(modifier = modifier.size(106.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = size.minDimension / 104f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = 42f * unit
            val stroke = 9f * unit
            drawCircle(
                color = BatteryScoutColors.Line,
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = stroke),
            )
            if (progress > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            val pctText = Format.jsNumber(Math.round(pct * 10) / 10.0)
            Row {
                BsText(
                    text = pctText,
                    fontSize = if (pctText.length > 4) 17.sp else 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                    lineHeight = 26.sp,
                    modifier = Modifier.alignByBaseline().testTag("health_pct"),
                )
                Spacer(Modifier.width(1.dp))
                BsText(
                    text = "%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 13.sp,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Spacer(Modifier.height(1.dp))
            BsText(
                text = "健康度估算",
                fontSize = 9.5.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 12.sp,
            )
        }
    }
}

/** 折线图上的一个点；y 为 null 时表示该采样缺失（曲线断开）。 */
data class ChartPoint(val x: Float, val y: Float?)

internal data class ChartSeries(
    val points: List<ChartPoint>,
    val peak: Double?,
    val avg: Double?,
    val low: Double?,
)

/** 统计保留原始精度，缺样只断线，不参与极值和平均值。 */
internal inline fun <T> chartSeries(samples: List<T>, x: (T) -> Float, value: (T) -> Double?): ChartSeries {
    var count = 0
    var sum = 0.0
    var peak = Double.NEGATIVE_INFINITY
    var low = Double.POSITIVE_INFINITY
    val points = samples.map { sample ->
        val y = value(sample)?.takeIf { it.isFinite() }
        if (y != null) {
            count++
            sum += y
            peak = maxOf(peak, y)
            low = minOf(low, y)
        }
        ChartPoint(x(sample), y?.toFloat())
    }
    return if (count == 0) ChartSeries(points, null, null, null)
    else ChartSeries(points, peak, sum / count, low)
}

private data class ChartBounds(val xMin: Float, val xMax: Float, val yMin: Float, val yMax: Float)

private fun chartBounds(points: List<ChartPoint>): ChartBounds? {
    var xMin = Float.POSITIVE_INFINITY
    var xMax = Float.NEGATIVE_INFINITY
    var yMin = Float.POSITIVE_INFINITY
    var yMax = Float.NEGATIVE_INFINITY
    for (point in points) {
        xMin = minOf(xMin, point.x)
        xMax = maxOf(xMax, point.x)
        val y = point.y ?: continue
        yMin = minOf(yMin, y)
        yMax = maxOf(yMax, y)
    }
    if (yMin > yMax) return null
    return ChartBounds(xMin, xMax, yMin, yMax)
}

private data class Curve(val line: Path, val area: Path, val fill: Brush)

/** 水平参考线，数值和颜色由调用方提供。 */
data class ChartRef(val y: Float, val label: String, val color: Color)

internal fun batteryRefs(kind: ThresholdRules.Kind): List<ChartRef> {
    val levels = when (kind) {
        ThresholdRules.Kind.SOC -> listOf(ThresholdRules.LOW_SOC, ThresholdRules.CRITICAL_SOC)
        ThresholdRules.Kind.CHARGE_TEMP, ThresholdRules.Kind.DISCHARGE_TEMP -> listOf(ThresholdRules.HOT_C, ThresholdRules.HIGH_C)
        else -> return emptyList()
    }
    val unit = if (kind == ThresholdRules.Kind.SOC) "%" else "℃"
    return levels.mapNotNull { value ->
        val verdict = ThresholdRules.judge(kind, value) ?: return@mapNotNull null
        ChartRef(value.toFloat(), "$value$unit ${verdict.label}", verdict.color())
    }
}

/**
 * Canvas 折线图：完全对照原型 `chartSVG`。
 *
 * viewBox 320 x [height]，内容按宽度等比缩放；包含横向网格、纵轴刻度、
 * 二次贝塞尔平滑曲线、竖向渐变面积、末端圆点与 3 个横轴标签。
 */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    color: Color,
    decimals: Int,
    height: Float,
    xLabels: List<String>,
    modifier: Modifier = Modifier,
    fixedY: Triple<Float, Float, Float>? = null,
    refs: List<ChartRef> = emptyList(),
) {
    val bounds = remember(points) { chartBounds(points) }
    if (bounds == null) {
        BsText(
            text = "无数据",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            modifier = modifier.padding(top = 8.dp),
        )
        return
    }
    Spacer(modifier.fillMaxWidth().aspectRatio(320f / height).drawWithCache {
        val scale = size.width / 320f
        val w = 320f
        val h = height
        val l = 34f
        val r = 10f
        val t = 12f
        val b = 22f
        val plotW = w - l - r
        val plotH = h - t - b

        val xRange = (bounds.xMax - bounds.xMin).takeIf { it >= 1e-9f } ?: 1f

        val yMinD: Double
        val yMaxD: Double
        val stepD: Double
        if (fixedY != null) {
            yMinD = fixedY.first.toDouble()
            yMaxD = fixedY.second.toDouble()
            stepD = fixedY.third.toDouble()
        } else {
            var lo = bounds.yMin.toDouble()
            var hi = bounds.yMax.toDouble()
            refs.forEach { ref ->
                if (ref.y < lo) lo = ref.y.toDouble()
                if (ref.y > hi) hi = ref.y.toDouble()
            }
            if (lo == hi) {
                lo -= 1.0
                hi += 1.0
            }
            val s = niceStep((hi - lo) / 4.0)
            val yMinCalc = floor(lo / s) * s
            var yMaxCalc = ceil(hi / s) * s
            if (yMaxCalc <= yMinCalc) yMaxCalc = yMinCalc + s
            yMinD = yMinCalc
            yMaxD = yMaxCalc
            stepD = s
        }
        val yMin = yMinD.toFloat()
        val yMax = yMaxD.toFloat()
        val step = stepD.toFloat()

        fun chartX(x: Float): Float = l + (x - bounds.xMin) / xRange * plotW
        fun chartY(y: Float): Float = t + (1f - (y - yMin) / (yMax - yMin)) * plotH

        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        fun DrawScope.drawLabel(
            text: String,
            x: Float,
            y: Float,
            sizeLogical: Float,
            align: AndroidPaint.Align,
            labelColor: Color,
        ) {
            if (text.isEmpty()) return
            paint.textSize = sizeLogical * scale
            paint.textAlign = align
            paint.color = labelColor.toArgb()
            drawContext.canvas.nativeCanvas.drawText(text, x * scale, y * scale, paint)
        }

        // 横向网格 + 纵轴刻度
        val labelDec = if (step < 1f && decimals == 0) 1 else decimals
        val tickCount = Math.round((yMaxD - yMinD) / stepD).toInt()
        val ticks = List(tickCount + 1) { i -> fmtTick(yMinD + i * stepD, labelDec) }
        val dash = if (refs.isEmpty()) null else PathEffect.dashPathEffect(floatArrayOf(3f * scale, 3f * scale))
        val stroke = Stroke(width = 2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val bottomY = (t + plotH) * scale
        val curves = ArrayList<Curve>()
        val offsets = ArrayList<Offset>()
        var lastPoint = Offset.Unspecified
        fun finishSegment() {
            if (offsets.size >= 2) {
                val linePath = buildSmoothPath(offsets)
                val areaPath = Path().apply {
                    addPath(linePath)
                    lineTo(offsets.last().x, bottomY)
                    lineTo(offsets.first().x, bottomY)
                    close()
                }
                val topY = offsets.minOf { it.y }
                val fill = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f)),
                    startY = topY,
                    endY = bottomY,
                )
                curves.add(Curve(linePath, areaPath, fill))
            }
            offsets.clear()
        }
        for (point in points) {
            if (point.y == null) {
                finishSegment()
            } else {
                lastPoint = Offset(chartX(point.x) * scale, chartY(point.y) * scale)
                offsets.add(lastPoint)
            }
        }
        finishSegment()

        onDrawBehind {
            for (i in 0..tickCount) {
                val value = yMinD + i * stepD
                if (value > yMaxD + 1e-6) break
                val gy = chartY(value.toFloat())
                drawLine(
                    color = Color.White.copy(alpha = 0.06f),
                    start = Offset(l * scale, gy * scale),
                    end = Offset((w - r) * scale, gy * scale),
                    strokeWidth = 1f * scale,
                )
                drawLabel(
                    text = ticks[i],
                    x = l - 6f,
                    y = gy + 3f,
                    sizeLogical = 9f,
                    align = AndroidPaint.Align.RIGHT,
                    labelColor = BatteryScoutColors.ChartAxis,
                )
            }

            // 参考线
            refs.forEach { ref ->
                if (ref.y in yMin..yMax) {
                    val ry = chartY(ref.y)
                    drawLine(
                        color = ref.color.copy(alpha = 0.65f),
                        start = Offset(l * scale, ry * scale),
                        end = Offset((w - r) * scale, ry * scale),
                        strokeWidth = 1f * scale,
                        pathEffect = dash,
                    )
                    drawLabel(
                        text = ref.label,
                        x = w - r - 2f,
                        y = ry - 3.5f,
                        sizeLogical = 8.5f,
                        align = AndroidPaint.Align.RIGHT,
                        labelColor = ref.color,
                    )
                }
            }

            for (curve in curves) {
                drawPath(path = curve.area, brush = curve.fill)
                drawPath(path = curve.line, color = color, style = stroke)
            }

            // 末端圆点（最后一个非空点）
            val radius = 3f * scale
            drawCircle(color = color, radius = radius, center = lastPoint)
            drawCircle(
                color = BatteryScoutColors.ChartDotRing,
                radius = radius,
                center = lastPoint,
                style = Stroke(width = 1.5f * scale),
            )

            // 横轴 3 个标签
            if (xLabels.isNotEmpty()) {
                drawLabel(xLabels[0], l, h - 4f, 9f, AndroidPaint.Align.LEFT, BatteryScoutColors.ChartAxis)
            }
            if (xLabels.size > 1) {
                drawLabel(
                    xLabels[1],
                    l + plotW / 2f,
                    h - 4f,
                    9f,
                    AndroidPaint.Align.CENTER,
                    BatteryScoutColors.ChartAxis,
                )
            }
            if (xLabels.size > 2) {
                drawLabel(xLabels[2], w - r, h - 4f, 9f, AndroidPaint.Align.RIGHT, BatteryScoutColors.ChartAxis)
            }
        }
    })
}

/** 全部采样混合了充电和放电状态，柱高仅表示频数，不作温度评级。 */
@Composable
fun TempHistogram(
    hist: Map<Int, Int>,
    modifier: Modifier = Modifier,
) {
    val keys = remember(hist) { hist.keys.sorted() }
    val maxCount = remember(hist) { hist.values.maxOrNull() ?: 0 }
    if (keys.isEmpty() || maxCount <= 0) {
        BsText(
            text = "无数据",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            modifier = modifier.padding(top = 8.dp),
        )
        return
    }
    Spacer(modifier.fillMaxWidth().aspectRatio(320f / 112f).drawWithCache {
        val scale = size.width / 320f
        val w = 320f
        val h = 112f
        val padL = 4f
        val padR = 4f
        val padT = 8f
        val padB = 18f
        val n = keys.size
        val bw = (w - padL - padR) / n
        val plotH = h - padT - padB
        val minKey = keys.first()
        val maxKey = keys.last()

        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textSize = 8.5f * scale
            textAlign = AndroidPaint.Align.CENTER
            color = BatteryScoutColors.ChartAxis.toArgb()
        }
        onDrawBehind {
            val native = drawContext.canvas.nativeCanvas
            keys.forEachIndexed { index, temp ->
                val count = hist[temp] ?: 0
                val barH = (count.toFloat() / maxCount) * plotH
                val x = (padL + index * bw + 1.5f) * scale
                val barW = (bw - 3f) * scale
                val top = (h - padB - barH) * scale
                val heightPx = max(1f, barH) * scale
                drawRoundRect(
                    color = BatteryScoutColors.ThresholdUnknown,
                    topLeft = Offset(x, top),
                    size = Size(barW, heightPx),
                    cornerRadius = CornerRadius(2f * scale),
                )
                if (temp % 4 == 1 || temp == maxKey || temp == minKey) {
                    native.drawText(
                        temp.toString(),
                        (padL + index * bw + bw / 2f) * scale,
                        (h - 4f) * scale,
                        paint,
                    )
                }
            }
        }
    })
}

/** 与原型 `smoothPath` 一致的二次贝塞尔平滑路径（输入为像素坐标）。 */
private fun buildSmoothPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.size < 2) return path
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size - 1) {
        val xc = (pts[i].x + pts[i + 1].x) / 2f
        val yc = (pts[i].y + pts[i + 1].y) / 2f
        path.quadraticTo(pts[i].x, pts[i].y, xc, yc)
    }
    val last = pts.last()
    path.lineTo(last.x, last.y)
    return path
}

/** 与原型 `niceStep` 一致：把步长取整到 1 / 2 / 5 × 10^n。 */
private fun niceStep(x: Double): Double {
    if (x <= 0.0) return 1.0
    val p = 10.0.pow(floor(log10(x)))
    val f = x / p
    val n = when {
        f <= 1.0 -> 1.0
        f <= 2.0 -> 2.0
        f <= 5.0 -> 5.0
        else -> 10.0
    }
    return n * p
}

/** 与原型 `fmtNum` 一致：绝对值 ≥ 100 先取整，再按 labelDec 补零。 */
private fun fmtTick(value: Double, dec: Int): String {
    val n = if (abs(value) >= 100.0) Math.round(value).toDouble() else value
    return Format.jsFixed(n, dec)
}
