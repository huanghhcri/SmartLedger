package com.smartledger.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.smartledger.MainActivity
import com.smartledger.data.db.AppDatabase
import com.smartledger.util.DateUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 玻璃悬浮球。默认不出现，设置打开且有悬浮窗权限才显示。
 * 闲置时贴边只留四成并变淡。长按拖到底部正中松手则关闭。
 */
class FloatBallService : Service() {

    private lateinit var windowManager: WindowManager
    private var ball: BallView? = null
    private var card: LinearLayout? = null
    private var drop: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main)
    private var idle = true
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        application.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                AppForeground.resumed++
                applyVisibility()
            }
            override fun onActivityStopped(activity: android.app.Activity) {
                AppForeground.resumed = (AppForeground.resumed - 1).coerceAtLeast(0)
                applyVisibility()
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!FloatBallPrefs.isEnabled(this) || !FloatBallPrefs.canDraw(this)) {
            hide()
            stopSelf()
            return START_NOT_STICKY
        }
        if (ball == null) attach()
        applyVisibility()
        return START_STICKY
    }

    private fun applyVisibility() {
        val show = AppForeground.resumed == 0
        ball?.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) {
            expanded = false
            hideCard()
            hideDrop()
        }
    }

    override fun onDestroy() {
        hide()
        super.onDestroy()
    }

    private fun attach() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = BallView(this)
        val size = dp(FloatBallPrefs.sizeDp(this))
        val params = overlayParams(size, size)
        place(params, idle = true)
        view.layoutParams = params
        view.onGesture = { gesture -> handle(view, params, gesture) }
        windowManager.addView(view, params)
        ball = view
        scheduleIdle()
    }

    private fun handle(view: BallView, params: WindowManager.LayoutParams, gesture: Gesture) {
        when (gesture) {
            is Gesture.Down -> {
                handler.removeCallbacksAndMessages(null)
                reveal(view, params)
            }
            is Gesture.Drag -> {
                params.x = gesture.x
                params.y = gesture.y
                windowManager.updateViewLayout(view, params)
                if (gesture.removing) showDrop() else hideDrop()
            }
            is Gesture.Up -> {
                hideDrop()
                val bounds = screen()
                val centerX = params.x + params.width / 2f
                val centerY = params.y + params.height / 2f
                if (gesture.removing && FloatBallLayout.overRemoveTarget(centerX, centerY, bounds.width(), bounds.height())) {
                    FloatBallPrefs.setEnabled(this, false)
                    hide()
                    stopSelf()
                    return
                }
                val right = centerX > bounds.width() / 2f
                FloatBallPrefs.setEdge(this, if (right) "right" else "left")
                FloatBallPrefs.setYFraction(this, (centerY / bounds.height()).coerceIn(0.12f, 0.82f))
                if (gesture.tap) {
                    expanded = !expanded
                    if (expanded) showCard(params) else hideCard()
                }
                idle = !expanded
                layoutBall(animate = false)
                if (idle) scheduleIdle()
            }
        }
    }

    private fun reveal(view: BallView, params: WindowManager.LayoutParams) {
        idle = false
        view.alpha = 1f
        place(params, idle = false)
        windowManager.updateViewLayout(view, params)
    }

    private fun scheduleIdle() {
        handler.postDelayed({
            if (!expanded) {
                idle = true
                layoutBall(animate = false)
            }
        }, 1600)
    }

    private fun layoutBall(animate: Boolean) {
        val view = ball ?: return
        val size = dp(FloatBallPrefs.sizeDp(this))
        val params = view.layoutParams as WindowManager.LayoutParams
        params.width = size
        params.height = size
        place(params, idle = idle && !expanded)
        view.alpha = if (idle && !expanded) FloatBallLayout.IDLE_ALPHA else 1f
        windowManager.updateViewLayout(view, params)
        if (expanded) showCard(params)
        if (!animate) Unit
    }

    private fun place(params: WindowManager.LayoutParams, idle: Boolean) {
        val bounds = screen()
        val size = params.width
        val shift = if (idle) FloatBallLayout.idleShiftPx(size) else dp(8)
        val right = FloatBallPrefs.edge(this) != "left"
        params.x = if (right) bounds.width() - size + if (idle) shift else -shift
        else if (idle) -shift else shift
        params.y = (bounds.height() * FloatBallPrefs.yFraction(this) - size / 2f).toInt()
            .coerceIn(dp(48), bounds.height() - size - dp(48))
    }

    private fun showCard(ballParams: WindowManager.LayoutParams) {
        hideCard()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = roundRect(Color.WHITE, 14)
            elevation = dp(10).toFloat()
        }
        val spend = TextView(this).apply {
            text = "今日支出"
            setTextColor(Color.parseColor("#D94848"))
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val budget = TextView(this).apply {
            text = "本月剩余预算"
            setTextColor(Color.parseColor("#3A3B42"))
            textSize = 14f
            setPadding(0, dp(4), 0, 0)
        }
        val button = TextView(this).apply {
            text = "记一笔"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = roundRect(Color.parseColor("#6C63FF"), 22)
            setPadding(dp(20), dp(9), dp(20), dp(9))
            setOnClickListener { openRecord() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        panel.addView(spend)
        panel.addView(budget)
        panel.addView(button)
        val params = overlayParams(dp(168), WindowManager.LayoutParams.WRAP_CONTENT)
        val right = FloatBallPrefs.edge(this) != "left"
        params.x = if (right) ballParams.x - dp(176) else ballParams.x + ballParams.width + dp(8)
        params.y = ballParams.y - dp(8)
        windowManager.addView(panel, params)
        card = panel
        scope.launch(Dispatchers.IO) {
            val text = loadSnapshot()
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (card == null) return@withContext
                spend.text = text.first
                spend.setTextColor(Color.parseColor("#D94848"))
                budget.text = text.second
                budget.setTextColor(Color.parseColor("#1A1A1A"))
            }
        }
    }

    private suspend fun loadSnapshot(): Pair<String, String> {
        val db = AppDatabase.getInstance(this)
        val dao = db.transactionDao()
        val today = dao.getByTimeRangeOnce(DateUtil.getTodayStartTime(), DateUtil.getTodayEndTime())
            .filter { it.type == "expense" }
            .sumOf { it.amount }
        val month = DateUtil.getCurrentYearMonth()
        val monthExpense = dao.getByTimeRangeOnce(
            DateUtil.getMonthStartTime(month),
            DateUtil.getMonthEndTime(month)
        ).filter { it.type == "expense" }.sumOf { it.amount }
        val limit = db.budgetDao().getBudgetByMonth(month)?.totalExpenseLimit
        val remain = if (limit == null) "未设预算" else "本月剩余预算 ¥${"%.0f".format(limit - monthExpense)}"
        return "今日支出 ¥${"%.2f".format(today)}" to remain
    }

    private fun showDrop() {
        if (drop != null) return
        val label = TextView(this).apply {
            text = "松手移除"
            setTextColor(Color.parseColor("#5E5F68"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 255, 255, 255))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#C8C6D4"), dp(4).toFloat(), dp(3).toFloat())
            }
        }
        val params = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.x = 0
        params.y = dp(28)
        windowManager.addView(label, params)
        drop = label
    }

    private fun hideDrop() {
        drop?.let { runCatching { windowManager.removeView(it) } }
        drop = null
    }

    private fun hideCard() {
        card?.let { runCatching { windowManager.removeView(it) } }
        card = null
    }

    private fun hide() {
        if (!::windowManager.isInitialized) return
        handler.removeCallbacksAndMessages(null)
        hideDrop()
        hideCard()
        ball?.let { runCatching { windowManager.removeView(it) } }
        ball = null
        expanded = false
    }

    private fun openRecord() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_RECORD, true)
        })
        expanded = false
        hideCard()
    }

    private fun overlayParams(width: Int, height: Int): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
    }

    private fun screen() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        windowManager.currentWindowMetrics.bounds
    } else {
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getMetrics(metrics)
        android.graphics.Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun roundRect(color: Int, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private sealed class Gesture {
        data object Down : Gesture()
        data class Drag(val x: Int, val y: Int, val removing: Boolean) : Gesture()
        data class Up(val tap: Boolean, val removing: Boolean) : Gesture()
    }

    private class BallView(context: Context) : View(context) {
        var onGesture: (Gesture) -> Unit = {}
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(198, 255, 255, 255)
            setShadowLayer(12f, 0f, 6f, Color.argb(70, 85, 85, 95))
        }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E7E4F5")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6C63FF")
            style = Paint.Style.STROKE
            strokeWidth = 4.4f
            strokeCap = Paint.Cap.ROUND
        }

        init {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false
        private var removing = false
        private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        private val longPress = Runnable { removing = true }

        override fun onDraw(canvas: Canvas) {
            val r = width / 2f
            canvas.drawCircle(r, r, r - 4f, fill)
            val inset = 4f * resources.displayMetrics.density
            canvas.drawCircle(r, r, r - inset, ring)
            val arm = r * 0.42f
            val tick = arm * 0.38f
            canvas.drawLine(r, r - arm, r, r + arm, mark)
            canvas.drawLine(r - arm, r, r + arm, r, mark)
            canvas.drawLine(r - tick, r - arm, r + tick, r - arm, mark)
            canvas.drawLine(r - tick, r + arm, r + tick, r + arm, mark)
            canvas.drawLine(r - arm, r - tick, r - arm, r + tick, mark)
            canvas.drawLine(r + arm, r - tick, r + arm, r + tick, mark)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val params = layoutParams as WindowManager.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    removing = false
                    handler.postDelayed(longPress, 320)
                    onGesture(Gesture.Down)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        if (!removing) handler.removeCallbacks(longPress)
                    }
                    if (moved) {
                        onGesture(Gesture.Drag((startX + dx).toInt(), (startY + dy).toInt(), removing))
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    onGesture(Gesture.Up(tap = !moved, removing = removing && moved))
                    return true
                }
            }
            return false
        }

        private val handler = Handler(Looper.getMainLooper())
    }

    companion object {
        fun sync(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, FloatBallService::class.java)
            if (FloatBallPrefs.isEnabled(app) && FloatBallPrefs.canDraw(app) && AppForeground.resumed == 0) {
                app.startService(intent)
            } else {
                app.stopService(intent)
            }
        }
    }
}

object AppForeground {
    var resumed: Int = 0
}
