package com.example.transapp.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.example.transapp.util.TranslationManager
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.graphics.Rect

/**
 * View container duy nhất để hiển thị tất cả các kết quả dịch
 * Tránh hiện tượng màn hình đen bằng cách sử dụng một view duy nhất với nền trong suốt
 * Hỗ trợ tối ưu hiển thị cho cả văn bản thông thường và ô thoại manga (ngang/dọc)
 */
class TranslationOverlayView(context: Context) : FrameLayout(context) {
    
    private var onCloseListener: (() -> Unit)? = null
    private val TAG = "TranslationOverlayView"
    
    // Thiết lập chế độ manga - mặc định là tắt
    private var mangaMode: Boolean = false
    
    init {
        // Đảm bảo nền HOÀN TOÀN trong suốt
        setBackgroundColor(Color.TRANSPARENT)
        
        // Bắt sự kiện chạm để người dùng có thể đóng overlay
        setOnClickListener {
            Log.d(TAG, "Overlay clicked, closing")
            onCloseListener?.invoke()
        }
    }
    
    /**
     * Bật/tắt chế độ dịch manga
     * Khi bật chế độ manga, thuật toán sẽ tối ưu hóa cho các ô thoại và văn bản dọc
     */
    fun setMangaMode(enabled: Boolean) {
        this.mangaMode = enabled
    }
    
    /**
     * Thiết lập danh sách kết quả dịch cần hiển thị
     */
    fun setResults(results: List<TranslationManager.TranslationResult>) {
        removeAllViews() // Xóa các kết quả cũ nếu có
        
        Log.d(TAG, "Setting ${results.size} translation results, manga mode: $mangaMode")
        
        for (result in results) {
            // Tạo container riêng cho mỗi kết quả
            val resultContainer = FrameLayout(context).apply {
                // Đặt nền bán trong suốt kiểu Google Lens
                // Điều chỉnh mức độ trong suốt dựa vào chế độ manga
                val backgroundColor = if (mangaMode) {
                    Color.parseColor("#C8000000") // 80% trong suốt, tối hơn cho manga
                } else {
                    Color.parseColor("#B3000000") // 70% trong suốt, màu đen thông thường
                }
                setBackgroundColor(backgroundColor)
            }
            
            // Phát hiện đặc điểm của vùng văn bản
            val originalBounds = result.bounds
            val isVerticalText = detectVerticalTextDirection(originalBounds)
            val isMangaBubble = mangaMode && detectMangaBubble(originalBounds)
            
            // Tạo TextView cho kết quả dịch với viền để dễ đọc
            val textView = TextView(context).apply {
                text = result.translatedText
                setTextColor(Color.WHITE)
                
                // Tính toán kích thước chữ ban đầu dựa trên kích thước vùng
                val initialTextSize = calculateInitialTextSize(originalBounds)
                textSize = initialTextSize
                
                // Điều chỉnh font chữ và độ đậm phù hợp với loại văn bản
                if (mangaMode) {
                    // Sử dụng font phù hợp với manga
                    typeface = if (isVerticalText) {
                        Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    } else {
                        Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    }
                } else {
                    typeface = Typeface.DEFAULT_BOLD
                }
                
                // Điều chỉnh padding dựa trên loại văn bản và kích thước vùng
                val paddingHorizontal = if (isMangaBubble) 8 else 16
                val paddingVertical = if (isMangaBubble) 4 else 8
                setPadding(paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical)
                
                // Điều chỉnh gravity dựa trên hướng văn bản
                gravity = if (isVerticalText) {
                    // Văn bản dọc trong manga thường căn lề phải hoặc giữa
                    Gravity.CENTER_VERTICAL or Gravity.RIGHT
                } else if (isMangaBubble) {
                    // Ô thoại manga nên căn giữa
                    Gravity.CENTER
                } else {
                    // Văn bản thông thường
                    Gravity.CENTER
                }
                
                // Thêm đổ bóng để văn bản nổi bật hơn
                val shadowRadius = if (mangaMode) 3f else 2f
                setShadowLayer(shadowRadius, 0f, 1f, Color.BLACK)
                
                // Thiết lập chức năng tự động điều chỉnh kích thước chữ
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setAutoSizeTextTypeUniformWithConfiguration(
                        8,  // Min text size nhỏ hơn cho manga (sp)
                        26, // Max text size (sp)
                        1,  // Step granularity
                        TypedValue.COMPLEX_UNIT_SP
                    )
                }
                
                // Thiết lập tự động xuống dòng
                val lineCount = calculateOptimalLineCount(originalBounds)
                setLines(lineCount)
                maxLines = lineCount
                
                // Thiết lập hướng văn bản cho manga
                if (mangaMode && isVerticalText) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                        // Thiết lập hướng văn bản phù hợp cho văn bản dọc
                        textDirection = View.TEXT_DIRECTION_RTL
                    }
                }
                
                // Nếu văn bản bị cắt, hiển thị dấu "..." ở cuối
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            
            // Thêm TextView vào container với khả năng điều chỉnh kích thước
            val textViewParams = LayoutParams(
                if (isVerticalText) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT, 
                if (isVerticalText) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            resultContainer.addView(textView, textViewParams)
            
            // Thêm listener để điều chỉnh kích thước chữ sau khi TextView được layout
            textView.post {
                // Tính toán và điều chỉnh kích thước chữ để vừa vặn với container
                adjustTextSizeToFit(textView, originalBounds)
            }
            
            // Tính toán kích thước container dựa trên bounds gốc và loại văn bản
            val paddingFactor = if (mangaMode) {
                // Manga cần ít padding hơn để tối đa hóa không gian
                if (isMangaBubble) 0.05f else 0.08f // 5-8% padding cho manga
            } else {
                0.1f // 10% padding cho văn bản thông thường
            }
            
            val paddingX = (originalBounds.width() * paddingFactor).toInt()
            val paddingY = (originalBounds.height() * paddingFactor).toInt()
            
            // Tạo LayoutParams để định vị container
            val containerParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                // Đặt vị trí dựa trên tọa độ gốc, có tính đến padding
                leftMargin = originalBounds.left - paddingX/2
                topMargin = originalBounds.top - paddingY/2
                gravity = Gravity.TOP or Gravity.START
            }
            
            // Thêm container vào view chính
            addView(resultContainer, containerParams)
            
            // Log thông tin để debug
            val textDirection = if (isVerticalText) "dọc" else "ngang"
            val textType = if (isMangaBubble) "ô thoại manga" else "văn bản thường"
            Log.d(TAG, "Added result at (${containerParams.leftMargin}, ${containerParams.topMargin}): " +
                      "\"${result.translatedText}\", hướng: $textDirection, loại: $textType")
        }
    }
    

    
    /**
     * Interface callback cho sự kiện đóng overlay
     */
    interface OnCloseListener {
        fun onClose()
    }
    
    /**
     * Đặt listener để thông báo khi overlay cần đóng
     */
    fun setOnCloseListener(listener: OnCloseListener) {
        this.onCloseListener = { listener.onClose() }
    }
    
    /**
     * Phương thức tiện ích để đặt listener dưới dạng lambda
     */
    fun setOnCloseListener(listener: () -> Unit) {
        this.onCloseListener = listener
    }
    
    /**
     * Tính toán kích thước chữ phù hợp dựa trên kích thước vùng văn bản gốc
     * @param bounds Vùng bao của văn bản gốc
     * @return Kích thước chữ phù hợp (đơn vị sp)
     */
    private fun calculateInitialTextSize(bounds: Rect): Float {
        // Tính kích thước vùng
        val width = bounds.width()
        val height = bounds.height()
        
        // Tính diện tích vùng
        val area = width * height
        
        // Tính tỷ lệ chiều dài/chiều rộng để xác định hình dạng của vùng
        val aspectRatio = width.toFloat() / height.toFloat()
        
        // Phát hiện xem có phải là ô thoại manga không
        val isMangaBubble = detectMangaBubble(bounds)
        
        // Phát hiện hướng văn bản: ngang hay dọc
        val isVerticalText = detectVerticalTextDirection(bounds)
        
        // Hệ số điều chỉnh dựa trên loại văn bản
        val typeAdjustment = when {
            isMangaBubble -> 0.9f  // Ô thoại manga thường cần chữ nhỏ hơn để vừa vặn
            isVerticalText -> 0.85f // Văn bản dọc thường cần chữ nhỏ hơn
            else -> 1.0f
        }
        
        // Điều chỉnh kích thước chữ dựa trên diện tích, tỷ lệ cạnh và loại văn bản
        val baseSize = when {
            area < 6000 -> 9f // Vùng cực nhỏ (ô thoại manga nhỏ)
            area < 12000 -> {
                if (aspectRatio > 2.0) 10f 
                else if (aspectRatio < 0.5) 11f // Vùng hẹp và cao
                else 11f // Vùng rất nhỏ
            }
            area < 25000 -> {
                if (aspectRatio > 2.0) 12f 
                else if (aspectRatio < 0.5) 13f
                else 13f // Vùng nhỏ
            }
            area < 50000 -> {
                if (aspectRatio > 2.0) 13f 
                else if (aspectRatio < 0.5) 14f
                else 14f // Vùng trung bình
            }
            area < 80000 -> {
                if (aspectRatio > 2.0) 15f 
                else if (aspectRatio < 0.5) 16f
                else 16f // Vùng lớn
            }
            area < 120000 -> {
                if (aspectRatio > 2.0) 17f 
                else if (aspectRatio < 0.5) 18f
                else 18f // Vùng rất lớn
            }
            else -> {
                if (aspectRatio > 2.0) 19f 
                else if (aspectRatio < 0.5) 21f
                else 20f // Vùng cực lớn
            }
        }
        
        // Áp dụng hệ số điều chỉnh và trả về kết quả
        return baseSize * typeAdjustment
    }
    
    /**
     * Phát hiện xem vùng có phải là ô thoại manga không
     * Ô thoại manga thường có đặc điểm: hình oval hoặc tròn, 
     * hoặc có tỷ lệ chiều rộng/chiều cao đặc biệt
     */
    private fun detectMangaBubble(bounds: Rect): Boolean {
        val width = bounds.width()
        val height = bounds.height()
        val area = width * height
        val aspectRatio = width.toFloat() / height.toFloat()
        
        // Ô thoại manga thường có kích thước vừa phải và hơi tròn
        return (area < 60000 && (aspectRatio in 0.7..1.5)) || 
               // Hoặc là ô thoại hình oval ngang
               (area < 80000 && aspectRatio in 1.5..2.5) ||
               // Hoặc là ô thoại hình oval dọc
               (area < 80000 && aspectRatio in 0.4..0.7)
    }
    
    /**
     * Phát hiện xem văn bản có hướng dọc không (như trong manga Nhật, Trung)
     * Văn bản dọc thường có đặc điểm: chiều cao lớn hơn chiều rộng nhiều
     */
    private fun detectVerticalTextDirection(bounds: Rect): Boolean {
        val width = bounds.width()
        val height = bounds.height()
        val aspectRatio = width.toFloat() / height.toFloat()
        
        // Văn bản dọc thường có tỷ lệ chiều rộng/chiều cao nhỏ
        return aspectRatio < 0.6
    }
    
    /**
     * Tính toán số dòng tối ưu dựa vào chiều cao của vùng và hướng văn bản
     */
    private fun calculateOptimalLineCount(bounds: Rect): Int {
        val width = bounds.width()
        val height = bounds.height()
        
        // Phát hiện hướng văn bản: ngang hay dọc
        val isVerticalText = detectVerticalTextDirection(bounds)
        
        // Nếu là văn bản dọc, số dòng sẽ tính khác
        if (isVerticalText) {
            // Với văn bản dọc, "dòng" thực chất là số cột
            val estimatedColumnWidth = 30 // Ước tính chiều rộng mỗi cột văn bản dọc
            return (width / estimatedColumnWidth).coerceIn(1, 6)
        }
        
        // Với văn bản ngang thông thường
        val aspectRatio = width.toFloat() / height.toFloat()
        
        // Điều chỉnh ước tính chiều cao mỗi dòng dựa trên kích thước vùng
        val estimatedLineHeight = when {
            height < 40 -> 15
            height < 80 -> 25
            height < 150 -> 35
            else -> 45
        }
        
        // Tính toán số dòng tối đa dựa trên chiều cao
        var lineCount = (height / estimatedLineHeight).coerceIn(1, 10)
        
        // Điều chỉnh thêm dựa trên tỷ lệ chiều dài/chiều rộng
        when {
            aspectRatio > 3.5 -> {
                // Vùng rất rộng, giảm số dòng
                lineCount = lineCount.coerceAtMost(2)
            }
            aspectRatio > 2.5 -> {
                // Vùng rộng, giới hạn số dòng
                lineCount = lineCount.coerceAtMost(3)
            }
            aspectRatio < 0.3 -> {
                // Vùng rất cao, tăng số dòng
                lineCount = lineCount.coerceAtLeast(4).coerceAtMost(10)
            }
            aspectRatio < 0.5 -> {
                // Vùng cao, tăng số dòng
                lineCount = lineCount.coerceAtLeast(3)
            }
        }
        
        // Phát hiện nếu là ô thoại manga
        if (detectMangaBubble(bounds)) {
            // Ô thoại manga thường có ít dòng hơn
            lineCount = (lineCount * 0.8f).toInt().coerceAtLeast(1)
        }
        
        return lineCount
    }
    
    /**
     * Điều chỉnh kích thước chữ để vừa vặn với container
     * Được cải tiến để hỗ trợ cả văn bản ngang và dọc trong manga
     * @param textView TextView cần điều chỉnh
     * @param bounds Vùng giới hạn ban đầu
     */
    private fun adjustTextSizeToFit(textView: TextView, bounds: Rect) {
        // Chỉ thực hiện điều chỉnh nếu TextView đã được layout
        if (textView.width == 0 || textView.height == 0) return
        
        val text = textView.text.toString()
        if (text.isEmpty()) return
        
        // Tính chiều cao và chiều rộng giới hạn (có tính đến padding)
        val maxWidth = bounds.width() - (textView.paddingLeft + textView.paddingRight)
        val maxHeight = bounds.height() - (textView.paddingTop + textView.paddingBottom)
        
        // Phát hiện hướng văn bản và loại văn bản
        val isVerticalText = detectVerticalTextDirection(bounds)
        val isMangaBubble = detectMangaBubble(bounds)
        
        // Phân tích đặc điểm văn bản để điều chỉnh tốt hơn
        val textLength = text.length
        val wordCount = text.split("\\s+".toRegex()).size
        val avgWordLength = if (wordCount > 0) textLength.toFloat() / wordCount else textLength.toFloat()
        
        // Phân tích ngôn ngữ để điều chỉnh phù hợp
        val hasSpecialChars = hasEastAsianCharacters(text) // Phát hiện ký tự Đông Á (Nhật, Trung, Hàn)
        val languageAdjustment = when {
            hasSpecialChars -> 0.9f  // Ký tự Đông Á thường cần nhiều không gian hơn
            avgWordLength < 3 -> 1.1f // Từ ngắn (tiếng Anh, tiếng Việt...)
            avgWordLength > 8 -> 0.85f // Từ dài (tiếng Đức, tiếng Phần Lan...)
            else -> 1.0f
        }
        
        // Tính tỷ lệ điều chỉnh dựa trên đặc điểm văn bản
        val textSizeAdjustFactor = when {
            // Điều chỉnh theo độ dài văn bản
            textLength < 8 -> 1.15f   // Văn bản cực ngắn
            textLength < 15 -> 1.05f  // Văn bản rất ngắn
            textLength < 30 -> 1.0f   // Văn bản ngắn
            textLength < 60 -> 0.9f   // Văn bản vừa
            textLength < 120 -> 0.8f  // Văn bản dài
            textLength < 250 -> 0.7f  // Văn bản rất dài
            else -> 0.6f              // Văn bản cực dài
        } * languageAdjustment * when {
            // Điều chỉnh thêm dựa trên loại văn bản
            isMangaBubble && textLength > 40 -> 0.8f // Ô thoại manga với nhiều chữ
            isMangaBubble -> 0.9f               // Ô thoại manga thông thường
            isVerticalText -> 0.85f             // Văn bản dọc
            else -> 1.0f
        }
        
        // Xác định kích thước chữ ban đầu dựa trên kích thước vùng
        val baseTextSize = calculateInitialTextSize(bounds)
        
        // Áp dụng hệ số điều chỉnh
        var adjustedTextSize = baseTextSize * textSizeAdjustFactor
        
        // Giới hạn kích thước chữ trong khoảng hợp lý
        adjustedTextSize = adjustedTextSize.coerceIn(8f, 26f)
        
        // Thiết lập hướng văn bản nếu phát hiện là văn bản dọc
        if (isVerticalText) {
            // Đặt hướng văn bản thành dọc (từ trên xuống dưới)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                textView.textDirection = View.TEXT_DIRECTION_RTL // Thiết lập RTL để hỗ trợ văn bản dọc tốt hơn
            }
        }
        
        // Đặt kích thước chữ mới
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, adjustedTextSize)
        
        // Sau khi đặt kích thước chữ mới, kiểm tra lại và điều chỉnh thêm nếu cần
        textView.post {
            try {
                // Đo lại kích thước thực tế của văn bản sau khi đã render
                val paint = textView.paint
                val textWidth = paint.measureText(text)
                val textHeight = textView.lineCount * textView.lineHeight
                
                // Kiểm tra xem văn bản có bị tràn không
                val widthOverflow = textWidth > maxWidth * 1.1f
                val heightOverflow = textHeight > maxHeight
                
                // Nếu chữ bị tràn, tiếp tục điều chỉnh
                if (widthOverflow || heightOverflow) {
                    // Mức độ điều chỉnh phụ thuộc vào mức độ tràn
                    val widthRatio = if (widthOverflow) textWidth / (maxWidth * 1.1f) else 1.0f
                    val heightRatio = if (heightOverflow) textHeight.toFloat() / maxHeight else 1.0f
                    val overflowRatio = maxOf(widthRatio, heightRatio)
                    
                    val reductionFactor = when {
                        overflowRatio > 1.8 -> 0.6f  // Tràn cực nhiều
                        overflowRatio > 1.5 -> 0.7f  // Tràn nhiều
                        overflowRatio > 1.2 -> 0.8f  // Tràn vừa
                        else -> 0.9f                 // Tràn nhẹ
                    }
                    
                    // Áp dụng điều chỉnh
                    val finalTextSize = (adjustedTextSize * reductionFactor).coerceIn(8f, 26f)
                    textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, finalTextSize)
                    
                    // Thực hiện điều chỉnh lần thứ hai nếu cần
                    textView.post {
                        try {
                            // Đo lại lần nữa
                            val newTextWidth = textView.paint.measureText(text)
                            val newTextHeight = textView.lineCount * textView.lineHeight
                            
                            // Nếu vẫn tràn nhiều, áp dụng điều chỉnh thêm một lần nữa
                            if (newTextWidth > maxWidth * 1.15f || newTextHeight > maxHeight * 1.1f) {
                                val finalFinalSize = (finalTextSize * 0.85f).coerceIn(8f, 26f)
                                textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, finalFinalSize)
                                Log.d(TAG, "Second adjustment: $finalTextSize to $finalFinalSize")
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error in second text adjustment: ${e.message}")
                        }
                    }
                    
                    Log.d(TAG, "Adjusted text size from $adjustedTextSize to $finalTextSize due to overflow ratio $overflowRatio")
                }
                
                // Nếu là ô thoại manga, thêm kiểm tra cuối cùng
                if (isMangaBubble) {
                    // Ô thoại manga thường không thể chứa quá nhiều chữ
                    // Nếu có nhiều dòng, giảm thêm kích thước chữ
                    if (textView.lineCount > 3) {
                        val mangaTextSize = adjustedTextSize * 0.85f
                        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, mangaTextSize)
                        Log.d(TAG, "Manga bubble adjustment: $adjustedTextSize to $mangaTextSize")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in post-adjustment of text size: ${e.message}")
            }
        }
    }
    
    /**
     * Phát hiện nếu chuỗi văn bản chứa ký tự đặc biệt của các ngôn ngữ Đông Á
     * (Tiếng Trung, tiếng Nhật, tiếng Hàn)
     */
    private fun hasEastAsianCharacters(text: String): Boolean {
        val regex = Regex("[\u4E00-\u9FFF\u3040-\u309F\u30A0-\u30FF\uAC00-\uD7AF]")
        return regex.containsMatchIn(text)
    }
    
    /**
     * Xử lý sự kiện chạm để ngăn chặn các sự kiện truyền xuống views bên dưới
     * nếu chạm vào khu vực có kết quả dịch
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Xác định xem chạm có trúng vào khu vực hiển thị kết quả không
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val touchX = event.x
            val touchY = event.y
            
            // Nếu chạm vào khu vực có kết quả
            if (touchX >= child.left && touchX <= child.right &&
                touchY >= child.top && touchY <= child.bottom) {
                
                // Nếu là sự kiện chạm kết thúc (ACTION_UP), thông báo đóng overlay
                if (event.action == MotionEvent.ACTION_UP) {
                    onCloseListener?.invoke()
                }
                return true // Tiêu thụ sự kiện, không truyền xuống view bên dưới
            }
        }
        
        // Nếu chạm vào khu vực trống (không có kết quả)
        if (event.action == MotionEvent.ACTION_UP) {
            onCloseListener?.invoke() // Đóng overlay khi chạm vào bất kỳ đâu
        }
        
        return true // Luôn tiêu thụ sự kiện touch để có thể đóng overlay
    }
}
