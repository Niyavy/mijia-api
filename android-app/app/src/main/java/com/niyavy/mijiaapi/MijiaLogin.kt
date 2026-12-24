package com.niyavy.mijiaapi

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

class MijiaLogin(context: Context) {
    private val api = MijiaApi(context)
    private val http = OkHttpClient()
    private val prefs = context.getSharedPreferences("mijia_auth", Context.MODE_PRIVATE)

    fun prepareQr(): JSONObject {
        val deviceId = prefs.getString("deviceId", null) ?: UUID.randomUUID().toString().replace("-", "").take(16).also { prefs.edit().putString("deviceId", it).apply() }
        val ua = "Android-MijiaAPI-$deviceId"
        val query = "deviceId=$deviceId&pass_o=${prefs.getString("pass_o", "")}&uLocale=zh_CN&_dc=${System.currentTimeMillis()}"
        val request = Request.Builder().url("https://account.xiaomi.com/pass/serviceLogin?_json=true&sid=mijia&_locale=zh_CN&$query").header("User-Agent", ua).build()
        val text = http.newCall(request).execute().use { it.body?.string() ?: error("登录服务无响应") }.replace("&&&START&&&", "")
        val location = JSONObject(text).optString("location")
        val loginQuery = "theme=&bizDeviceType=&_hasLogo=false&_qrsize=240&_dc=${System.currentTimeMillis()}"
        val qrText = http.newCall(Request.Builder().url("https://account.xiaomi.com/longPolling/loginUrl?$loginQuery&${location.substringAfter("?")}").header("User-Agent", ua).build()).execute().use { it.body?.string() ?: error("二维码服务无响应") }.replace("&&&START&&&", "")
        return JSONObject(qrText)
    }

    fun completeQr(loginData: JSONObject): JSONObject {
        val lp = loginData.optString("lp")
        require(lp.isNotBlank()) { "二维码登录地址无效" }
        val text = http.newCall(Request.Builder().url(lp).header("User-Agent", "Android-MijiaAPI").build()).execute().use { it.body?.string() ?: error("扫码轮询无响应") }.replace("&&&START&&&", "")
        val result = JSONObject(text)
        val location = result.optString("location")
        val auth = JSONObject()
        listOf("psecurity", "nonce", "ssecurity", "passToken", "userId", "cUserId").forEach { key -> auth.put(key, result.optString(key)) }
        val cookieText = http.newCall(Request.Builder().url(location).build()).execute().use { it.headers("Set-Cookie").joinToString(";") }
        auth.put("serviceToken", Regex("(?:^|;)\\s*serviceToken=([^;]+)").find(cookieText)?.groupValues?.get(1) ?: "")
        auth.put("ua", "Android-MijiaAPI")
        api.saveAuth(auth)
        return auth
    }
}
