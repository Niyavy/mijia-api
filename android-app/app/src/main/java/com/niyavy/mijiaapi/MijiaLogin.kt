package com.niyavy.mijiaapi

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.UUID
import kotlin.random.Random

class MijiaLogin(context: Context) {
    private val api = MijiaApi(context)
    private val prefs = context.getSharedPreferences("mijia_auth", Context.MODE_PRIVATE)
    private val cookies = mutableMapOf<String, List<Cookie>>()
    private val http = OkHttpClient.Builder().cookieJar(object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, list: List<Cookie>) { cookies[url.host] = list }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies[url.host].orEmpty()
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

    fun prepareQr(): JSONObject {
        val ua = userAgent(); val locale = "zh_CN"
        val serviceUrl = "https://account.xiaomi.com/pass/serviceLogin?_json=true&sid=mijia&_locale=$locale"
        val serviceRequest = Request.Builder().url(serviceUrl).header("User-Agent", ua).header("Cookie", "deviceId=${deviceId()};pass_o=${passO()};uLocale=$locale;").build()
        val serviceText = http.newCall(serviceRequest).execute().use { it.body?.string() ?: error("登录服务无响应") }.replace("&&&START&&&", "")
        val service = JSONObject(serviceText)
        val location = service.optString("location").orEmpty()
        require(location.isNotBlank()) { service.optString("desc").orEmpty().ifBlank { "无法取得登录地址" } }
        val params = location.substringAfter("?", "").split("&").filter { it.contains("=") }.joinToString("&")
        val qrUrl = "https://account.xiaomi.com/longPolling/loginUrl?$params&theme=&bizDeviceType=&_hasLogo=false&_qrsize=240&_dc=${System.currentTimeMillis()}"
        val qrText = http.newCall(Request.Builder().url(qrUrl).header("User-Agent", ua).build()).execute().use { it.body?.string() ?: error("二维码服务无响应") }.replace("&&&START&&&", "")
        val result = JSONObject(qrText)
        val loginUrl = result.optString("loginUrl").orEmpty()
        require(loginUrl.isNotBlank()) { "二维码登录链接为空" }
        result.put("loginUrl", loginUrl); result.put("qrContent", loginUrl)
        prefs.edit().putString("pending_login", result.toString()).putString("login_ua", ua).apply()
        return result
    }

    fun pendingLogin(): JSONObject? = prefs.getString("pending_login", null)?.let { JSONObject(it) }

    fun completePending(): JSONObject {
        val loginData = pendingLogin() ?: error("没有待完成的扫码登录")
        val lp = loginData.optString("lp").orEmpty()
        require(lp.isNotBlank()) { "二维码登录地址无效" }
        val ua = prefs.getString("login_ua", null).orEmpty().ifBlank { "Android-MijiaAPI" }
        val text = http.newCall(Request.Builder().url(lp).header("User-Agent", ua).build()).execute().use { it.body?.string() ?: error("扫码轮询无响应") }.replace("&&&START&&&", "")
        val result = JSONObject(text)
        require(result.optInt("code", 0) == 0) { result.optString("desc").orEmpty().ifBlank { "扫码未完成或二维码已过期" } }
        val location = result.optString("location").orEmpty()
        require(location.isNotBlank()) { "登录回调地址为空" }
        http.newCall(Request.Builder().url(location).header("User-Agent", ua).build()).execute().close()
        val auth = JSONObject(); listOf("psecurity", "nonce", "ssecurity", "passToken", "userId", "cUserId").forEach { key -> auth.put(key, result.optString(key)) }
        val allCookies = cookies.values.flatten(); val serviceToken = allCookies.firstOrNull { it.name == "serviceToken" }?.value ?: allCookies.firstOrNull { it.name == "yetAnotherServiceToken" }?.value ?: ""
        require(serviceToken.isNotBlank()) { "登录成功但未取得 serviceToken，请重新扫码" }
        auth.put("serviceToken", serviceToken); auth.put("ua", ua); auth.put("deviceId", deviceId()); auth.put("pass_o", passO())
        api.saveAuth(auth); prefs.edit().remove("pending_login").apply(); return auth
    }
}
