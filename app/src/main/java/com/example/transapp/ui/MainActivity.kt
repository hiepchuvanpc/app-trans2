package com.example.transapp.ui

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.transapp.R
import com.example.transapp.TranslationApplication
import com.example.transapp.config.ModelConfig
import com.example.transapp.data.database.AppSettings
import com.example.transapp.data.repository.TranslationRepository
import com.example.transapp.databinding.ActivityMainBinding
import com.example.transapp.service.OverlayService
import com.example.transapp.utils.LanguageUtils
import com.example.transapp.utils.PermissionUtils
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: TranslationRepository
    private var currentSettings: AppSettings? = null
    
    // Media projection for screen capture
    private val mediaProjectionManager by lazy {
        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }
    
    // Permission launchers
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        if (PermissionUtils.hasOverlayPermission(this)) {
            requestMediaProjectionPermission()
        } else {
            Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác", Toast.LENGTH_SHORT).show()
        }
    }
    
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            requestOverlayPermission()
        } else {
            Toast.makeText(this, "Cần quyền thông báo để chạy dịch vụ", Toast.LENGTH_SHORT).show()
        }
    }
    
    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                startTranslationService(data)
            }
        } else {
            Toast.makeText(this, "Cần quyền chụp màn hình để dịch", Toast.LENGTH_SHORT).show()
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        repository = TranslationRepository((application as TranslationApplication).database)
        
        // Initialize default settings if needed
        lifecycleScope.launch {
            val existingSettings = repository.getSettingsSync()
            if (existingSettings.id == 0) {
                // First time, create default settings with Auto -> English
                val defaultSettings = AppSettings(
                    id = 1,
                    sourceLanguage = "auto",  // Tự động phát hiện là nguồn mặc định
                    targetLanguage = "vi"     // Tiếng Việt là đích mặc định
                )
                repository.updateSettings(defaultSettings)
                Log.d("MainActivity", "Created new default settings in database: ${defaultSettings.sourceLanguage} -> ${defaultSettings.targetLanguage}")
            }
            
            // Log current settings
            Log.d("MainActivity", "Current settings: sourceLanguage=${existingSettings.sourceLanguage}, " +
                    "targetLanguage=${existingSettings.targetLanguage}, " +
                    "translationMode=${existingSettings.translationMode}")
        }
        
        setupUI()
        observeSettings()
        setupClickListeners()
    }
    
    private fun isServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        for (service in manager.getRunningServices(Integer.MAX_VALUE)) {
            if (OverlayService::class.java.name == service.service.className) {
                return true
            }
        }
        return false
    }
    
    override fun onResume() {
        super.onResume()
        // Check service status when returning to app
        lifecycleScope.launch {
            val isActuallyRunning = isServiceRunning()
            val settings = repository.getSettingsSync()
            Log.d("MainActivity", "onResume: service actually running=$isActuallyRunning, db says=${settings.isServiceRunning}")
            
            // Sync database with actual service state
            if (isActuallyRunning != settings.isServiceRunning) {
                repository.updateServiceRunning(isActuallyRunning)
            }
            
            // Đồng bộ ngôn ngữ từ database (có thể đã được cập nhật từ OverlayService)
            binding.btnSourceLanguage.text = LanguageUtils.getLanguageDisplayName(settings.sourceLanguage)
            binding.btnTargetLanguage.text = LanguageUtils.getLanguageDisplayName(settings.targetLanguage)
            
            // Ghi log để debug
            Log.d("MainActivity", "onResume: UI languages updated from database: ${settings.sourceLanguage} → ${settings.targetLanguage}")
            Log.d("MainActivity", "onResume: UI text: ${binding.btnSourceLanguage.text} → ${binding.btnTargetLanguage.text}")
            
            updateTranslationButton(isActuallyRunning)
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // If service is running and activity is destroyed, make sure database reflects correct state
        lifecycleScope.launch {
            val settings = repository.getSettingsSync()
            if (settings.isServiceRunning) {
                // Service might still be running, don't change state
            }
        }
    }
    
    private fun setupUI() {
        // Setup language spinners
        setupLanguageSelectors()
        
        // Setup AI provider spinner
        setupAiProviderSpinner()
        
        // Setup AI model spinner
        setupAiModelSpinner()
    }
    
    private fun setupLanguageSelectors() {
        // For now, we'll use simple button clicks to show language selection dialogs
        binding.btnSourceLanguage.setOnClickListener {
            showLanguageSelectionDialog(true)
        }
        
        binding.btnTargetLanguage.setOnClickListener {
            showLanguageSelectionDialog(false)
        }
        
        binding.btnSwapLanguages.setOnClickListener {
            swapLanguages()
        }
    }
    
    private fun setupAiProviderSpinner() {
        val providers = listOf("Gemini AI", "OpenRouter AI")
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, providers)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerAiProvider.adapter = adapter
        
        binding.spinnerAiProvider.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
            val provider = when (position) {
                0 -> ModelConfig.TranslationProvider.GEMINI
                1 -> ModelConfig.TranslationProvider.OPENROUTER
                else -> ModelConfig.TranslationProvider.GEMINI
            }
            
            lifecycleScope.launch {
                repository.updateTranslationProvider(provider)
            }
            
            updateAiModelSpinner(provider)
            }
            
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {
                // Do nothing
            }
        }
    }
    
    private fun setupAiModelSpinner() {
        // Initially load Gemini models
        updateAiModelSpinner(ModelConfig.TranslationProvider.GEMINI)
    }
    
    private fun updateAiModelSpinner(provider: ModelConfig.TranslationProvider) {
        val models = ModelConfig.getModelDisplayNamesForProvider(provider)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, models)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerAiModel.adapter = adapter
        
        if (models.isNotEmpty()) {
            binding.spinnerAiModel.setSelection(0)
        }
    }
    
    private fun observeSettings() {
        lifecycleScope.launch {
            repository.getSettings().collectLatest { settings ->
                val currentSettingsValue = settings ?: AppSettings()
                currentSettings = currentSettingsValue
                updateUIFromSettings(currentSettingsValue)
            }
        }
    }
    
    private fun updateUIFromSettings(settings: AppSettings) {
        // Update language buttons - sử dụng LanguageUtils2 cho tên hiển thị
        binding.btnSourceLanguage.text = com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(settings.sourceLanguage)
        binding.btnTargetLanguage.text = com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(settings.targetLanguage)
        
        // Update switches
        binding.switchOfflineTranslation.isChecked = settings.useOfflineTranslation
        binding.switchAiTranslation.isChecked = settings.useAiTranslation
        
        // Show/hide AI options
        binding.layoutAiOptions.visibility = if (settings.useAiTranslation) {
            android.view.View.VISIBLE
        } else {
            android.view.View.GONE
        }
        
        // Update AI provider spinner
        val providerPosition = when (ModelConfig.TranslationProvider.valueOf(settings.translationProvider)) {
            ModelConfig.TranslationProvider.GEMINI -> 0
            ModelConfig.TranslationProvider.OPENROUTER -> 1
            else -> 0
        }
        binding.spinnerAiProvider.setSelection(providerPosition)
        
        // Update translation mode
        when (ModelConfig.TranslationMode.valueOf(settings.translationMode)) {
            ModelConfig.TranslationMode.FULL_SCREEN -> binding.radioFullScreen.isChecked = true
            ModelConfig.TranslationMode.SELECTION -> binding.radioSelection.isChecked = true
            ModelConfig.TranslationMode.AUTO -> binding.radioAuto.isChecked = true
            ModelConfig.TranslationMode.MANGA -> binding.radioManga.isChecked = true
        }
        
        // Update start/stop button
        updateTranslationButton(settings.isServiceRunning)
    }
    
    private fun setupClickListeners() {
        // Settings button
        binding.fabSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        
        // Offline translation switch
        binding.switchOfflineTranslation.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                repository.updateUseOfflineTranslation(isChecked)
            }
        }
        
        // AI translation switch
        binding.switchAiTranslation.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                repository.updateUseAiTranslation(isChecked)
            }
            
            binding.layoutAiOptions.visibility = if (isChecked) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
        }
        
        // Translation mode radio buttons
        binding.radioGroupTranslationMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.radioFullScreen -> ModelConfig.TranslationMode.FULL_SCREEN
                R.id.radioSelection -> ModelConfig.TranslationMode.SELECTION
                R.id.radioAuto -> ModelConfig.TranslationMode.AUTO
                R.id.radioManga -> ModelConfig.TranslationMode.MANGA
                else -> ModelConfig.TranslationMode.FULL_SCREEN
            }
            
            lifecycleScope.launch {
                repository.updateTranslationMode(mode)
            }
        }
        
        // Start/Stop translation switch
        binding.switchTranslationService.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                val isActuallyRunning = isServiceRunning()
                Log.d("MainActivity", "Translation switch changed: isChecked=$isChecked, service actually running=$isActuallyRunning")
                
                if (isChecked && !isActuallyRunning) {
                    // Bật dịch
                    startTranslationFlow()
                } else if (!isChecked && isActuallyRunning) {
                    // Tắt dịch
                    stopTranslationService()
                } else if (isChecked != isActuallyRunning) {
                    // Đồng bộ UI nếu trạng thái không khớp
                    binding.switchTranslationService.isChecked = isActuallyRunning
                }
            }
        }
        
        // Giữ lại nút cũ để tương thích ngược (sẽ không hiển thị)
        binding.fabStartTranslation.setOnClickListener {
            lifecycleScope.launch {
                val isActuallyRunning = isServiceRunning()
                if (isActuallyRunning) {
                    stopTranslationService()
                } else {
                    startTranslationFlow()
                }
            }
        }
    }
    
    private fun showLanguageSelectionDialog(isSource: Boolean) {
        // Sử dụng LanguageUtils2 với danh sách ngôn ngữ đã lọc
        val languages = if (isSource) {
            com.example.transapp.utils.LanguageUtils2.getSupportedSourceLanguages() // Bao gồm "Tự động"
        } else {
            com.example.transapp.utils.LanguageUtils2.getSupportedTargetLanguages() // Không bao gồm "Tự động"
        }
        val languageNames = languages.map { it.second }.toTypedArray()
        
        val builder = AlertDialog.Builder(this)
            .setTitle(if (isSource) "Chọn ngôn ngữ đầu vào" else "Chọn ngôn ngữ đầu ra")
            
        // Hiển thị thông báo rõ ràng hơn về hạn chế OCR
        val message = "LƯU Ý QUAN TRỌNG:\n\n" +
                     "Ứng dụng chỉ hỗ trợ OCR tốt cho tiếng Việt, tiếng Anh và các ngôn ngữ Latin.\n\n" +
                     "Các ngôn ngữ tượng hình như tiếng Trung, Nhật, Hàn sẽ KHÔNG được nhận dạng chính xác " +
                     "do giới hạn của công nghệ OCR. Khi màn hình hiển thị chữ tượng hình, OCR có thể không " +
                     "tìm thấy văn bản nào để dịch."
        builder.setMessage(message)
        
        builder.setItems(languageNames) { _, which ->
            val selectedLanguage = languages[which].first
                
                lifecycleScope.launch {
                    // Kiểm tra logic giống Google Translate
                    val currentSettings = repository.getSettingsSync()
                    
                    if (isSource) {
                        // Đặt ngôn ngữ nguồn trước
                        repository.updateSourceLanguage(selectedLanguage)
                        binding.btnSourceLanguage.text = LanguageUtils.getLanguageDisplayName(selectedLanguage)
                        
                        // Chỉ đổi nếu trùng hệt
                        if (selectedLanguage == currentSettings.targetLanguage && selectedLanguage != "auto") {
                            val newTarget = getAlternativeLanguage(selectedLanguage)
                            repository.updateTargetLanguage(newTarget)
                            binding.btnTargetLanguage.text = LanguageUtils.getLanguageDisplayName(newTarget)
                            Log.d("MainActivity", "Đã thay đổi ngôn ngữ đích thành $newTarget để tránh trùng lặp")
                        }
                        
                        Log.d("MainActivity", "Đã cập nhật ngôn ngữ nguồn thành $selectedLanguage")
                    } else {
                        // Đặt ngôn ngữ đích trước
                        repository.updateTargetLanguage(selectedLanguage)
                        binding.btnTargetLanguage.text = LanguageUtils.getLanguageDisplayName(selectedLanguage)
                        
                        // Chỉ đổi nếu trùng hệt
                        if (selectedLanguage == currentSettings.sourceLanguage && currentSettings.sourceLanguage != "auto") {
                            val newSource = getAlternativeLanguage(selectedLanguage)
                            repository.updateSourceLanguage(newSource)
                            binding.btnSourceLanguage.text = LanguageUtils.getLanguageDisplayName(newSource)
                            Log.d("MainActivity", "Đã thay đổi ngôn ngữ nguồn thành $newSource để tránh trùng lặp")
                        }
                        
                        Log.d("MainActivity", "Đã cập nhật ngôn ngữ đích thành $selectedLanguage")
                    }
                }
            }
            .show()
    }
    
    /**
     * Tìm ngôn ngữ thay thế phù hợp nếu ngôn ngữ nguồn và đích trùng nhau
     */
    private fun getAlternativeLanguage(current: String): String {
        // Thử các ngôn ngữ này theo thứ tự ưu tiên
        // Thêm nhiều ngôn ngữ tượng hình vào danh sách ưu tiên
        val alternatives = listOf("en", "vi", "ja", "ko", "zh-CN", "zh-TW", "th", "fr", "de", "es", "ru")
        return alternatives.firstOrNull { it != current } ?: "en"
    }
    
    private fun swapLanguages() {
        lifecycleScope.launch {
            val settings = repository.getSettingsSync()
            
            // Kiểm tra nếu source language là "auto" 
            if (settings.sourceLanguage == "auto") {
                Toast.makeText(this@MainActivity, "Không thể đổi khi đang ở chế độ tự động phát hiện", Toast.LENGTH_SHORT).show()
                return@launch
            }
            
            val tempSource = settings.sourceLanguage
            val tempTarget = settings.targetLanguage
            
            // Update UI immediately
            binding.btnSourceLanguage.text = LanguageUtils.getLanguageDisplayName(tempTarget)
            binding.btnTargetLanguage.text = LanguageUtils.getLanguageDisplayName(tempSource)
            
            // Save to database
            repository.updateSourceLanguage(tempTarget)
            repository.updateTargetLanguage(tempSource)
        }
    }
    
    private fun startTranslationFlow() {
        // Check permissions step by step
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!PermissionUtils.hasNotificationPermission(this)) {
                requestNotificationPermission()
                return
            }
        }
        
        if (!PermissionUtils.hasOverlayPermission(this)) {
            requestOverlayPermission()
            return
        }
        
        requestMediaProjectionPermission()
    }
    
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    
    private fun requestOverlayPermission() {
        AlertDialog.Builder(this)
            .setTitle("Cần quyền hiển thị")
            .setMessage("Ứng dụng cần quyền hiển thị trên các ứng dụng khác để hoạt động.")
            .setPositiveButton("Cấp quyền") { _, _ ->
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                overlayPermissionLauncher.launch(intent)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
    
    private fun requestMediaProjectionPermission() {
        val intent = mediaProjectionManager.createScreenCaptureIntent()
        mediaProjectionLauncher.launch(intent)
    }
    
    private fun startTranslationService(mediaProjectionData: Intent) {
        Log.d("MainActivity", "startTranslationService called")
        val serviceIntent = Intent(this, OverlayService::class.java)
        
        // Truyền MediaProjection permission vào service
        serviceIntent.putExtra("mediaProjectionResultCode", Activity.RESULT_OK)
        serviceIntent.putExtra("mediaProjectionData", mediaProjectionData)
        
        // Truyền thiết lập ngôn ngữ từ settings vào service
        lifecycleScope.launch {
            val settings = repository.getSettingsSync()
            
            // Lấy ngôn ngữ hiện tại từ giao diện
            val sourceText = binding.btnSourceLanguage.text.toString()
            val targetText = binding.btnTargetLanguage.text.toString()
            
            // Log để debug
            Log.d("MainActivity", "UI languages: $sourceText → $targetText")
            Log.d("MainActivity", "DB languages: ${settings.sourceLanguage} → ${settings.targetLanguage}")
            
            // Truyền ngôn ngữ từ database vào intent
            serviceIntent.putExtra("sourceLanguage", settings.sourceLanguage)
            serviceIntent.putExtra("targetLanguage", settings.targetLanguage)
            
            Log.d("MainActivity", "Passing languages to service: ${settings.sourceLanguage} → ${settings.targetLanguage}")
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            
            // Service will update database, just update UI immediately
            updateTranslationButton(true)
            Log.d("MainActivity", "Service started, button updated")
        }
    }
    
    private fun stopTranslationService() {
        Log.d("MainActivity", "stopTranslationService called")
        val serviceIntent = Intent(this, OverlayService::class.java)
        stopService(serviceIntent)
        
        // Update UI immediately, service will update database
        updateTranslationButton(false)
        Log.d("MainActivity", "Service stopped, button updated")
    }
    
    private fun updateTranslationButton(isServiceRunning: Boolean) {
        Log.d("MainActivity", "updateTranslationButton: isServiceRunning=$isServiceRunning")
        
        // Cập nhật trạng thái của switch
        binding.switchTranslationService.isChecked = isServiceRunning
        
        // Vẫn cập nhật nút cũ để tương thích ngược (dù không hiển thị)
        if (isServiceRunning) {
            binding.fabStartTranslation.text = "Dừng dịch"
            binding.fabStartTranslation.setIconResource(R.drawable.ic_stop)
            binding.fabStartTranslation.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_red_dark)
            Log.d("MainActivity", "Translation switch set to ON state")
        } else {
            binding.fabStartTranslation.text = "Bắt đầu dịch"
            binding.fabStartTranslation.setIconResource(R.drawable.ic_play)
            binding.fabStartTranslation.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_blue_dark)
            Log.d("MainActivity", "Translation switch set to OFF state")
        }
    }
}
