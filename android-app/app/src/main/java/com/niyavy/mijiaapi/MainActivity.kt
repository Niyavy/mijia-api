package com.niyavy.mijiaapi

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private lateinit var api: MijiaApi
    private lateinit var login: MijiaLogin
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = MijiaApi(this)
        login = MijiaLogin(this)
        setContent { MijiaApp(api, login) }
    }
    fun openUrl(url: String) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
private fun MijiaApp(api: MijiaApi, login: MijiaLogin) {
    val context = LocalContext.current
    var homes by remember { mutableStateOf<List<MijiaHome>>(emptyList()) }
    var devices by remember { mutableStateOf<List<MijiaDevice>>(emptyList()) }
    var scenes by remember { mutableStateOf<List<MijiaScene>>(emptyList()) }
    var qrUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf(if (api.isLoggedIn()) "已保存米家认证" else "请先完成米家扫码登录") }
    var loading by remember { mutableStateOf(false) }
    fun run(block: () -> Unit) {
        loading = true
        Thread {
            try { block(); message = "操作完成" } catch (e: Exception) { message = e.message ?: "请求失败" }
            loading = false
        }.start()
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("米家 API", style = MaterialTheme.typography.headlineMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !loading && !api.isLoggedIn(), onClick = { run { val data = login.prepareQr(); qrUrl = data.optString("loginUrl"); message = "二维码已准备，请打开链接并使用米家 App 扫码" } }) { Text("准备扫码登录") }
                OutlinedButton(enabled = !loading && login.pendingLogin() != null, onClick = { run { login.completePending(); message = "扫码登录成功" } }) { Text("我已扫码") }
                if (qrUrl.isNotBlank()) OutlinedButton(onClick = { (context as? MainActivity)?.openUrl(qrUrl) }) { Text("打开二维码") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !loading && api.isLoggedIn(), onClick = { run { homes = api.homes(); devices = api.devices(); scenes = homes.flatMap { api.scenes(it.id) }; message = "同步完成" } }) { Text(if (loading) "同步中" else "同步家庭设备") }
                OutlinedButton(onClick = { api.clearAuth(); homes = emptyList(); devices = emptyList(); scenes = emptyList(); message = "已清除认证" }) { Text("退出") }
            }
            Text("家庭与房间", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(homes) { home -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text(home.name); home.rooms.forEach { room -> Text("${room.name} · ${room.deviceIds.size} 台设备", style = MaterialTheme.typography.bodySmall) } } } }
                item { Text("设备", style = MaterialTheme.typography.titleMedium) }
                items(devices) { device -> Card(Modifier.fillMaxWidth().clickable { message = "${device.name} · ${device.model} · ${if (device.online) "在线" else "离线"}" }) { Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(device.name); Text(if (device.online) "在线" else "离线") } } }
                item { Text("场景", style = MaterialTheme.typography.titleMedium) }
                items(scenes) { scene -> Card(Modifier.fillMaxWidth().clickable { run { api.runScene(scene) } }) { Text("执行：${scene.name}", Modifier.padding(12.dp)) } }
            }
        }
    }
}
