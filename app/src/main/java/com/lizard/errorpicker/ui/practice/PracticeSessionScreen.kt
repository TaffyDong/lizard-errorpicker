package com.lizard.errorpicker.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.Attempt
import com.lizard.errorpicker.data.model.PracticeBankItem
import com.lizard.errorpicker.data.model.PracticeItem
import com.lizard.errorpicker.data.model.PracticeSet
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.AmberWarn
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.RedError
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.UUID

private data class Record(val item: PracticeItem, val bank: PracticeBankItem?)

@Composable
fun PracticeSessionScreen(setId: String, childId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val scope = rememberCoroutineScope()

    val set by produceState<PracticeSet?>(null, setId) { value = repo.practiceSet(setId) }
    val records by produceState(emptyList<Record>(), setId) {
        val items = repo.practiceItems(setId)
        value = items.map { Record(it, repo.bankItem(it.bankItemId)) }
    }

    var index by remember { mutableStateOf(0) }
    var answer by remember { mutableStateOf("") }
    var chosenOption by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Boolean?>(null) }
    var subjective by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var correctCount by remember { mutableStateOf(0) }

    val total = records.size
    val current = records.getOrNull(index)

    val judge: (PracticeBankItem, PracticeItem, Boolean) -> Unit = { bank, item, correct ->
        if (result == null) {
            result = correct
            subjective = false
            if (correct) correctCount++
            scope.launch {
                repo.insertAttempt(
                    Attempt(
                        attemptId = UUID.randomUUID().toString(), setId = setId,
                        practiceItemId = item.practiceItemId, childId = childId,
                        userAnswer = chosenOption.ifBlank { answer }, correct = correct,
                        autoGraded = bank.type.isObjective()
                    )
                )
                repo.upsertPracticeItem(item.copy(answeredCorrect = correct, userAnswer = chosenOption.ifBlank { answer }))
                if (!correct) {
                    val qid = UUID.randomUUID().toString()
                    val now = System.currentTimeMillis()
                    repo.saveQuestion(
                        Question(
                            questionId = qid, childId = childId, subject = bank.subject,
                            number = "-", stem = bank.stem, answer = bank.answer,
                            knowledgePoint = bank.knowledgePoint, errorReason = "练习答错",
                            source = "练习答错回写", createdAt = now, updatedAt = now
                        ), null
                    )
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
            Text(set?.title ?: "练习", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${(index + 1).coerceAtMost(total)}/$total", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
        }

        if (total == 0) {
            Text("该练习暂无题目", modifier = Modifier.padding(20.dp))
        } else if (finished) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎉 本轮练习完成", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("答对 $correctCount / $total 题", fontSize = 16.sp, modifier = Modifier.padding(12.dp))
                Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("返回") }
            }
        } else {
            val bank = current?.bank
            val item = current?.item
            if (bank == null || item == null) {
                Text("加载题目中…", modifier = Modifier.padding(20.dp))
            } else {
                LinearProgressIndicator(progress = { (index + 1f) / total }, modifier = Modifier.fillMaxWidth())
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("第 ${index + 1} 题", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text("${bank.type.label()} · ${bank.difficulty.label()}", fontSize = 12.sp, color = TextSecondary)
                    }
                    SectionCard {
                        Column {
                            Text(bank.stem, fontSize = 16.sp, color = TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            val options = parseOptions(bank.optionsJson)
                            if (options.isNotEmpty()) {
                                options.forEachIndexed { i, opt ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(
                                            selected = chosenOption == optionLetter(i),
                                            onClick = { if (result == null && !subjective) chosenOption = optionLetter(i) }
                                        )
                                        Text("${optionLetter(i)}. $opt", fontSize = 14.sp)
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = answer, onValueChange = { if (result == null && !subjective) answer = it },
                                    label = { Text("填写答案") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (result != null) {
                        SectionCard {
                            Column {
                                Text(
                                    if (result == true) "✅ 答对了" else "❌ 答错了",
                                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (result == true) GreenPrimary else RedError
                                )
                                Spacer(Modifier.height(4.dp))
                                Text("正确答案：${bank.answer}", fontSize = 14.sp, color = TextPrimary)
                                Spacer(Modifier.height(4.dp))
                                Text("解析：${bank.explanation}", fontSize = 13.sp, color = TextSecondary)
                                if (result == false) {
                                    Text("已回写到错题本，建议复习对应知识点。", fontSize = 12.sp, color = AmberWarn)
                                }
                            }
                        }
                    }

                    if (subjective) {
                        SectionCard {
                            Column {
                                Text("主观题：请家长判断作答是否正确", fontSize = 14.sp, color = TextSecondary)
                                Spacer(Modifier.height(4.dp))
                                Text("参考答案：${bank.answer}", fontSize = 13.sp)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { judge(bank, item, true) }, colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("判为正确") }
                                    OutlinedButton(onClick = { judge(bank, item, false) }) { Text("判为错误") }
                                }
                            }
                        }
                    }
                }

                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (result == null && !subjective) {
                        Button(
                            onClick = {
                                if (bank.type.isObjective()) {
                                    val user = if (chosenOption.isNotBlank()) chosenOption else answer
                                    val correct = normalize(user) == normalize(bank.answer)
                                    judge(bank, item, correct)
                                } else {
                                    subjective = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                        ) { Text("提交答案", fontSize = 16.sp) }
                    } else if (result != null) {
                        Button(
                            onClick = {
                                index++
                                answer = ""; chosenOption = ""; result = null; subjective = false
                                if (index >= total) finished = true
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                        ) { Text(if (index + 1 >= total) "查看结果" else "下一题", fontSize = 16.sp) }
                    }
                }
            }
        }
    }
}

private fun parseOptions(json: String): List<String> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { arr.optString(it) }
}.getOrDefault(emptyList())

private fun optionLetter(i: Int): String = ('A' + i).toString()

private fun normalize(s: String): String =
    s.trim().uppercase().replace(" ", "").replace("　", "")
