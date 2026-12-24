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
    fun saveAuth(auth: JSONObject) { prefs.edit().apply { auth.keys().forEach { key -> putString(key, auth.optString(key)) } }.apply() }
    private fun auth(key: String): String = prefs.getString(key, "") ?: ""

    private fun requestRaw(uri: String, body: JSONObject): Any {
        check(isLoggedIn()) { "请先完成米家扫码登录" }
        val encrypted = MijiaCrypto.encryptedParams(uri, body.toString(), auth("ssecurity"))
        val form = FormBody.Builder().apply { encrypted.first.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(base + uri).header("User-Agent", auth("ua").ifBlank { "Android-MijiaAPI" })
            .header("miot-accept-encoding", "GZIP").header("miot-encrypt-algorithm", "ENCRYPT-RC4")
            .header("x-xiaomi-protocal-flag-cli", "PROTOCAL-HTTP2")
            .header("Cookie", "cUserId=${auth("cUserId")};serviceToken=${auth("serviceToken")};yetAnotherServiceToken=${auth("serviceToken")};")
            .post(form).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: error("空响应 ${response.code}")
            val json = try { JSONObject(text) } catch (_: Exception) { JSONObject(MijiaCrypto.decrypt(auth("ssecurity"), encrypted.second, text)) }
            check(json.optInt("code", 0) == 0) { json.optString("message", "米家请求失败") }
            return json.opt("result") ?: JSONObject.NULL
        }
    }
    private fun requestObject(uri: String, body: JSONObject) = requestRaw(uri, body) as? JSONObject ?: JSONObject()
    private fun requestArray(uri: String, body: JSONObject) = requestRaw(uri, body) as? JSONArray ?: JSONArray()

    fun homes(): List<MijiaHome> {
        val result = requestObject("/v2/homeroom/gethome_merged", JSONObject().apply { put("fg", true); put("fetch_share", true); put("fetch_share_dev", true); put("fetch_cariot", true); put("limit", 300); put("app_ver", 7); put("plat_form", 0) })
        val array = result.optJSONArray("homelist") ?: JSONArray()
        return (0 until array.length()).map { i -> val h = array.getJSONObject(i); val rooms = h.optJSONArray("roomlist") ?: JSONArray(); MijiaHome(h.optString("id"), h.optString("name"), (0 until rooms.length()).map { j -> val r = rooms.getJSONObject(j); val dids = r.optJSONArray("dids") ?: JSONArray(); MijiaRoom(r.optString("id"), r.optString("name"), (0 until dids.length()).map { k -> dids.optString(k) }) }) }
    }
    fun devices(homeId: String? = null): List<MijiaDevice> {
        if (homeId == null) return homes().flatMap { devices(it.id) } + sharedDevices()
        var start = ""; val all = mutableListOf<MijiaDevice>(); var more = true
        while (more) {
            val result = requestObject("/home/home_device_list", JSONObject().apply { put("home_owner", auth("userId").toLongOrNull() ?: 0L); put("home_id", homeId.toLongOrNull() ?: 0); put("limit", 200); put("start_did", start); put("get_split_device", true); put("support_smart_home", true); put("get_cariot_device", true); put("get_third_device", true) })
            val array = result.optJSONArray("device_info") ?: JSONArray()
            for (i in 0 until array.length()) { val d = array.getJSONObject(i); all += MijiaDevice(d.optString("did"), d.optString("name"), d.optString("model"), homeId, d.optBoolean("isOnline"), d.optString("spec_type")) }
            val next = result.optString("max_did"); more = result.optBoolean("has_more") && next.isNotBlank() && next != start; start = next
        }
        return all
    }
    private fun sharedDevices(): List<MijiaDevice> {
        val result = requestObject("/v2/home/device_list_page", JSONObject().apply { put("ssid", "<unknown ssid>"); put("bssid", "02:00:00:00:00:00"); put("getVirtualModel", true); put("getHuamiDevices", 1); put("get_split_device", true); put("support_smart_home", true); put("get_cariot_device", true); put("get_third_device", true); put("get_phone_device", true); put("get_miwear_device", true) })
        val array = result.optJSONArray("list") ?: JSONArray()
        return (0 until array.length()).mapNotNull { i -> val d = array.getJSONObject(i); if (!d.optBoolean("owner")) null else MijiaDevice(d.optString("did"), d.optString("name"), d.optString("model"), "shared", d.optBoolean("isOnline"), d.optString("spec_type")) }
    }
    fun scenes(homeId: String): List<MijiaScene> { val result = requestObject("/appgateway/miot/appsceneservice/AppSceneService/GetSimpleSceneList", JSONObject().apply { put("app_version", 12); put("get_type", 2); put("home_id", homeId); put("owner_uid", auth("userId").toLongOrNull() ?: 0L) }); val array = result.optJSONArray("manual_scene_info_list") ?: JSONArray(); return (0 until array.length()).map { i -> val s = array.getJSONObject(i); MijiaScene(s.optString("scene_id"), s.optString("name"), homeId) } }
    fun runScene(scene: MijiaScene): Any = requestObject("/appgateway/miot/appsceneservice/AppSceneService/NewRunScene", JSONObject().apply { put("scene_id", scene.id); put("scene_type", 2); put("phone_id", "null"); put("home_id", scene.homeId); put("owner_uid", auth("userId").toLongOrNull() ?: 0L) })
    fun spec(specType: String): MijiaSpec { val text = client.newCall(Request.Builder().url("https://miot-spec.org/miot-spec-v2/instance?type=${java.net.URLEncoder.encode(specType, "UTF-8")}").build()).execute().use { it.body?.string() ?: error("设备规格无响应") }; val root = JSONObject(text); val props = mutableListOf<MijiaSpecProperty>(); val acts = mutableListOf<MijiaSpecAction>(); val services = root.optJSONArray("services") ?: JSONArray(); for (i in 0 until services.length()) { val service = services.getJSONObject(i); val siid = service.optInt("iid"); if (service.optString("type").contains("device-information")) continue; val properties = service.optJSONArray("properties") ?: JSONArray(); for (j in 0 until properties.length()) { val p = properties.getJSONObject(j); props += MijiaSpecProperty(p.optString("type").substringAfterLast(":"), p.optString("description"), p.optString("format"), p.optJSONArray("access")?.toString() ?: "", siid, p.optInt("iid")) }; val actions = service.optJSONArray("actions") ?: JSONArray(); for (j in 0 until actions.length()) { val a = actions.getJSONObject(j); acts += MijiaSpecAction(a.optString("type").substringAfterLast(":"), a.optString("description"), siid, a.optInt("iid")) } }; return MijiaSpec(root.optString("description"), props, acts) }
    fun getProperty(did: String, siid: Int, piid: Int): JSONObject = requestArray("/miotspec/prop/get", JSONObject().apply { put("params", JSONArray().put(JSONObject().apply { put("did", did); put("siid", siid); put("piid", piid) })); put("datasource", 1) }).optJSONObject(0) ?: JSONObject()
    fun setProperty(did: String, siid: Int, piid: Int, value: Any): JSONObject = requestArray("/miotspec/prop/set", JSONObject().apply { put("params", JSONArray().put(JSONObject().apply { put("did", did); put("siid", siid); put("piid", piid); put("value", value) })) }).optJSONObject(0) ?: JSONObject()
    fun runAction(did: String, siid: Int, aiid: Int, value: JSONArray? = null): JSONObject = requestObject("/miotspec/action", JSONObject().apply { put("params", JSONObject().apply { put("did", did); put("siid", siid); put("aiid", aiid); if (value != null) put("value", value) }) })
}
