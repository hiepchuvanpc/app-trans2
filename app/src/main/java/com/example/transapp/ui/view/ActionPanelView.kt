package com.example.transapp.ui.view

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.example.transapp.R
import com.example.transapp.model.TranslationMode

/**
 * View tùy chỉnh cho panel điều khiển mở rộng
 * Bao gồm chọn chức năng, chọn ngôn ngữ và điều khiển
 */
class ActionPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    // Callback interface
    interface ActionPanelListener {
        fun onModeSelected(mode: TranslationMode)
        fun onLanguageChanged(fromLang: String, toLang: String)
        fun onBackPressed()
        fun onStopPressed()
    }

    private var listener: ActionPanelListener? = null
    private var currentMode = TranslationMode.FULL_SCREEN
    private var currentFromLanguage = "vi"
    private var currentToLanguage = "en"

    // UI Components
    private lateinit var modeButtonsContainer: LinearLayout
    private lateinit var fullScreenModeButton: ImageButton
    private lateinit var partialModeButton: ImageButton
    private lateinit var autoModeButton: ImageButton
    private lateinit var mangaModeButton: ImageButton
    
    private lateinit var fromLanguageButton: TextView
    private lateinit var toLanguageButton: TextView
    private lateinit var swapLanguageButton: ImageButton
    
    private lateinit var backButton: ImageButton
    private lateinit var stopButton: ImageButton

    // Language data - Sử dụng LanguageUtils2 để lấy danh sách ngôn ngữ từ một nơi duy nhất
    private val languages by lazy {
        com.example.transapp.utils.LanguageUtils2.getSupportedLanguages().map { (key, display) -> 
            display to key
        }
    }

    init {
        orientation = VERTICAL
        setupView()
    }
    
    /**
     * Cập nhật chế độ và ngôn ngữ từ bên ngoài (màn hình chính)
     */
    fun updateSettings(mode: TranslationMode, fromLang: String, toLang: String) {
        Log.d("ActionPanelView", "Updating settings from external source: mode=$mode, fromLang=$fromLang, toLang=$toLang")
        currentMode = mode
        
        // Đảm bảo "auto" không được chọn làm ngôn ngữ đích
        if (fromLang == "auto" && toLang == "auto") {
            // Trường hợp đặc biệt: cả hai là auto, chuyển ngôn ngữ đích sang "en"
            currentFromLanguage = fromLang
            currentToLanguage = "en"
        } else if (toLang == "auto") {
            // Nếu ngôn ngữ đích là auto, chọn ngôn ngữ khác
            currentFromLanguage = fromLang
            currentToLanguage = if (fromLang == "en") "vi" else "en"
        } else {
            // Trường hợp bình thường
            currentFromLanguage = fromLang
            currentToLanguage = toLang
        }
        
        // Cập nhật UI
        updateModeSelection(mode)
        fromLanguageButton.text = currentFromLanguage.uppercase()
        toLanguageButton.text = currentToLanguage.uppercase()
        
        Log.d("ActionPanelView", "Settings updated to: mode=$currentMode, fromLang=$currentFromLanguage, toLang=$currentToLanguage")
    }

    private fun setupView() {
        // Set panel background
        setBackgroundResource(R.drawable.rounded_panel_background)
        setPadding(20, 20, 20, 20)

        // Create mode selection section
        createModeSelectionSection()
        
        // Create language selection section
        createLanguageSelectionSection()
        
        // Create control section
        createControlSection()
    }

    private fun createModeSelectionSection() {
        // Title
        val modeTitle = TextView(context).apply {
            text = "Chế độ dịch"
            textSize = 16f
            setTextColor(Color.BLACK)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        addView(modeTitle)

        // Mode buttons container
        modeButtonsContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 20)
        }

        // Full screen mode button
        fullScreenModeButton = createModeButton("⬜", TranslationMode.FULL_SCREEN)
        
        // Partial screen mode button  
        partialModeButton = createModeButton("◱", TranslationMode.PARTIAL_SCREEN)
        
        // Auto translate mode button
        autoModeButton = createModeButton("🔄", TranslationMode.AUTO_TRANSLATE)
        
        // Manga mode button
        mangaModeButton = createModeButton("📖", TranslationMode.MANGA)

        modeButtonsContainer.addView(fullScreenModeButton)
        modeButtonsContainer.addView(partialModeButton)
        modeButtonsContainer.addView(autoModeButton)
        modeButtonsContainer.addView(mangaModeButton)
        
        addView(modeButtonsContainer)
        
        // Set default selection
        updateModeSelection(currentMode)
    }

    private fun createModeButton(icon: String, mode: TranslationMode): ImageButton {
        val button = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(120, 120).apply {
                setMargins(10, 0, 10, 0)
            }
            setBackgroundResource(R.drawable.mode_button_selector)
            scaleType = ImageView.ScaleType.CENTER
            setOnClickListener {
                selectMode(mode)
            }
            // Set content description using icon parameter
            contentDescription = "Mode: $icon"
        }
        
        // Set the appropriate icon for each mode button
        when (mode) {
            TranslationMode.FULL_SCREEN -> {
                // Trang doc icon for full screen translation
                button.setImageResource(android.R.drawable.ic_menu_agenda)
                button.setBackgroundColor(ContextCompat.getColor(context, R.color.primary))
                button.contentDescription = "Dịch toàn màn hình"
            }
            TranslationMode.PARTIAL_SCREEN -> {
                // Crop icon for region selection
                button.setImageResource(android.R.drawable.ic_menu_crop)
                button.setBackgroundColor(ContextCompat.getColor(context, R.color.accent))
                button.contentDescription = "Dịch vùng chọn"
            }
            TranslationMode.AUTO_TRANSLATE -> {
                // Rotating arrow icon for auto translation
                button.setImageResource(android.R.drawable.ic_popup_sync)
                button.setBackgroundColor(ContextCompat.getColor(context, R.color.secondary))
                button.contentDescription = "Dịch tự động"
            }
            TranslationMode.MANGA -> {
                // Manga icon
                button.setImageResource(android.R.drawable.ic_menu_sort_by_size)
                button.setBackgroundColor(ContextCompat.getColor(context, R.color.teal_700))
                button.contentDescription = "Dịch manga"
            }
        }
        
        return button
    }

    private fun createLanguageSelectionSection() {
        // Language section title
        val langTitle = TextView(context).apply {
            text = "Ngôn ngữ"
            textSize = 14f
            setTextColor(Color.BLACK)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }
        addView(langTitle)

        // Language selection container
        val languageContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 15)
        }

        // Language pill button showing both languages
        val languagePill = Button(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 60).apply {
                weight = 1f
                setMargins(5, 0, 5, 0)
            }
            // Lấy tên hiển thị cho ngôn ngữ
            val fromDisplayName = languages.find { it.second == currentFromLanguage }?.first ?: currentFromLanguage
            val toDisplayName = languages.find { it.second == currentToLanguage }?.first ?: currentToLanguage
            text = "$fromDisplayName → $toDisplayName"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_button_background)
            setPadding(16, 8, 16, 8)
            // Set tag for later reference in updateLanguageDisplay
            tag = "languagePill"
            setOnClickListener { 
                // Hiển thị dialog chọn ngôn ngữ ngay lập tức mà không hiện thông báo
                showLanguageSelectionDialog()
            }
        }
        
        // Swap button
        swapLanguageButton = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(60, 60).apply {
                setMargins(10, 0, 10, 0)
            }
            setBackgroundResource(R.drawable.rounded_button)
            setImageResource(android.R.drawable.ic_menu_revert)
            setOnClickListener { swapLanguages() }
        }
        
        // Hidden buttons for backward compatibility
        fromLanguageButton = TextView(context).apply {
            visibility = View.GONE
        }
        
        toLanguageButton = TextView(context).apply {
            visibility = View.GONE
        }

        languageContainer.addView(languagePill)
        languageContainer.addView(swapLanguageButton)
        
        addView(languageContainer)
    }

    private fun createLanguageButton(languageCode: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(60, 60).apply {
                setMargins(5, 0, 5, 0)
            }
            text = languageCode.uppercase()
            textSize = 12f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.mode_button_selector)
            setOnClickListener { onClick() }
        }
    }

    private fun showLanguageSelectionDialog() {
        // Tạo layout mới cho dialog với chức năng tìm kiếm
        val dialogView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(32, 16, 32, 16)
        }

        // Thêm ô tìm kiếm
        val searchEditText = EditText(context).apply {
            hint = "Tìm kiếm ngôn ngữ..."
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 16)
            }
        }
        dialogView.addView(searchEditText)

        // Tạo TabLayout để chuyển đổi giữa ngôn ngữ nguồn và ngôn ngữ đích
        val tabLayout = com.google.android.material.tabs.TabLayout(context).apply {
            addTab(newTab().setText("Ngôn ngữ đầu vào"))
            addTab(newTab().setText("Ngôn ngữ đầu ra"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        dialogView.addView(tabLayout)

        // Tạo container cho danh sách ngôn ngữ
        val languageListView = ListView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                600 // Chiều cao cố định để không quá lớn
            )
        }
        dialogView.addView(languageListView)

        // Tạo adapter cho danh sách ngôn ngữ
        var isSourceTab = true // Mặc định hiển thị tab ngôn ngữ nguồn
        var filteredLanguages = languages.toList() // Danh sách ngôn ngữ đã lọc
        val languageAdapter = object : ArrayAdapter<Pair<String, String>>(
            context,
            android.R.layout.simple_list_item_single_choice,
            filteredLanguages
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val textView = view.findViewById<TextView>(android.R.id.text1)
                val language = getItem(position)
                
                // Cải thiện hiển thị ngôn ngữ tượng hình
                val displayName = language?.first ?: ""
                val langCode = language?.second ?: ""
                
                // Đặt font chữ lớn hơn và điều chỉnh padding cho hiển thị tốt hơn
                textView.textSize = 16f
                textView.setPadding(20, 15, 20, 15)
                
                // Hiển thị tên ngôn ngữ theo định dạng thân thiện hơn
                if (langCode == "auto") {
                    textView.text = "$displayName"
                } else if (langCode in listOf("zh-CN", "zh-TW", "ja", "ko", "th", "ar", "he", "hi", "ta", "bn")) {
                    // Với ngôn ngữ tượng hình, hiển thị cả tên gốc và mã ngôn ngữ
                    textView.text = "$displayName ($langCode)"
                } else {
                    // Với các ngôn ngữ khác, chỉ hiển thị tên
                    textView.text = displayName
                }
                
                return view
            }
        }
        languageListView.adapter = languageAdapter
        languageListView.choiceMode = ListView.CHOICE_MODE_SINGLE

        // Đặt ngôn ngữ đang chọn
        val sourceIndex = languages.indexOfFirst { it.second == currentFromLanguage }.coerceAtLeast(0)
        val targetIndex = languages.indexOfFirst { it.second == currentToLanguage }.coerceAtLeast(0)
        languageListView.setItemChecked(sourceIndex, true)

        // Khai báo hàm cập nhật danh sách ngôn ngữ theo bộ lọc và tab hiện tại
        val updateLanguageList = {
            val searchText = searchEditText.text.toString().lowercase()
            filteredLanguages = languages.filter { (displayName, code) ->
                // Lọc theo từ khóa tìm kiếm
                val matchesSearch = searchText.isEmpty() ||
                        displayName.lowercase().contains(searchText) ||
                        code.lowercase().contains(searchText)
                
                // Lọc theo tab hiện tại (loại bỏ "auto" khỏi tab ngôn ngữ đích)
                val matchesTab = isSourceTab || (!isSourceTab && code != "auto")
                
                matchesSearch && matchesTab
            }
            
            languageAdapter.clear()
            languageAdapter.addAll(filteredLanguages)
            languageAdapter.notifyDataSetChanged()
            
            // Chọn lại ngôn ngữ hiện tại
            val currentIndex = if (isSourceTab) {
                filteredLanguages.indexOfFirst { it.second == currentFromLanguage }
            } else {
                filteredLanguages.indexOfFirst { it.second == currentToLanguage }
            }
            
            if (currentIndex >= 0) {
                languageListView.setItemChecked(currentIndex, true)
            }
        }

        // Xử lý sự kiện chuyển tab
        tabLayout.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                isSourceTab = tab.position == 0
                updateLanguageList()
            }

            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
        })

        // Xử lý sự kiện tìm kiếm
        searchEditText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                updateLanguageList()
            }
        })
        // Cập nhật danh sách ban đầu
        updateLanguageList()

        // Tạo và hiển thị dialog
        val dialog = androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle("Chọn ngôn ngữ")
            .setView(dialogView)
            .setPositiveButton("Xác nhận") { _, _ ->
                // Lấy ngôn ngữ được chọn từ danh sách
                val selectedPosition = languageListView.checkedItemPosition
                if (selectedPosition != ListView.INVALID_POSITION && selectedPosition < filteredLanguages.size) {
                    val selectedLanguage = filteredLanguages[selectedPosition].second
                    
                    if (isSourceTab) {
                        // Đặt ngôn ngữ nguồn trực tiếp không tự động thay đổi đích
                        currentFromLanguage = selectedLanguage
                        
                        // Chỉ thay đổi ngôn ngữ đích nếu chúng trở thành giống hệt nhau
                        // (không phải chỉ vì một trong chúng là tiếng Anh)
                        if (currentFromLanguage == currentToLanguage && currentFromLanguage != "auto") {
                            // Tìm ngôn ngữ thay thế cho đích
                            currentToLanguage = getAlternativeLanguage(currentFromLanguage)
                            
                            // Log để debug
                            Log.d("ActionPanelView", "Đã thay đổi ngôn ngữ đích thành $currentToLanguage để tránh trùng lặp")
                        }
                    } else {
                        // Đặt ngôn ngữ đích trực tiếp không tự động thay đổi nguồn
                        currentToLanguage = selectedLanguage
                        
                        // Chỉ thay đổi ngôn ngữ nguồn nếu chúng trở thành giống hệt nhau
                        // (không phải chỉ vì một trong chúng là tiếng Anh)
                        if (currentToLanguage == currentFromLanguage && currentFromLanguage != "auto") {
                            // Tìm ngôn ngữ thay thế cho nguồn
                            currentFromLanguage = getAlternativeLanguage(currentToLanguage)
                            
                            // Log để debug
                            Log.d("ActionPanelView", "Đã thay đổi ngôn ngữ nguồn thành $currentFromLanguage để tránh trùng lặp")
                        }
                    }
                    
                    // Kiểm tra một lần nữa để đảm bảo ngôn ngữ đích không phải là "auto"
                    if (currentToLanguage == "auto") {
                        currentToLanguage = getAlternativeLanguage(currentFromLanguage)
                        Log.d("ActionPanelView", "Đã thay đổi ngôn ngữ đích từ 'auto' thành $currentToLanguage")
                    }
                    
                    // Cập nhật UI
                    updateLanguageDisplay()
                    
                    // Thông báo cho listener
                    listener?.onLanguageChanged(currentFromLanguage, currentToLanguage)
                }
            }
            .setNegativeButton("Hủy", null)
            .create()
        
        dialog.show()
    }
    
    private fun updateLanguageDisplay() {
        // Update the hidden buttons for backward compatibility
        fromLanguageButton.text = currentFromLanguage.uppercase()
        toLanguageButton.text = currentToLanguage.uppercase()
        
        // Get display names for the languages
                val fromDisplayName = com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(currentFromLanguage)
                val toDisplayName = com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(currentToLanguage)        // Update the pill button - find it directly in this view's hierarchy
        val languagePill = findViewWithTag<Button>("languagePill")
        languagePill?.text = "$fromDisplayName → $toDisplayName"
        
        Log.d("ActionPanelView", "Languages updated to: $currentFromLanguage → $currentToLanguage")
    }

    private fun swapLanguages() {
        // Don't swap if source language is "auto"
        if (currentFromLanguage == "auto") {
            Toast.makeText(context, "Không thể đổi khi đang ở chế độ tự động phát hiện", Toast.LENGTH_SHORT).show()
            return
        }
        
        val tempLang = currentFromLanguage
        currentFromLanguage = currentToLanguage
        currentToLanguage = tempLang
        
        // Update display
        updateLanguageDisplay()
        
        Log.d("ActionPanelView", "Languages swapped: $currentFromLanguage → $currentToLanguage")
        
        // QUAN TRỌNG: Thông báo cho listener về sự thay đổi ngôn ngữ
        // Điều này sẽ kích hoạt đồng bộ với database và TranslationManager
        listener?.onLanguageChanged(currentFromLanguage, currentToLanguage)
        
        // Hiển thị thông báo xác nhận cho người dùng
        Toast.makeText(
            context, 
            "Đã đổi ngôn ngữ: ${com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(currentFromLanguage)} → ${com.example.transapp.utils.LanguageUtils2.getLanguageDisplayName(currentToLanguage)}",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun createControlSection() {
        val controlContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }

        // Back button - nhỏ hơn
        backButton = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(60, 60).apply {
                setMargins(15, 0, 15, 0)
            }
            setBackgroundResource(R.drawable.rounded_button)
            setImageResource(android.R.drawable.ic_menu_revert)
            setOnClickListener { 
                listener?.onBackPressed()
            }
        }

        // Stop button - nhỏ hơn
        stopButton = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(60, 60).apply {
                setMargins(15, 0, 15, 0)
            }
            setBackgroundResource(R.drawable.rounded_button)
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setOnClickListener { 
                listener?.onStopPressed()
            }
        }

        controlContainer.addView(backButton)
        controlContainer.addView(stopButton)
        addView(controlContainer)
    }

    private fun selectMode(mode: TranslationMode) {
        currentMode = mode
        updateModeSelection(mode)
        listener?.onModeSelected(mode)
    }

    private fun updateModeSelection(selectedMode: TranslationMode) {
        // Reset all buttons
        fullScreenModeButton.alpha = 0.5f
        partialModeButton.alpha = 0.5f
        autoModeButton.alpha = 0.5f
        mangaModeButton.alpha = 0.5f
        
        // Highlight selected button
        when (selectedMode) {
            TranslationMode.FULL_SCREEN -> fullScreenModeButton.alpha = 1.0f
            TranslationMode.PARTIAL_SCREEN -> partialModeButton.alpha = 1.0f
            TranslationMode.AUTO_TRANSLATE -> autoModeButton.alpha = 1.0f
            TranslationMode.MANGA -> mangaModeButton.alpha = 1.0f
        }
    }

    fun setActionPanelListener(listener: ActionPanelListener) {
        this.listener = listener
    }

    /**
     * Tìm ngôn ngữ thay thế phù hợp nếu ngôn ngữ nguồn và đích trùng nhau
     * Trả về ngôn ngữ thay thế dựa trên danh sách ưu tiên
     */
    private fun getAlternativeLanguage(current: String): String {
        // Thử các ngôn ngữ này theo thứ tự ưu tiên
        val alternatives = listOf("en", "vi", "ja", "ko", "fr")
        return alternatives.firstOrNull { it != current } ?: "en"
    }
    
    fun getCurrentMode(): TranslationMode = currentMode
    fun getCurrentFromLanguage(): String = currentFromLanguage
    fun getCurrentToLanguage(): String = currentToLanguage
}
