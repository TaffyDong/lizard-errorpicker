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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.Subjects
import com.lizard.errorpicker.data.model.MasteryStatus
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.ConfidenceTag
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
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
    val child by appVm.currentChild.collectAsStateWithLifecycle()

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

    val filtered = questions.filter { q ->
        (subjectFilter == "全部" || q.subject == subjectFilter) &&
            (statusFilter == "全部" || q.masteryStatus.label() == statusFilter)
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("错题原题", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("${child?.name ?: ""} · 共 ${questions.size} 题", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp)
            }
            IconButton(onClick = onOpenProfile) { Icon(Icons.Filled.Settings, "设置", tint = androidx.compose.ui.graphics.Color.White) }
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
                    QuestionCard(q = q, thumbPath = images[q.questionId]) { onOpenDetail(q.questionId) }
                }
            }
        }
    }
}

@Composable
private fun QuestionCard(q: Question, thumbPath: String?, onClick: () -> Unit) {
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Text(q.knowledgePoint.ifBlank { q.stem.ifBlank { "（无题干）" } }.take(30), fontSize = 12.sp, color = TextSecondary)
                Text(
                    q.masteryStatus.label() + " · " + SimpleDateFormat("MM-dd", Locale.CHINA).format(Date(q.createdAt)),
                    fontSize = 12.sp, color = GreenPrimary
                )
            }
        }
    }
}
