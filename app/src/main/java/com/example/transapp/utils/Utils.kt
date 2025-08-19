package com.example.transapp.utils

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.tasks.*
import java.io.ByteArrayOutputStream

object PermissionUtils {
    
    /**
     * Check if overlay permission is granted
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }
    
    /**
     * Check if notification permission is granted (Android 13+)
     */
    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
    
    /**
     * Check if media projection permission is granted
     */
    fun hasMediaProjectionPermission(): Boolean {
        // This needs to be checked through MediaProjectionManager
        return true // Will be handled in the service
    }
}

object ScreenshotUtils {
    
    /**
     * Capture screenshot using MediaProjection
     */
    fun captureScreen(
        mediaProjection: MediaProjection,
        displayMetrics: DisplayMetrics,
        callback: (Bitmap?) -> Unit
    ) {
        val imageReader = ImageReader.newInstance(
            displayMetrics.widthPixels,
            displayMetrics.heightPixels,
            PixelFormat.RGBA_8888,
            1
        )
        
        val virtualDisplay = mediaProjection.createVirtualDisplay(
            "ScreenCapture",
            displayMetrics.widthPixels,
            displayMetrics.heightPixels,
            displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            null
        )
        
        if (virtualDisplay == null) {
            callback(null)
            return
        }
        
        imageReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage()
            if (image != null) {
                val bitmap = imageToBitmap(image)
                image.close()
                virtualDisplay.release()
                callback(bitmap)
            }
        }, null)
    }
    
    private fun imageToBitmap(image: Image): Bitmap? {
        return try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * image.width
            
            val bitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)
            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

object TextRecognitionUtils {
    
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    
    /**
     * Data class to hold text with position and size info
     */
    data class TextBlock(
        val text: String,
        val boundingBox: android.graphics.Rect,
        val confidence: Float = 0.0f,
        val cornerPoints: Array<android.graphics.Point>? = null
    )
    
    /**
     * Extract text blocks with positions from bitmap - like manga editor
     */
    suspend fun extractTextBlocksFromBitmap(bitmap: Bitmap): Result<List<TextBlock>> {
        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = textRecognizer.process(inputImage).await()
            
            val textBlocks = mutableListOf<TextBlock>()
            
            // Process each text block detected by ML Kit
            for (block in visionText.textBlocks) {
                val boundingBox = block.boundingBox
                val cornerPoints = block.cornerPoints
                
                if (boundingBox != null && !block.text.trim().isEmpty()) {
                    // For manga-style, we want individual lines or words
                    for (line in block.lines) {
                        val lineBoundingBox = line.boundingBox
                        val lineCornerPoints = line.cornerPoints
                        
                        if (lineBoundingBox != null && !line.text.trim().isEmpty()) {
                            // Further split into elements (words) for precise positioning
                            for (element in line.elements) {
                                val elementBoundingBox = element.boundingBox
                                val elementCornerPoints = element.cornerPoints
                                
                                if (elementBoundingBox != null && !element.text.trim().isEmpty()) {
                                    textBlocks.add(
                                        TextBlock(
                                            text = element.text,
                                            boundingBox = elementBoundingBox,
                                            confidence = element.confidence ?: 0.0f,
                                            cornerPoints = elementCornerPoints
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            
            // Sort text blocks by position (top to bottom, left to right)
            val sortedBlocks = textBlocks.sortedWith(compareBy<TextBlock> { it.boundingBox.top }
                .thenBy { it.boundingBox.left })
            
            Result.success(sortedBlocks)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * Group nearby text blocks together (for sentences/phrases)
     */
    fun groupNearbyTextBlocks(textBlocks: List<TextBlock>, maxDistance: Int = 50): List<List<TextBlock>> {
        if (textBlocks.isEmpty()) return emptyList()
        
        val groups = mutableListOf<MutableList<TextBlock>>()
        val used = BooleanArray(textBlocks.size)
        
        for (i in textBlocks.indices) {
            if (used[i]) continue
            
            val group = mutableListOf<TextBlock>()
            group.add(textBlocks[i])
            used[i] = true
            
            // Find nearby text blocks
            for (j in i + 1 until textBlocks.size) {
                if (used[j]) continue
                
                val block1 = textBlocks[i]
                val block2 = textBlocks[j]
                
                // Check if blocks are close enough horizontally and on similar line
                val verticalDistance = Math.abs(block1.boundingBox.centerY() - block2.boundingBox.centerY())
                val horizontalDistance = Math.abs(block1.boundingBox.right - block2.boundingBox.left)
                
                if (verticalDistance < block1.boundingBox.height() / 2 && horizontalDistance < maxDistance) {
                    group.add(block2)
                    used[j] = true
                }
            }
            
            groups.add(group)
        }
        
        return groups
    }
    
    /**
     * Extract text from bitmap using ML Kit (backward compatibility)
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap): Result<String> {
        return try {
            val textBlocksResult = extractTextBlocksFromBitmap(bitmap)
            textBlocksResult.map { blocks ->
                blocks.joinToString(" ") { it.text }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

object LanguageUtils {
    
    /**
     * Language codes mapping for different services
     */
    private val languageCodeMap = mapOf(
        // Tự động phát hiện
        "auto" to mapOf(
            "google" to "auto",
            "mlkit" to "auto",
            "display" to "Tự động"
        ),
        
        // Ngôn ngữ Đông Á
        "zh-CN" to mapOf(
            "google" to "zh-CN",
            "mlkit" to TranslateLanguage.CHINESE,
            "display" to "中文 (简体)"
        ),
        "zh-TW" to mapOf(
            "google" to "zh-TW",
            "mlkit" to TranslateLanguage.CHINESE,
            "display" to "中文 (繁體)"
        ),
        "ja" to mapOf(
            "google" to "ja",
            "mlkit" to TranslateLanguage.JAPANESE,
            "display" to "日本語"
        ),
        "ko" to mapOf(
            "google" to "ko",
            "mlkit" to TranslateLanguage.KOREAN,
            "display" to "한국어"
        ),
        
        // Ngôn ngữ châu Âu phổ biến
        "en" to mapOf(
            "google" to "en",
            "mlkit" to TranslateLanguage.ENGLISH,
            "display" to "English"
        ),
        "vi" to mapOf(
            "google" to "vi",
            "mlkit" to TranslateLanguage.VIETNAMESE,
            "display" to "Tiếng Việt"
        ),
        "fr" to mapOf(
            "google" to "fr",
            "mlkit" to TranslateLanguage.FRENCH,
            "display" to "Français"
        ),
        "de" to mapOf(
            "google" to "de",
            "mlkit" to TranslateLanguage.GERMAN,
            "display" to "Deutsch"
        ),
        "es" to mapOf(
            "google" to "es",
            "mlkit" to TranslateLanguage.SPANISH,
            "display" to "Español"
        ),
        "it" to mapOf(
            "google" to "it",
            "mlkit" to TranslateLanguage.ITALIAN,
            "display" to "Italiano"
        ),
        "pt" to mapOf(
            "google" to "pt",
            "mlkit" to TranslateLanguage.PORTUGUESE,
            "display" to "Português"
        ),
        "pt-BR" to mapOf(
            "google" to "pt-BR",
            "mlkit" to TranslateLanguage.PORTUGUESE,
            "display" to "Português (Brasil)"
        ),
        "pt-PT" to mapOf(
            "google" to "pt-PT",
            "mlkit" to TranslateLanguage.PORTUGUESE,
            "display" to "Português (Portugal)"
        ),
        "ru" to mapOf(
            "google" to "ru",
            "mlkit" to TranslateLanguage.RUSSIAN,
            "display" to "Русский"
        ),
        
        // Các ngôn ngữ châu Âu khác
        "nl" to mapOf(
            "google" to "nl",
            "mlkit" to TranslateLanguage.DUTCH,
            "display" to "Nederlands"
        ),
        "el" to mapOf(
            "google" to "el",
            "mlkit" to TranslateLanguage.GREEK,
            "display" to "Ελληνικά"
        ),
        "sv" to mapOf(
            "google" to "sv",
            "mlkit" to TranslateLanguage.SWEDISH,
            "display" to "Svenska"
        ),
        "tr" to mapOf(
            "google" to "tr",
            "mlkit" to TranslateLanguage.TURKISH,
            "display" to "Türkçe"
        ),
        "pl" to mapOf(
            "google" to "pl",
            "mlkit" to TranslateLanguage.POLISH,
            "display" to "Polski"
        ),
        "fi" to mapOf(
            "google" to "fi",
            "mlkit" to TranslateLanguage.FINNISH,
            "display" to "Suomi"
        ),
        "da" to mapOf(
            "google" to "da",
            "mlkit" to TranslateLanguage.DANISH,
            "display" to "Dansk"
        ),
        "no" to mapOf(
            "google" to "no",
            "mlkit" to TranslateLanguage.NORWEGIAN,
            "display" to "Norsk"
        ),
        "cs" to mapOf(
            "google" to "cs",
            "mlkit" to TranslateLanguage.CZECH,
            "display" to "Čeština"
        ),
        "hu" to mapOf(
            "google" to "hu",
            "mlkit" to TranslateLanguage.HUNGARIAN,
            "display" to "Magyar"
        ),
        "uk" to mapOf(
            "google" to "uk",
            "mlkit" to TranslateLanguage.UKRAINIAN,
            "display" to "Українська"
        ),
        "sk" to mapOf(
            "google" to "sk",
            "mlkit" to TranslateLanguage.SLOVAK,
            "display" to "Slovenčina"
        ),
        "bg" to mapOf(
            "google" to "bg",
            "mlkit" to TranslateLanguage.BULGARIAN,
            "display" to "Български"
        ),
        "hr" to mapOf(
            "google" to "hr",
            "mlkit" to TranslateLanguage.CROATIAN,
            "display" to "Hrvatski"
        ),
        "lt" to mapOf(
            "google" to "lt",
            "mlkit" to TranslateLanguage.LITHUANIAN,
            "display" to "Lietuvių"
        ),
        "ro" to mapOf(
            "google" to "ro",
            "mlkit" to TranslateLanguage.ROMANIAN,
            "display" to "Română"
        ),
        "sl" to mapOf(
            "google" to "sl",
            "mlkit" to TranslateLanguage.SLOVENIAN,
            "display" to "Slovenščina"
        ),
        "et" to mapOf(
            "google" to "et",
            "mlkit" to TranslateLanguage.ESTONIAN,
            "display" to "Eesti"
        ),
        "lv" to mapOf(
            "google" to "lv",
            "mlkit" to TranslateLanguage.LATVIAN,
            "display" to "Latviešu"
        ),
        "sr" to mapOf(
            "google" to "sr",
            "mlkit" to "sr",
            "display" to "Српски"
        ),
        "mk" to mapOf(
            "google" to "mk",
            "mlkit" to "mk",
            "display" to "Македонски"
        ),
        "sq" to mapOf(
            "google" to "sq",
            "mlkit" to "sq",
            "display" to "Shqip"
        ),
        "ga" to mapOf(
            "google" to "ga",
            "mlkit" to "ga",
            "display" to "Gaeilge"
        ),
        "is" to mapOf(
            "google" to "is",
            "mlkit" to "is",
            "display" to "Íslenska"
        ),
        "mt" to mapOf(
            "google" to "mt",
            "mlkit" to "mt",
            "display" to "Malti"
        ),
        "bs" to mapOf(
            "google" to "bs",
            "mlkit" to "bs",
            "display" to "Bosanski"
        ),
        "cy" to mapOf(
            "google" to "cy",
            "mlkit" to "cy",
            "display" to "Cymraeg"
        ),
        "gl" to mapOf(
            "google" to "gl",
            "mlkit" to "gl",
            "display" to "Galego"
        ),
        "ca" to mapOf(
            "google" to "ca",
            "mlkit" to "ca",
            "display" to "Català"
        ),
        "eu" to mapOf(
            "google" to "eu",
            "mlkit" to "eu",
            "display" to "Euskara"
        ),
        "lb" to mapOf(
            "google" to "lb",
            "mlkit" to "lb",
            "display" to "Lëtzebuergesch"
        ),
        
        // Tiếng Ả Rập và tiếng Hebrew
        "ar" to mapOf(
            "google" to "ar",
            "mlkit" to TranslateLanguage.ARABIC,
            "display" to "العربية"
        ),
        "he" to mapOf(
            "google" to "he",
            "mlkit" to TranslateLanguage.HEBREW,
            "display" to "עברית"
        ),
        "fa" to mapOf(
            "google" to "fa",
            "mlkit" to TranslateLanguage.PERSIAN,
            "display" to "فارسی"
        ),
        "ur" to mapOf(
            "google" to "ur",
            "mlkit" to TranslateLanguage.URDU,
            "display" to "اردو"
        ),
        
        // Ngôn ngữ Nam Á
        "hi" to mapOf(
            "google" to "hi",
            "mlkit" to TranslateLanguage.HINDI,
            "display" to "हिन्दी"
        ),
        "bn" to mapOf(
            "google" to "bn",
            "mlkit" to TranslateLanguage.BENGALI,
            "display" to "বাংলা"
        ),
        "ta" to mapOf(
            "google" to "ta",
            "mlkit" to TranslateLanguage.TAMIL,
            "display" to "தமிழ்"
        ),
        "te" to mapOf(
            "google" to "te",
            "mlkit" to "te",
            "display" to "తెలుగు"
        ),
        "ml" to mapOf(
            "google" to "ml",
            "mlkit" to "ml",
            "display" to "മലയാളം"
        ),
        "kn" to mapOf(
            "google" to "kn",
            "mlkit" to "kn",
            "display" to "ಕನ್ನಡ"
        ),
        "mr" to mapOf(
            "google" to "mr",
            "mlkit" to "mr",
            "display" to "मराठी"
        ),
        "gu" to mapOf(
            "google" to "gu",
            "mlkit" to "gu",
            "display" to "ગુજરાતી"
        ),
        "pa" to mapOf(
            "google" to "pa",
            "mlkit" to "pa",
            "display" to "ਪੰਜਾਬੀ"
        ),
        "ne" to mapOf(
            "google" to "ne",
            "mlkit" to "ne",
            "display" to "नेपाली"
        ),
        "si" to mapOf(
            "google" to "si",
            "mlkit" to "si",
            "display" to "සිංහල"
        ),
        
        // Ngôn ngữ Đông Nam Á
        "th" to mapOf(
            "google" to "th",
            "mlkit" to TranslateLanguage.THAI,
            "display" to "ไทย"
        ),
        "id" to mapOf(
            "google" to "id",
            "mlkit" to TranslateLanguage.INDONESIAN,
            "display" to "Bahasa Indonesia"
        ),
        "ms" to mapOf(
            "google" to "ms",
            "mlkit" to TranslateLanguage.MALAY,
            "display" to "Bahasa Melayu"
        ),
        "my" to mapOf(
            "google" to "my",
            "mlkit" to "my",
            "display" to "မြန်မာဘာသာ"
        ),
        "km" to mapOf(
            "google" to "km",
            "mlkit" to "km",
            "display" to "ភាសាខ្មែរ"
        ),
        "lo" to mapOf(
            "google" to "lo",
            "mlkit" to "lo",
            "display" to "ລາວ"
        ),
        "tl" to mapOf(
            "google" to "tl",
            "mlkit" to TranslateLanguage.TAGALOG,
            "display" to "Filipino"
        ),
        
        // Các ngôn ngữ khác
        "af" to mapOf(
            "google" to "af",
            "mlkit" to TranslateLanguage.AFRIKAANS,
            "display" to "Afrikaans"
        ),
        "sw" to mapOf(
            "google" to "sw",
            "mlkit" to TranslateLanguage.SWAHILI,
            "display" to "Kiswahili"
        ),
        "zu" to mapOf(
            "google" to "zu",
            "mlkit" to "zu",
            "display" to "isiZulu"
        ),
        "xh" to mapOf(
            "google" to "xh",
            "mlkit" to "xh",
            "display" to "isiXhosa"
        ),
        "am" to mapOf(
            "google" to "am",
            "mlkit" to "am",
            "display" to "አማርኛ"
        ),
        "hy" to mapOf(
            "google" to "hy",
            "mlkit" to "hy",
            "display" to "Հայերեն"
        ),
        "az" to mapOf(
            "google" to "az",
            "mlkit" to "az",
            "display" to "Azərbaycan"
        ),
        "be" to mapOf(
            "google" to "be",
            "mlkit" to TranslateLanguage.BELARUSIAN,
            "display" to "Беларуская"
        ),
        "eo" to mapOf(
            "google" to "eo",
            "mlkit" to "eo",
            "display" to "Esperanto"
        ),
        "la" to mapOf(
            "google" to "la",
            "mlkit" to "la",
            "display" to "Latīna"
        )
    )
    
    /**
     * Get language code for specific service
     */
    fun getLanguageCode(languageKey: String, service: String): String {
        return languageCodeMap[languageKey]?.get(service) ?: languageKey
    }
    
    /**
     * Get display name for language
     */
    fun getLanguageDisplayName(languageKey: String): String {
        return languageCodeMap[languageKey]?.get("display") ?: languageKey
    }
    
    /**
     * Get all supported languages
     */
    fun getSupportedLanguages(): List<Pair<String, String>> {
        return languageCodeMap.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
    
    /**
     * Get all supported languages for source (including auto detect)
     */
    fun getSupportedSourceLanguages(): List<Pair<String, String>> {
        return languageCodeMap.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
    
    /**
     * Get all supported languages for target (excluding auto detect)
     */
    fun getSupportedTargetLanguages(): List<Pair<String, String>> {
        return languageCodeMap.filter { it.key != "auto" }.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
}
