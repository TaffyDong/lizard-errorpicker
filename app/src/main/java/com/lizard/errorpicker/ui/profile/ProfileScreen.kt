package com.lizard.errorpicker.ui.profile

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.launch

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("云端增强（默认关闭）", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("仅预留接口，离线核心功能不依赖网络", fontSize = 12.sp, color = TextSecondary)
                    }
                    Switch(checked = cloudOn, onCheckedChange = { cloudOn = it; prefs.cloudEnhanceEnabled = it })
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
            Text("备份包含数据库与图片；导入会覆盖当前数据。", fontSize = 12.sp, color = TextSecondary)

            Spacer(Modifier.height(8.dp))
            Text("关于", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            SectionCard {
                Column {
                    Text("蜥蜴拾错 v1.2.0", fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                TextButton(onClick = {
                    if (pin.length >= 4) { appVm.setPin(pin); pinEnabled = true; showPin = false }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showPin = false }) { Text("取消") } }
        )
    }
}
