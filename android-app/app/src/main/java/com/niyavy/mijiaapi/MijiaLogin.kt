package com.niyavy.mijiaapi

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.UUID

class MijiaLogin(context: Context) {
    private val api = MijiaApi(context)
    private val http = OkHttpClient()
    private val prefs = context.getSharedPreferences("mijia_auth", Context.MODE_PRIVATE)

    fun prepareQr(): JSONObject {
        val deviceId = prefs.getString("deviceId", null) ?: UUID.randomUUID().toString().replace("-", "").take(16).also { prefs.edit().putString("deviceId", it).apply() }
        val ua = "Android-MijiaAPI-$deviceId"
        val query = "deviceId=$deviceId&pass_o=${prefs.getString("pass_o", "")}&uLocale=zh_CN&_dc=${System.currentTimeMillis()}"
        val serviceUrl = "https://account.xiaomi.com/pass/serviceLogin?_json=true&sid=mijia&_locale=zh_CN&$query"
        val text = http.newCall(Request.Builder().url(serviceUrl).header("User-Agent", ua).build()).execute().use { it.body?.string() ?: error("登录服务无响应") }.replace("&&&START&&&", "")
        val location = JSONObject(text).optString("location")
        val loginQuery = "theme=&bizDeviceType=&_hasLogo=false&_qrsize=240&_dc=${System.currentTimeMillis()}"
        val qrUrl = "https://account.xiaomi.com/longPolling/loginUrl?$loginQuery&${location.substringAfter("?")}"
        val qrText = http.newCall(Request.Builder().url(qrUrl).header("User-Agent", ua).build()).execute().use { it.body?.string() ?: error("二维码服务无响应") }.replace("&&&START&&&", "")
        val result = JSONObject(qrText)
        prefs.edit().putString("pending_login", result.toString()).apply()
        return result
    }

    fun pendingLogin(): JSONObject? = prefs.getString("pending_login", null)?.let { JSONObject(it) }

    fun completePending(): JSONObject {
        val loginData = pendingLogin() ?: error("没有待完成的扫码登录")
        val lp = loginData.optString("lp")
        require(lp.isNotBlank()) { "二维码登录地址无效" }
        val text = http.newCall(Request.Builder().url(lp).header("User-Agent", "Android-MijiaAPI").build()).execute().use { it.body?.string() ?: error("扫码轮询无响应") }.replace("&&&START&&&", "")
        val result = JSONObject(text)
        val location = result.optString("location")
        val auth = JSONObject()
        listOf("psecurity", "nonce", "ssecurity", "passToken", "userId", "cUserId").forEach { key -> auth.put(key, result.optString(key)) }
        val cookieText = http.newCall(Request.Builder().url(location).build()).execute().use { it.headers("Set-Cookie").joinToString(";") }
        val serviceToken = Regex("(?:^|;)\\s*(?:serviceToken|yetAnotherServiceToken)=([^;]+)").find(cookieText)?.groupValues?.get(1) ?: ""
        auth.put("serviceToken", serviceToken)
        auth.put("ua", "Android-MijiaAPI")
        api.saveAuth(auth)
        prefs.edit().remove("pending_login").apply()
        return auth
    }
}
