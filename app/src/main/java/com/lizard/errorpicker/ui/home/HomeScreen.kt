package com.lizard.errorpicker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginStore
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.ChildSwitchSheet
import com.lizard.errorpicker.ui.common.ChildSwitcher
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import java.io.File

@Composable
fun HomeScreen(
    appVm: AppViewModel,
    onGoCamera: () -> Unit,
    onGoQuestions: () -> Unit,
    onManageChildren: () -> Unit,
    onOpenQuestion: (String) -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val child by appVm.currentChild.collectAsStateWithLifecycle()
    val children by appVm.children.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }
    val ocrStore = remember { OcrPluginStore(context) }
    var showOcrHint by remember { mutableStateOf(!ocrStore.isHomeHintShown()) }

    val total by produceState(0, child?.childId) {
        value = child?.let { repo.questionCount(it.childId) } ?: 0
    }
    val pending by produceState(0, child?.childId) {
        value = child?.let { repo.pendingCount(it.childId) } ?: 0
    }
    val recent by produceState(emptyList<Question>(), child?.childId) {
        value = child?.let { repo.questions(it.childId).take(3) } ?: emptyList()
    }
    val thumbs by produceState(emptyMap<String, String>(), child?.childId) {
        value = child?.let { repo.imagesByChild(it.childId).mapValues { e -> e.value.croppedImagePath } } ?: emptyMap()
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Column(Modifier.padding(14.dp)) {
            ChildSwitcher(child = child, onSwitch = { showSheet = true })
            Spacer(Modifier.height(14.dp))
            if (showOcrHint) {
                SectionCard {
                    Column {
                        Text("基础识别已启用；想要更准的公式识别，可在「我的/设置」里导入高精度插件（可选）。", fontSize = 12.sp, color = TextSecondary)
                        TextButton(onClick = { ocrStore.setHomeHintShown(); showOcrHint = false }) { Text("知道了") }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            // 大号拍照识题按钮（唯一主按钮）
            Button(
                onClick = onGoCamera,
                modifier = Modifier.fillMaxWidth().height(88.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = "拍照识题", modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("拍照识题", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("在错题题号前画红圈，再拍照", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("最近错题", "$total", Modifier.weight(1f)) { onGoQuestions() }
                StatCard("待复习", "$pending", Modifier.weight(1f)) { onGoQuestions() }
            }
            Spacer(Modifier.height(12.dp))
            Text("最近", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        if (recent.isEmpty()) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                EmptyState(
                    title = "还没有错题",
                    hint = "拍一张试卷，圈出错题开始吧",
                    actionText = "去拍照",
                    onAction = onGoCamera
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent, key = { it.questionId }) { q ->
                    SectionCard(modifier = Modifier.clickable { onOpenQuestion(q.questionId) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val path = thumbs[q.questionId]
                            if (path != null) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = null,
                                    modifier = Modifier.size(52.dp).background(GreenLight, RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text("第${q.number}题 · ${q.subject}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                Text(q.stem.ifBlank { "（无题干）" }.take(40), fontSize = 12.sp, color = TextSecondary)
                            }
                            Text(q.masteryStatus.label(), fontSize = 12.sp, color = GreenPrimary)
                        }
                    }
                }
            }
        }
    }

    if (showSheet) {
        ChildSwitchSheet(
            children = children,
            currentId = child?.childId,
            onSelect = { appVm.selectChild(it); showSheet = false },
            onDismiss = { showSheet = false },
            onManage = { showSheet = false; onManageChildren() }
        )
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SectionCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().clickable { onClick() }) {
            Text(title, fontSize = 13.sp, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GreenPrimary)
        }
    }
}
