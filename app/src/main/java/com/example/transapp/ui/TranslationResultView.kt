package com.example.transapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * View hiển thị kết quả dịch thuật
 * - Chế độ kiểu Google Lens: hiển thị nền mờ và văn bản dịch rõ ràng
 * - Chế độ cũ: hiển thị cả văn bản gốc và bản dịch
 */
class TranslationResultView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {
    // Khởi tạo ngay khi khai báo để tránh NullPointerException
    private val originalTextView: TextView = TextView(context)
    private val translatedTextView: TextView = TextOutlineView(context)
    private val backgroundView: View = View(context)
    
    // Chế độ hiển thị - mặc định là chỉ hiển thị bản dịch
    private var showOriginalText = false
    
    init {
        try {
            orientation = VERTICAL
            // Sử dụng layout phức hợp để có nền mờ phía sau và text phía trên
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(8, 6, 8, 6)
            gravity = Gravity.CENTER
            elevation = 12f

            // Background mờ kiểu Google Lens
            backgroundView.setBackgroundColor(Color.parseColor("#B3000000")) // 70% trong suốt, màu đen
            
            // Cấu hình originalTextView
            originalTextView.apply {
                setTextColor(Color.LTGRAY)
                textSize = 14f
                setPadding(8, 4, 8, 8)
                gravity = Gravity.CENTER
            }
            
            // Cấu hình TextOutlineView với viền đen cho văn bản trắng
            translatedTextView.apply {
                setTextColor(Color.WHITE)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(8, 4, 8, 4)
                gravity = Gravity.CENTER
            }
            
            // Thêm background view trước
            addView(backgroundView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            
            // Mặc định chỉ thêm translatedTextView, originalTextView sẽ thêm khi cần
            addView(translatedTextView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        } catch (e: Exception) {
            // Xử lý bất kỳ ngoại lệ nào trong quá trình khởi tạo
            android.util.Log.e("TranslationResultView", "Error initializing view: ${e.message}")
            e.printStackTrace()
        }
    }
    
    fun setShowOriginalText(show: Boolean) {
        try {
            if (show != showOriginalText) {
                showOriginalText = show
                if (show) {
                    // Thêm originalTextView vào đầu
                    if (originalTextView.parent == null) { // Kiểm tra nếu chưa được thêm vào
                        addView(originalTextView, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                    }
                    translatedTextView.setPadding(0, 16, 0, 0)
                } else {
                    // Xóa originalTextView nếu có
                    if (originalTextView.parent == this) { // Kiểm tra nếu là con của view này
                        removeView(originalTextView)
                    }
                    translatedTextView.setPadding(0, 0, 0, 0)
                }
                requestLayout()
            }
        } catch (e: Exception) {
            android.util.Log.e("TranslationResultView", "Error in setShowOriginalText: ${e.message}")
        }
    }

    fun setResult(original: String, translated: String) {
        try {
            // Kiểm tra null trước khi gán
            if (originalTextView != null) {
                originalTextView.text = original
            }
            if (translatedTextView != null) {
                translatedTextView.text = translated
            }
        } catch (e: Exception) {
            android.util.Log.e("TranslationResultView", "Error in setResult: ${e.message}")
        }
    }

    fun setOnResultClickListener(listener: (View) -> Unit) {
        try {
            setOnClickListener(listener)
        } catch (e: Exception) {
            android.util.Log.e("TranslationResultView", "Error in setOnResultClickListener: ${e.message}")
        }
    }
}

/**
 * TextView tùy chỉnh với viền văn bản để dễ đọc trên mọi nền
 * Cải tiến giống Google Lens, với viền mượt mà và rõ ràng hơn
 */
class TextOutlineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextView(context, attrs, defStyleAttr) {
    
    // Khởi tạo Paint ngay tại thời điểm khai báo để đảm bảo không bao giờ là null
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeWidth = 2.5f // Giảm độ dày viền xuống một chút để tăng tính thẩm mỹ
    
    init {
        // Cấu hình paint cho viền
        strokePaint.apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
            strokeWidth = this@TextOutlineView.strokeWidth
            isDither = true
            // Thiết lập textSize và typeface sau khi đã đảm bảo paint không null
            textSize = this@TextOutlineView.textSize
            typeface = this@TextOutlineView.typeface
        }
        
        // Cấu hình paint cho nội dung văn bản
        fillPaint.apply {
            style = Paint.Style.FILL
            color = Color.WHITE
            isDither = true
            // Thiết lập textSize và typeface sau khi đã đảm bảo paint không null
            textSize = this@TextOutlineView.textSize
            typeface = this@TextOutlineView.typeface
        }
        
        // Thêm đổ bóng cho văn bản
        setShadowLayer(2f, 0f, 1f, Color.parseColor("#88000000"))
    }
    
    override fun onDraw(canvas: Canvas) {
        try {
            // Lưu trạng thái và chuẩn bị văn bản
            val textColor = currentTextColor
            val currentText = text?.toString() ?: return  // Bảo vệ khỏi null text
            
            // Lấy thông số vẽ
            val x = totalPaddingLeft.toFloat()
            val y = baseline.toFloat()
            
            // Cập nhật textSize cho các paint theo textSize của TextView
            strokePaint.textSize = textSize
            fillPaint.textSize = textSize
            
            // Cập nhật typeface - kiểm tra null trước khi gán
            val tf = typeface
            strokePaint.typeface = tf
            fillPaint.typeface = tf
            
            // Vẽ viền với nhiều lớp để tạo hiệu ứng mượt mà hơn - giống kiểu Google Lens
            strokePaint.strokeWidth = strokeWidth
            strokePaint.color = Color.BLACK
            canvas.drawText(currentText, x, y, strokePaint)
            
            // Vẽ lớp viền thứ hai mỏng hơn
            strokePaint.strokeWidth = strokeWidth / 2
            canvas.drawText(currentText, x, y, strokePaint)
            
            // Vẽ nội dung văn bản
            fillPaint.color = Color.WHITE
            canvas.drawText(currentText, x, y, fillPaint)
            
            // Không gọi super.onDraw vì chúng ta tự xử lý việc vẽ văn bản
        } catch (e: Exception) {
            // Xử lý lỗi khi vẽ - gọi super.onDraw để có hiển thị mặc định
            android.util.Log.e("TextOutlineView", "Error during custom drawing: ${e.message}")
            super.onDraw(canvas)
        }
    }
    
    // Ghi đè setTextColor để cập nhật cả fillPaint
    override fun setTextColor(color: Int) {
        super.setTextColor(color)
        if (fillPaint != null) { // Kiểm tra null trước khi sử dụng
            fillPaint.color = color
            invalidate() // Yêu cầu vẽ lại
        }
    }
    
    // Ghi đè setTypeface để cập nhật cả hai paint
    override fun setTypeface(tf: Typeface?) {
        super.setTypeface(tf)
        if (strokePaint != null && fillPaint != null) { // Kiểm tra null trước khi sử dụng
            strokePaint.typeface = tf
            fillPaint.typeface = tf
            invalidate() // Yêu cầu vẽ lại
        }
    }
}
