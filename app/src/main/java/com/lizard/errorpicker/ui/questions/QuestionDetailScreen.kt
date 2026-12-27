package com.lizard.errorpicker.ui.questions

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.MasteryStatus
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.data.model.QuestionImage
import com.lizard.errorpicker.domain.group.StemGroupMerge
import com.lizard.errorpicker.ui.common.LatexText
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.RedError
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun QuestionDetailScreen(
    questionId: String,
    onBack: () -> Unit,
    onRecrop: (String) -> Unit,
    onGoPractice: (String) -> Unit,
    onGoKnowledge: (String) -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val scope = rememberCoroutineScope()

    var question by remember(questionId) { mutableStateOf<Question?>(null) }
    val image by produceState<QuestionImage?>(null, questionId) { value = repo.imageOf(questionId) }
    androidx.compose.runtime.LaunchedEffect(questionId) { question = repo.question(questionId) }

    var showEdit by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(SoftBg).verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
            Text("错题详情", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                val q = question ?: return@IconButton
                val text = "错题：第${q.number}题（${q.subject}）\n${q.stem}\n知识点：${q.knowledgePoint}\n状态：${q.masteryStatus.label()}"
                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                context.startActivity(Intent.createChooser(i, "导出错题"))
            }) { Icon(Icons.Filled.Share, "导出", tint = Color.White) }
            IconButton(onClick = { showDelete = true }) { Icon(Icons.Filled.Delete, "删除", tint = Color.White) }
        }

        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            image?.let { img ->
                if (File(img.croppedImagePath).exists()) {
                    Text("裁切图", fontSize = 13.sp, color = TextSecondary)
                    AsyncImage(
                        model = File(img.croppedImagePath), contentDescription = "裁切图",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
                    )
                }
                if (File(img.originalImagePath).exists()) {
                    Text("原图", fontSize = 13.sp, color = TextSecondary)
                    AsyncImage(
                        model = File(img.originalImagePath), contentDescription = "原图",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
                    )
                }
            }

            question?.let { q ->
                SectionCard {
                    Column {
                        Text("第${q.number}题 · ${q.subject}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        InfoLineLatex("题干", q.stem.ifBlank { "（无）" })
                        InfoLine("知识点", q.knowledgePoint.ifBlank { "（未标注）" })
                        InfoLine("错因", q.errorReason.ifBlank { "（未填写）" })
                        InfoLine("来源", q.source.ifBlank { "拍照识题" })
                        InfoLine("复习记录", "暂无记录")
                    }
                }

                if (!q.groupId.isNullOrBlank()) {
                    val siblings by produceState(emptyList<Question>(), q.groupId) {
                        value = repo.questions(q.childId).filter { it.groupId == q.groupId && it.questionId != q.questionId }
                    }
                    Text("同题干题组（共 ${siblings.size + 1} 题）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("兄弟题号：" + siblings.map { it.number }.sorted().joinToString("、").ifBlank { "无" }, fontSize = 13.sp, color = TextSecondary)
                }

                val stemImgs = StemGroupMerge.decodeStemImages(q.stemImagesJson).filter { File(it).exists() }
                if (stemImgs.isNotEmpty()) {
                    Text("题干图片", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    stemImgs.forEach { p ->
                        AsyncImage(
                            model = File(p), contentDescription = "题干图片",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
                        )
                    }
                }

                Text("掌握状态", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MasteryStatus.values().forEach { st ->
                        FilterChip(
                            selected = q.masteryStatus == st,
                            onClick = {
                                scope.launch {
                                    repo.updateQuestion(q.copy(masteryStatus = st))
                                    question = repo.question(questionId)
                                }
                            },
                            label = { Text(st.label(), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { showEdit = true }, modifier = Modifier.weight(1f)) { Text("编辑 / 改标签") }
                    Button(
                        onClick = { onRecrop(questionId) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                    ) { Text("套索重新裁剪") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { onGoPractice(q.knowledgePoint) }, modifier = Modifier.weight(1f)) { Text("关联练习") }
                    OutlinedButton(onClick = { onGoKnowledge(q.knowledgePoint) }, modifier = Modifier.weight(1f)) { Text("关联讲解") }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showEdit) {
        val q = question
        if (q != null) {
            var number by remember(q.questionId) { mutableStateOf(q.number) }
            var stem by remember(q.questionId) { mutableStateOf(q.stem) }
            var kp by remember(q.questionId) { mutableStateOf(q.knowledgePoint) }
            var reason by remember(q.questionId) { mutableStateOf(q.errorReason) }
            AlertDialog(
                onDismissRequest = { showEdit = false },
                title = { Text("编辑错题") },
                text = {
                    Column {
                        OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("题号") }, singleLine = true)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干 / 选项") }, minLines = 2)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = kp, onValueChange = { kp = it }, label = { Text("知识点") }, singleLine = true)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("错因") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch {
                            repo.updateQuestion(q.copy(number = number, stem = stem, knowledgePoint = kp, errorReason = reason))
                            question = repo.question(questionId)
                            showEdit = false
                        }
                    }) { Text("保存") }
                },
                dismissButton = { TextButton(onClick = { showEdit = false }) { Text("取消") } }
            )
        }
    }

    if (showDelete) {
        val q = question
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("删除这道错题？") },
            text = { Text("删除后不可恢复，图片也会一并删除。") },
            confirmButton = {
                TextButton(onClick = {
                    if (q != null) {
                        scope.launch { repo.deleteQuestion(q); showDelete = false; onBack() }
                    }
                }) { Text("确认删除", color = RedError) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("$label：", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.width(64.dp))
        Text(value, fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InfoLineLatex(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("$label：", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.width(64.dp))
        LatexText(text = value, modifier = Modifier.weight(1f), fontSizeSp = 13f, color = TextPrimary)
    }
}
