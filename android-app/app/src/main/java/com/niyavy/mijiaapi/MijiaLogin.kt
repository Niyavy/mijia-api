package com.niyavy.mijiaapi

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class MijiaLogin(context: Context) {
    private val api = MijiaApi(context)
    private val prefs = context.getSharedPreferences("mijia_auth", Context.MODE_PRIVATE)
    private val cookies = mutableMapOf<String, MutableList<Cookie>>()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, list: List<Cookie>) {
                val bucket = cookies.getOrPut(url.host) { mutableListOf() }
                list.forEach { cookie ->
                    bucket.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
                    bucket += cookie
                }
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies.values.flatten().filter { it.matches(url) }
        }).build()

    private fun passO(): String = prefs.getString("pass_o", null) ?: (1..16).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("").also { prefs.edit().putString("pass_o", it).apply() }
    private fun deviceId(): String = prefs.getString("deviceId", null) ?: UUID.randomUUID().toString().replace("-", "").take(16).also { prefs.edit().putString("deviceId", it).apply() }
    private fun userAgent(): String {
        val id1 = (1..40).map { "0123456789ABCDEF"[Random.nextInt(16)] }.joinToString("")
        val id2 = (1..32).map { "0123456789ABCDEF"[Random.nextInt(16)] }.joinToString("")
        val id3 = (1..32).map { "0123456789ABCDEF"[Random.nextInt(16)] }.joinToString("")
        val id4 = (1..40).map { "0123456789ABCDEF"[Random.nextInt(16)] }.joinToString("")
        return "Android-15-11.0.701-Xiaomi-23046RP50C-OS2.0.212.0.VMYCNXM-$id1-CN-$id3-$id2-SmartHome-MI_APP_STORE-$id1|$id4|${passO()}-64"
    }

    // Equivalent to Python's parse.parse_qs(...), followed by parse.urlencode(...).
    // Xiaomi's login endpoint is sensitive to the exact encoding of callback and sign values.
    private fun rebuildQuery(location: String, extra: Map<String, String>): String {
        val query = location.substringAfter('?', "").substringBefore('#')
        val values = linkedMapOf<String, String>()
        query.split('&').forEach { part ->
            if (part.isBlank()) return@forEach
            val key = URLDecoder.decode(part.substringBefore('='), StandardCharsets.UTF_8.name())
            val raw = part.substringAfter('=', "")
            values[key] = URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
        }
        values.putAll(extra)
        return values.entries.joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, StandardCharsets.UTF_8.name())}=${URLEncoder.encode(value, StandardCharsets.UTF_8.name())}"
        }
    }

    fun prepareQr(): JSONObject {
        cookies.clear()
        val ua = userAgent()
        val locale = "zh_CN"
        val serviceUrl = "https://account.xiaomi.com/pass/serviceLogin?_json=true&sid=mijia&_locale=$locale"
        val serviceRequest = Request.Builder().url(serviceUrl)
            .header("User-Agent", ua)
            .header("Accept-Encoding", "gzip")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Cookie", "deviceId=${deviceId()};pass_o=${passO()};uLocale=$locale;")
            .build()
        val serviceText = http.newCall(serviceRequest).execute().use { response ->
            if (!response.isSuccessful) error("登录服务 HTTP ${response.code}")
            response.body?.string() ?: error("登录服务无响应")
        }.replace("&&&START&&&", "")
        val service = JSONObject(serviceText)
        val location = service.optString("location").orEmpty()
        require(location.isNotBlank()) { service.optString("desc").orEmpty().ifBlank { "无法取得登录地址" } }

        // Do not concatenate the raw query. Decode and re-encode it exactly like mijiaAPI.
        val qrQuery = rebuildQuery(
            location,
            mapOf(
                "theme" to "",
                "bizDeviceType" to "",
                "_hasLogo" to "false",
                "_qrsize" to "240",
                "_dc" to System.currentTimeMillis().toString()
            )
        )
        val qrEndpoint = "https://account.xiaomi.com/longPolling/loginUrl?$qrQuery"
        val qrText = http.newCall(Request.Builder().url(qrEndpoint).header("User-Agent", ua).build()).execute().use { response ->
            if (!response.isSuccessful) error("二维码服务 HTTP ${response.code}")
            response.body?.string() ?: error("二维码服务无响应")
        }.replace("&&&START&&&", "")
        val result = JSONObject(qrText)
        val loginUrl = result.optString("loginUrl").orEmpty()
        require(loginUrl.isNotBlank()) { "二维码登录链接为空" }
        result.put("qrContent", loginUrl)
        prefs.edit().putString("pending_login", result.toString()).putString("login_ua", ua).apply()
        return result
    }

    fun pendingLogin(): JSONObject? = prefs.getString("pending_login", null)?.let { JSONObject(it) }

    fun completePending(): JSONObject {
        val loginData = pendingLogin() ?: error("没有待完成的扫码登录")
        val lp = loginData.optString("lp").orEmpty()
        require(lp.isNotBlank()) { "二维码登录地址无效" }
        val ua = prefs.getString("login_ua", null).orEmpty().ifBlank { "Android-MijiaAPI" }
        val text = try {
            http.newCall(Request.Builder().url(lp).header("User-Agent", ua).build()).execute().use { response ->
                if (!response.isSuccessful) error("扫码轮询 HTTP ${response.code}")
                response.body?.string() ?: error("扫码轮询无响应")
            }.replace("&&&START&&&", "")
        } catch (e: java.net.SocketTimeoutException) {
            error("扫码等待超时，请确认米家 App 已确认登录；如果二维码已过期，请重新生成")
        }
        val result = JSONObject(text)
        require(result.optInt("code", 0) == 0) { result.optString("desc").orEmpty().ifBlank { "扫码未完成或二维码已过期" } }
        val location = result.optString("location").orEmpty()
        require(location.isNotBlank()) { "登录回调地址为空" }
        http.newCall(Request.Builder().url(location).header("User-Agent", ua).build()).execute().use { response ->
            if (!response.isSuccessful) error("登录回调 HTTP ${response.code}")
        }
        val auth = JSONObject()
        listOf("psecurity", "nonce", "ssecurity", "passToken", "userId", "cUserId").forEach { key -> auth.put(key, result.optString(key)) }
        val allCookies = cookies.values.flatten()
        val serviceToken = allCookies.firstOrNull { it.name == "serviceToken" }?.value
            ?: allCookies.firstOrNull { it.name == "yetAnotherServiceToken" }?.value.orEmpty()
        require(serviceToken.isNotBlank()) { "扫码已完成，但未取得 serviceToken；请重新生成二维码后再试" }
        auth.put("serviceToken", serviceToken); auth.put("ua", ua); auth.put("deviceId", deviceId()); auth.put("pass_o", passO())
        api.saveAuth(auth)
        prefs.edit().remove("pending_login").remove("login_ua").apply()
        return auth
    }
}
