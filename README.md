# TransApp - Ứng dụng Dịch Màn Hình

## Tổng quan
TransApp là ứng dụng Android cho phép dịch văn bản trực tiếp từ màn hình thiết bị. Ứng dụng hỗ trợ nhiều phương thức dịch khác nhau và có thể hoạt động ở chế độ overlay.

## Tính năng chính

### 🌐 Dịch Màn Hình
- **Dịch toàn màn hình**: Chụp toàn bộ màn hình và dịch văn bản có trong đó
- **Dịch vùng chọn**: Cho phép người dùng chọn vùng cụ thể để dịch
- **Dịch tự động**: Tự động dịch theo khoảng thời gian đã cài đặt

### 🤖 Nhiều Nhà Cung Cấp Dịch
- **Dịch ngoại tuyến**: Sử dụng ML Kit của Google (nhanh nhất, không giới hạn)
- **Google Translate**: Dịch online với Google (không giới hạn)
- **Gemini AI**: Sử dụng AI Gemini của Google
- **OpenRouter**: Truy cập nhiều mô hình AI khác nhau (GPT, Claude, Llama, v.v.)

### 🔧 Quản Lý API Key
- Hỗ trợ API key cá nhân cho Gemini và OpenRouter
- Tích hợp sẵn API key miễn phí của app
- Hệ thống xoay vòng API key tự động để phân tải

### 📱 Giao Diện Thân Thiện
- Thiết kế Material Design 3
- Tông màu nhã nhặt: nền trắng, nút xanh dương nhạt
- Overlay floating button có thể kéo thả
- Tùy chỉnh độ mờ của overlay

## Yêu cầu hệ thống
- Android 10.0 (API level 29) trở lên
- Quyền hiển thị trên ứng dụng khác
- Quyền chụp màn hình
- Quyền thông báo (Android 13+)

## Cách sử dụng

### Thiết lập ban đầu
1. Mở ứng dụng
2. Chọn ngôn ngữ đầu vào và đầu ra
3. Tùy chọn chế độ dịch:
   - Bật/tắt dịch ngoại tuyến
   - Bật/tắt dịch bằng AI (chọn nhà cung cấp và mô hình)
4. Chọn chế độ dịch: toàn màn hình, vùng chọn, hoặc tự động

### Bắt đầu dịch
1. Nhấn nút "Bắt đầu dịch"
2. Cấp các quyền cần thiết:
   - Quyền thông báo
   - Quyền hiển thị trên ứng dụng khác
   - Quyền chụp màn hình
3. Sử dụng nút floating để thực hiện dịch

### Sử dụng overlay
- **Nhấn nút floating**: Thực hiện chức năng đã chọn
- **Nhấn giữ nút floating**: Hiển thị panel để thay đổi chế độ
- **Kéo nút floating**: Di chuyển vị trí nút quanh viền màn hình

## Cấu trúc mã nguồn

```
app/src/main/java/com/example/transapp/
├── config/                 # Cấu hình API keys và models
│   ├── ApiKeys.kt
│   └── ModelConfig.kt
├── data/                   # Lớp dữ liệu
│   ├── database/          # Room database
│   ├── network/           # Retrofit API
│   └── repository/        # Repository pattern
├── service/               # Android services
│   └── OverlayService.kt
├── ui/                    # Giao diện người dùng
│   ├── MainActivity.kt
│   └── SettingsActivity.kt
├── utils/                 # Utilities
│   └── Utils.kt
└── TranslationApplication.kt
```

## Thiết lập API Keys

### Để thêm API keys mặc định của app:
1. Mở `app/src/main/java/com/example/transapp/config/ApiKeys.kt`
2. Thêm keys vào các list tương ứng:
```kotlin
val DEFAULT_GEMINI_KEYS = listOf(
    "your_gemini_key_1",
    "your_gemini_key_2"
)

val DEFAULT_OPENROUTER_KEYS = listOf(
    "your_openrouter_key_1",
    "your_openrouter_key_2"
)
```

### Để thêm models mới:
1. Mở `app/src/main/java/com/example/transapp/config/ModelConfig.kt`
2. Thêm vào list `GEMINI_MODELS` hoặc `OPENROUTER_MODELS`

## Build và Deploy

### Build debug APK:
```bash
./gradlew assembleDebug
```

### Build release APK:
```bash
./gradlew assembleRelease
```

### Cài đặt lên thiết bị:
```bash
./gradlew installDebug
```

## Troubleshooting

### App không thể chụp màn hình
- Kiểm tra quyền Media Projection
- Khởi động lại ứng dụng

### Dịch AI không hoạt động
- Kiểm tra kết nối internet
- Xác nhận API keys hợp lệ
- Kiểm tra giới hạn rate limit

### Overlay không hiện
- Kiểm tra quyền hiển thị trên ứng dụng khác
- Tắt chế độ tiết kiệm pin cho app

## Góp ý và Phát triển
Ứng dụng được thiết kế để dễ mở rộng:
- Thêm nhà cung cấp dịch mới trong `TranslationRepository`
- Thêm ngôn ngữ mới trong `LanguageUtils`
- Tùy chỉnh UI trong các file layout

## License
Dự án này được phát triển cho mục đích học tập và nghiên cứu.
