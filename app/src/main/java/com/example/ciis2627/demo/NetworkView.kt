package com.example.ciis2627.demo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.ciis2627.backend.LatLon
import kotlin.math.hypot
import kotlin.math.min

/**
 * Draws the demo street network, the runners, the time at each junction and the meeting point.
 * Runners can be dragged with a finger.
 */
class NetworkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Called while a runner is dragged, with the runner's index and new position. */
    var onRunnerMoved: ((index: Int, position: LatLon) -> Unit)? = null

    private var runners: List<LatLon> = emptyList()
    private var chosen: LatLon? = null
    private var bestNow: LatLon? = null
    private var junctionLabels: Map<Int, String> = emptyMap()

    val runnerColors = intArrayOf(0xFF1E88E5.toInt(), 0xFFF4511E.toInt())
    private val meetingColor = 0xFF2E7D32.toInt()

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val background = Paint().apply { color = 0xFFF7F7F5.toInt() }
    private val street = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0B4B8.toInt(); strokeWidth = dp(5f); strokeCap = Paint.Cap.ROUND
    }
    private val junction = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5F6368.toInt() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3C4043.toInt(); textSize = dp(10f); isFakeBoldText = true
    }
    /** Background-coloured outline behind the labels so they stay readable on top of streets. */
    private val labelHalo = Paint(label).apply {
        color = background.color; style = Paint.Style.STROKE; strokeWidth = dp(3f); strokeJoin = Paint.Join.ROUND
    }
    private val runnerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val runnerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = dp(13f); textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val meetingFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = meetingColor }
    private val meetingRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = meetingColor; style = Paint.Style.STROKE; strokeWidth = dp(3f)
    }
    private val bestNowRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = meetingColor; alpha = 150; style = Paint.Style.STROKE; strokeWidth = dp(2f)
        pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(4f)), 0f)
    }

    fun setState(
        runners: List<LatLon>,
        chosen: LatLon?,
        bestNow: LatLon?,
        junctionLabels: Map<Int, String>,
    ) {
        this.runners = runners
        this.chosen = chosen
        this.bestNow = bestNow
        this.junctionLabels = junctionLabels
        invalidate()
    }

    // --- metres <-> screen -------------------------------------------------------------------------

    private val bounds by lazy {
        val points = DemoNetwork.nodes.values.map(DemoNetwork::toMeters)
        val margin = 40.0
        doubleArrayOf(
            points.minOf { it.first } - margin, points.minOf { it.second } - margin,
            points.maxOf { it.first } + margin, points.maxOf { it.second } + margin,
        )
    }
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val (minX, minY, maxX, maxY) = bounds.toList()
        scale = min(w / (maxX - minX), h / (maxY - minY)).toFloat()
        offsetX = ((w - (maxX - minX) * scale) / 2 - minX * scale).toFloat()
        offsetY = ((h - (maxY - minY) * scale) / 2 + maxY * scale).toFloat() // north is up
    }

    private fun screenX(position: LatLon) = (DemoNetwork.toMeters(position).first * scale + offsetX).toFloat()
    private fun screenY(position: LatLon) = (offsetY - DemoNetwork.toMeters(position).second * scale).toFloat()

    private fun toPosition(x: Float, y: Float): LatLon {
        val (minX, minY, maxX, maxY) = bounds.toList()
        val east = ((x - offsetX) / scale).toDouble().coerceIn(minX, maxX)
        val north = ((offsetY - y) / scale).toDouble().coerceIn(minY, maxY)
        return DemoNetwork.fromMeters(east, north)
    }

    // --- drawing -------------------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)
        val nodes = DemoNetwork.nodes

        for ((a, b) in DemoNetwork.streets) {
            val pa = nodes.getValue(a)
            val pb = nodes.getValue(b)
            canvas.drawLine(screenX(pa), screenY(pa), screenX(pb), screenY(pb), street)
        }
        for ((id, text) in junctionLabels) {
            val p = nodes[id] ?: continue
            canvas.drawCircle(screenX(p), screenY(p), dp(4f), junction)
            canvas.drawText(text, screenX(p) + dp(6f), screenY(p) - dp(6f), labelHalo)
            canvas.drawText(text, screenX(p) + dp(6f), screenY(p) - dp(6f), label)
        }

        bestNow?.let { canvas.drawCircle(screenX(it), screenY(it), dp(16f), bestNowRing) }
        chosen?.let {
            canvas.drawCircle(screenX(it), screenY(it), dp(14f), meetingRing)
            canvas.drawCircle(screenX(it), screenY(it), dp(6f), meetingFill)
        }

        runners.forEachIndexed { index, p ->
            runnerPaint.color = runnerColors[index % runnerColors.size]
            canvas.drawCircle(screenX(p), screenY(p), dp(13f), runnerPaint)
            val baseline = screenY(p) - (runnerText.ascent() + runnerText.descent()) / 2
            canvas.drawText(('A' + index).toString(), screenX(p), baseline, runnerText)
        }
    }

    // --- dragging ------------------------------------------------------------------------------------

    private var dragging = -1

    @SuppressLint("ClickableViewAccessibility") // dragging has no click equivalent; sliders stay usable
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = runners.indices.minByOrNull { i ->
                    hypot(screenX(runners[i]) - event.x, screenY(runners[i]) - event.y)
                }?.takeIf { i -> hypot(screenX(runners[i]) - event.x, screenY(runners[i]) - event.y) < dp(40f) } ?: -1
                if (dragging < 0) return false
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (dragging >= 0) {
                onRunnerMoved?.invoke(dragging, toPosition(event.x, event.y))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
