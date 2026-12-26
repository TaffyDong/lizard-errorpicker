package com.lizard.errorpicker.ui.questions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.data.model.Subjects
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.ConfidenceTag
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QuestionsScreen(
    appVm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    onGoCamera: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val scope = rememberCoroutineScope()
    val child by appVm.currentChild.collectAsStateWithLifecycle()
    val children by appVm.children.collectAsStateWithLifecycle()

    val questions by produceState(emptyList<Question>(), child?.childId) {
        val cid = child?.childId ?: return@produceState
        repo.observeQuestions(cid).collect { value = it }
    }
    val images by produceState(emptyMap<String, String>(), child?.childId) {
        val cid = child?.childId ?: return@produceState
        value = repo.imagesByChild(cid).mapValues { it.value.croppedImagePath }
    }

    var subjectFilter by remember { mutableStateOf("全部") }
    var statusFilter by remember { mutableStateOf("全部") }

    // 批量编辑状态
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDelete by remember { mutableStateOf(false) }
    var showSubject by remember { mutableStateOf(false) }
    var showChild by remember { mutableStateOf(false) }

    val filtered = questions.filter { q ->
        (subjectFilter == "全部" || q.subject == subjectFilter) &&
            (statusFilter == "全部" || q.masteryStatus.label() == statusFilter)
    }
    val filteredIds = filtered.map { it.questionId }
    val allSelected = filteredIds.isNotEmpty() && selected.containsAll(filteredIds)

    fun clearSelection() { selecting = false; selected = emptySet() }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("错题原题", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("${child?.name ?: ""} · 共 ${questions.size} 题", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { if (selecting) clearSelection() else selecting = true }) {
                Text(if (selecting) "完成" else "编辑", color = Color.White, fontSize = 14.sp)
            }
            IconButton(onClick = onOpenProfile) { Icon(Icons.Filled.Settings, "设置", tint = Color.White) }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("全部") + Subjects.ALL).forEach { s ->
                FilterChip(
                    selected = subjectFilter == s, onClick = { subjectFilter = s }, label = { Text(s, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("全部", "待复习", "需强化", "已掌握").forEach { s ->
                FilterChip(
                    selected = statusFilter == s, onClick = { statusFilter = s }, label = { Text(s, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                title = if (questions.isEmpty()) "还没有错题" else "没有符合条件的错题",
                hint = if (questions.isEmpty()) "去拍一张试卷，圈出错题开始吧" else "试试调整筛选条件",
                actionText = if (questions.isEmpty()) "去拍照" else null,
                onAction = if (questions.isEmpty()) onGoCamera else null
            )
        } else {
            LazyColumn(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.questionId }) { q ->
                    QuestionCard(
                        q = q,
                        thumbPath = images[q.questionId],
                        selecting = selecting,
                        checked = selected.contains(q.questionId)
                    ) {
                        if (selecting) {
                            selected = if (selected.contains(q.questionId)) selected - q.questionId else selected + q.questionId
                        } else {
                            onOpenDetail(q.questionId)
                        }
                    }
                }
            }
        }

        if (selecting) {
            Row(
                Modifier.fillMaxWidth().background(Color.White).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("已选 ${selected.size}", fontSize = 13.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                OutlinedButton(
                    onClick = { selected = if (allSelected) emptySet() else filteredIds.toSet() },
                    enabled = filtered.isNotEmpty()
                ) { Text(if (allSelected) "取消全选" else "全选", fontSize = 13.sp) }
                OutlinedButton(onClick = { if (selected.isNotEmpty()) showDelete = true }, enabled = selected.isNotEmpty()) {
                    Text("删除(${selected.size})", fontSize = 13.sp, color = com.lizard.errorpicker.ui.theme.RedError)
                }
                OutlinedButton(onClick = { if (selected.isNotEmpty()) showSubject = true }, enabled = selected.isNotEmpty()) {
                    Text("改学科", fontSize = 13.sp)
                }
                OutlinedButton(onClick = { if (selected.isNotEmpty()) showChild = true }, enabled = selected.isNotEmpty()) {
                    Text("改孩子", fontSize = 13.sp)
                }
            }
        }
    }

    // 批量删除确认
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("批量删除") },
            text = { Text("确认删除选中的 ${selected.size} 道错题？删除后图片一并删除，不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    val ids = selected
                    val list = questions.filter { it.questionId in ids }
                    showDelete = false
                    if (ids.isNotEmpty()) scope.launch {
                        withContext(Dispatchers.IO) { list.forEach { repo.deleteQuestion(it) } }
                        clearSelection()
                    }
                }) { Text("确认删除", color = com.lizard.errorpicker.ui.theme.RedError) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } }
        )
    }

    // 改学科
    if (showSubject) {
        AlertDialog(
            onDismissRequest = { showSubject = false },
            title = { Text("改学科（${selected.size} 题）") },
            text = {
                Column(Modifier.heightInMax()) {
                    Subjects.ALL.forEach { s ->
                        TextButton(onClick = {
                            val ids = selected
                            val list = questions.filter { it.questionId in ids }
                            showSubject = false
                            if (ids.isNotEmpty()) scope.launch {
                                withContext(Dispatchers.IO) { list.forEach { repo.updateQuestion(it.copy(subject = s)) } }
                                clearSelection()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(s) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubject = false }) { Text("取消") } }
        )
    }

    // 改所属孩子
    if (showChild) {
        AlertDialog(
            onDismissRequest = { showChild = false },
            title = { Text("改所属孩子（${selected.size} 题）") },
            text = {
                Column(Modifier.heightInMax()) {
                    if (children.isEmpty()) {
                        Text("暂无其它孩子档案", fontSize = 13.sp, color = TextSecondary)
                    }
                    children.forEach { c ->
                        TextButton(onClick = {
                            val ids = selected
                            val list = questions.filter { it.questionId in ids }
                            showChild = false
                            if (ids.isNotEmpty()) scope.launch {
                                withContext(Dispatchers.IO) { repo.moveQuestionsToChild(list, c.childId) }
                                clearSelection()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("${c.name}（${c.grade}）") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showChild = false }) { Text("取消") } }
        )
    }
}

/** 让对话框内容在选项多时可滚动（避免超出屏幕）。 */
private fun Modifier.heightInMax(): Modifier = this.height(280.dp)

@Composable
private fun QuestionCard(q: Question, thumbPath: String?, selecting: Boolean, checked: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selecting) {
                Checkbox(checked = checked, onCheckedChange = { onClick() })
                Spacer(Modifier.width(4.dp))
            }
            if (thumbPath != null) {
                AsyncImage(
                    model = File(thumbPath), contentDescription = null,
                    modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).background(GreenLight)
                )
            } else {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(60.dp).background(GreenLight, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("题", color = GreenPrimary) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("第${q.number}题 · ${q.subject}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Spacer(Modifier.width(6.dp))
                    ConfidenceTag(low = q.lowConfidence)
                }
                Text(q.knowledgePoint.ifBlank { q.stem.ifBlank { "（无题干）" }.take(30) }, fontSize = 12.sp, color = TextSecondary)
                Text(
                    q.masteryStatus.label() + " · " + SimpleDateFormat("MM-dd", Locale.CHINA).format(Date(q.createdAt)),
                    fontSize = 12.sp, color = GreenPrimary
                )
            }
        }
    }
}
