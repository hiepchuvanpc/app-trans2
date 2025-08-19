package com.example.transapp.util

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.transapp.TranslationApplication
import android.app.AlertDialog

/**
 * Utility để hiển thị thông báo cảnh báo liên quan đến OCR
 * khi người dùng thử dịch ngôn ngữ tượng hình
 */
object OcrWarningManager {
    
    private const val TAG = "OcrWarningManager"
    
    // Danh sách ngôn ngữ tượng hình cần cảnh báo
    private val asianLanguages = setOf("zh-CN", "zh-TW", "ja", "ko", "th")
    
    // Dùng để theo dõi nếu đã hiển thị cảnh báo để tránh hiện quá nhiều
    private var warningShownTimestamp = 0L
    
    /**
     * Kiểm tra và hiển thị thông báo nếu ngôn ngữ nguồn là ngôn ngữ tượng hình
     * @param context Context để hiển thị Toast
     * @param sourceLanguage Mã ngôn ngữ nguồn hiện tại
     * @return true nếu đã hiển thị cảnh báo, false nếu không
     */
    fun checkAndShowWarningIfNeeded(context: Context, sourceLanguage: String): Boolean {
        // Không hiển thị thông báo cảnh báo nữa
        Log.d(TAG, "OCR detection for language: $sourceLanguage")
        return false
    }
    
    /**
     * Hiển thị thông báo cảnh báo cụ thể khi phân tích ảnh và không có text nào được nhận diện
     */
    fun showNoTextDetectedWarning(context: Context, sourceLanguage: String) {
        val message = "Không phát hiện văn bản nào trên màn hình.\n\nVui lòng thử với màn hình khác hoặc điều chỉnh cài đặt."
        
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    
    /**
     * Lấy tên hiển thị cho mã ngôn ngữ
     */
    private fun getLanguageDisplayName(languageCode: String): String {
        return when(languageCode) {
            "zh-CN" -> "Trung Quốc (giản thể)"
            "zh-TW" -> "Trung Quốc (phồn thể)" 
            "ja" -> "Nhật Bản"
            "ko" -> "Hàn Quốc"
            "th" -> "Thái Lan"
            "vi" -> "Việt Nam"
            "en" -> "Anh"
            "fr" -> "Pháp"
            "de" -> "Đức"
            "es" -> "Tây Ban Nha"
            "it" -> "Ý"
            "pt" -> "Bồ Đào Nha"
            "ru" -> "Nga"
            "ar" -> "Ả Rập"
            "auto" -> "Tự động"
            else -> languageCode
        }
    }
    
    /**
     * Hiển thị hộp thoại chi tiết về giới hạn OCR với ngôn ngữ tượng hình
     */
    fun showDetailedOcrLimitationsDialog(context: Context) {
        try {
            AlertDialog.Builder(context)
                .setTitle("Giới hạn OCR")
                .setMessage(
                    "Ứng dụng hiện tại sử dụng ML Kit TextRecognition với cấu hình mặc định, " +
                    "chủ yếu tối ưu cho nhận dạng chữ Latin (như tiếng Anh, Việt).\n\n" +
                    "Với ngôn ngữ tượng hình (Trung, Nhật, Hàn...), OCR có thể:\n" +
                    "• Không nhận dạng được chữ\n" +
                    "• Nhận dạng sai hoặc thiếu\n" +
                    "• Phân tích không đúng cấu trúc văn bản\n\n" +
                    "Đây là giới hạn của công nghệ OCR hiện tại, không phải lỗi ứng dụng."
                )
                .setPositiveButton("Đã hiểu", null)
                .show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing limitations dialog", e)
        }
    }
    
    /**
     * Kiểm tra xem ảnh có chứa phần lớn là chữ tượng hình không
     * Có thể mở rộng trong tương lai với ML Kit nhận dạng ngôn ngữ
     */
    fun detectPotentialAsianScript(bitmap: Bitmap): Boolean {
        // Có thể triển khai thuật toán phát hiện ngôn ngữ tượng hình dựa trên 
        // đặc điểm hình ảnh trong tương lai
        return false
    }
}
