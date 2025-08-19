package com.example.transapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * View cho phép người dùng chọn vùng trên màn hình để dịch
 * Hỗ trợ nhấn hai lần để xác nhận hoặc hủy bỏ việc chọn vùng
 */
class RegionSelectionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val borderPaint = Paint().apply {
        color = Color.BLUE
        style = Paint.Style.STROKE
        strokeWidth = 6f
        isAntiAlias = true
    }
    private val fillPaint = Paint().apply {
        color = Color.argb(60, 30, 144, 255)
        style = Paint.Style.FILL
    }
    private var startX = 0f
    private var startY = 0f
    private var endX = 0f
    private var endY = 0f
    private var isSelecting = false
    private var selectionListener: ((RectF) -> Unit)? = null
    private var cancelListener: (() -> Unit)? = null
    
    // Thêm biến cho chức năng nhấn hai lần
    private var selectionCompleted = false
    private var lastTapTime = 0L
    private val doubleTapTimeout = 300L // 300ms để phát hiện nhấn hai lần
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val selectionRect = RectF()

    fun setOnSelectionFinishedListener(listener: (RectF) -> Unit) {
        selectionListener = listener
    }
    
    fun setOnSelectionCancelListener(listener: () -> Unit) {
        cancelListener = listener
    }

    fun resetSelection() {
        startX = 0f
        startY = 0f
        endX = 0f
        endY = 0f
        isSelecting = false
        selectionCompleted = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (isSelecting || (startX != endX && startY != endY)) {
            val left = Math.min(startX, endX)
            val top = Math.min(startY, endY)
            val right = Math.max(startX, endX)
            val bottom = Math.max(startY, endY)
            selectionRect.set(left, top, right, bottom)
            canvas.drawRect(selectionRect, fillPaint)
            canvas.drawRect(selectionRect, borderPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (!isSelecting && !selectionCompleted) {
                    // Bắt đầu chọn vùng
                    startX = x
                    startY = y
                    endX = startX
                    endY = startY
                    isSelecting = true
                    invalidate()
                } else if (selectionCompleted) {
                    // Đã chọn xong vùng, kiểm tra nhấn hai lần
                    val currentTime = System.currentTimeMillis()
                    
                    if (currentTime - lastTapTime <= doubleTapTimeout) {
                        // Nhấn hai lần, kiểm tra vị trí
                        if (selectionRect.contains(x, y)) {
                            // Nhấn hai lần bên trong vùng đã chọn -> xác nhận
                            selectionListener?.invoke(selectionRect)
                        } else {
                            // Nhấn hai lần bên ngoài vùng đã chọn -> hủy bỏ
                            resetSelection()
                            cancelListener?.invoke()
                        }
                    } else {
                        // Nhấn lần đầu, ghi nhận thời gian
                        lastTapTime = currentTime
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (isSelecting) {
                    endX = x
                    endY = y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isSelecting) {
                    endX = x
                    endY = y
                    isSelecting = false
                    selectionCompleted = true
                    lastTapTime = System.currentTimeMillis()
                    invalidate()
                    
                    // Hiển thị thông báo cho người dùng
                    val parentView = this
                    handler.post {
                        android.widget.Toast.makeText(
                            context,
                            "Nhấn hai lần vào vùng chọn để xác nhận, hoặc nhấn hai lần bên ngoài để hủy",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        return true
    }
}
