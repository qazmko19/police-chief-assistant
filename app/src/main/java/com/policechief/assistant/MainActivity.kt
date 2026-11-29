package com.policechief.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal object CaptureState {
    var active by mutableStateOf(false)
    var status by mutableStateOf("Захват выключен")
    var frames by mutableLongStateOf(0L)
    var resolution by mutableStateOf("—")
}

class MainActivity : ComponentActivity() {
    private var overlayAllowed by mutableStateOf(false)
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val captureConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val intent = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.START
                putExtra(CaptureService.RESULT_CODE, result.resultCode)
                putExtra(CaptureService.RESULT_DATA, data)
            }
            CaptureState.active = true
            CaptureState.status = "Запуск захвата…"
            CaptureState.frames = 0L
            CaptureState.resolution = "—"
            try { startForegroundService(intent) } catch (e: Exception) {
                CaptureState.active = false
                CaptureState.status = "Ошибка запуска: ${e.javaClass.simpleName}"
            }
        } else CaptureState.status = "Захват отменён"
    }
    override fun onResume() {
        super.onResume()
        overlayAllowed = Settings.canDrawOverlays(this)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF92BAFF), background = Color(0xFF101722))) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Police Chief", style = MaterialTheme.typography.headlineLarge)
                        Text("ASSISTANT  /  v0.1.0", color = MaterialTheme.colorScheme.primary)
                        Text("Проверка захвата экрана", style = MaterialTheme.typography.titleLarge)
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(CaptureState.status)
                                Text("Получено кадров: ${CaptureState.frames}")
                                Text("Размер кадра: ${CaptureState.resolution}")
                            }
                        }
                        Text("1. Разреши плавающее окно (необязательно).\n2. Нажми «Начать захват».\n3. В системном диалоге выбери одно приложение — Police Chief, а не весь экран.\n4. Проверь, увеличивается ли счётчик кадров.")
                        OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }, modifier = Modifier.fillMaxWidth(), enabled = !CaptureState.active) {
                            Text(if (overlayAllowed) "Плавающее окно разрешено" else "Разрешить плавающее окно")
                        }
                        OutlinedButton(onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth(), enabled = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) { Text("Разрешить уведомления") }
                        Button(onClick = { captureConsent.launch(requireNotNull(getSystemService(MediaProjectionManager::class.java)).createScreenCaptureIntent()) }, enabled = !CaptureState.active, modifier = Modifier.fillMaxWidth()) { Text("Начать захват") }
                        OutlinedButton(onClick = { stopService(Intent(this@MainActivity, CaptureService::class.java)) }, enabled = CaptureState.active, modifier = Modifier.fillMaxWidth()) { Text("Остановить захват") }
                        Text("Тестовая версия: кадры не сохраняются и не передаются в сеть. Нет OCR, ИИ и управления игрой.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
