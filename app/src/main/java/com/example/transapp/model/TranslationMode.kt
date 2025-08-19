package com.example.transapp.model

/**
 * Enum định nghĩa các chế độ dịch thuật khác nhau
 */
enum class TranslationMode {
    FULL_SCREEN,    // Dịch toàn màn hình
    PARTIAL_SCREEN, // Dịch một phần màn hình (chọn vùng)
    AUTO_TRANSLATE, // Dịch tự động liên tục
    MANGA           // Chế độ dịch tối ưu cho manga (ô thoại và văn bản dọc)
}
