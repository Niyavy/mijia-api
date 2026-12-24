package com.niyavy.mijiaapi

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class MainActivity : ComponentActivity() {
    private lateinit var api: MijiaApi
    private lateinit var login: MijiaLogin
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = MijiaApi(this); login = MijiaLogin(this)
        setContent { MijiaApp(api, login) }
    }
    fun openUrl(url: String) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
private fun MijiaApp(api: MijiaApi, login: MijiaLogin) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var homes by remember { mutableStateOf<List<MijiaHome>>(emptyList()) }
    var devices by remember { mutableStateOf<List<MijiaDevice>>(emptyList()) }
    var scenes by remember { mutableStateOf<List<MijiaScene>>(emptyList()) }
    var selected by remember { mutableStateOf<MijiaDevice?>(null) }
    var selectedSpec by remember { mutableStateOf<MijiaSpec?>(null) }
    var qrContent by remember { mutableStateOf("") }
    var message by remember { mutableStateOf(if (api.isLoggedIn()) "已保存米家认证" else "请先完成米家扫码登录") }
    var loading by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) {
        loading = true
        scope.launch {
            try { withContext(Dispatchers.IO) { block() }; message = "操作完成" }
            catch (e: Exception) { message = e.message ?: "请求失败" }
            finally { loading = false }
        }
    }
    fun loadDevice(device: MijiaDevice) {
        selected = device
        if (device.specType.isNullOrBlank()) message = "该设备没有可用 MIoT 规格"
        else run { selectedSpec = api.spec(device.specType) }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("米家 API", style = MaterialTheme.typography.headlineMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !loading && !api.isLoggedIn(), onClick = { run { val data = login.prepareQr(); qrContent = data.optString("qrContent").ifBlank { data.optString("loginUrl") }; message = "请把下方二维码对准米家 App 扫描" } }) { Text("生成二维码") }
                OutlinedButton(enabled = !loading && login.pendingLogin() != null, onClick = { run { login.completePending(); message = "扫码登录成功" } }) { Text("我已扫码") }
            }
            if (qrContent.isNotBlank()) {
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("请使用米家 App 扫描此二维码，不要用系统相机扫码")
                    Image(bitmap = makeQrBitmap(qrContent).asImageBitmap(), contentDescription = "米家登录二维码", modifier = Modifier.size(260.dp))
                    Text("二维码内容已绑定当前登录会话，过期后请重新生成。", style = MaterialTheme.typography.bodySmall)
                } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !loading && api.isLoggedIn(), onClick = { run { val hs = api.homes(); val ds = api.devices(); val ss = hs.flatMap { api.scenes(it.id) }; homes = hs; devices = ds; scenes = ss; message = "同步完成" } }) { Text(if (loading) "同步中" else "同步家庭设备") }
                OutlinedButton(onClick = { api.clearAuth(); homes = emptyList(); devices = emptyList(); scenes = emptyList(); selected = null; selectedSpec = null; qrContent = ""; message = "已清除认证" }) { Text("退出") }
            }
            if (selected != null && selectedSpec != null) {
                DeviceDetail(api, selected!!, selectedSpec!!, loading, ::run, { selected = null; selectedSpec = null })
            } else {
                Text("家庭与房间", style = MaterialTheme.typography.titleMedium)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(homes) { home -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text(home.name); home.rooms.forEach { room -> Text("${room.name} · ${room.deviceIds.size} 台设备", style = MaterialTheme.typography.bodySmall) } } } }
                    item { Text("设备", style = MaterialTheme.typography.titleMedium) }
                    items(devices) { device -> Card(Modifier.fillMaxWidth().clickable { loadDevice(device) }) { Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(device.name); Text(if (device.online) "在线" else "离线") } } }
                    item { Text("场景", style = MaterialTheme.typography.titleMedium) }
                    items(scenes) { scene -> Card(Modifier.fillMaxWidth().clickable { run { api.runScene(scene) } }) { Text("执行：${scene.name}", Modifier.padding(12.dp)) } }
                }
            }
        }
    }
}

@Composable
private fun DeviceDetail(api: MijiaApi, device: MijiaDevice, spec: MijiaSpec, loading: Boolean, run: (suspend () -> Unit) -> Unit, close: () -> Unit) {
    var brightness by remember { mutableStateOf(50f) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(device.name, style = MaterialTheme.typography.titleLarge); OutlinedButton(onClick = close) { Text("返回") } }
        Text("${spec.name} · ${if (device.online) "在线" else "离线"}")
        val on = spec.properties.firstOrNull { it.name == "on" && it.rw.contains("w") }
        val bright = spec.properties.firstOrNull { (it.name == "brightness" || it.name.contains("brightness")) && it.rw.contains("w") }
        if (on != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !loading, onClick = { run { api.setProperty(device.did, on.siid, on.piid, true) } }) { Text("打开") }
            OutlinedButton(enabled = !loading, onClick = { run { api.setProperty(device.did, on.siid, on.piid, false) } }) { Text("关闭") }
        }
        if (bright != null) {
            Text("亮度：${brightness.toInt()}%")
            Slider(value = brightness, onValueChange = { brightness = it }, valueRange = 1f..100f, enabled = !loading)
            Button(enabled = !loading, onClick = { run { api.setProperty(device.did, bright.siid, bright.piid, brightness.toInt()) } }) { Text("设置亮度") }
        }
        Text("可写属性", style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(spec.properties.filter { it.rw.contains("w") }) { p -> Card(Modifier.fillMaxWidth()) { Text("${p.name}：${p.description} (${p.type})", Modifier.padding(10.dp)) } }
            item { Text("动作", style = MaterialTheme.typography.titleMedium) }
            items(spec.actions) { action -> OutlinedButton(enabled = !loading, onClick = { run { api.runAction(device.did, action.siid, action.aiid, JSONArray()) } }) { Text("执行：${action.name}") } }
        }
    }
}
