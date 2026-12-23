package com.lizard.errorpicker.ui.practice

import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.PracticeItem
import com.lizard.errorpicker.data.model.PracticeSet
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.domain.practice.PracticeMatcher
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun PracticeScreen(
    appVm: AppViewModel,
    onOpenSet: (String) -> Unit,
    onGoCamera: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val scope = rememberCoroutineScope()
    val child by appVm.currentChild.collectAsStateWithLifecycle()

    val questions by produceState(emptyList<Question>(), child?.childId) {
        val cid = child?.childId ?: return@produceState
        repo.observeQuestions(cid).collect { value = it }
    }
    val sets by produceState(emptyList<PracticeSet>(), child?.childId) {
        val cid = child?.childId ?: return@produceState
        repo.observePracticeSets(cid).collect { value = it }
    }

    val knowledgePoints = questions.map { it.knowledgePoint }.filter { it.isNotBlank() }.distinct()

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("举一反三练习", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("${child?.name ?: ""} · 本地题库匹配", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp)
            }
            IconButton(onClick = onOpenProfile) { Icon(Icons.Filled.Settings, "设置", tint = androidx.compose.ui.graphics.Color.White) }
        }

        if (questions.isEmpty() && sets.isEmpty()) {
            EmptyState(
                title = "还没有可练习的错题",
                hint = "先去拍照记录错题，或手动添加/导入题库",
                actionText = "去拍照",
                onAction = onGoCamera
            )
        } else {
            LazyColumn(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (knowledgePoints.isNotEmpty()) {
                    item { Text("按错题知识点练一练", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary) }
                    items(knowledgePoints) { kp ->
                        val subject = questions.firstOrNull { it.knowledgePoint == kp }?.subject ?: ""
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(kp, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text("知识点专项 · 3-5 题", fontSize = 12.sp, color = TextSecondary)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val cid = child?.childId ?: return@launch
                                            val picked = PracticeMatcher.pick(repo.bankByKnowledgePoint(kp, subject))
                                            if (picked.isEmpty()) {
                                                Toast.makeText(context, "暂无匹配题目，可手动添加或导入", Toast.LENGTH_LONG).show()
                                            } else {
                                                val setId = UUID.randomUUID().toString()
                                                repo.upsertPracticeSet(PracticeSet(setId, cid, "「$kp」专项练习", kp, subject))
                                                repo.upsertPracticeItems(picked.mapIndexed { i, it ->
                                                    PracticeItem(UUID.randomUUID().toString(), setId, it.itemId, i)
                                                })
                                                onOpenSet(setId)
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                                ) { Text("练习") }
                            }
                        }
                    }
                }
                if (sets.isNotEmpty()) {
                    item { Text("我的练习记录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary) }
                    items(sets, key = { it.setId }) { s ->
                        Card(
                            Modifier.fillMaxWidth().clickable { onOpenSet(s.setId) },
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(s.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    s.subject + " · " + SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(s.createdAt)),
                                    fontSize = 12.sp, color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
