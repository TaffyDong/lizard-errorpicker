package com.lizard.errorpicker.ui.profile

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginEngineHolder
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginManifest
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginPackage
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginState
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginStore
import com.lizard.errorpicker.domain.ocr.plugin.PluginError
import com.lizard.errorpicker.domain.ocr.plugin.PluginReadResult
import com.lizard.errorpicker.ui.AppViewModel
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.lizard.errorpicker.domain.cloud.CloudEnhancementConfig
import com.lizard.errorpicker.domain.cloud.CloudEnhancementManager
import com.lizard.errorpicker.ui.calibration.CalibrationScreen
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

@Composable
fun ProfileScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val children by appVm.children.collectAsStateWithLifecycle()
    val current by appVm.currentChild.collectAsStateWithLifecycle()

    var showAdd by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ChildProfile?>(null) }
    var showPin by remember { mutableStateOf(false) }
    var pinEnabled by remember { mutableStateOf(prefs.pinEnabled) }
    var cloudOn by remember { mutableStateOf(prefs.cloudEnhanceEnabled) }
    var showCalibration by remember { mutableStateOf(false) }
    var showCloudConfig by remember { mutableStateOf(false) }
    val cloudManager = remember { CloudEnhancementManager(context) }
    var cloudCfg by remember { mutableStateOf(cloudManager.config()) }

    // 高精度 OCR 插件状态
    val pluginStore = remember { OcrPluginStore(context) }
    var pluginState by remember { mutableStateOf(pluginStore.state()) }
    var pluginName by remember { mutableStateOf(pluginStore.pluginName()) }
    var pluginVer by remember { mutableStateOf(pluginStore.pluginVersion()) }
    var pluginMsg by remember { mutableStateOf<String?>(null) }
    var pendingManifest by remember { mutableStateOf<OcrPluginManifest?>(null) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf(0f) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    var showPluginGuide by remember { mutableStateOf(false) }
    fun refreshPlugin() {
        pluginState = pluginStore.state(); pluginName = pluginStore.pluginName(); pluginVer = pluginStore.pluginVersion()
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val r = app.backupManager.exportTo(uri)
                Toast.makeText(context, r.getOrElse { "导出失败：${it.message}" }, Toast.LENGTH_LONG).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val r = app.backupManager.importFrom(uri)
                Toast.makeText(context, r.getOrElse { "导入失败：${it.message}" }, Toast.LENGTH_LONG).show()
            }
        }
    }
    val pluginPickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val m = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { OcrPluginPackage.readManifestOnly(it) }
                    }.getOrNull()
                }
                if (m == null) pluginMsg = "这个文件不是高精度识别插件。"
                else { pendingManifest = m; pendingUri = uri }
            }
        }
    }

    if (showCalibration) {
        CalibrationScreen(onBack = { showCalibration = false })
        return
    }

    Column(Modifier.fillMaxSize().background(SoftBg).verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = androidx.compose.ui.graphics.Color.White) }
            Text("账号与档案", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("孩子档案（一键切换、数据隔离）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            children.forEach { c ->
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.size(44.dp).background(GreenLight, CircleShape),
                            contentAlignment = Alignment.Center
                        ) { Text(c.avatarEmoji, fontSize = 22.sp) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name + if (c.childId == current?.childId) "（当前）" else "", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(c.grade, fontSize = 12.sp, color = TextSecondary)
                        }
                        IconButton(onClick = { deleteTarget = c }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除档案", tint = com.lizard.errorpicker.ui.theme.RedError)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("+ 新增孩子档案") }

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("家长 PIN 保护", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("防止误删或随意切换档案", fontSize = 12.sp, color = TextSecondary)
                    }
                    Switch(checked = pinEnabled, onCheckedChange = { on ->
                        if (on) showPin = true else { pinEnabled = false; appVm.setPin(null) }
                    })
                }
            }

            SectionCard {
                Column {
                    Text("红圈/红叉个人校准", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("本机样本训练轻量校准；未达阈值不影响主检测", fontSize = 12.sp, color = TextSecondary)
                    OutlinedButton(onClick = { showCalibration = true }) { Text("进入校准") }
                }
            }

            SectionCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("云端增强（默认关闭）", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("可选；失败/离线自动回退本地，仅上传到你配置的服务", fontSize = 12.sp, color = TextSecondary)
                        }
                        Switch(checked = cloudCfg.enabled, onCheckedChange = { on -> cloudCfg = cloudCfg.copy(enabled = on); cloudManager.saveConfig(cloudCfg) })
                    }
                    OutlinedButton(onClick = { showCloudConfig = true }) { Text("配置云端增强…") }
                }
            }

            // ---------------- OCR 插件分区 ----------------
            Text("本地 OCR（基础，始终启用）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            SectionCard {
                Column {
                    Text("已启用（内置轻量 OCR）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("无需操作；离线基础识别始终可用。", fontSize = 12.sp, color = TextSecondary)
                }
            }

            Text("高精度 OCR 插件（可选）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            SectionCard {
                Column {
                    Text(pluginStatusText(pluginState, pluginName, pluginVer), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { pluginPickLauncher.launch(arrayOf("*/*")) },
                            enabled = !importing,
                            colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                        ) { Text("导入插件") }
                        if (pluginState == OcrPluginState.INSTALLED_ENABLED || pluginState == OcrPluginState.INSTALLED_DISABLED) {
                            Switch(checked = pluginState == OcrPluginState.INSTALLED_ENABLED, onCheckedChange = { on ->
                                pluginStore.setEnabled(on)
                                if (!on) OcrPluginEngineHolder.release()
                                refreshPlugin()
                            })
                        }
                        if (pluginState != OcrPluginState.NOT_INSTALLED) {
                            OutlinedButton(onClick = {
                                pluginStore.delete(); OcrPluginEngineHolder.release(); refreshPlugin(); pluginMsg = "已删除插件"
                            }) { Text("删除") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { showPluginGuide = true }) { Text("获取说明") }
                    if (importing) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { importProgress }, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("导入中… ${(importProgress * 100).toInt()}%", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.weight(1f))
                            TextButton(onClick = { importJob?.cancel() }) { Text("取消") }
                        }
                    }
                    pluginMsg?.let { Text(it, fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 6.dp)) }
                }
            }

            Text("备份与恢复", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { exportLauncher.launch("lizard_backup.zip") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                ) { Text("导出备份(zip)") }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/zip", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text("导入恢复") }
            }
            Text("备份包含数据库、图片与红圈校准数据；导入会覆盖当前数据。", fontSize = 12.sp, color = TextSecondary)

            Spacer(Modifier.height(8.dp))
            Text("关于", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            SectionCard {
                Column {
                    Text("蜥蜴拾错", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("本地优先错题本 · 红圈锚点 + 套索手动修正", fontSize = 12.sp, color = TextSecondary)
                    Text("核心四板块完全离线可用；练习/讲解来自本地题库与讲解卡。", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var grade by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新增孩子档案") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("姓名") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = grade, onValueChange = { grade = it }, label = { Text("年级，如 二年级") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) { appVm.addChild(name, grade.ifBlank { "未填年级" }); showAdd = false } }) { Text("创建") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除「${target.name}」档案？") },
            text = { Text("将级联删除该孩子的错题、图片与练习记录，且不可恢复。") },
            confirmButton = {
                TextButton(onClick = { appVm.deleteChild(target); deleteTarget = null }) {
                    Text("确认删除", color = com.lizard.errorpicker.ui.theme.RedError)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }

    if (showPin) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPin = false },
            title = { Text("设置家长 PIN") },
            text = { OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("4 位数字 PIN") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { if (pin.length >= 4) { appVm.setPin(pin); pinEnabled = true; showPin = false } }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showPin = false }) { Text("取消") } }
        )
    }

    // 导入确认（决策点 1）
    pendingManifest?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingManifest = null; pendingUri = null },
            title = { Text("导入高精度 OCR 插件") },
            text = {
                Column {
                    Text("名称：${m.pluginName}")
                    Text("版本：${m.pluginVersion}")
                    Text("大小：${"%.2f".format(m.modelSize / 1e9)} GB")
                    Text("许可：${m.license}")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingUri
                    pendingManifest = null; pendingUri = null
                    if (uri == null) return@TextButton
                    importJob = scope.launch {
                        importing = true; importProgress = 0f; pluginMsg = null
                        val need = (m.modelSize * 1.2).toLong()
                        if (context.filesDir.usableSpace < need) {
                            pluginMsg = "手机可用空间不足，请清理后重试（约需 ${"%.1f".format(m.modelSize * 1.2 / 1e9)} GB）。"
                            importing = false; return@launch
                        }
                        val tmp = File(context.cacheDir, "plugin_${System.currentTimeMillis()}.locrp")
                        try {
                            withContext(Dispatchers.IO) { copyUriToFile(context, uri, tmp) { p -> importProgress = p } }
                            val res = withContext(Dispatchers.IO) { OcrPluginPackage.validate(tmp, appVersionCode(context)) }
                            when (res) {
                                is PluginReadResult.Ok -> {
                                    withContext(Dispatchers.IO) { extractModelEntry(tmp, res.manifest.modelFile, pluginStore.modelFile()) }
                                    pluginStore.saveInstalled(res.manifest)
                                    refreshPlugin()
                                    pluginMsg = "已导入并启用：${res.manifest.pluginName}"
                                }
                                is PluginReadResult.Error -> pluginMsg = pluginErrorText(res.reason)
                            }
                        } catch (e: Throwable) {
                            pluginMsg = "导入失败，请重试。"
                        } finally {
                            tmp.delete()
                            importing = false; importProgress = 0f
                        }
                    }
                }) { Text("确认导入") }
            },
            dismissButton = { TextButton(onClick = { pendingManifest = null; pendingUri = null }) { Text("取消") } }
        )
    }

    if (showPluginGuide) {
        AlertDialog(
            onDismissRequest = { showPluginGuide = false },
            title = { Text("获取高精度 OCR 插件") },
            text = {
                Column {
                    Text("1. 打开 GitCode Releases：gitcode.com/TaffyDong/lizard-errorpicker/releases")
                    Spacer(Modifier.height(6.dp))
                    Text("2. 下载 lizard-ocr-paddleocr-vl-1.6-1.0.0.locrp")
                    Spacer(Modifier.height(6.dp))
                    Text("3. 回到本页点“导入插件”，选择下载的文件即可。")
                    Spacer(Modifier.height(8.dp))
                    Text("插件为可选增强；不安装时基础识别照常可用。模型许可：Apache-2.0。", fontSize = 12.sp, color = TextSecondary)
                }
            },
            confirmButton = { TextButton(onClick = { showPluginGuide = false }) { Text("知道了") } }
        )
    }
    if (showCloudConfig) {
        CloudConfigDialog(manager = cloudManager, initial = cloudCfg,
            onDismiss = { showCloudConfig = false },
            onSaved = { cloudCfg = it; showCloudConfig = false })
    }
}

private fun pluginStatusText(state: OcrPluginState, name: String, ver: String): String = when (state) {
    OcrPluginState.NOT_INSTALLED -> "状态：未安装"
    OcrPluginState.INSTALLED_ENABLED -> "状态：已启用（${name} v${ver}）"
    OcrPluginState.INSTALLED_DISABLED -> "状态：已停用（${name} v${ver}）"
    OcrPluginState.CORRUPT -> "状态：需要重新导入（文件损坏或不完整）"
}

private fun pluginErrorText(reason: PluginError): String = when (reason) {
    PluginError.NOT_A_PLUGIN -> "这个文件不是高精度识别插件。"
    PluginError.BAD_SCHEMA -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.MISSING_FIELD -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.UNSAFE_MODEL_NAME -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.MODEL_ENTRY_MISSING -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.SIZE_MISMATCH -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.HASH_MISMATCH -> "这个插件文件已损坏或不完整，请重新下载后再试。"
    PluginError.VERSION_TOO_LOW -> "这个插件需要更新版本的 App，请先升级 App 后再导入。"
    PluginError.IO_ERROR -> "这个插件文件已损坏或不完整，请重新下载后再试。"
}

@Suppress("DEPRECATION")
private fun appVersionCode(context: Context): Int =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionCode }.getOrDefault(0)

private fun copyUriToFile(context: Context, uri: Uri, dest: File, onProgress: (Float) -> Unit) {
    dest.parentFile?.mkdirs()
    val total = runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.statSize ?: -1L }.getOrDefault(-1L)
    context.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { out ->
            val buf = ByteArray(1 shl 20)
            var read = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                read += n
                if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
            }
        }
    } ?: error("open stream failed")
}

private fun extractModelEntry(zipFile: File, entryName: String, dest: File) {
    dest.parentFile?.mkdirs()
    val part = File(dest.parentFile, dest.name + ".part")
    ZipFile(zipFile).use { zip ->
        val entry = zip.getEntry(entryName) ?: error("model entry missing")
        zip.getInputStream(entry).use { input -> part.outputStream().use { input.copyTo(it) } }
    }
    if (dest.exists()) dest.delete()
    if (!part.renameTo(dest)) { part.copyTo(dest, overwrite = true); part.delete() }
}

@Composable
private fun CloudConfigDialog(
    manager: CloudEnhancementManager,
    initial: CloudEnhancementConfig,
    onDismiss: () -> Unit,
    onSaved: (CloudEnhancementConfig) -> Unit
) {
    var cfg by remember { mutableStateOf(initial) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingModels by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("云端增强配置（默认关闭）") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用", fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = cfg.enabled, onCheckedChange = { cfg = cfg.copy(enabled = it) })
                }
                Text("开启后图片会上传到你配置的第三方服务，请注意隐私与合规。", fontSize = 11.sp, color = TextSecondary)
                OutlinedTextField(value = cfg.baseUrl, onValueChange = { cfg = cfg.copy(baseUrl = it); models = emptyList() }, label = { Text("Base URL，如 https://api.openai.com/v1") }, singleLine = true)
                OutlinedTextField(value = cfg.apiKey, onValueChange = { cfg = cfg.copy(apiKey = it); models = emptyList() }, label = { Text("API Key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedButton(
                    onClick = {
                        if (cfg.baseUrl.isBlank() || cfg.apiKey.isBlank()) {
                            msg = "请先填写 Base URL 和 API Key"
                        } else {
                            loadingModels = true; msg = null
                            scope.launch {
                                val r = manager.fetchModels(cfg)
                                loadingModels = false
                                r.fold(
                                    { list ->
                                        models = list
                                        if (list.isEmpty()) msg = "服务未返回任何模型，请检查 Base URL / API Key"
                                        else modelMenuExpanded = true
                                    },
                                    { e -> msg = "获取模型失败：${e.message ?: e.javaClass.simpleName}" }
                                )
                            }
                        }
                    },
                    enabled = !loadingModels
                ) {
                    if (loadingModels) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (loadingModels) "获取中…" else "获取模型列表")
                }
                ExposedDropdownMenuBox(
                    expanded = modelMenuExpanded,
                    onExpandedChange = { if (models.isNotEmpty()) modelMenuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = cfg.model,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Model（下拉选择）") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelMenuExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = modelMenuExpanded, onDismissRequest = { modelMenuExpanded = false }) {
                        models.forEach { m ->
                            DropdownMenuItem(text = { Text(m) }, onClick = { cfg = cfg.copy(model = m); modelMenuExpanded = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("红圈增强", fontSize = 13.sp); Switch(checked = cfg.enhanceRedCircle, onCheckedChange = { cfg = cfg.copy(enhanceRedCircle = it) })
                    Spacer(Modifier.width(8.dp))
                    Text("OCR 增强", fontSize = 13.sp); Switch(checked = cfg.enhanceOcr, onCheckedChange = { cfg = cfg.copy(enhanceOcr = it) })
                }
                OutlinedTextField(value = cfg.timeoutSec.toString(), onValueChange = { t -> t.toIntOrNull()?.let { cfg = cfg.copy(timeoutSec = it.coerceIn(3, 120)) } }, label = { Text("超时(秒)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        manager.saveConfig(cfg)
                        scope.launch {
                            val r = manager.testConnection()
                            msg = r.fold({ "连接成功" }, { "连接失败（已回退本地）" })
                        }
                    }) { Text("测试连接") }
                    OutlinedButton(onClick = { manager.clearConfig(); val c = manager.config(); cfg = c; onSaved(c) }) { Text("清空配置") }
                }
                msg?.let { Text(it, fontSize = 12.sp, color = TextSecondary) }
            }
        },
        confirmButton = { TextButton(onClick = { manager.saveConfig(cfg); onSaved(cfg) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
