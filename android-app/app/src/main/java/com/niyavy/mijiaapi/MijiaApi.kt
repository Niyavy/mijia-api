package com.niyavy.mijiaapi

import android.content.Context
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class MijiaApi(context: Context) {
    private val prefs = context.getSharedPreferences("mijia_auth", Context.MODE_PRIVATE)
    private val client = OkHttpClient()
    private val base = "https://api.mijia.tech/app"

    fun isLoggedIn(): Boolean = listOf("ssecurity", "serviceToken", "cUserId").all { !prefs.getString(it, null).isNullOrBlank() }

    fun clearAuth() { prefs.edit().clear().apply() }

    fun saveAuth(auth: JSONObject) {
        val editor = prefs.edit()
        auth.keys().forEach { key -> editor.putString(key, auth.optString(key)) }
        editor.apply()
    }

    private fun auth(key: String): String = prefs.getString(key, "") ?: ""

    fun request(uri: String, body: JSONObject): JSONObject {
        check(isLoggedIn()) { "请先完成米家扫码登录" }
        val encrypted = MijiaCrypto.encryptedParams(uri, body.toString(), auth("ssecurity"))
        val form = FormBody.Builder().apply { encrypted.first.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(base + uri)
            .header("User-Agent", auth("ua").ifBlank { "Android-MijiaAPI" })
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("miot-accept-encoding", "GZIP")
            .header("miot-encrypt-algorithm", "ENCRYPT-RC4")
            .header("x-xiaomi-protocal-flag-cli", "PROTOCAL-HTTP2")
            .header("Cookie", "cUserId=${auth("cUserId")};serviceToken=${auth("serviceToken")};yetAnotherServiceToken=${auth("serviceToken")};")
            .post(form).build()
        val response = client.newCall(request).execute()
        val text = response.body?.string() ?: error("空响应 ${response.code}")
        val json = try { JSONObject(text) } catch (_: Exception) {
            JSONObject(MijiaCrypto.decrypt(auth("ssecurity"), encrypted.second, text))
        }
        check(json.optInt("code", 0) == 0) { json.optString("message", "米家请求失败") }
        return json.optJSONObject("result") ?: JSONObject()
    }

    fun homes(): List<MijiaHome> {
        val result = request("/v2/homeroom/gethome_merged", JSONObject().apply {
            put("fg", true); put("fetch_share", true); put("fetch_share_dev", true)
            put("fetch_cariot", true); put("limit", 300); put("app_ver", 7); put("plat_form", 0)
        })
        val array = result.optJSONArray("homelist") ?: JSONArray()
        return (0 until array.length()).map { i ->
            val h = array.getJSONObject(i); val rooms = h.optJSONArray("roomlist") ?: JSONArray()
            MijiaHome(h.optString("id"), h.optString("name"), (0 until rooms.length()).map { j ->
                val r = rooms.getJSONObject(j); val dids = r.optJSONArray("dids") ?: JSONArray()
                MijiaRoom(r.optString("id"), r.optString("name"), (0 until dids.length()).map { k -> dids.optString(k) })
            })
        }
    }

    fun devices(homeId: String? = null): List<MijiaDevice> {
        val result = if (homeId == null) homes().flatMap { devices(it.id) } else {
            val owner = homes().firstOrNull { it.id == homeId }?.let { auth("userId").toLongOrNull() ?: 0L } ?: 0L
            request("/home/home_device_list", JSONObject().apply {
                put("home_owner", owner); put("home_id", homeId.toLongOrNull() ?: 0)
                put("limit", 200); put("start_did", ""); put("get_split_device", true)
                put("support_smart_home", true); put("get_cariot_device", true); put("get_third_device", true)
            }).optJSONArray("device_info") ?: JSONArray()
            (0 until result.length()).map { i ->
                val d = result.getJSONObject(i)
                MijiaDevice(d.optString("did"), d.optString("name"), d.optString("model"), homeId, d.optBoolean("isOnline"), d.optString("spec_type"))
            }
        }
        return result
    }

    fun getProperty(did: String, siid: Int, piid: Int): Any? =
        request("/miotspec/prop/get", JSONObject().apply { put("params", JSONArray().put(JSONObject().apply { put("did", did); put("siid", siid); put("piid", piid) })); put("datasource", 1) }).optJSONArray("0")

    fun setProperty(did: String, siid: Int, piid: Int, value: Any): JSONObject =
        request("/miotspec/prop/set", JSONObject().apply { put("params", JSONArray().put(JSONObject().apply { put("did", did); put("siid", siid); put("piid", piid); put("value", value) })) }).optJSONArray("0")?.optJSONObject(0) ?: JSONObject()

    fun runAction(did: String, siid: Int, aiid: Int, value: JSONArray? = null): JSONObject =
        request("/miotspec/action", JSONObject().apply { put("params", JSONObject().apply { put("did", did); put("siid", siid); put("aiid", aiid); if (value != null) put("value", value) }) })
}
