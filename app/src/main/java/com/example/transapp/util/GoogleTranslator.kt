package com.example.transapp.util

import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Lớp thực hiện dịch thuật thông qua "web scraping" từ Google Translate
 * Chú ý: Đây không phải là API chính thức, nên có thể không ổn định qua thời gian
 */
class GoogleTranslator {
    companion object {
        private const val TAG = "GoogleTranslator"
        private val executor: ExecutorService = Executors.newCachedThreadPool()
        
        // URL cơ bản để gửi yêu cầu dịch thuật
        private const val GOOGLE_TRANSLATE_URL = "https://translate.googleapis.com/translate_a/single"
        private const val GOOGLE_TRANSLATE_FALLBACK_URL = "https://clients5.google.com/translate_a/single"
        
        // Flag to switch URLs if main URL fails
        private var useFallbackUrl = false
        
        /**
         * Dịch văn bản từ ngôn ngữ nguồn sang ngôn ngữ đích
         * @param text Văn bản cần dịch
         * @param sourceLang Mã ngôn ngữ nguồn (ví dụ: "en", "vi", "auto" để tự động phát hiện)
         * @param targetLang Mã ngôn ngữ đích (ví dụ: "en", "vi")
         * @return Văn bản đã dịch, hoặc văn bản gốc nếu có lỗi
         */
        @JvmStatic
        fun translate(text: String, sourceLang: String, targetLang: String): String {
            if (text.isBlank()) {
                return text
            }
            
            // Thực hiện dịch thuật trong một thread riêng biệt để không chặn UI thread
            val future: Future<String> = executor.submit(Callable {
                try {
                    // Thử dịch với URL hiện tại
                    try {
                        val result = sendTranslateRequest(text, sourceLang, targetLang)
                        Log.d(TAG, "Translation successful")
                        return@Callable result
                    } catch (e: Exception) {
                        // Nếu gặp lỗi và chưa dùng URL dự phòng, thử lại với URL khác
                        if (!useFallbackUrl) {
                            Log.d(TAG, "Main URL failed, switching to fallback URL")
                            useFallbackUrl = true
                            try {
                                val result = sendTranslateRequest(text, sourceLang, targetLang)
                                Log.d(TAG, "Translation successful with fallback URL")
                                return@Callable result
                            } catch (e2: Exception) {
                                Log.e(TAG, "Fallback URL also failed: ${e2.message}")
                                useFallbackUrl = false  // Reset lại để lần sau thử URL chính trước
                                throw e2  // Ném lại ngoại lệ để được xử lý bên ngoài
                            }
                        } else {
                            // Nếu đang dùng URL dự phòng mà vẫn lỗi, quay lại URL chính cho lần sau
                            useFallbackUrl = false
                            throw e  // Ném lại ngoại lệ để được xử lý bên ngoài
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "All translation attempts failed: ${e.message}")
                    
                    // Thử một phương pháp cuối cùng nếu cả hai URL đều không hoạt động
                    try {
                        val simpleResult = simpleTranslate(text, sourceLang, targetLang)
                        if (simpleResult != text) {
                            Log.d(TAG, "Simple translation method succeeded")
                            return@Callable simpleResult
                        }
                    } catch (e2: Exception) {
                        Log.e(TAG, "Simple translation also failed: ${e2.message}")
                    }
                    
                    return@Callable text // Trả về văn bản gốc nếu tất cả phương pháp đều thất bại
                }
            })
            
            // Đợi kết quả từ thread
            return try {
                val result = future.get(30, TimeUnit.SECONDS) // Chờ kết quả tối đa 30 giây
                result
            } catch (e: Exception) {
                Log.e(TAG, "Error getting translation result: ${e.message}")
                text // Trả về văn bản gốc nếu có lỗi
            }
        }
        
        /**
         * Phương thức dự phòng cuối cùng để dịch văn bản
         * Sử dụng URL đơn giản hơn với ít tham số hơn
         */
        private fun simpleTranslate(text: String, sourceLang: String, targetLang: String): String {
            try {
                // Chuẩn hóa mã ngôn ngữ
                val normalizedSourceLang = normalizeLanguageCode(sourceLang)
                val normalizedTargetLang = normalizeLanguageCode(targetLang)
                
                val encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8.toString())
                
                // Thử với translation.googleapis.com (API mới hơn)
                val urlString = "https://translation.googleapis.com/language/translate/v2" +
                        "?key=AIzaSyBOti4mM-6x9WDnZIjIeyEU21OpBXqWBgw" + // API key công khai của Google 
                        "&source=${normalizedSourceLang}&target=${normalizedTargetLang}&q=${encodedText}"
                
                val url = URL(urlString)
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", 
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9,vi;q=0.8,de;q=0.7,es;q=0.6,zh-CN;q=0.5")
                connection.setRequestProperty("X-Requested-With", "XMLHttpRequest")
                connection.setRequestProperty("Referer", "https://translate.google.com/")
                connection.setRequestProperty("Origin", "https://translate.google.com")
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                
                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val reader = BufferedReader(InputStreamReader(connection.inputStream))
                    val response = StringBuilder()
                    var line: String?
                    
                    while (reader.readLine().also { line = it } != null) {
                        response.append(line)
                    }
                    reader.close()
                    
                    // Phân tích JSON
                    try {
                        val jsonObj = JSONObject(response.toString())
                        if (jsonObj.has("data") && 
                           jsonObj.getJSONObject("data").has("translations")) {
                            val translations = jsonObj.getJSONObject("data")
                                .getJSONArray("translations")
                            
                            if (translations.length() > 0) {
                                val translatedText = translations.getJSONObject(0)
                                    .getString("translatedText")
                                
                                Log.d(TAG, "V2 API translation successful: $translatedText")
                                return translatedText
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "V2 API parsing error: ${e.message}")
                    }
                    
                    // Phân tích kết quả JSON đơn giản nếu parsing không thành công
                    val jsonResponse = response.toString()
                    try {
                        val simpleResult = fallbackParseTranslation(jsonResponse)
                        if (simpleResult.isNotEmpty()) {
                            return simpleResult
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Fallback parsing failed: ${e.message}")
                    }
                    
                    // Phân tích thô nhất
                    val startMarker = "\"translatedText\":\""
                    val endMarker = "\""
                    
                    val startIndex = jsonResponse.indexOf(startMarker)
                    if (startIndex != -1) {
                        val valueStart = startIndex + startMarker.length
                        val endIndex = jsonResponse.indexOf(endMarker, valueStart)
                        if (endIndex != -1) {
                            return jsonResponse.substring(valueStart, endIndex)
                        }
                    }
                }
                
                // Thử phương pháp dự phòng thứ hai nếu phương pháp đầu tiên thất bại
                return tryAlternativeTranslationMethod(text, normalizedSourceLang, normalizedTargetLang)
                
            } catch (e: Exception) {
                Log.e(TAG, "Simple translation error: ${e.message}")
                
                // Thử phương pháp dự phòng cuối cùng
                try {
                    return tryAlternativeTranslationMethod(text, sourceLang, targetLang)
                } catch (e2: Exception) {
                    Log.e(TAG, "Alternative translation also failed: ${e2.message}")
                }
            }
            
            return text // Trả về văn bản gốc nếu có lỗi
        }
        
        /**
         * Phương thức dự phòng cuối cùng, sử dụng một URL alternative
         */
        private fun tryAlternativeTranslationMethod(text: String, sourceLang: String, targetLang: String): String {
            try {
                val encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8.toString())
                
                // Sử dụng URL khác, thường ổn định hơn với các ngôn ngữ đặc biệt
                val urlString = "https://clients5.google.com/translate_a/t" +
                        "?client=dict-chrome-ex&sl=$sourceLang&tl=$targetLang&dt=t&q=$encodedText"
                
                val url = URL(urlString)
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", 
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                connection.setRequestProperty("Accept", "*/*")
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                
                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val reader = BufferedReader(InputStreamReader(connection.inputStream))
                    val response = StringBuilder()
                    var line: String?
                    
                    while (reader.readLine().also { line = it } != null) {
                        response.append(line)
                    }
                    reader.close()
                    
                    val jsonResponse = response.toString()
                    Log.d(TAG, "Alternative response: $jsonResponse")
                    
                    try {
                        // Đây thường là một mảng JSON đơn giản
                        val jsonArray = JSONObject("{\"array\":$jsonResponse}").getJSONArray("array")
                        if (jsonArray.length() > 0) {
                            return jsonArray.getString(0)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Alternative method parsing error: ${e.message}")
                        
                        // Thử phương pháp phân tích đơn giản hơn
                        val cleaned = jsonResponse.trim()
                        if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                            // Nếu response chỉ là chuỗi JSON đơn giản
                            return cleaned.substring(1, cleaned.length - 1)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Alternative translation method error: ${e.message}")
            }
            
            return text // Trả về văn bản gốc nếu tất cả phương pháp đều thất bại
        }
        
        /**
         * Dịch văn bản không đồng bộ, kết quả được trả về qua callback
         */
        @JvmStatic
        fun translateAsync(text: String, sourceLang: String, targetLang: String, callback: TranslationCallback) {
            if (text.isBlank()) {
                callback.onTranslationCompleted(text)
                return
            }
            
            executor.submit {
                try {
                    val result = sendTranslateRequest(text, sourceLang, targetLang)
                    callback.onTranslationCompleted(result)
                } catch (e: Exception) {
                    Log.e(TAG, "Translation error: ${e.message}")
                    callback.onTranslationError(e.message ?: "Unknown error")
                }
            }
        }
        
        /**
         * Gửi yêu cầu dịch thuật và phân tích kết quả
         */
        private fun sendTranslateRequest(text: String, sourceLang: String, targetLang: String): String {
            var connection: HttpURLConnection? = null
            var reader: BufferedReader? = null
            
            try {
                // Chuẩn hóa mã ngôn ngữ
                val normalizedSourceLang = normalizeLanguageCode(sourceLang)
                val normalizedTargetLang = normalizeLanguageCode(targetLang)
                
                // Thêm nhiều tham số dt để có nhiều thông tin hơn
                val params = "?client=gtx&sl=$normalizedSourceLang&tl=$normalizedTargetLang" + 
                             "&dt=t&dt=bd&dt=rm&dt=qca&dt=md&dt=ss" + 
                             "&dj=1&q=${URLEncoder.encode(text, StandardCharsets.UTF_8.toString())}"
                
                // Tạo URL với tham số, sử dụng URL dự phòng nếu cần
                val baseUrl = if (useFallbackUrl) GOOGLE_TRANSLATE_FALLBACK_URL else GOOGLE_TRANSLATE_URL
                val url = URL("$baseUrl$params")
                Log.d(TAG, "Translation request URL: ${url.toString().replace(text, "[TEXT]")}")
                
                // Mở kết nối
                connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", 
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                connection.setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9,vi;q=0.8,de;q=0.7,es;q=0.6,zh-CN;q=0.5,zh;q=0.4,ja;q=0.3")
                connection.setRequestProperty("X-Requested-With", "XMLHttpRequest")
                connection.setRequestProperty("sec-ch-ua", "\"Google Chrome\";v=\"120\", \"Chromium\";v=\"120\"")
                connection.setRequestProperty("sec-ch-ua-mobile", "?0")
                connection.setRequestProperty("sec-ch-ua-platform", "\"Windows\"")
                connection.setRequestProperty("Sec-Fetch-Dest", "empty")
                connection.setRequestProperty("Sec-Fetch-Mode", "cors")
                connection.setRequestProperty("Sec-Fetch-Site", "cross-site")
                connection.setRequestProperty("Referer", "https://translate.google.com/")
                connection.setRequestProperty("Origin", "https://translate.google.com")
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.connectTimeout = 15000 // 15 giây
                connection.readTimeout = 15000 // 15 giây
                
                // Kiểm tra phản hồi
                Log.d(TAG, "Connecting to translation service...")
                val responseCode = connection.responseCode
                Log.d(TAG, "HTTP Response Code: $responseCode")
                
                if (responseCode != 200) {
                    val errorStream = connection.errorStream
                    val errorResponse = if (errorStream != null) {
                        val errorReader = BufferedReader(InputStreamReader(errorStream))
                        val errorText = StringBuilder()
                        var line: String?
                        while (errorReader.readLine().also { line = it } != null) {
                            errorText.append(line)
                        }
                        errorReader.close()
                        errorText.toString()
                    } else {
                        "No error details available"
                    }
                    
                    Log.e(TAG, "HTTP error: $responseCode, details: $errorResponse")
                    throw IOException("HTTP error code: $responseCode, details: $errorResponse")
                }
                
                // Đọc phản hồi
                reader = BufferedReader(InputStreamReader(connection.inputStream))
                val response = StringBuilder()
                var line: String?
                
                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                
                Log.d(TAG, "Got translation response, length: ${response.length}")
                
                // Phân tích kết quả JSON
                val translationResult = parseTranslationResult(response.toString())
                
                // Kiểm tra kết quả dịch (đôi khi Google trả về văn bản gốc nếu không thể dịch)
                if (translationResult == text && sourceLang != targetLang && sourceLang != "auto") {
                    Log.w(TAG, "Warning: Translation result is identical to source text")
                }
                
                return translationResult
                
            } catch (e: Exception) {
                Log.e(TAG, "Error during translation request: ${e.message}", e)
                throw e
            } finally {
                // Đóng kết nối và reader
                try { reader?.close() } catch (e: Exception) { }
                try { connection?.disconnect() } catch (e: Exception) { }
            }
        }
        
        /**
         * Phân tích kết quả JSON từ Google Translate
         */
        private fun parseTranslationResult(jsonResponse: String): String {
            try {
                Log.d(TAG, "Raw JSON response: $jsonResponse")
                
                // Google Translate trả về một mảng JSON phức tạp
                // Cấu trúc: [[[translated_text,original_text,null,null]],null,source_lang]
                val jsonArray = JSONObject("{\"array\":$jsonResponse}").getJSONArray("array")
                
                // Lấy mảng đầu tiên chứa các phần dịch thuật
                val translationArray = jsonArray.getJSONArray(0)
                
                // Ghép các phần dịch thuật lại với nhau
                val translatedText = StringBuilder()
                for (i in 0 until translationArray.length()) {
                    try {
                        val translationBlock = translationArray.getJSONArray(i)
                        if (translationBlock.length() > 0 && !translationBlock.isNull(0)) {
                            // Thêm một dấu cách giữa các khối nếu cần thiết
                            if (translatedText.isNotEmpty() && !endsWithPunctuation(translatedText.toString())) {
                                translatedText.append(" ")
                            }
                            translatedText.append(translationBlock.getString(0))
                        }
                    } catch (e: JSONException) {
                        // Bỏ qua lỗi trong một khối và tiếp tục với các khối khác
                        Log.w(TAG, "Error parsing translation block $i: ${e.message}")
                    }
                }
                
                val result = translatedText.toString()
                Log.d(TAG, "Parsed translation result: $result")
                
                // Nếu kết quả trống rỗng, thử phương pháp phân tích khác
                if (result.isEmpty()) {
                    return fallbackParseTranslation(jsonResponse)
                }
                
                return result
            } catch (e: JSONException) {
                Log.e(TAG, "Error parsing translation result: ${e.message}")
                Log.e(TAG, "Problem JSON: $jsonResponse")
                
                // Thử phương pháp phân tích dự phòng
                try {
                    return fallbackParseTranslation(jsonResponse)
                } catch (e2: Exception) {
                    Log.e(TAG, "Fallback parsing also failed: ${e2.message}")
                    throw e // Ném lỗi ban đầu nếu phương pháp dự phòng cũng thất bại
                }
            }
        }
        
        /**
         * Kiểm tra xem chuỗi có kết thúc bằng dấu câu không
         */
        private fun endsWithPunctuation(text: String): Boolean {
            if (text.isEmpty()) return false
            val lastChar = text[text.length - 1]
            return lastChar == '.' || lastChar == ',' || lastChar == '!' || 
                   lastChar == '?' || lastChar == ':' || lastChar == ';' ||
                   lastChar == '…' || lastChar == '。' || lastChar == '，' ||
                   lastChar == '！' || lastChar == '？' || lastChar == '：' ||
                   lastChar == '；' || lastChar == '」' || lastChar == '"'
        }
        
        /**
         * Phân tích kết quả JSON bằng cách phân tích chuỗi trực tiếp
         * Được sử dụng khi phương pháp JSON thông thường thất bại
         */
        private fun fallbackParseTranslation(jsonResponse: String): String {
            Log.d(TAG, "Using fallback parsing method")
            
            try {
                // Trước tiên, thử xem đây có phải là định dạng mới với "sentences" không
                if (jsonResponse.contains("\"sentences\"")) {
                    try {
                        // Định dạng mới có cấu trúc JSON khác
                        val jsonObj = JSONObject(jsonResponse)
                        if (jsonObj.has("sentences")) {
                            val sentences = jsonObj.getJSONArray("sentences")
                            val result = StringBuilder()
                            
                            for (i in 0 until sentences.length()) {
                                val sentence = sentences.getJSONObject(i)
                                if (sentence.has("trans")) {
                                    if (result.isNotEmpty() && !endsWithPunctuation(result.toString())) {
                                        result.append(" ")
                                    }
                                    result.append(sentence.getString("trans"))
                                }
                            }
                            
                            if (result.isNotEmpty()) {
                                Log.d(TAG, "New JSON format parsing successful")
                                return result.toString()
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Error parsing new JSON format: ${e.message}")
                    }
                }
                
                // Phương pháp dự phòng 1: tìm theo regex chuẩn
                try {
                    val regex = "\\[\"([^\"]*?)\",[^]]*?]".toRegex()
                    val matches = regex.findAll(jsonResponse)
                    
                    val result = StringBuilder()
                    for (match in matches) {
                        val translatedPart = match.groupValues[1].replace("\\n", "\n")
                        if (result.isNotEmpty() && !endsWithPunctuation(result.toString())) {
                            result.append(" ")
                        }
                        result.append(translatedPart)
                    }
                    
                    if (result.isNotEmpty()) {
                        Log.d(TAG, "Regex parsing successful")
                        return result.toString()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Regex parsing error: ${e.message}")
                }
                
                // Phương pháp dự phòng 2: tìm kiếm đơn giản các chuỗi trong dấu ngoặc kép
                try {
                    val simpleRegex = "\"([^\"]*)\"".toRegex()
                    val matches = simpleRegex.findAll(jsonResponse)
                    
                    // Chỉ lấy chuỗi có độ dài hợp lý (tránh các ID hoặc từ khóa)
                    val potentialTranslations = matches
                        .map { it.groupValues[1] }
                        .filter { it.length > 3 && !it.startsWith("http") && !it.matches(Regex("[a-zA-Z0-9_]+")) }
                        .toList()
                    
                    if (potentialTranslations.isNotEmpty()) {
                        // Lấy chuỗi dài nhất làm kết quả
                        val longestString = potentialTranslations.maxByOrNull { it.length } ?: ""
                        Log.d(TAG, "Simple parsing found result: $longestString")
                        return longestString
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Simple parsing error: ${e.message}")
                }
                
                Log.d(TAG, "All fallback parsing methods failed")
                return ""
            } catch (e: Exception) {
                Log.e(TAG, "Fallback parsing error: ${e.message}")
                throw e
            }
        }
        
        /**
         * Chuẩn hóa mã ngôn ngữ để đảm bảo tính tương thích với Google Translate
         */
        private fun normalizeLanguageCode(langCode: String): String {
            // Chuyển đổi các tên đầy đủ thành mã ISO
            return when(langCode.lowercase()) {
                // Tự động phát hiện
                "auto", "autodetect", "auto-detect", "detect", "detection" -> "auto"
                
                // Tiếng Anh
                "english", "en-us", "en-gb", "en-uk", "en-ca", "en-au" -> "en"
                
                // Tiếng Việt
                "vietnamese", "tiếng việt", "viet", "tieng viet" -> "vi"
                
                // Tiếng Trung
                "chinese", "chinese-simplified", "zhong", "zhongwen", "mandarin", "中文", "汉语" -> "zh-CN"
                "chinese-traditional", "zh-hk", "zh-tw", "繁體中文" -> "zh-TW"
                
                // Các ngôn ngữ Đông Á
                "japanese", "nihongo", "日本語" -> "ja"
                "korean", "hangul", "한국어", "조선말" -> "ko"
                
                // Các ngôn ngữ châu Âu phổ biến
                "french", "francais", "français" -> "fr"
                "german", "deutsch", "deutsche" -> "de"
                "spanish", "español", "espanol", "castellano" -> "es"
                "italian", "italiano" -> "it"
                "russian", "русский", "russkiy" -> "ru"
                "portuguese", "português", "portugues" -> "pt"
                "portuguese-brazil", "português do brasil", "pt-br" -> "pt-BR"
                "portuguese-portugal", "português europeu", "pt-pt" -> "pt-PT"
                
                // Các ngôn ngữ châu Âu khác
                "dutch", "nederlands", "flemish", "hollands" -> "nl"
                "greek", "ελληνικά", "ellinika" -> "el"
                "swedish", "svenska", "swedish" -> "sv"
                "turkish", "türkçe", "turkce" -> "tr"
                "polish", "polski", "polszczyzna" -> "pl"
                "finnish", "suomi", "suomen kieli" -> "fi"
                "danish", "dansk", "danish" -> "da"
                "norwegian", "norsk", "norwegian" -> "no"
                "czech", "čeština", "cestina" -> "cs"
                "hungarian", "magyar" -> "hu"
                "ukrainian", "українська", "украинский" -> "uk"
                "slovak", "slovenčina", "slovencina" -> "sk"
                "bulgarian", "български", "balgarski" -> "bg"
                "croatian", "hrvatski" -> "hr"
                "lithuanian", "lietuvių", "lietuviu" -> "lt"
                "romanian", "română", "romana" -> "ro"
                "slovenian", "slovenščina", "slovenscina" -> "sl"
                "estonian", "eesti" -> "et"
                "latvian", "latviešu", "latviesu" -> "lv"
                "serbian", "српски", "srpski" -> "sr"
                "macedonian", "македонски", "makedonski" -> "mk"
                "albanian", "shqip" -> "sq"
                "irish", "gaeilge" -> "ga"
                "icelandic", "íslenska", "islenska" -> "is"
                "maltese", "malti" -> "mt"
                "bosnian", "bosanski" -> "bs"
                "welsh", "cymraeg" -> "cy"
                "galician", "galego" -> "gl"
                "catalan", "català", "catala" -> "ca"
                "basque", "euskara" -> "eu"
                "luxembourgish", "lëtzebuergesch" -> "lb"
                
                // Tiếng Ả Rập và tiếng Hebrew
                "arabic", "عربي", "عربية", "al-arabiyyah" -> "ar"
                "hebrew", "עברית", "ivrit" -> "he"
                "persian", "farsi", "فارسی" -> "fa"
                "urdu", "اردو" -> "ur"
                
                // Ngôn ngữ Nam Á
                "hindi", "हिन्दी", "हिंदी" -> "hi"
                "bengali", "বাংলা", "bangla" -> "bn"
                "tamil", "தமிழ்" -> "ta"
                "telugu", "తెలుగు" -> "te"
                "malayalam", "മലയാളം" -> "ml"
                "kannada", "ಕನ್ನಡ" -> "kn"
                "marathi", "मराठी" -> "mr"
                "gujarati", "ગુજરાતી" -> "gu"
                "punjabi", "ਪੰਜਾਬੀ" -> "pa"
                "nepali", "नेपाली" -> "ne"
                "sinhala", "සිංහල" -> "si"
                
                // Ngôn ngữ Đông Nam Á
                "thai", "ไทย", "phasa thai" -> "th"
                "indonesian", "bahasa indonesia" -> "id"
                "malay", "bahasa melayu" -> "ms"
                "burmese", "မြန်မာဘာသာ", "myanmar" -> "my"
                "khmer", "ភាសាខ្មែរ" -> "km"
                "lao", "ລາວ", "ພາສາລາວ" -> "lo"
                "tagalog", "filipino", "pilipino" -> "tl"
                
                // Ngôn ngữ châu Phi
                "swahili", "kiswahili" -> "sw"
                "afrikaans" -> "af"
                "amharic", "አማርኛ" -> "am"
                "zulu", "isizulu" -> "zu"
                "xhosa", "isixhosa" -> "xh"
                "hausa", "هَوُسَ" -> "ha"
                "somali", "soomaali" -> "so"
                "yoruba", "èdè yorùbá" -> "yo"
                "igbo", "asụsụ igbo" -> "ig"
                "malagasy" -> "mg"
                "sesotho", "sotho" -> "st"
                "shona", "chishona" -> "sn"
                
                // Ngôn ngữ Trung Á & Đông Âu
                "kazakh", "қазақ тілі", "qazaq tili" -> "kk"
                "uzbek", "o'zbek", "أۇزبېك" -> "uz"
                "kyrgyz", "кыргызча", "кыргыз тили" -> "ky"
                "tajik", "тоҷикӣ", "تاجیکی" -> "tg"
                "belarusian", "беларуская мова" -> "be"
                "georgian", "ქართული" -> "ka"
                "armenian", "հայերեն" -> "hy"
                "azerbaijani", "azərbaycan dili" -> "az"
                
                // Các ngôn ngữ khác
                "esperanto" -> "eo"
                "latin" -> "la"
                "yiddish", "ייִדיש" -> "yi"
                "hawaiian", "ʻōlelo hawaiʻi" -> "haw"
                "samoan" -> "sm"
                "scots-gaelic", "gàidhlig" -> "gd"
                "frisian", "frysk" -> "fy"
                "corsican", "corsu" -> "co"
                "hmong", "hmong daw" -> "hmn"
                "cebuano" -> "ceb"
                "javanese", "basa jawa" -> "jv"
                "sundanese", "basa sunda" -> "su"
                "nyanja", "chichewa" -> "ny"
                "kinyarwanda" -> "rw"
                "kurdish", "kurdî" -> "ku"
                "sindhi", "سنڌي" -> "sd"
                "pashto", "پښتو" -> "ps"
                "oromo", "oromoo" -> "om"
                "mongo", "монгол хэл" -> "mn"
                
                else -> langCode // Trả về nguyên mã nếu không có chuyển đổi
            }
        }
        
        /**
         * Giải phóng tài nguyên khi không cần dùng nữa
         */
        fun shutdown() {
            executor.shutdown()
        }
    }
    
    /**
     * Interface callback cho dịch thuật không đồng bộ
     */
    interface TranslationCallback {
        fun onTranslationCompleted(translatedText: String)
        fun onTranslationError(errorMessage: String)
    }
}
