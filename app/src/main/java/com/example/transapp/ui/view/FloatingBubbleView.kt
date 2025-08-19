package com.example.transapp.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.example.transapp.R
import com.example.transapp.model.TranslationMode
import kotlin.math.abs

/**
 * View tùy chỉnh cho nút nổi dịch thuật
 * Hỗ trợ kéo-thả, chạm nhanh và nhấn giữ
 */
class FloatingBubbleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // Callback interfaces
    interface FloatingBubbleListener {
        fun onTap()
        fun onLongPress()
        fun onPositionChanged(x: Int, y: Int)
    }

    private var listener: FloatingBubbleListener? = null
    private var windowManager: WindowManager? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // Touch handling variables - SỬA LẠI
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    // Thêm biến mới để theo dõi vị trí chạm cuối cùng
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false
    private var hasMoved = false

    // Long press detection
    private val longPressHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (!hasMoved) {
            listener?.onLongPress()
        }
    }
    private val longPressThreshold = 500L // 500ms

    // UI properties
    private val bubbleRadius = 30f
    private val dragThreshold = 20f // Minimum distance to consider as drag
    private var currentTranslationMode = TranslationMode.FULL_SCREEN

    // Paint objects
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.primary)
        style = Paint.Style.FILL
    }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        textSize = 40f
        typeface = Typeface.DEFAULT_BOLD
    }

    // Thêm biến để track animator
    private var snapAnimator: ValueAnimator? = null
    private var isSnapping = false // Thêm flag này

    fun setFloatingBubbleListener(listener: FloatingBubbleListener) {
        this.listener = listener
    }

    fun setWindowManager(windowManager: WindowManager, layoutParams: WindowManager.LayoutParams) {
        this.windowManager = windowManager
        this.layoutParams = layoutParams
    }

    fun setTranslationMode(mode: TranslationMode) {
        currentTranslationMode = mode
        invalidate() // Redraw to update icon
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = (bubbleRadius * 2 + 20).toInt() // 20dp padding
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val centerX = width / 2f
        val centerY = height / 2f

        // Draw bubble background
        canvas.drawCircle(centerX, centerY, bubbleRadius, bubblePaint)

        // Draw icon based on current translation mode
        val icon = when (currentTranslationMode) {
            TranslationMode.FULL_SCREEN -> "⬜" // Full screen icon
            TranslationMode.PARTIAL_SCREEN -> "◱" // Partial screen icon
            TranslationMode.AUTO_TRANSLATE -> "🔄" // Auto translate icon
            TranslationMode.MANGA -> "📖" // Manga translation icon
        }

        canvas.drawText(icon, centerX, centerY + 10f, iconPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Không cho phép touch khi đang snap (trừ ACTION_DOWN để có thể cancel animation)
        if (isSnapping && event.action != MotionEvent.ACTION_DOWN) return true
        
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // Cancel any ongoing snap animation
                snapAnimator?.cancel()
                isSnapping = false
                
                // Lấy vị trí chạm ban đầu và vị trí chạm cuối cùng
                initialTouchX = event.rawX
                initialTouchY = event.rawY
                lastTouchX = event.rawX
                lastTouchY = event.rawY

                isDragging = false
                hasMoved = false

                longPressHandler.postDelayed(longPressRunnable, longPressThreshold)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                // ---- LOGIC QUAN TRỌNG NHẤT Ở ĐÂY ----
                val deltaX = event.rawX - lastTouchX
                val deltaY = event.rawY - lastTouchY

                // Cập nhật lại lastTouch cho lần di chuyển tiếp theo
                lastTouchX = event.rawX
                lastTouchY = event.rawY

                val moveDistance = kotlin.math.sqrt(
                    (event.rawX - initialTouchX) * (event.rawX - initialTouchX) +
                    (event.rawY - initialTouchY) * (event.rawY - initialTouchY)
                )

                if (moveDistance > dragThreshold) {
                    isDragging = true
                    hasMoved = true
                    longPressHandler.removeCallbacks(longPressRunnable)
                }

                if (isDragging) {
                    layoutParams?.let { params ->
                        // CẬP NHẬT VỊ TRÍ TƯƠNG ĐỐI
                        params.x += deltaX.toInt()
                        params.y += deltaY.toInt()
                        
                        windowManager?.updateViewLayout(this, params)
                        listener?.onPositionChanged(params.x, params.y)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                longPressHandler.removeCallbacks(longPressRunnable)

                if (isDragging) {
                    isSnapping = true
                    snapToEdge()
                } else if (!hasMoved) {
                    listener?.onTap()
                }

                isDragging = false
                hasMoved = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * Tự động hít nút về cạnh màn hình gần nhất
     */
    private fun snapToEdge() {
        layoutParams?.let { params ->
            windowManager?.let { wm ->
                // Cancel any existing animation
                snapAnimator?.cancel()
                
                // Get screen width properly
                val screenWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val windowMetrics = wm.currentWindowMetrics
                    windowMetrics.bounds.width()
                } else {
                    val displayMetrics = android.util.DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay.getMetrics(displayMetrics)
                    displayMetrics.widthPixels
                }

                // LẤY CHÍNH XÁC VỊ TRÍ HIỆN TẠI TỪ PARAMS
                val currentX = params.x
                val bubbleWidth = measuredWidth.takeIf { it > 0 } ?: (bubbleRadius * 2 + 20).toInt()

                val middle = screenWidth / 2
                val targetX = if (currentX < middle) {
                    0 // Cạnh trái
                } else {
                    screenWidth - bubbleWidth // Cạnh phải
                }

                Log.d("FloatingBubble", "=== SNAP DEBUG ===")
                Log.d("FloatingBubble", "currentX: $currentX")
                Log.d("FloatingBubble", "middle: $middle")
                Log.d("FloatingBubble", "screenWidth: $screenWidth")
                Log.d("FloatingBubble", "bubbleWidth: $bubbleWidth")
                Log.d("FloatingBubble", "condition (currentX < middle): ${currentX < middle}")
                Log.d("FloatingBubble", "targetX: $targetX")
                Log.d("FloatingBubble", "==================")

                // ĐẢM BẢO ANIMATION CHẠY TỪ VỊ TRÍ HIỆN TẠI ĐẾN VỊ TRÍ ĐÍCH
                snapAnimator = ValueAnimator.ofInt(currentX, targetX)
                snapAnimator?.duration = 300
                snapAnimator?.addUpdateListener { animation ->
                    val animatedX = animation.animatedValue as Int
                    params.x = animatedX
                    try {
                        wm.updateViewLayout(this@FloatingBubbleView, params)
                        listener?.onPositionChanged(animatedX, params.y)
                    } catch (e: Exception) {
                        Log.e("FloatingBubble", "Error updating view layout: ${e.message}")
                        snapAnimator?.cancel()
                        isSnapping = false
                    }
                }
                snapAnimator?.addListener(object : android.animation.Animator.AnimatorListener {
                    override fun onAnimationStart(animation: android.animation.Animator) {}
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        isSnapping = false
                    }
                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        isSnapping = false
                    }
                    override fun onAnimationRepeat(animation: android.animation.Animator) {}
                })
                snapAnimator?.start()
            }
        }
    }
}
