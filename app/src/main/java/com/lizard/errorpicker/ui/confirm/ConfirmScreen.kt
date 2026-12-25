package com.lizard.errorpicker.ui.confirm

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.ui.common.ConfidenceTag
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.common.PrimaryActionButton
import com.lizard.errorpicker.ui.theme.AmberWarnBg
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmScreen(
    vm: ConfirmViewModel,
    childId: String,
    draftId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onOpenQuestions: () -> Unit,
    onLassoHintConsumed: () -> Unit,
    recropQuestionId: String? = null
) {
    val context = LocalContext.current
    val prefs = (context.applicationContext as App).prefs

    LaunchedEffect(recropQuestionId ?: draftId) {
        if (recropQuestionId != null) vm.loadForRecrop(recropQuestionId, childId)
        else if (draftId != null) vm.load(draftId, childId)
    }

    var showEdit by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var showLassoHint by remember { mutableStateOf(!prefs.lassoHintShown) }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        // 顶部标题栏
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (vm.lassoMode) vm.exitLasso() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = androidx.compose.ui.graphics.Color.White)
            }
            Text(
                if (vm.lassoMode) "套索模式" else "确认错题",
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.rotateClockwise() }) {
                Icon(
                    Icons.Filled.RotateRight,
                    contentDescription = "顺时针旋转 90°",
                    tint = androidx.compose.ui.graphics.Color.White
                )
            }
            Text(
                "共 ${vm.drafts.size} 题",
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 12.dp)
            )
        }

        if (vm.lassoMode) {
            LassoTopBar(lassoType = vm.lassoType, onTypeChange = { vm.chooseLassoType(it) })
        }

        if (!vm.lassoMode && vm.qualityProblems.isNotEmpty()) {
            Box(
                Modifier.fillMaxWidth().background(AmberWarnBg).padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("拍摄提示：" + vm.qualityProblems.joinToString("；"), fontSize = 12.sp, color = com.lizard.errorpicker.ui.theme.AmberWarn)
            }
        }

        // 已识别题目 tab
        if (!vm.lassoMode && vm.drafts.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                vm.drafts.forEachIndexed { i, d ->
                    FilterChip(
                        selected = d.id == vm.selectedId,
                        onClick = { vm.select(d.id) },
                        label = { Text("第${i + 1}题" + if (d.lowConfidence) " ⚠" else "") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                    )
                }
            }
        }

        // 画布
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp)) {
            LassoCanvas(
                bitmap = vm.originalBitmap,
                drafts = vm.drafts,
                selectedId = vm.selectedId,
                lassoMode = vm.lassoMode,
                lassoType = vm.lassoType,
                currentPoints = vm.currentPoints,
                pendingPolygon = vm.pendingPolygon,
                onAddPoint = { vm.addPoint(it) },
                onFinishFreehand = { vm.finishFreehand() },
                onFinishShape = { s, e -> vm.finishShape(s, e) },
                onSelect = { vm.select(it) },
                onMoveCrop = { id, rect -> vm.updateCrop(id, rect) },
                modifier = Modifier.fillMaxSize()
            )
            if (vm.drafts.isEmpty() && !vm.lassoMode) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x66000000)), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth(0.9f).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("没识别出来？", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(vm.message.ifBlank { "可用套索自己圈，或手动录入" }, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.retry() }) { Text("重试") }
                            Button(onClick = {
                                prefs.lassoHintShown = true; showLassoHint = false
                                vm.chooseLassoType(LassoType.FREEHAND); vm.enterLasso()
                            }) { Text("套索圈选") }
                            OutlinedButton(onClick = { showManual = true }) { Text("手动录入") }
                        }
                    }
                }
            }
        }

        // 当前题目摘要 + 低置信度提示
        if (!vm.lassoMode) {
            val sel = vm.selected()
            if (sel != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("题号：${sel.numberText.ifBlank { "?" }}", fontSize = 13.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    ConfidenceTag(low = sel.lowConfidence)
                    Spacer(Modifier.weight(1f))
                    Text(if (sel.lassoPolygons.isNotEmpty()) "已套索裁剪" else "自动裁剪", fontSize = 12.sp, color = TextSecondary)
                }
            }

            // 套索提示（首次）
            if (showLassoHint) {
                Row(
                    Modifier.fillMaxWidth().background(AmberWarnBg).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("识别不准？用「套索」自己圈", fontSize = 12.sp, color = com.lizard.errorpicker.ui.theme.AmberWarn, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showLassoHint = false; prefs.lassoHintShown = true }) { Text("知道了", fontSize = 12.sp) }
                }
            }
        }

        // 底部工具条
        if (vm.lassoMode) {
            LassoBottomBar(
                canUndo = vm.canUndo,
                canRedo = vm.canRedo,
                onUndo = { vm.undo() },
                onRedo = { vm.redo() },
                onClear = { vm.clearPoints() },
                onFinish = { vm.exitLasso() }
            )
        } else {
            Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color.White)) {
                ConfirmToolbar(
                    onAdjust = { Toast.makeText(context, "拖动绿色裁剪框可调整位置", Toast.LENGTH_SHORT).show() },
                    onLasso = {
                        prefs.lassoHintShown = true; showLassoHint = false; onLassoHintConsumed()
                        vm.enterLasso()
                    },
                    onManualBox = {
                        vm.chooseLassoType(LassoType.RECT); vm.enterLasso()
                    },
                    onSplit = { vm.splitSelected() },
                    onMerge = { vm.mergeSelectedWithPrev() },
                    onEditText = { if (vm.selected() != null) showEdit = true },
                    lassoHint = showLassoHint
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("重拍/返回") }
                    Button(
                        onClick = {
                            vm.save { count ->
                                if (count > 0) {
                                    Toast.makeText(context, "已保存 $count 道错题", Toast.LENGTH_SHORT).show()
                                    onSaved()
                                } else {
                                    Toast.makeText(context, "请先添加或识别题目", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = vm.drafts.isNotEmpty() && !vm.saving,
                        modifier = Modifier.weight(2f),
                        colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                    ) {
                        Text(if (vm.saving) "保存中…" else "保存全部（${vm.drafts.size}题）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // 套索完成动作弹窗
    val pending = vm.pendingPolygon
    if (pending != null) {
        ModalBottomSheet(onDismissRequest = { vm.cancelPending() }) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text("套索选区已完成", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("选择如何处理这块选区：", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
                Button(
                    onClick = { vm.applyReplace(pending) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                ) { Text("裁剪为错题 / 替换当前裁剪") }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { vm.applyAdd(pending) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                ) { Text("补充为新错题") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.cancelPending() }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // 修正题号/文本
    if (showEdit) {
        val sel = vm.selected()
        if (sel != null) {
            var num by remember(sel.id) { mutableStateOf(sel.numberText) }
            var stem by remember(sel.id) { mutableStateOf(sel.stem) }
            AlertDialog(
                onDismissRequest = { showEdit = false },
                title = { Text("修正题号 / 文本") },
                text = {
                    Column {
                        OutlinedTextField(value = num, onValueChange = { num = it }, label = { Text("题号") }, singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干 / 选项") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.updateNumber(sel.id, num); vm.updateStem(sel.id, stem); showEdit = false
                    }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = { showEdit = false }) { Text("取消") } }
            )
        }
    }

    // 手动录入
    if (showManual) {
        var num by remember { mutableStateOf("") }
        var stem by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManual = false },
            title = { Text("手动录入错题") },
            text = {
                Column {
                    OutlinedTextField(value = num, onValueChange = { num = it }, label = { Text("题号，如 1") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干 / 选项") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (stem.isNotBlank()) { vm.addManualDraft(num, stem); showManual = false }
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showManual = false }) { Text("取消") } }
        )
    }
}
