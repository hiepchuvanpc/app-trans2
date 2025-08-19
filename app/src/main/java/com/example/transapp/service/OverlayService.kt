package com.example.transapp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.transapp.R
import com.example.transapp.TranslationApplication
import com.example.transapp.model.TranslationMode
import com.example.transapp.ui.view.ActionPanelView
import com.example.transapp.ui.view.FloatingBubbleView
import android.view.Gravity

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.example.transapp.config.ModelConfig
import com.example.transapp.data.repository.TranslationRepository
import com.example.transapp.util.ScreenCaptureManager
import com.example.transapp.util.TranslationManager
import com.example.transapp.ui.RegionSelectionView
import com.example.transapp.ui.TranslationResultView
import com.example.transapp.ui.TranslationOverlayView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Service quản lý nút nổi dịch thuật đa chức năng
 * Hỗ trợ kéo-thả, chạm nhanh, nhấn giữ và panel điều khiển
 */
class OverlayService : Service() {
    companion object {
        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "translation_service_channel"
        private const val NOTIFICATION_ID = 1
    }

    private lateinit var windowManager: WindowManager

    // UI Components
    private var floatingBubbleView: FloatingBubbleView? = null
    private var actionPanelView: ActionPanelView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null

    // Overlay cho chọn vùng và kết quả dịch
    private var regionSelectionView: RegionSelectionView? = null
    private var regionParams: WindowManager.LayoutParams? = null
    private var translationResultView: TranslationResultView? = null
    private var resultParams: WindowManager.LayoutParams? = null

    // Quản lý chụp màn hình và dịch thuật
    private lateinit var screenCaptureManager: ScreenCaptureManager
    private lateinit var translationManager: TranslationManager
    private lateinit var repository: TranslationRepository
    private val serviceScope = CoroutineScope(Dispatchers.Main)

    // MediaProjection permission
    private var mediaProjectionResultCode: Int = 0
    private var mediaProjectionData: Intent? = null

    // State management
    private var currentTranslationMode = TranslationMode.FULL_SCREEN
    private var currentFromLanguage = "en"  // Mặc định là tiếng Anh
    private var currentToLanguage = "vi"    // Mặc định là tiếng Việt
    private var isPanelVisible = false

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        // Khởi tạo các manager
        screenCaptureManager = ScreenCaptureManager.getInstance(this)
        translationManager = TranslationManager.getInstance(this)
        repository = TranslationRepository((application as TranslationApplication).database)

        // QUAN TRỌNG: Đọc cài đặt ngôn ngữ từ repository ngay khi service khởi động
        // Sử dụng kotlinx.coroutines.runBlocking để đảm bảo các cài đặt được đọc TRƯỚC KHI tiếp tục
        kotlinx.coroutines.runBlocking {
            try {
                val settings = repository.getSettingsSync()
                currentFromLanguage = settings.sourceLanguage
                currentToLanguage = settings.targetLanguage
                Log.d(TAG, "Initialized languages from database: $currentFromLanguage → $currentToLanguage")
                
                // Cập nhật ngay cho TranslationManager
                translationManager.setLanguages(currentFromLanguage, currentToLanguage)
                
                // Đồng bộ chế độ dịch
                val configMode = ModelConfig.TranslationMode.valueOf(settings.translationMode)
                currentTranslationMode = when (configMode) {
                    ModelConfig.TranslationMode.FULL_SCREEN -> TranslationMode.FULL_SCREEN
                    ModelConfig.TranslationMode.SELECTION -> TranslationMode.PARTIAL_SCREEN
                    ModelConfig.TranslationMode.AUTO -> TranslationMode.AUTO_TRANSLATE
                    ModelConfig.TranslationMode.MANGA -> TranslationMode.MANGA
                }
                Log.d(TAG, "Initialized translation mode from database: $currentTranslationMode")
                
                // Cập nhật nhà cung cấp dịch thuật cho TranslationManager
                try {
                    val provider = ModelConfig.TranslationProvider.valueOf(settings.translationProvider)
                    val selectedModel = settings.selectedModel
                    translationManager.updateTranslationProvider(provider, selectedModel)
                    Log.d(TAG, "Initialized translation provider from database: provider=$provider, model=$selectedModel")
                } catch (e: Exception) {
                    Log.e(TAG, "Error setting translation provider: ${e.message}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading settings: ${e.message}")
                // Sử dụng giá trị mặc định nếu có lỗi
                Log.d(TAG, "Using default values: en → vi")
                currentFromLanguage = "en" 
                currentToLanguage = "vi"
                translationManager.setLanguages(currentFromLanguage, currentToLanguage)
            }
        }

        // Làm nóng OCR engine để giảm độ trễ ở lần dịch đầu tiên
        warmUpOcrEngine()
        
        createNotificationChannel()
        createFloatingBubble()
    }
    /**
     * Làm nóng OCR engine để tránh độ trễ ở lần dịch đầu tiên
     */
    private fun warmUpOcrEngine() {
        Log.d(TAG, "Warming up OCR engine...")
        // Tạo một bitmap giả rất nhỏ
        val dummyBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(dummyBitmap)
        canvas.drawColor(Color.WHITE)
        
        // Vẽ một đoạn text đơn giản
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 20f
            isAntiAlias = true
        }
        canvas.drawText("Hello World", 10f, 50f, paint)
        
        // Chạy OCR
        translationManager.recognizeText(dummyBitmap, object : TranslationManager.OnTextRecognizedListener {
            override fun onTextRecognized(text: String, blocks: List<TranslationManager.TextBlock>) {
                Log.d(TAG, "OCR engine is ready. Found text: $text")
                dummyBitmap.recycle()
            }
            override fun onError(error: String) {
                Log.w(TAG, "OCR warm-up failed (this is often normal): $error")
                dummyBitmap.recycle()
            }
        })
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Translation Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Service for floating translation button"
                setShowBadge(false)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service started")

        val notification = createNotification()
        
        // Thiết lập loại dịch vụ foreground đúng để tương thích với Media Projection
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // Nhận MediaProjection permission từ MainActivity
        if (intent != null) {
            // Xử lý MediaProjection
            if (intent.hasExtra("mediaProjectionResultCode") && intent.hasExtra("mediaProjectionData")) {
                mediaProjectionResultCode = intent.getIntExtra("mediaProjectionResultCode", 0)
                // Use the non-deprecated version based on Android version
                mediaProjectionData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra("mediaProjectionData", Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra("mediaProjectionData")
                }
                if (mediaProjectionResultCode != 0 && mediaProjectionData != null) {
                    screenCaptureManager.setupMediaProjection(mediaProjectionResultCode, mediaProjectionData!!)
                    Log.d(TAG, "MediaProjection permission received in service")
                }
            }
            
            // Nhận thiết lập ngôn ngữ
            if (intent.hasExtra("sourceLanguage") && intent.hasExtra("targetLanguage")) {
                val sourceLanguage = intent.getStringExtra("sourceLanguage")
                val targetLanguage = intent.getStringExtra("targetLanguage")
                
                if (sourceLanguage != null && targetLanguage != null) {
                    currentFromLanguage = sourceLanguage
                    currentToLanguage = targetLanguage
                    
                    // QUAN TRỌNG: Đồng bộ ngôn ngữ với TranslationManager ngay lập tức
                    translationManager.setLanguages(currentFromLanguage, currentToLanguage)
                    
                    Log.d(TAG, "Language settings received in service: $currentFromLanguage → $currentToLanguage")
                    
                    // Đảm bảo ActionPanelView được cập nhật nếu đã được tạo
                    actionPanelView?.updateSettings(currentTranslationMode, currentFromLanguage, currentToLanguage)
                }
            }
            
            // Đọc thiết lập từ database để đồng bộ với MainActivity
            serviceScope.launch {
                try {
                    val settings = repository.getSettingsSync()
                    
                    // Ghi log ngôn ngữ hiện tại và trong database để debug
                    Log.d(TAG, "Current language in service: $currentFromLanguage → $currentToLanguage")
                    Log.d(TAG, "Language in database: ${settings.sourceLanguage} → ${settings.targetLanguage}")
                    
                    // Luôn sử dụng ngôn ngữ từ settings, trừ khi đã được thiết lập từ intent
                    if (!intent.hasExtra("sourceLanguage") || !intent.hasExtra("targetLanguage")) {
                        Log.d(TAG, "Using language from database")
                        currentFromLanguage = settings.sourceLanguage
                        currentToLanguage = settings.targetLanguage
                    } else {
                        Log.d(TAG, "Using language from intent (already set)")
                    }
                    
                    // Đồng bộ chế độ dịch
                    val configMode = ModelConfig.TranslationMode.valueOf(settings.translationMode)
                    currentTranslationMode = when (configMode) {
                        ModelConfig.TranslationMode.FULL_SCREEN -> TranslationMode.FULL_SCREEN
                        ModelConfig.TranslationMode.SELECTION -> TranslationMode.PARTIAL_SCREEN
                        ModelConfig.TranslationMode.AUTO -> TranslationMode.AUTO_TRANSLATE
                        ModelConfig.TranslationMode.MANGA -> TranslationMode.MANGA
                    }
                    
                    // Cập nhật UI nếu cần
                    floatingBubbleView?.setTranslationMode(currentTranslationMode)
                    
                    // Đồng bộ thông tin nhà cung cấp dịch với TranslationManager
                    try {
                        // Chuyển đổi từ String thành enum TranslationProvider
                        val provider = ModelConfig.TranslationProvider.valueOf(settings.translationProvider)
                        val selectedModel = settings.selectedModel
                        
                        // Cập nhật thông tin nhà cung cấp dịch cho TranslationManager
                        translationManager.updateTranslationProvider(provider, selectedModel)
                        
                        Log.d(TAG, "Translation provider updated: $provider, model: $selectedModel")
                    } catch (e: Exception) {
                        Log.e(TAG, "Error updating translation provider: ${e.message}")
                    }
                    
                    Log.d(TAG, "Settings loaded from database: $currentFromLanguage → $currentToLanguage, mode=$currentTranslationMode, provider=${settings.translationProvider}")
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading settings from database: ${e.message}")
                }
            }
        }

        return START_STICKY
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Translation Service")
            .setContentText("Floating translation button is active")
            .setSmallIcon(R.drawable.ic_translate)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
    /**
     * Tạo nút nổi với WindowManager flags ĐÚNG để nhận touch events
     */
    private fun createFloatingBubble() {
        Log.d(TAG, "Creating floating bubble")

        // Tạo FloatingBubbleView
        floatingBubbleView = FloatingBubbleView(this).apply {
            setTranslationMode(currentTranslationMode)
            setFloatingBubbleListener(bubbleListener)
        }

        // Tạo LayoutParams với flags ĐÚNG - CHỈ dùng FLAG_NOT_FOCUSABLE
        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            // CHỈ sử dụng FLAG_NOT_FOCUSABLE - KHÔNG dùng FLAG_NOT_TOUCHABLE
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        // SỬA LẠI KHỐI NÀY - THÊM GRAVITY
        bubbleParams?.apply {
            // THÊM DÒNG QUAN TRỌNG NÀY
            gravity = android.view.Gravity.TOP or android.view.Gravity.START

            // Vị trí ban đầu
            x = 20 // Bắt đầu ở cạnh trái
            y = 100
        }

        // Thêm vào WindowManager
        floatingBubbleView?.let { bubble ->
            bubbleParams?.let { params ->
                bubble.setWindowManager(windowManager, params)
                windowManager.addView(bubble, params)
                Log.d(TAG, "Floating bubble added to WindowManager")
            }
        }
    }

    /**
     * Tạo Action Panel khi người dùng nhấn giữ
     */
    private fun createActionPanel() {
        if (isPanelVisible) return

        Log.d(TAG, "Creating action panel")

        // Ẩn floating bubble
        hideFloatingBubble()

        // Tạo ActionPanelView
        actionPanelView = ActionPanelView(this).apply {
            // Đặt giá trị hiện tại từ service vào panel
            updateSettings(currentTranslationMode, currentFromLanguage, currentToLanguage)
            setActionPanelListener(panelListener)
        }

        // Tạo LayoutParams cho panel
        panelParams = WindowManager.LayoutParams(
            300, // Smaller width - giảm từ 400 xuống 300
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        // SỬA LẠI KHỐI NÀY - THÊM GRAVITY CHO PANEL
        panelParams?.apply {
            // THÊM DÒNG QUAN TRỌNG NÀY
            gravity = android.view.Gravity.TOP or android.view.Gravity.START

            // Hiển thị panel ở vị trí của bubble
            x = bubbleParams?.x ?: 0
            y = bubbleParams?.y ?: 100
        }

        // Thêm panel vào WindowManager
        actionPanelView?.let { panel ->
            panelParams?.let { params ->
                windowManager.addView(panel, params)
                isPanelVisible = true
                Log.d(TAG, "Action panel added to WindowManager")
            }
        }
    }

    /**
     * Ẩn floating bubble tạm thời
     */
    private fun hideFloatingBubble() {
        floatingBubbleView?.let { bubble ->
            if (bubble.isAttachedToWindow) {
                windowManager.removeView(bubble)
                Log.d(TAG, "Floating bubble hidden")
            }
        }
    }

    /**
     * Hiển thị lại floating bubble và ẩn panel
     */
    private fun showFloatingBubble() {
        if (isPanelVisible) {
            // Ẩn panel
            actionPanelView?.let { panel ->
                if (panel.isAttachedToWindow) {
                    windowManager.removeView(panel)
                    isPanelVisible = false
                    Log.d(TAG, "Action panel hidden")
                }
            }
            actionPanelView = null
        }

        // Hiển thị lại bubble
        floatingBubbleView?.let { bubble ->
            bubbleParams?.let { params ->
                if (!bubble.isAttachedToWindow) {
                    windowManager.addView(bubble, params)
                    Log.d(TAG, "Floating bubble shown")
                }
            }
        }
    }

    /**
     * Listener cho FloatingBubbleView
     */
    private val bubbleListener = object : FloatingBubbleView.FloatingBubbleListener {
        override fun onTap() {
            Log.d(TAG, "Bubble tapped - executing current function: $currentTranslationMode")
            executeTranslationFunction()
        }

        override fun onLongPress() {
            Log.d(TAG, "Bubble long pressed - showing action panel")
            createActionPanel()
        }

        override fun onPositionChanged(x: Int, y: Int) {
            // Cập nhật vị trí cho panel (nếu cần)
            bubbleParams?.x = x
            bubbleParams?.y = y
        }
    }

    /**
     * Listener cho ActionPanelView
     */
    private val panelListener = object : ActionPanelView.ActionPanelListener {
        override fun onModeSelected(mode: TranslationMode) {
            Log.d(TAG, "Mode selected: $mode")
            currentTranslationMode = mode
            floatingBubbleView?.setTranslationMode(mode)
            
            // Hiển thị thông báo đặc biệt khi chuyển sang chế độ manga
            if (mode == TranslationMode.MANGA) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        applicationContext,
                        "Đã bật chế độ dịch Manga - tối ưu cho ô thoại và văn bản dọc",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            
            // Đồng bộ với cài đặt trong database
            syncSettingsToDatabase()
        }

        override fun onLanguageChanged(fromLang: String, toLang: String) {
            Log.d(TAG, "Language changed in panel: $fromLang -> $toLang")
            
            // Lưu giá trị cũ để ghi log
            val oldFromLang = currentFromLanguage
            val oldToLang = currentToLanguage
            
            // Cập nhật giá trị trong service
            currentFromLanguage = fromLang
            currentToLanguage = toLang
            
            // QUAN TRỌNG: Cập nhật ngay lập tức cho TranslationManager
            translationManager.setLanguages(fromLang, toLang)
            Log.d(TAG, "Updated TranslationManager languages: $fromLang → $toLang")
            
            // Đồng bộ với cài đặt trong database
            syncSettingsToDatabase()
            
            // Hiển thị thông báo để người dùng biết đã đồng bộ
            val fromDisplay = com.example.transapp.utils.LanguageUtils.getLanguageDisplayName(fromLang)
            val toDisplay = com.example.transapp.utils.LanguageUtils.getLanguageDisplayName(toLang)
            
            Toast.makeText(
                this@OverlayService,
                "Đã đổi ngôn ngữ: $fromDisplay → $toDisplay",
                Toast.LENGTH_SHORT
            ).show()
            
            // Ghi log chi tiết để debug
            Log.d(TAG, "Language change complete: $oldFromLang → $oldToLang changed to $fromLang → $toLang")
        }

        override fun onBackPressed() {
            Log.d(TAG, "Back pressed - hiding panel")
            showFloatingBubble()
        }

        override fun onStopPressed() {
            Log.d(TAG, "Stop pressed - stopping service")
            stopSelf()
        }
    }
    
    /**
     * Đồng bộ cài đặt hiện tại với database để đồng bộ với MainActivity
     * Đồng thời cập nhật các cài đặt cho TranslationManager
     */
    private fun syncSettingsToDatabase() {
        serviceScope.launch {
            try {
                // Lưu cài đặt ngôn ngữ hiện tại
                repository.updateSourceLanguage(currentFromLanguage)
                repository.updateTargetLanguage(currentToLanguage)
                
                // Chuyển đổi từ model.TranslationMode sang config.ModelConfig.TranslationMode
                val configMode = when (currentTranslationMode) {
                    TranslationMode.FULL_SCREEN -> ModelConfig.TranslationMode.FULL_SCREEN
                    TranslationMode.PARTIAL_SCREEN -> ModelConfig.TranslationMode.SELECTION
                    TranslationMode.AUTO_TRANSLATE -> ModelConfig.TranslationMode.AUTO
                    TranslationMode.MANGA -> ModelConfig.TranslationMode.MANGA
                }
                
                // Lưu chế độ dịch hiện tại
                repository.updateTranslationMode(configMode)
                
                // Lấy thông tin nhà cung cấp dịch hiện tại từ database
                val settings = repository.getSettingsSync()
                
                // Đồng bộ thông tin nhà cung cấp dịch với TranslationManager
                try {
                    // Chuyển đổi từ String thành enum TranslationProvider
                    val provider = ModelConfig.TranslationProvider.valueOf(settings.translationProvider)
                    val selectedModel = settings.selectedModel
                    
                    // Cập nhật thông tin nhà cung cấp dịch cho TranslationManager
                    translationManager.updateTranslationProvider(provider, selectedModel)
                    
                    Log.d(TAG, "Translation provider updated during sync: $provider, model: $selectedModel")
                } catch (e: Exception) {
                    Log.e(TAG, "Error updating translation provider during sync: ${e.message}")
                }
                
                Log.d(TAG, "Settings synchronized to database: $currentFromLanguage → $currentToLanguage, mode=$currentTranslationMode, provider=${settings.translationProvider}")
            } catch (e: Exception) {
                Log.e(TAG, "Error synchronizing settings to database: ${e.message}")
            }
        }
    }

    /**
     * Thực thi chức năng dịch thuật dựa vào mode hiện tại
     */
    private fun executeTranslationFunction() {
        // Log ngôn ngữ hiện tại để kiểm tra
        Log.d(TAG, "Translation languages: $currentFromLanguage → $currentToLanguage")
        
        when (currentTranslationMode) {
            TranslationMode.FULL_SCREEN -> {
                Log.d(TAG, "Executing full screen translation")
                hideFloatingBubble()
                // Chụp toàn màn hình
                // Reset vùng chọn vì đây là toàn màn hình
                lastSelectionRect = null
                screenCaptureManager.captureScreen(object : ScreenCaptureManager.OnScreenCaptureListener {
                    override fun onScreenCaptured(bitmap: Bitmap) {
                        // OCR
                        Log.d(TAG, "Starting OCR with languages: $currentFromLanguage → $currentToLanguage")
                        translationManager.recognizeText(bitmap, object : TranslationManager.OnTextRecognizedListener {
                            override fun onTextRecognized(text: String, blocks: List<TranslationManager.TextBlock>) {
                                // Dịch
                                Log.d(TAG, "Text recognized, translating from $currentFromLanguage to $currentToLanguage")
                                Log.d(TAG, "Detected ${blocks.size} text blocks for translation")
                                
                                // Sử dụng phương thức recognizeAndTranslate mới
                                translationManager.recognizeAndTranslate(
                                    bitmap,
                                    currentFromLanguage,
                                    currentToLanguage,
                                    object : TranslationManager.OnRecognizeAndTranslateListener {
                                        override fun onComplete(results: List<TranslationManager.TranslationResult>) {
                                            Log.d(TAG, "Received ${results.size} individual translation results")
                                            showAdvancedTranslationResults(results)
                                            bitmap.recycle() // Recycle bitmap after processing
                                        }
                                        
                                        override fun onError(error: String) {
                                            Log.e(TAG, "Translation error: $error")
                                            showTranslationResult("", "[Lỗi dịch]: $error")
                                            bitmap.recycle() // Recycle bitmap after error
                                        }
                                    }
                                )
                            }
                            override fun onError(error: String) {
                                Log.e(TAG, "OCR error: $error")
                                showTranslationResult("", "[Lỗi OCR]: $error")
                                bitmap.recycle() // Recycle bitmap after OCR failure
                            }
                        })
                        // Don't recycle bitmap here as it's used asynchronously
                    }
                    override fun onError(error: String) {
                        // Xử lý lỗi chụp màn hình đúng cách - không hiển thị kết quả dịch nữa
                        Log.e(TAG, "Screen capture error: $error")
                        // Hiển thị thông báo lỗi và hiển thị lại nút nổi
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(
                                applicationContext,
                                "Lỗi chụp màn hình: $error",
                                Toast.LENGTH_SHORT
                            ).show()
                            // Hiển thị lại nút nổi
                            showFloatingBubble()
                        }
                    }
                })
            }

            TranslationMode.PARTIAL_SCREEN -> {
                Log.d(TAG, "Executing partial screen translation")
                hideFloatingBubble()
                showRegionSelectionOverlay()
            }

            TranslationMode.AUTO_TRANSLATE -> {
                Log.d(TAG, "Executing auto translation")
                // TODO: Triển khai dịch tự động liên tục nếu cần
            }
            
            TranslationMode.MANGA -> {
                Log.d(TAG, "Executing manga translation")
                hideFloatingBubble()
                // For manga mode, we'll use partial screen translation but with manga optimizations
                showRegionSelectionOverlay()
                // The manga mode optimizations are applied in TranslationOverlayView
            }
        }
    }

    /**
     * Hiển thị overlay chọn vùng, sau khi chọn sẽ chụp và dịch vùng đó
     * Hỗ trợ nhấn hai lần để xác nhận hoặc hủy bỏ
     */
    private fun showRegionSelectionOverlay() {
        if (regionSelectionView != null) return

        regionSelectionView = RegionSelectionView(this).apply {
            // Xử lý khi người dùng nhấn hai lần để xác nhận vùng chọn
            setOnSelectionFinishedListener { rectF ->
                // Khi người dùng chọn xong vùng và xác nhận (nhấn hai lần vào vùng đã chọn)
                removeRegionSelectionOverlay()
                // Lưu lại vùng chọn để hiển thị kết quả dịch tại đúng vị trí
                lastSelectionRect = rectF
                // Chụp vùng đã chọn
                screenCaptureManager.captureScreenRegion(
                    rectF.left.toInt(), rectF.top.toInt(),
                    (rectF.right - rectF.left).toInt(), (rectF.bottom - rectF.top).toInt(),
                    object : ScreenCaptureManager.OnScreenCaptureListener {
                        override fun onScreenCaptured(bitmap: Bitmap) {
                            Log.d(TAG, "Region captured, starting OCR with languages: $currentFromLanguage → $currentToLanguage")
                            translationManager.recognizeText(bitmap, object : TranslationManager.OnTextRecognizedListener {
                                override fun onTextRecognized(text: String, blocks: List<TranslationManager.TextBlock>) {
                                    Log.d(TAG, "Text recognized from region, translating from $currentFromLanguage to $currentToLanguage")
                                    Log.d(TAG, "Detected ${blocks.size} text blocks in selected region")
                                    
                                    // Sử dụng phương thức recognizeAndTranslate mới cho vùng được chọn
                                    translationManager.recognizeAndTranslate(
                                        bitmap,
                                        currentFromLanguage,
                                        currentToLanguage,
                                        object : TranslationManager.OnRecognizeAndTranslateListener {
                                            override fun onComplete(results: List<TranslationManager.TranslationResult>) {
                                                Log.d(TAG, "Received ${results.size} individual translation results for region")
                                                
                                                // Debug: Log chi tiết một số kết quả dịch đầu tiên
                                                if (results.isNotEmpty()) {
                                                    for (i in 0 until minOf(results.size, 3)) {
                                                        Log.d(TAG, "Translation result $i: Original='${results[i].originalText}', Translated='${results[i].translatedText}'")
                                                    }
                                                } else {
                                                    Log.w(TAG, "No translation results received although OCR detected text")
                                                }
                                                
                                                showAdvancedTranslationResults(results)
                                                bitmap.recycle() // Recycle bitmap after processing
                                            }
                                            
                                            override fun onError(error: String) {
                                                Log.e(TAG, "Region translation error: $error")
                                                showTranslationResult("", "[Lỗi dịch]: $error")
                                                bitmap.recycle() // Recycle bitmap after error
                                            }
                                        }
                                    )
                                }
                                override fun onError(error: String) {
                                    Log.e(TAG, "Region OCR error: $error")
                                    showTranslationResult("", "[Lỗi OCR]: $error")
                                    bitmap.recycle() // Recycle bitmap after OCR failure
                                }
                            })
                            // Don't recycle bitmap here as it's used asynchronously
                        }
                        override fun onError(error: String) {
                            // Xử lý lỗi chụp vùng màn hình đúng cách
                            Log.e(TAG, "Region capture error: $error")
                            // Hiển thị thông báo lỗi và hiển thị lại nút nổi
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(
                                    applicationContext,
                                    "Lỗi chụp vùng màn hình: $error",
                                    Toast.LENGTH_SHORT
                                ).show()
                                // Hiển thị lại nút nổi
                                showFloatingBubble()
                            }
                        }
                    }
                )
            }
            
            // Xử lý khi người dùng hủy bỏ việc chọn vùng (nhấn hai lần bên ngoài vùng đã chọn)
            setOnSelectionCancelListener {
                // Khi người dùng hủy bỏ việc chọn vùng
                removeRegionSelectionOverlay()
                // Hiển thị lại nút nổi
                showFloatingBubble()
                // Hiển thị thông báo
                Handler(Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(
                        this@OverlayService,
                        "Đã hủy chọn vùng",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        
        regionParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        windowManager.addView(regionSelectionView, regionParams)
    }

    private fun removeRegionSelectionOverlay() {
        regionSelectionView?.let { view ->
            if (view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        }
        regionSelectionView = null
        regionParams = null
    }

    /**
     * Hiển thị overlay kết quả dịch
     * Trong phiên bản mới: chỉ hiển thị văn bản đã dịch, đặt tại vị trí gốc
     */
    private var lastSelectionRect: RectF? = null
    private var currentTextBlocks = listOf<TranslationManager.TextBlock>()
    
    // Biến mới cho view overlay duy nhất
    private var translationOverlayView: TranslationOverlayView? = null
    
    /**
     * Hiển thị kết quả dịch từng khối văn bản riêng biệt dựa trên kết quả từ recognizeAndTranslate
     * Cải tiến: sử dụng một view container duy nhất để tránh màn hình đen
     */
    private fun showAdvancedTranslationResults(results: List<TranslationManager.TranslationResult>) {
        removeTranslationResultOverlay()
        
        if (results.isEmpty()) {
            Log.d(TAG, "No translation results to display")
            showFloatingBubble() // Hiển thị lại nút nổi nếu không có kết quả
            return
        }
        
        // Kiểm tra chế độ dịch hiện tại để xác định liệu có phải là chế độ dịch manga
        val isMangaMode = currentTranslationMode == TranslationMode.MANGA
        Log.d(TAG, "Showing ${results.size} advanced translation results in single overlay, manga mode: $isMangaMode")
        
        // 1. Tạo một overlay view DUY NHẤT
        translationOverlayView = TranslationOverlayView(this).apply {
            // 1.5 Thiết lập chế độ manga nếu cần
            setMangaMode(isMangaMode)
            
            // 2. Cập nhật kết quả cho nó
            setResults(results)
            
            // 3. Thiết lập listener để xử lý khi người dùng muốn đóng overlay
            setOnCloseListener(object : TranslationOverlayView.OnCloseListener {
                override fun onClose() {
                    Log.d(TAG, "TranslationOverlay closed by user")
                    removeTranslationResultOverlay()
                    showFloatingBubble()
                }
            })
        }
        
        // 4. Tạo LayoutParams cho view container này
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, // Chiếm toàn màn hình
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            // FLAG_NOT_TOUCHABLE không được sử dụng để cho phép tương tác với overlay
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT // Quan trọng: phải TRANSLUCENT (không phải TRANSPARENT)
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Áp dụng hiệu ứng animation nhẹ nhàng
            windowAnimations = android.R.style.Animation_Dialog
        }
        
        // 5. Thêm view DUY NHẤT này vào WindowManager
        windowManager.addView(translationOverlayView, params)
        Log.d(TAG, "Added single transparent overlay for translation results")
    }
    
    /**
     * Hiển thị kết quả dịch tại vị trí của từng block văn bản
     * Phương thức này được giữ lại để tương thích với các phần code cũ chưa cập nhật
     */
    private fun showTranslationResult(original: String, translated: String) {
        removeTranslationResultOverlay()
        
        if (currentTextBlocks.isNotEmpty()) {
            // Phân tích và tách văn bản dịch thành các phần riêng biệt để ghép với từng block
            val translationParts = splitTranslationForBlocks(original, translated, currentTextBlocks)
            
            // Hiển thị kết quả dịch cho từng block text
            Log.d(TAG, "Showing individual translation results for ${currentTextBlocks.size} text blocks")
            
            for (i in currentTextBlocks.indices) {
                val block = currentTextBlocks[i]
                
                // Lấy bản dịch tương ứng cho block này
                val blockTranslation = if (i < translationParts.size) translationParts[i] else block.text
                
                // Đối với mỗi block text, tạo một TranslationResultView riêng
                val resultView = TranslationResultView(this).apply {
                    setShowOriginalText(false) // Chỉ hiển thị bản dịch
                    setResult(block.text, blockTranslation)
                    setOnClickListener {
                        removeTranslationResultOverlay()
                        showFloatingBubble()
                    }
                }
                
                val blockParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    },
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    // Đặt vị trí chính xác như block text gốc
                    x = block.bounds.left
                    y = block.bounds.top
                }
                
                // Thêm vào một danh sách để dễ quản lý
                resultViews.add(resultView)
                resultParamsList.add(blockParams)
                
                // Thêm vào WindowManager
                windowManager.addView(resultView, blockParams)
                
                Log.d(TAG, "Added translation overlay at (${block.bounds.left}, ${block.bounds.top})")
            }
        } else {
            // Hiển thị một kết quả dịch duy nhất (phương pháp cũ)
            Log.d(TAG, "Showing single translation result")
            
            // Tạo TranslationResultView chỉ hiển thị kết quả dịch (không hiển thị text gốc)
            translationResultView = TranslationResultView(this).apply {
                setShowOriginalText(false) // Chỉ hiển thị bản dịch
                setResult(original, translated)
                setOnResultClickListener {
                    removeTranslationResultOverlay()
                    showFloatingBubble()
                }
            }
            
            // Tạo LayoutParams để hiển thị tại vị trí chọn
            resultParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                
                // Đặt vào vị trí của vùng đã chọn hoặc giữa màn hình nếu không có vùng chọn
                lastSelectionRect?.let { rect ->
                    x = rect.left.toInt()
                    y = rect.top.toInt()
                } ?: run {
                    // Nếu không có vùng chọn, hiển thị ở giữa màn hình
                    x = 0
                    y = 200
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                }
            }
            
            // Thêm vào WindowManager
            windowManager.addView(translationResultView, resultParams)
        }
    }
    
    // Danh sách để quản lý nhiều kết quả dịch
    private val resultViews = mutableListOf<TranslationResultView>()
    private val resultParamsList = mutableListOf<WindowManager.LayoutParams>()

    /**
     * Phân tích và chia nhỏ văn bản dịch thành các phần riêng biệt cho từng block
     * Sử dụng TranslationManager để thực hiện phân tách
     */
    private fun splitTranslationForBlocks(original: String, translated: String, blocks: List<TranslationManager.TextBlock>): List<String> {
        return translationManager.splitTranslationForBlocks(original, translated, blocks)
    }
    
    private fun removeTranslationResultOverlay() {
        // Xóa view overlay mới nếu có
        translationOverlayView?.let { view ->
            if (view.isAttachedToWindow) {
                try {
                    windowManager.removeView(view)
                    Log.d(TAG, "Removed translation overlay container")
                } catch (e: Exception) {
                    Log.e(TAG, "Error removing translation overlay: ${e.message}")
                }
            }
        }
        translationOverlayView = null
        
        // Xóa view kết quả dịch chính nếu có (giữ cho tương thích ngược)
        translationResultView?.let { view ->
            if (view.isAttachedToWindow) {
                try {
                    windowManager.removeView(view)
                } catch (e: Exception) {
                    Log.e(TAG, "Error removing translation result view: ${e.message}")
                }
            }
        }
        translationResultView = null
        resultParams = null
        
        // Xóa tất cả các view kết quả dịch phụ (giữ cho tương thích ngược)
        for (view in resultViews) {
            if (view.isAttachedToWindow) {
                try {
                    windowManager.removeView(view)
                } catch (e: Exception) {
                    Log.e(TAG, "Error removing result view: ${e.message}")
                }
            }
        }
        resultViews.clear()
        resultParamsList.clear()
        
        // Reset danh sách blocks
        currentTextBlocks = emptyList()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service destroyed")

        try {
            // Clean up floating bubble
            floatingBubbleView?.let { bubble ->
                if (bubble.isAttachedToWindow) {
                    windowManager.removeView(bubble)
                    Log.d(TAG, "Floating bubble removed")
                }
            }

            // Clean up action panel
            actionPanelView?.let { panel ->
                if (panel.isAttachedToWindow) {
                    windowManager.removeView(panel)
                    Log.d(TAG, "Action panel removed")
                }
            }

            // Clean up region selection
            regionSelectionView?.let { view ->
                if (view.isAttachedToWindow) {
                    windowManager.removeView(view)
                }
            }
            
            // Clean up translation overlay (mới)
            translationOverlayView?.let { view ->
                if (view.isAttachedToWindow) {
                    try {
                        windowManager.removeView(view)
                        Log.d(TAG, "Translation overlay removed")
                    } catch (e: Exception) {
                        Log.e(TAG, "Error removing translation overlay in onDestroy: ${e.message}")
                    }
                }
            }

            // Clean up translation result (cũ)
            translationResultView?.let { view ->
                if (view.isAttachedToWindow) {
                    windowManager.removeView(view)
                }
            }

            // Dọn dẹp các view trong danh sách (cũ)
            for (view in resultViews) {
                if (view.isAttachedToWindow) {
                    windowManager.removeView(view)
                }
            }
            
            // Release managers
            screenCaptureManager.release()
            translationManager.release()
            
            // Đặt tất cả các tham chiếu về null để tránh rò rỉ bộ nhớ
            floatingBubbleView = null
            actionPanelView = null
            regionSelectionView = null
            regionParams = null
            translationResultView = null
            resultParams = null
            translationOverlayView = null
            resultViews.clear()
            resultParamsList.clear()
            
        } catch (e: Exception) {
            Log.e(TAG, "Error during service cleanup: ${e.message}")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}