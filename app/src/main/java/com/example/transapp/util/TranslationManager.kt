package com.example.transapp.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import com.example.transapp.TranslationApplication
import com.example.transapp.config.ModelConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * Class quản lý OCR và dịch thuật
 * Sử dụng ML Kit cho OCR và một placeholder API cho dịch thuật
 * Hỗ trợ dịch tại chỗ (in-place translation) - hiển thị kết quả dịch tại vị trí gốc
 */
class TranslationManager(private val context: Context) {
    companion object {
        private const val TAG = "TranslationManager"

        @Volatile private var instance: TranslationManager? = null

        fun getInstance(context: Context): TranslationManager {
            return instance ?: synchronized(this) {
                instance ?: TranslationManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    // Sử dụng CachedThreadPool để có thể xử lý nhiều yêu cầu dịch song song
    private val executorService = Executors.newCachedThreadPool()

    // Kiểm tra và tạo lại executorService nếu đã bị shutdown
    private fun ensureExecutorService() {
        if (executorService.isShutdown || executorService.isTerminated) {
            Log.d(TAG, "ExecutorService was shutdown, creating a new one")
            // Sử dụng reflection để thay đổi giá trị executorService
            try {
                val field = this::class.java.getDeclaredField("executorService")
                field.isAccessible = true
                field.set(this, Executors.newCachedThreadPool())
            } catch (e: Exception) {
                Log.e(TAG, "Error recreating executor service: ${e.message}")
            }
        }
    }

    /**
     * Interface callback cho quá trình OCR
     */
    // Lớp để chứa thông tin cho mỗi block text được nhận diện
    data class TextBlock(
        val text: String,
        val bounds: android.graphics.Rect
    )

    // Lớp chứa kết quả dịch cuối cùng cùng với vị trí gốc
    data class TranslationResult(
        val originalText: String,
        val translatedText: String,
        val bounds: Rect
    )

    interface OnTextRecognizedListener {
        // Phiên bản mới hỗ trợ trả về danh sách blocks với vị trí
        fun onTextRecognized(text: String, blocks: List<TextBlock> = emptyList())
        fun onError(error: String)
    }

    /**
     * Interface callback cho quá trình dịch thuật
     */
    interface OnTranslationListener {
        fun onTranslated(translatedText: String)
        fun onError(error: String)
    }

    /**
     * Interface callback cho quá trình nhận dạng và dịch kết hợp
     */
    interface OnRecognizeAndTranslateListener {
        fun onComplete(results: List<TranslationResult>)
        fun onError(error: String)
    }

    /**
     * Nhận dạng text trong ảnh (OCR) với cải tiến nhận dạng chính xác hơn
     * Đã được nâng cấp để hỗ trợ tốt hơn với chữ tượng hình và các ngôn ngữ khác
     */
    fun recognizeText(bitmap: Bitmap, listener: OnTextRecognizedListener) {
        try {
            if (bitmap.isRecycled) {
                listener.onError("Bitmap already recycled")
                return
            }
            
            // Kiểm tra và hiển thị cảnh báo nếu ngôn ngữ nguồn là chữ tượng hình
            val isAsianLanguage = sourceLanguage == "ja" || 
                               sourceLanguage == "zh-CN" || 
                               sourceLanguage == "zh-TW" || 
                               sourceLanguage == "ko" ||
                               sourceLanguage == "th"
            
            if (isAsianLanguage) {
                Log.d(TAG, "Using optimized settings for Asian languages")
                // Không hiển thị cảnh báo nữa
                // Mọi ngôn ngữ đều được xử lý bình thường
            }
            
            // Tiền xử lý ảnh để cải thiện OCR cho chữ tượng hình
            val processedBitmap = preprocessImageForOCR(bitmap)
            val image = InputImage.fromBitmap(processedBitmap, 0)

            Log.d(TAG, "Starting OCR with languages: source=$sourceLanguage, target=$targetLanguage")

            textRecognizer.process(image)
                .addOnSuccessListener { visionText ->
                    // Xử lý kết quả ngay cả khi không có block nào được phát hiện
                    if (visionText.textBlocks.isEmpty()) {
                        Log.w(TAG, "No text blocks detected in image")
                        // Hiển thị cảnh báo phù hợp với ngôn ngữ nguồn
                        OcrWarningManager.showNoTextDetectedWarning(context, sourceLanguage)
                        // Trả về danh sách rỗng thay vì báo lỗi
                        listener.onTextRecognized("", emptyList())
                        return@addOnSuccessListener
                    }

                    // Lấy toàn bộ text đã nhận dạng
                    val detectedText = visionText.text

                    if (detectedText.isBlank()) {
                        Log.w(TAG, "Detected text is blank")
                        listener.onTextRecognized("", emptyList())
                        return@addOnSuccessListener
                    }

                    // Tạo danh sách các blocks với vị trí - cải tiến nhận diện từng phần tử văn bản
                    val blocks = mutableListOf<TextBlock>()

                    // Thêm các text elements (văn bản nhỏ nhất) để tăng độ chính xác
                    for (block in visionText.textBlocks) {
                        // Log thông tin block để debug
                        Log.d(TAG, "Text block: \"${block.text}\", bounds: ${block.boundingBox}")
                        
                        // Thêm khối văn bản nguyên bản trước (để đảm bảo ngữ cảnh)
                        val blockBoundingBox = block.boundingBox
                        if (blockBoundingBox != null) {
                            blocks.add(TextBlock(block.text, blockBoundingBox))
                        }

                        // Xử lý từng dòng trong block
                        for (line in block.lines) {
                            // Tùy chọn: xử lý theo từng dòng thay vì block để tăng độ chính xác
                            Log.d(TAG, "  Line: \"${line.text}\", bounds: ${line.boundingBox}")

                            // Thêm cả dòng vào danh sách
                            val lineBoundingBox = line.boundingBox ?: continue
                            blocks.add(TextBlock(line.text, lineBoundingBox))
                            
                            // Xử lý từng phần tử trong dòng (elements) cho tất cả các ngôn ngữ
                            for (element in line.elements) {
                                val elementBoundingBox = element.boundingBox ?: continue

                                // Lọc các phần tử không phải chữ (như biểu tượng) với điều kiện nới lỏng hơn
                                if (isLikelyText(element.text)) {
                                    blocks.add(TextBlock(element.text, elementBoundingBox))
                                    Log.d(TAG, "    Element: \"${element.text}\", bounds: $elementBoundingBox")
                                }
                            }
                        }
                    }

                    Log.d(TAG, "Text recognized: $detectedText")
                    Log.d(TAG, "Found ${visionText.textBlocks.size} text blocks, created ${blocks.size} detailed text elements")

                    // Hậu xử lý văn bản đã nhận dạng
                    val processedBlocks = postprocessOcrResults(blocks, isAsianLanguage)
                    
                    // Nếu có ít nhất một block text, báo thành công với cả vị trí
                    listener.onTextRecognized(detectedText, processedBlocks)
                    
                    // Giải phóng bitmap đã xử lý nếu khác với bitmap gốc
                    if (processedBitmap != bitmap) {
                        processedBitmap.recycle()
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Error recognizing text: ${e.message}")
                    listener.onError("Error recognizing text: ${e.message}")
                    if (processedBitmap != bitmap) {
                        processedBitmap.recycle()
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during text recognition: ${e.message}")
            listener.onError("Exception during text recognition: ${e.message}")
        }
    }
    
    /**
     * Tiền xử lý ảnh để cải thiện OCR, đặc biệt cho chữ tượng hình
     */
    private fun preprocessImageForOCR(bitmap: Bitmap): Bitmap {
        try {
            // Kiểm tra xem có phải ảnh lớn để tránh xử lý không cần thiết
            if (bitmap.width > 2000 || bitmap.height > 2000) {
                return scaleBitmap(bitmap)
            }
            
            // Tạo bản sao để xử lý
            val processedBitmap = bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(processedBitmap)
            
            // Nếu là ngôn ngữ Đông Á, áp dụng xử lý riêng
            if (sourceLanguage == "ja" || sourceLanguage == "zh-CN" || sourceLanguage == "zh-TW" || sourceLanguage == "ko") {
                // Không cần xử lý nhiều cho ngôn ngữ Đông Á vì ML Kit đã tối ưu
                return processedBitmap
            }
            
            return processedBitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error preprocessing image: ${e.message}")
            return bitmap // Trả về bitmap gốc nếu có lỗi
        }
    }
    
    /**
     * Hậu xử lý kết quả OCR để cải thiện chất lượng văn bản nhận dạng
     */
    private fun postprocessOcrResults(blocks: List<TextBlock>, isAsianLanguage: Boolean): List<TextBlock> {
        val processedBlocks = mutableListOf<TextBlock>()
        
        for (block in blocks) {
            // Xử lý với ngôn ngữ Đông Á
            if (isAsianLanguage) {
                // Giữ nguyên các block cho ngôn ngữ Đông Á
                processedBlocks.add(block)
                continue
            }
            
            // Xử lý cho ngôn ngữ Latin
            val processedText = block.text.trim()
            if (processedText.isNotBlank()) {
                processedBlocks.add(TextBlock(processedText, block.bounds))
            }
        }
        
        return processedBlocks
    }

    /**
     * Kiểm tra nếu một chuỗi có khả năng là văn bản (không phải biểu tượng)
     * Đã cải tiến để hỗ trợ chữ tượng hình và các ngôn ngữ đặc biệt
     */
    private fun isLikelyText(text: String): Boolean {
        // Kiểm tra chiều dài tối thiểu
        if (text.length < 1) return false
        
        // Với chữ tượng hình (ví dụ: tiếng Nhật, Trung Quốc), chúng ta cần xử lý khác
        val isAsianScript = text.any { c -> 
            Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            Character.UnicodeBlock.of(c) == Character.UnicodeBlock.HIRAGANA ||
            Character.UnicodeBlock.of(c) == Character.UnicodeBlock.KATAKANA ||
            Character.UnicodeBlock.of(c) == Character.UnicodeBlock.HANGUL_SYLLABLES
        }
        
        // Nếu là chữ tượng hình, chúng ta chấp nhận nó là văn bản
        if (isAsianScript) {
            return true
        }

        // Đối với các văn bản khác, kiểm tra như trước
        // Kiểm tra xem văn bản có chứa chữ cái hay số không
        val hasLetterOrDigit = text.any { it.isLetterOrDigit() }

        // Kiểm tra tỷ lệ ký tự đặc biệt - nâng lên 70% để chấp nhận nhiều ký tự đặc biệt hơn
        val specialCharRatio = text.count { !it.isLetterOrDigit() }.toFloat() / text.length
        val tooManySpecialChars = specialCharRatio > 0.7 // Nâng lên 70% để linh hoạt hơn

        // Một số trường hợp đặc biệt - chấp nhận chuỗi có nhiều ký tự đặc biệt nếu dài
        val isLongSpecialText = text.length > 5 && text.any { it.isLetterOrDigit() }

        return hasLetterOrDigit && (!tooManySpecialChars || isLongSpecialText)
    }

    /**
     * Phân tích và chia nhỏ văn bản dịch thành các phần riêng biệt cho từng block
     * Sử dụng thuật toán phân chia thông minh dựa vào độ dài tương đối và cấu trúc câu
     */
    fun splitTranslationForBlocks(original: String, translated: String, blocks: List<TextBlock>): List<String> {
        val result = mutableListOf<String>()

        if (blocks.isEmpty()) {
            return result
        }

        // Trường hợp đơn giản: nếu chỉ có một block, trả về toàn bộ bản dịch
        if (blocks.size == 1) {
            result.add(translated)
            return result
        }

        // Trường hợp phức tạp: phân tích và chia nhỏ bản dịch
        try {
            // Tách cả văn bản gốc và bản dịch thành câu
            val originalSentences = splitIntoSentences(original)
            val translatedSentences = splitIntoSentences(translated)

            // Nếu số lượng câu bằng nhau, phân bổ tương đối
            if (originalSentences.size == translatedSentences.size && originalSentences.size == blocks.size) {
                // Trường hợp lý tưởng: mỗi block là một câu
                return translatedSentences
            }

            // Thuật toán phân bổ dựa trên tỷ lệ độ dài
            val blockLengths = blocks.map { it.text.length }
            val totalOriginalLength = blockLengths.sum().toFloat()

            // Tính toán tỷ lệ phần trăm của từng block so với tổng
            val blockRatios = blockLengths.map { it / totalOriginalLength }

            // Phân bổ văn bản dịch theo tỷ lệ tương đối
            var currentPos = 0
            for (i in blocks.indices) {
                val ratio = blockRatios[i]
                val translatedBlockLength = (translated.length * ratio).toInt()

                // Đảm bảo không vượt quá độ dài của văn bản dịch
                val endPos = minOf(currentPos + translatedBlockLength, translated.length)

                // Điều chỉnh vị trí kết thúc đến dấu câu gần nhất nếu có thể
                var adjustedEndPos = endPos
                if (endPos < translated.length) {
                    // Tìm dấu câu gần nhất (dấu chấm, dấu chấm hỏi, dấu chấm than, dấu phẩy)
                    val punctuationRegex = Regex("[.!?,;:]")
                    val match = punctuationRegex.find(translated, endPos)
                    val nextPunctuation = match?.range?.start ?: -1
                    if (nextPunctuation != -1 && nextPunctuation - endPos < 20) {
                        adjustedEndPos = nextPunctuation + 1
                    }
                }

                if (currentPos < translated.length) {
                    val blockTranslation = translated.substring(currentPos, minOf(adjustedEndPos, translated.length))
                    result.add(blockTranslation)
                    currentPos = adjustedEndPos
                } else {
                    // Nếu đã đến cuối văn bản dịch nhưng vẫn còn block, thêm chuỗi rỗng
                    result.add("")
                }
            }

            // Nếu vẫn còn phần văn bản dịch chưa được phân bổ, thêm vào block cuối cùng
            if (currentPos < translated.length && result.isNotEmpty()) {
                val lastIndex = result.size - 1
                result[lastIndex] = result[lastIndex] + translated.substring(currentPos)
            }

            Log.d(TAG, "Split translation into ${result.size} parts for ${blocks.size} blocks")
        } catch (e: Exception) {
            // Nếu có lỗi trong quá trình phân tích, trả về phương pháp đơn giản
            Log.e(TAG, "Error splitting translation: ${e.message}")

            // Phương pháp đơn giản: chia đều văn bản dịch cho các block
            for (block in blocks) {
                result.add(translated)
            }
        }

        return result
    }

    /**
     * Tách văn bản thành các câu dựa trên dấu câu
     */
    private fun splitIntoSentences(text: String): List<String> {
        // Regex phân tách câu đơn giản, có thể cần điều chỉnh để phù hợp với nhiều ngôn ngữ
        val sentenceRegex = Regex("(?<=[.!?])\\s+")
        val sentences = text.split(sentenceRegex).filter { it.isNotBlank() }
        return sentences
    }

    /**
     * Thu nhỏ kích thước bitmap để tăng tốc quá trình OCR
     * @param bitmap Bitmap gốc cần thu nhỏ
     * @param maxDimension Chiều dài tối đa cho kích thước mới (mặc định 1280px)
     * @return Bitmap đã được thu nhỏ hoặc bitmap gốc nếu đã đủ nhỏ
     */
    private fun scaleBitmap(
        bitmap: Bitmap,
        maxDimension: Int = 1280 // Giới hạn chiều lớn nhất là 1280px (cân bằng tốc độ và độ chính xác)
    ): Bitmap {
        if (bitmap.width <= maxDimension && bitmap.height <= maxDimension) {
            return bitmap // Không cần resize nếu ảnh đã nhỏ
        }

        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val newWidth: Int
        val newHeight: Int

        if (ratio > 1) { // Ảnh ngang
            newWidth = maxDimension
            newHeight = (newWidth / ratio).toInt()
        } else { // Ảnh dọc hoặc vuông
            newHeight = maxDimension
            newWidth = (newHeight * ratio).toInt()
        }

        Log.d(TAG, "Resizing bitmap from ${bitmap.width}x${bitmap.height} to ${newWidth}x${newHeight}")
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    /**
     * Kết hợp nhận dạng và dịch văn bản trong một lần gọi
     * Trả về các kết quả dịch riêng biệt cho từng khối văn bản
     * Đã được cải tiến để xử lý tốt hơn với nhiều ngôn ngữ khác nhau
     */
    fun recognizeAndTranslate(
        bitmap: Bitmap,
        fromLang: String,
        toLang: String,
        listener: OnRecognizeAndTranslateListener
    ) {
        if (bitmap.isRecycled) {
            listener.onError("Bitmap already recycled")
            return
        }
        
        // QUAN TRỌNG: Cập nhật ngay lập tức ngôn ngữ lưu trữ trong TranslationManager
        setLanguages(fromLang, toLang)
        
        // Thu nhỏ bitmap để tăng tốc OCR
        val startTime = System.currentTimeMillis()
        val scaledBitmap = scaleBitmap(bitmap)
        Log.d(TAG, "Bitmap scaling took ${System.currentTimeMillis() - startTime}ms")

        // Tiền xử lý ảnh cho OCR
        val processedBitmap = preprocessImageForOCR(scaledBitmap)
        val image = InputImage.fromBitmap(processedBitmap, 0)
        
            // Xác định xem có phải ngôn ngữ Đông Á không, nhưng không giới hạn xử lý
            val isAsianLanguage = fromLang == "ja" || 
                        fromLang == "zh-CN" || 
                        fromLang == "zh-TW" || 
                        fromLang == "ko" ||
                        fromLang == "th" ||
                        fromLang == "vi"
                        
            // Không hiển thị thông báo đặc biệt nữa, mọi ngôn ngữ đều được xử lý như nhau
            Log.d(TAG, "Processing language: $fromLang")
            Log.d(TAG, "Starting OCR+Translation with languages: $fromLang → $toLang (stored in manager: $sourceLanguage → $targetLanguage)")
        
        textRecognizer.process(image)
            .addOnSuccessListener { visionText ->
                if (visionText.textBlocks.isEmpty()) {
                    Log.d(TAG, "No text blocks detected in image")
                    // Trả về danh sách rỗng nếu không có text thay vì báo lỗi
                    listener.onComplete(emptyList())
                    return@addOnSuccessListener
                }

                // Thu thập các khối văn bản được nhận dạng
                val textBlocks = mutableListOf<TextBlock>()
                val ocrStartTime = System.currentTimeMillis()

                // Thu thập khối văn bản khác nhau dựa trên loại ngôn ngữ
                for (block in visionText.textBlocks) {
                    Log.d(TAG, "Text block: \"${block.text}\", bounds: ${block.boundingBox}")
                    
                    // Thêm block chính nếu có boundingBox
                    val blockBoundingBox = block.boundingBox
                    if (blockBoundingBox != null) {
                        textBlocks.add(TextBlock(block.text, blockBoundingBox))
                    }

                    // Thu thập chi tiết cho tất cả các ngôn ngữ
                    for (line in block.lines) {
                        val lineBoundingBox = line.boundingBox ?: continue
                        textBlocks.add(TextBlock(line.text, lineBoundingBox))
                        Log.d(TAG, "  Line: \"${line.text}\", bounds: ${lineBoundingBox}")
                        
                        // Thu thập cả elements cho mọi ngôn ngữ
                        for (element in line.elements) {
                            val elementBoundingBox = element.boundingBox ?: continue
                            if (isLikelyText(element.text)) {
                                textBlocks.add(TextBlock(element.text, elementBoundingBox))
                                Log.d(TAG, "    Element: \"${element.text}\", bounds: ${elementBoundingBox}")
                            }
                        }
                    }
                }
                
                Log.d(TAG, "OCR processing took ${System.currentTimeMillis() - ocrStartTime}ms for ${textBlocks.size} text blocks")

                // Lọc các block trùng lặp hoặc không hợp lệ
                val filteredBlocks = filterInvalidBlocks(textBlocks)
                Log.d(TAG, "Filtered down to ${filteredBlocks.size} valid blocks for translation")
                
                // Dịch từng khối văn bản riêng lẻ
                translateBlocks(filteredBlocks, fromLang, toLang, listener)
                
                // Giải phóng bitmap đã xử lý nếu không phải bitmap gốc
                if (processedBitmap != scaledBitmap) {
                    processedBitmap.recycle()
                }
                if (scaledBitmap != bitmap) {
                    scaledBitmap.recycle()
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Error recognizing text: ${e.message}")
                listener.onError("Error recognizing text: ${e.message}")
                
                // Giải phóng bitmap
                if (processedBitmap != scaledBitmap) {
                    processedBitmap.recycle()
                }
                if (scaledBitmap != bitmap) {
                    scaledBitmap.recycle()
                }
            }
    }
    
    /**
     * Lọc các block không hợp lệ hoặc trùng lặp
     */
    private fun filterInvalidBlocks(blocks: List<TextBlock>): List<TextBlock> {
        val result = mutableListOf<TextBlock>()
        val seenTexts = HashSet<String>()
        
        for (block in blocks) {
            val trimmedText = block.text.trim()
            
            // Bỏ qua các block rỗng hoặc chỉ có khoảng trắng
            if (trimmedText.isEmpty()) continue
            
            // Bỏ qua các block chỉ có 1 ký tự nếu không phải là chữ tượng hình
            if (trimmedText.length == 1 && !isAsianCharacter(trimmedText[0])) continue
            
            // Kiểm tra trùng lặp
            if (trimmedText in seenTexts) continue
            
            seenTexts.add(trimmedText)
            result.add(TextBlock(trimmedText, block.bounds))
        }
        
        return result
    }
    
    /**
     * Kiểm tra xem một ký tự có phải là chữ tượng hình Đông Á không
     */
    private fun isAsianCharacter(c: Char): Boolean {
        return Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.HIRAGANA ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.KATAKANA ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.HANGUL_SYLLABLES ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.THAI ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.LAO ||
               Character.UnicodeBlock.of(c) == Character.UnicodeBlock.KHMER
    }

    /**
     * Dịch từng khối văn bản riêng lẻ theo cách song song
     * Cải tiến để xử lý trùng lặp và sắp xếp thông minh hơn
     */
    private fun translateBlocks(
        blocks: List<TextBlock>,
        fromLang: String,
        toLang: String,
        listener: OnRecognizeAndTranslateListener
    ) {
        if (blocks.isEmpty()) {
            listener.onComplete(emptyList())
            return
        }

        // Đảm bảo executorService đang hoạt động
        ensureExecutorService()

        try {
            // Kiểm tra tình trạng của executorService
            if (executorService.isShutdown) {
                Log.e(TAG, "ExecutorService is shutdown, cannot process blocks")
                listener.onError("Dịch vụ đã bị đóng. Vui lòng thử lại.")
                return
            }

            // Lọc các block trùng lặp bằng Map để tránh dịch nhiều lần cùng nội dung
            val uniqueBlocks = mutableMapOf<String, TextBlock>()
            for (block in blocks) {
                val normalizedText = block.text.trim()
                if (normalizedText.isNotBlank() && normalizedText.length > 1) {
                    // Chỉ lưu block lớn nhất cho mỗi text giống nhau
                    val existingBlock = uniqueBlocks[normalizedText]
                    if (existingBlock == null ||
                       (block.bounds.width() * block.bounds.height() >
                        existingBlock.bounds.width() * existingBlock.bounds.height())) {
                        uniqueBlocks[normalizedText] = block
                    }
                }
            }

            Log.d(TAG, "Filtered ${blocks.size} blocks down to ${uniqueBlocks.size} unique blocks")

            val results = mutableListOf<TranslationResult>()
            val futures = mutableListOf<Future<*>>()
            val translationCache = ConcurrentHashMap<String, String>()

            // Dịch từng block riêng lẻ
            for (block in uniqueBlocks.values) {
                val future = executorService.submit {
                    try {
                        // Kiểm tra cache trước khi dịch
                        val normalizedText = block.text.trim()
                        val translatedText = if (translationCache.containsKey(normalizedText)) {
                            translationCache[normalizedText] ?: ""
                        } else {
                            // Dịch văn bản cho block này
                            val translation = translateText(normalizedText, fromLang, toLang)
                            // Lưu vào cache
                            translationCache[normalizedText] = translation
                            translation
                        }

                        // Chuẩn hóa văn bản dịch - loại bỏ khoảng trắng dư thừa và xử lý trùng lặp
                        val processedTranslation = processTranslatedText(translatedText)

                        // Thêm kết quả vào danh sách (đồng bộ để tránh race condition)
                        synchronized(results) {
                            results.add(TranslationResult(block.text, processedTranslation, block.bounds))
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error translating block: ${e.message}")
                    }
                }
                futures.add(future)
            }

            try {
                // Tác vụ cuối cùng để chờ tất cả các dịch hoàn thành
                val finalTask = executorService.submit<Void> {
                    try {
                        // Chờ tất cả các tác vụ dịch hoàn thành
                        for (future in futures) {
                            try {
                                future.get(10, TimeUnit.SECONDS) // Thêm timeout 10 giây
                            } catch (e: Exception) {
                                Log.e(TAG, "Error getting translation result: ${e.message}")
                                // Tiếp tục với các task khác nếu một task bị lỗi
                            }
                        }

                        // Lọc các block nhỏ nằm hoàn toàn trong block lớn (tránh hiển thị chồng chéo)
                        val filteredResults = filterOverlappingBlocks(results)

                        // Sắp xếp kết quả theo thứ tự đọc tự nhiên (từ trên xuống dưới, trái qua phải)
                        val sortedResults = filteredResults.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

                        // Gửi kết quả về main thread
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            listener.onComplete(sortedResults)
                        }

                        null
                    } catch (e: Exception) {
                        Log.e(TAG, "Error waiting for translation tasks: ${e.message}")
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            listener.onError("Lỗi trong quá trình dịch: ${e.message}")
                        }
                        null
                    }
                }

                // Đảm bảo task cuối cùng cũng được thêm vào danh sách để theo dõi
                futures.add(finalTask)

            } catch (e: Exception) {
                Log.e(TAG, "Error submitting final task: ${e.message}")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    listener.onError("Không thể thực hiện dịch: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in translateBlocks: ${e.message}")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                listener.onError("Lỗi xử lý dịch: ${e.message}")
            }
        }
    }

    /**
     * Xử lý văn bản dịch để cải thiện chất lượng hiển thị
     * - Loại bỏ từ trùng lặp
     * - Chuẩn hóa khoảng trắng
     */
    private fun processTranslatedText(text: String): String {
        // Chuẩn hóa khoảng trắng
        var processedText = text.trim()

        // Loại bỏ từ trùng lặp liên tiếp
        val words = processedText.split("\\s+".toRegex())
        if (words.size > 3) { // Chỉ xử lý khi có ít nhất 3 từ
            val resultWords = mutableListOf<String>()
            var prevWord = ""
            for (word in words) {
                // Nếu từ hiện tại khác từ trước đó hoặc là từ ngắn (có thể là từ chức năng), thì giữ lại
                if (word != prevWord || word.length <= 3) {
                    resultWords.add(word)
                }
                prevWord = word
            }
            processedText = resultWords.joinToString(" ")
        }

        return processedText
    }

    /**
     * Lọc bỏ các block nhỏ nằm hoàn toàn trong block lớn hơn
     */
    private fun filterOverlappingBlocks(results: List<TranslationResult>): List<TranslationResult> {
        // Sắp xếp theo kích thước giảm dần
        val sortedBySize = results.sortedByDescending { it.bounds.width() * it.bounds.height() }
        val filteredResults = mutableListOf<TranslationResult>()

        // Tập hợp các block đã bị loại
        val removedIndices = mutableSetOf<Int>()

        for (i in sortedBySize.indices) {
            if (i in removedIndices) continue

            val current = sortedBySize[i]
            filteredResults.add(current)

            // Kiểm tra các block nhỏ hơn xem có nằm trong block này không
            for (j in i + 1 until sortedBySize.size) {
                if (j in removedIndices) continue

                val other = sortedBySize[j]

                // Kiểm tra xem other có nằm hoàn toàn trong current không
                // Đồng thời kiểm tra xem nội dung có phải là phần con của nhau không
                if (current.bounds.contains(other.bounds) &&
                    (current.originalText.contains(other.originalText) ||
                     current.translatedText.contains(other.translatedText))) {
                    removedIndices.add(j)
                }
            }
        }

        Log.d(TAG, "Filtered overlapping blocks: ${results.size} -> ${filteredResults.size}")
        return filteredResults
    }

    /**
     * Dịch text từ ngôn ngữ nguồn sang ngôn ngữ đích
     * Sử dụng GoogleTranslator để dịch qua "web scraping" thay vì API chính thức
     *
     * Hỗ trợ dịch từng đoạn văn bản riêng biệt để cải thiện độ chính xác
     */
    fun translateText(text: String, fromLang: String, toLang: String, listener: OnTranslationListener) {
        // Log thông tin ngôn ngữ để kiểm tra
        Log.d(TAG, "Translating text from '$fromLang' to '$toLang'")

        // Đảm bảo executorService đang hoạt động
        ensureExecutorService()

        // Kiểm tra ngôn ngữ và xử lý trường hợp "auto"
        val actualFromLang = if (fromLang == "auto") {
            // Sử dụng "auto" trực tiếp vì Google Translate hỗ trợ tự động phát hiện
            Log.d(TAG, "Using auto language detection")
            "auto"
        } else {
            fromLang
        }

        try {
            executorService.submit {
                try {
                    // Tách văn bản thành các đoạn nhỏ để xử lý riêng (nếu cần)
                    val paragraphs = text.split("\n\n", "\n")
                    val translatedParagraphs = mutableListOf<String>()

                    // Dịch từng đoạn văn bản
                    for (paragraph in paragraphs) {
                        if (paragraph.isNotBlank()) {
                            try {
                                Log.d(TAG, "Translating paragraph: '$paragraph' from $actualFromLang to $toLang")

                                // Sử dụng GoogleTranslator để dịch văn bản thực sự
                                val translatedParagraph = GoogleTranslator.translate(paragraph, actualFromLang, toLang)
                                translatedParagraphs.add(translatedParagraph)

                                // Thêm độ trễ tối thiểu để tránh bị chặn do quá nhiều yêu cầu
                                Thread.sleep(50)

                            } catch (e: Exception) {
                                Log.e(TAG, "Error translating paragraph: ${e.message}")
                                // Nếu có lỗi, sử dụng văn bản gốc làm kết quả
                                translatedParagraphs.add(paragraph)
                            }
                        }
                    }

                    // Ghép các đoạn văn bản đã dịch lại với nhau
                    val translatedText = translatedParagraphs.joinToString("\n")

                    // Chuyển kết quả về main thread
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        listener.onTranslated(translatedText)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error translating text: ${e.message}")
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        listener.onError("Error translating text: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error submitting translation task: ${e.message}")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                listener.onError("Lỗi khi gửi yêu cầu dịch: ${e.message}")
            }
        }
    }

    // Lưu trữ nhà cung cấp dịch hiện tại
    private var currentProvider = ModelConfig.TranslationProvider.GOOGLE
    private var currentAiModel: String = ""
    
    /**
     * Cập nhật nhà cung cấp dịch thuật và mô hình AI
     */
    fun updateTranslationProvider(provider: ModelConfig.TranslationProvider, modelName: String = "") {
        Log.d(TAG, "Updating translation provider to $provider, model: $modelName")
        currentProvider = provider
        currentAiModel = modelName
    }
    
    /**
     * Dịch văn bản đơn lẻ (được sử dụng trong translateBlocks)
     * Chọn nhà cung cấp dịch phù hợp dựa trên cấu hình hiện tại
     * Đã được cải tiến để ưu tiên ngôn ngữ được lưu trong TranslationManager
     */
    private fun translateText(text: String, fromLang: String, toLang: String): String {
        if (text.isBlank()) {
            return text
        }
        
        // LUÔN sử dụng ngôn ngữ đã lưu trong TranslationManager nếu có
        // Chỉ sử dụng tham số nếu ngôn ngữ lưu là rỗng hoặc chưa được thiết lập
        val effectiveFromLang = if (sourceLanguage.isNotBlank()) sourceLanguage else fromLang
        val effectiveToLang = if (targetLanguage.isNotBlank()) targetLanguage else toLang
        
        // Log rõ ràng để debug
        Log.d(TAG, "TranslationManager languages: source=$sourceLanguage, target=$targetLanguage")
        Log.d(TAG, "Function parameters: fromLang=$fromLang, toLang=$toLang")
        Log.d(TAG, "Effective languages for translation: fromLang=$effectiveFromLang, toLang=$effectiveToLang")
        
        // Chuẩn hóa mã ngôn ngữ
        val normalizedFromLang = normalizeLanguageCode(effectiveFromLang)
        val normalizedToLang = normalizeLanguageCode(effectiveToLang)
        
        Log.d(TAG, "Translating with normalized language codes: $normalizedFromLang → $normalizedToLang")

        try {
            // Sử dụng nhà cung cấp dịch thuật được chọn
            return when (currentProvider) {
                ModelConfig.TranslationProvider.OFFLINE -> {
                    Log.d(TAG, "Using OFFLINE translation (not implemented yet)")
                    // TODO: Triển khai dịch offline với ML Kit Translate
                    // Tạm thời fallback về Google Translate
                    GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                }
                
                ModelConfig.TranslationProvider.GOOGLE -> {
                    Log.d(TAG, "Using GOOGLE translation")
                    GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                }
                
                ModelConfig.TranslationProvider.GEMINI -> {
                    Log.d(TAG, "Using GEMINI translation with model: $currentAiModel")
                    try {
                        // Thử sử dụng API Gemini
                        val translationPrompt = buildGeminiPrompt(text, normalizedFromLang, normalizedToLang)
                        val translatedText = translateWithGemini(translationPrompt, currentAiModel)
                        if (translatedText.isNotBlank()) {
                            return translatedText
                        } else {
                            Log.w(TAG, "Gemini translation returned empty result, falling back to Google Translate")
                            return GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Gemini translation failed: ${e.message}, falling back to Google Translate")
                        return GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                    }
                }
                
                ModelConfig.TranslationProvider.OPENROUTER -> {
                    Log.d(TAG, "Using OPENROUTER translation with model: $currentAiModel")
                    try {
                        // Thử sử dụng API OpenRouter
                        val translationPrompt = buildOpenRouterPrompt(text, normalizedFromLang, normalizedToLang)
                        val translatedText = translateWithOpenRouter(translationPrompt, currentAiModel)
                        if (translatedText.isNotBlank()) {
                            return translatedText
                        } else {
                            Log.w(TAG, "OpenRouter translation returned empty result, falling back to Google Translate")
                            return GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "OpenRouter translation failed: ${e.message}, falling back to Google Translate")
                        return GoogleTranslator.translate(text, normalizedFromLang, normalizedToLang)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in translateText: ${e.message}")
            return text // Trả về text gốc nếu có lỗi
        }
    }
    
    /**
     * Xây dựng prompt cho Gemini
     */
    private fun buildGeminiPrompt(text: String, fromLang: String, toLang: String): String {
        return "Translate the following text from $fromLang to $toLang. Keep the original formatting as much as possible:\n\n$text"
    }
    
    /**
     * Xây dựng prompt cho OpenRouter
     */
    private fun buildOpenRouterPrompt(text: String, fromLang: String, toLang: String): String {
        return "Translate the following text from $fromLang to $toLang. Maintain the original tone and formatting:\n\n$text"
    }
    
    // Lưu trữ ngôn ngữ nguồn và đích cho dịch thuật
    private var sourceLanguage = "auto"
    private var targetLanguage = "vi"
    
    /**
     * Thiết lập ngôn ngữ nguồn và đích cho dịch thuật
     * Thêm cơ chế kiểm tra để ngăn thiết lập các giá trị mặc định không mong muốn
     */
    fun setLanguages(fromLang: String, toLang: String) {
        // Kiểm tra xem có thực sự cần thay đổi không
        val oldSource = this.sourceLanguage
        val oldTarget = this.targetLanguage
        
        // Đảm bảo không cài đặt cả hai là "auto"
        if (fromLang == "auto" && toLang == "auto") {
            Log.w(TAG, "Không thể thiết lập cả nguồn và đích là 'auto'")
            // Chỉ đặt nguồn là auto, giữ nguyên đích
            this.sourceLanguage = "auto"
            return
        }
        
        // Đảm bảo không thiết lập cả hai là giống nhau (trừ khi có một cái là auto)
        if (fromLang == toLang && fromLang != "auto") {
            Log.w(TAG, "Không thể thiết lập nguồn và đích giống nhau: $fromLang")
            return
        }
        
        Log.d(TAG, "Setting languages: $fromLang → $toLang (old: $oldSource → $oldTarget)")
        this.sourceLanguage = fromLang
        this.targetLanguage = toLang
    }
    
    /**
     * Lấy ngôn ngữ nguồn hiện tại
     */
    fun getSourceLanguage(): String {
        return sourceLanguage
    }
    
    /**
     * Lấy ngôn ngữ đích hiện tại
     */
    fun getTargetLanguage(): String {
        return targetLanguage
    }
    
    /**
     * Chuẩn hóa mã ngôn ngữ để đảm bảo tính tương thích với các API dịch
     */
    private fun normalizeLanguageCode(langCode: String): String {
        // Chuyển đổi các tên đầy đủ thành mã ISO
        return when(langCode.lowercase()) {
            "auto", "autodetect", "auto-detect" -> "auto"
            "english", "en-us", "en-gb", "en-uk" -> "en"
            "vietnamese", "tiếng việt" -> "vi"
            "chinese", "chinese-simplified", "zhong", "zhongwen" -> "zh-CN"
            "chinese-traditional" -> "zh-TW"
            "japanese", "nihongo" -> "ja"
            "korean" -> "ko"
            "french", "francais", "français" -> "fr"
            "german", "deutsch" -> "de"
            "spanish", "español", "espanol" -> "es"
            "italian", "italiano" -> "it"
            "russian", "русский" -> "ru"
            "portuguese" -> "pt"
            "arabic", "عربي" -> "ar"
            "hindi", "हिन्दी" -> "hi"
            "thai", "ไทย" -> "th"
            "indonesian", "bahasa indonesia" -> "id"
            "dutch", "nederlands" -> "nl"
            "greek", "ελληνικά" -> "el"
            "swedish", "svenska" -> "sv"
            "turkish", "türkçe" -> "tr"
            "polish", "polski" -> "pl"
            "finnish", "suomi" -> "fi"
            "danish", "dansk" -> "da"
            "norwegian", "norsk" -> "no"
            "czech", "čeština" -> "cs"
            "hungarian", "magyar" -> "hu"
            "ukrainian", "українська" -> "uk"
            "slovak", "slovenčina" -> "sk"
            "bulgarian", "български" -> "bg"
            "croatian", "hrvatski" -> "hr"
            "lithuanian", "lietuvių" -> "lt"
            "romanian", "română" -> "ro"
            "slovenian", "slovenščina" -> "sl"
            "estonian", "eesti" -> "et"
            "latvian", "latviešu" -> "lv"
            "serbian", "српски" -> "sr"
            "macedonian", "македонски" -> "mk"
            "albanian", "shqip" -> "sq"
            "irish", "gaeilge" -> "ga"
            else -> langCode // Trả về nguyên mã nếu không có chuyển đổi
        }
    }
    
    /**
     * Dịch văn bản bằng API của Gemini
     * @param prompt Prompt đã chuẩn bị để gửi đến API
     * @param modelName Tên mô hình Gemini để sử dụng
     * @return Văn bản đã được dịch hoặc văn bản trống nếu có lỗi
     */
    private fun translateWithGemini(prompt: String, modelName: String): String {
        Log.d(TAG, "Translating with Gemini model: $modelName")
        
        try {
            // Lấy API key từ ứng dụng
            val geminiApiKey = (context.applicationContext as? TranslationApplication)?.getGeminiApiKey()
            
            if (geminiApiKey.isNullOrEmpty()) {
                Log.e(TAG, "Gemini API key not available")
                return ""
            }
            
            // Chuẩn bị URL endpoint
            val actualModelName = if (modelName.isBlank()) "gemini-pro" else modelName
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$actualModelName:generateContent?key=$geminiApiKey")
            
            // Tạo JSON object thay vì string để tránh các vấn đề về escape
            val requestObj = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("topP", 0.8)
                    put("topK", 40)
                })
            }
            
            // Chuyển đổi JSON object thành string
            val requestJson = requestObj.toString()
            
            // Thiết lập kết nối
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            
            // Gửi request
            val outputStream = connection.outputStream
            outputStream.write(requestJson.toByteArray())
            outputStream.flush()
            outputStream.close()
            
            // Kiểm tra kết quả
            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                // Đọc phản hồi
                val inputStream = connection.inputStream
                val response = inputStream.bufferedReader().use { it.readText() }
                inputStream.close()
                
                // Parse JSON response
                val jsonResponse = JSONObject(response)
                val candidates = jsonResponse.getJSONArray("candidates")
                if (candidates.length() > 0) {
                    val candidate = candidates.getJSONObject(0)
                    val content = candidate.getJSONObject("content")
                    val parts = content.getJSONArray("parts")
                    if (parts.length() > 0) {
                        val part = parts.getJSONObject(0)
                        return part.getString("text").trim()
                    }
                }
                
                Log.w(TAG, "Gemini API response doesn't contain expected translation")
                return ""
            } else {
                // Xử lý lỗi
                val errorStream = connection.errorStream
                val errorResponse = errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                errorStream?.close()
                
                Log.e(TAG, "Gemini API error (code $responseCode): $errorResponse")
                return ""
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error translating with Gemini: ${e.message}")
            e.printStackTrace()
            return ""
        }
    }
    
    /**
     * Dịch văn bản bằng API của OpenRouter
     * @param prompt Prompt đã chuẩn bị để gửi đến API
     * @param modelName Tên mô hình OpenRouter để sử dụng
     * @return Văn bản đã được dịch hoặc văn bản trống nếu có lỗi
     */
    private fun translateWithOpenRouter(prompt: String, modelName: String): String {
        Log.d(TAG, "Translating with OpenRouter model: $modelName")
        
        try {
            // Lấy API key từ ứng dụng
            val openRouterApiKey = (context.applicationContext as? TranslationApplication)?.getOpenRouterApiKey()
            
            if (openRouterApiKey.isNullOrEmpty()) {
                Log.e(TAG, "OpenRouter API key not available")
                return ""
            }
            
            // Chuẩn bị URL endpoint
            val url = URL("https://openrouter.ai/api/v1/chat/completions")
            
            // Xác định mô hình cần sử dụng
            val actualModelName = if (modelName.isBlank()) "openai/gpt-3.5-turbo" else modelName
            
            // Tạo JSON object thay vì string để tránh các vấn đề về escape
            val requestObj = JSONObject().apply {
                put("model", actualModelName)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You are a translation expert. Translate the user's text precisely, keeping original formatting and style.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
                put("temperature", 0.2)
                put("max_tokens", 2000)
            }
            
            // Chuyển đổi JSON object thành string
            val requestJson = requestObj.toString()
            
            // Thiết lập kết nối
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $openRouterApiKey")
            connection.setRequestProperty("HTTP-Referer", "https://transapp.example.com") // cần thay đổi domain thực tế
            connection.setRequestProperty("X-Title", "TransApp") // tên ứng dụng của bạn
            connection.doOutput = true
            
            // Gửi request
            val outputStream = connection.outputStream
            outputStream.write(requestJson.toByteArray())
            outputStream.flush()
            outputStream.close()
            
            // Kiểm tra kết quả
            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                // Đọc phản hồi
                val inputStream = connection.inputStream
                val response = inputStream.bufferedReader().use { it.readText() }
                inputStream.close()
                
                // Parse JSON response
                val jsonResponse = JSONObject(response)
                val choices = jsonResponse.getJSONArray("choices")
                if (choices.length() > 0) {
                    val choice = choices.getJSONObject(0)
                    val message = choice.getJSONObject("message")
                    return message.getString("content").trim()
                }
                
                Log.w(TAG, "OpenRouter API response doesn't contain expected translation")
                return ""
            } else {
                // Xử lý lỗi
                val errorStream = connection.errorStream
                val errorResponse = errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                errorStream?.close()
                
                Log.e(TAG, "OpenRouter API error (code $responseCode): $errorResponse")
                return ""
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error translating with OpenRouter: ${e.message}")
            e.printStackTrace()
            return ""
        }
    }

    /**
     * Giải phóng resources
     */
    fun release() {
        try {
            executorService.shutdown()
            try {
                if (!executorService.awaitTermination(1, TimeUnit.SECONDS)) {
                    executorService.shutdownNow()
                }
            } catch (e: InterruptedException) {
                executorService.shutdownNow()
            }

            // Giải phóng tài nguyên của GoogleTranslator
            GoogleTranslator.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error during resource release: ${e.message}")
        }
    }

    /**
     * Khởi tạo lại các resources nếu cần
     */
    fun reinitialize() {
        Log.d(TAG, "Reinitializing TranslationManager")
        ensureExecutorService()
    }
}
