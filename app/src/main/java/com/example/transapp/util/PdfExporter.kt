package com.example.transapp.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tiện ích xuất kết quả dịch thành file PDF
 */
class PdfExporter(private val context: Context) {
    companion object {
        private const val TAG = "PdfExporter"
        private const val FILE_PROVIDER_AUTHORITY = "com.example.transapp.fileprovider"
    }
    
    /**
     * Tạo file PDF từ danh sách kết quả dịch
     * @param results Danh sách kết quả dịch
     * @return Đường dẫn đến file PDF được tạo, hoặc null nếu có lỗi
     */
    fun exportTranslationsToPdf(
        results: List<com.example.transapp.util.TranslationManager.TranslationResult>
    ): File? {
        if (results.isEmpty()) {
            Log.e(TAG, "No translation results to export")
            return null
        }
        
        try {
            // Tạo tên file dựa trên thời gian hiện tại
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "translation_$timestamp.pdf"
            
            // Tạo đường dẫn file trong thư mục Documents
            val storageDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            val pdfFile = File(storageDir, fileName)
            
            // Tạo tài liệu PDF mới
            val document = PdfDocument()
            
            // Kích thước A4
            val pageWidth = 595 // ~ 210mm
            val pageHeight = 842 // ~ 297mm
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            
            // Các thuộc tính để vẽ
            val titlePaint = Paint().apply {
                color = Color.BLACK
                textSize = 18f
                isFakeBoldText = true
            }
            val headerPaint = Paint().apply {
                color = Color.DKGRAY
                textSize = 14f
                isFakeBoldText = true
            }
            val textPaint = Paint().apply {
                color = Color.BLACK
                textSize = 12f
            }
            val translatedPaint = Paint().apply {
                color = Color.rgb(0, 102, 204) // Màu xanh dương đậm
                textSize = 12f
            }
            val linePaint = Paint().apply {
                color = Color.LTGRAY
                strokeWidth = 1f
                style = Paint.Style.STROKE
            }
            
            // Vẽ tiêu đề
            canvas.drawText("Kết Quả Dịch Thuật", 50f, 50f, titlePaint)
            canvas.drawText("Ngày tạo: ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())}", 50f, 75f, textPaint)
            
            // Vẽ đường kẻ phân cách
            canvas.drawLine(50f, 85f, pageWidth - 50f, 85f, linePaint)
            
            // Vẽ header
            canvas.drawText("Văn Bản Gốc", 50f, 110f, headerPaint)
            canvas.drawText("Văn Bản Đã Dịch", 300f, 110f, headerPaint)
            canvas.drawLine(50f, 120f, pageWidth - 50f, 120f, linePaint)
            
            // Vị trí bắt đầu cho các kết quả dịch
            var yPosition = 150f
            
            // Thêm từng cặp văn bản gốc và dịch
            for (result in results) {
                // Giới hạn độ dài văn bản để tránh tràn trang
                val originalText = limitTextLength(result.originalText, 200)
                val translatedText = limitTextLength(result.translatedText, 200)
                
                // Vẽ văn bản gốc
                canvas.drawText(originalText, 50f, yPosition, textPaint)
                
                // Vẽ văn bản dịch
                canvas.drawText(translatedText, 300f, yPosition, translatedPaint)
                
                // Cập nhật vị trí cho mục tiếp theo
                yPosition += 40f
                
                // Vẽ đường kẻ phân cách giữa các mục
                canvas.drawLine(50f, yPosition - 10f, pageWidth - 50f, yPosition - 10f, linePaint)
                
                // Kiểm tra nếu còn đủ không gian cho mục tiếp theo
                if (yPosition > pageHeight - 100) {
                    // Kết thúc trang hiện tại
                    document.finishPage(page)
                    
                    // Tạo trang mới
                    val newPageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, document.pages.size + 1).create()
                    val newPage = document.startPage(newPageInfo)
                    
                    // Reset canvas và vị trí
                    canvas.save()
                    canvas.restore()
                    canvas = newPage.canvas
                    yPosition = 50f
                    
                    // Vẽ header cho trang mới
                    canvas.drawText("Văn Bản Gốc", 50f, 30f, headerPaint)
                    canvas.drawText("Văn Bản Đã Dịch", 300f, 30f, headerPaint)
                    canvas.drawLine(50f, 40f, pageWidth - 50f, 40f, linePaint)
                    yPosition += 20f
                }
            }
            
            // Kết thúc trang và đóng tài liệu
            document.finishPage(page)
            
            // Ghi file
            FileOutputStream(pdfFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            
            Log.d(TAG, "PDF exported successfully to ${pdfFile.absolutePath}")
            
            return pdfFile
        } catch (e: Exception) {
            Log.e(TAG, "Error exporting PDF: ${e.message}")
            e.printStackTrace()
            return null
        }
    }
    
    /**
     * Giới hạn độ dài của văn bản để phù hợp với kích thước PDF
     */
    private fun limitTextLength(text: String, maxLength: Int): String {
        return if (text.length > maxLength) {
            text.substring(0, maxLength) + "..."
        } else {
            text
        }
    }
    
    /**
     * Chia văn bản thành các dòng để phù hợp với chiều rộng cho phép
     * @param text Văn bản cần chia
     * @param maxWidth Chiều rộng tối đa (px)
     * @param paint Paint được sử dụng để đo văn bản
     * @return Danh sách các dòng đã chia
     */
    private fun wrapText(text: String, maxWidth: Float, paint: Paint): List<String> {
        val result = mutableListOf<String>()
        val words = text.split(" ")
        var currentLine = StringBuilder()
        
        for (word in words) {
            val testLine = if (currentLine.isEmpty()) word else "${currentLine} $word"
            val measure = Rect()
            paint.getTextBounds(testLine, 0, testLine.length, measure)
            
            if (measure.width() <= maxWidth) {
                currentLine = StringBuilder(testLine)
            } else {
                if (currentLine.isNotEmpty()) {
                    result.add(currentLine.toString())
                }
                currentLine = StringBuilder(word)
            }
        }
        
        if (currentLine.isNotEmpty()) {
            result.add(currentLine.toString())
        }
        
        return result
    }
}
