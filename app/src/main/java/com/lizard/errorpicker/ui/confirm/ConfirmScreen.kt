package com.lizard.errorpicker.ui.confirm

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.ui.common.ConfidenceTag
import com.lizard.errorpicker.ui.theme.AmberWarn
import com.lizard.errorpicker.ui.theme.AmberWarnBg
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import java.util.UUID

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
    var showGroup by remember { mutableStateOf(false) }
    var showLassoHint by remember { mutableStateOf(!prefs.lassoHintShown) }
    var manualPageIds by remember { mutableStateOf<List<String>>(emptyList()) }

    val addPagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.isNotEmpty()) vm.addPages(uris)
    }
    val manualAddLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.isNotEmpty()) vm.addPages(uris) { ids -> manualPageIds = manualPageIds + ids }
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        // 顶部标题栏
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (vm.lassoMode) vm.exitLasso() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Text(
                if (vm.lassoMode) (if (vm.lassoPurpose == LassoPurpose.STEM) "框选题干" else "套索模式") else "确认错题",
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.rotateClockwise() }) {
                Icon(Icons.Filled.RotateRight, contentDescription = "顺时针旋转 90°", tint = Color.White)
            }
            Text("共 ${vm.drafts.size} 题", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
        }

        if (vm.lassoMode) {
            LassoTopBar(lassoType = vm.lassoType, onTypeChange = { vm.chooseLassoType(it) })
        }

        if (!vm.lassoMode && vm.qualityProblems.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().background(AmberWarnBg).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("拍摄提示：" + vm.qualityProblems.joinToString("；"), fontSize = 12.sp, color = AmberWarn)
            }
        }

        // 页面切换条
        if (!vm.lassoMode && vm.pages.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                vm.pages.forEachIndexed { i, p ->
                    FilterChip(
                        selected = p.id == vm.currentPageId,
                        onClick = { vm.switchPage(p.id) },
                        label = { Text("第${i + 1}页", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                    )
                }
                AssistChip(
                    onClick = { addPagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    label = { Text("+ 添加图片", fontSize = 12.sp) }
                )
                if (vm.pages.size > 1) {
                    TextButton(onClick = { vm.currentPageId?.let { vm.removePage(it) } }) { Text("删除本页", fontSize = 12.sp) }
                }
            }
        }

        // 草稿 tab
        if (!vm.lassoMode && vm.drafts.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                vm.drafts.forEachIndexed { i, d ->
                    FilterChip(
                        selected = d.id == vm.selectedId,
                        onClick = { vm.select(d.id) },
                        label = {
                            Text("第${i + 1}题" + (if (d.lowConfidence) " ⚠" else "") + (if (!d.groupId.isNullOrBlank()) "·组" else ""))
                        },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                    )
                }
            }
        }

        // 画布（当前页）
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp)) {
            LassoCanvas(
                bitmap = vm.currentBitmap,
                drafts = vm.drafts.filter { it.pageId == vm.currentPageId },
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
                currentPageId = vm.currentPageId,
                modifier = Modifier.fillMaxSize()
            )
            if (vm.drafts.isEmpty() && !vm.lassoMode) {
                Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth(0.9f).background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("没识别出来？", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(vm.message.ifBlank { "可用套索自己圈，或手动录入" }, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.retry() }) { Text("重试") }
                            Button(onClick = {
                                prefs.lassoHintShown = true; showLassoHint = false
                                vm.chooseLassoType(LassoType.FREEHAND); vm.enterLasso(LassoPurpose.CROP)
                            }) { Text("套索圈选") }
                            OutlinedButton(onClick = {
                                manualPageIds = emptyList(); showManual = true
                            }) { Text("手动录入") }
                        }
                    }
                }
            }
        }

        // 当前题目摘要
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
                    if (!sel.groupId.isNullOrBlank()) {
                        Text("题组共享题干（共 ${vm.groupSiblings(sel.groupId).size} 题）", fontSize = 12.sp, color = GreenPrimary)
                    } else {
                        Text(if (sel.stemSelections.isNotEmpty()) "含框选题干" else if (sel.lassoPolygons.isNotEmpty()) "已套索裁剪" else "自动裁剪", fontSize = 12.sp, color = TextSecondary)
                    }
                }
            }

            if (showLassoHint) {
                Row(
                    Modifier.fillMaxWidth().background(AmberWarnBg).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("识别不准？用「套索」自己圈，或用「框选题干」补题干", fontSize = 12.sp, color = AmberWarn, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showLassoHint = false; prefs.lassoHintShown = true }) { Text("知道了", fontSize = 12.sp) }
                }
            }
        }

        // 底部工具条
        if (vm.lassoMode) {
            LassoBottomBar(
                canUndo = vm.canUndo, canRedo = vm.canRedo,
                onUndo = { vm.undo() }, onRedo = { vm.redo() },
                onClear = { vm.clearPoints() }, onFinish = { vm.exitLasso() }
            )
        } else {
            Column(Modifier.fillMaxWidth().background(Color.White)) {
                ConfirmToolbar(
                    onAdjust = { Toast.makeText(context, "拖动绿色裁剪框可调整位置", Toast.LENGTH_SHORT).show() },
                    onLasso = {
                        prefs.lassoHintShown = true; showLassoHint = false; onLassoHintConsumed()
                        vm.enterLasso(LassoPurpose.CROP)
                    },
                    onManualBox = { vm.chooseLassoType(LassoType.RECT); vm.enterLasso(LassoPurpose.CROP) },
                    onSplit = { vm.splitSelected() },
                    onMerge = { vm.mergeSelectedWithPrev() },
                    onEditText = { if (vm.selected() != null) showEdit = true },
                    onStemBox = { vm.chooseLassoType(LassoType.RECT); vm.enterLasso(LassoPurpose.STEM) },
                    onGroup = { showGroup = true },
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

    // 套索/框选完成动作弹窗
    val pending = vm.pendingPolygon
    if (pending != null) {
        ModalBottomSheet(onDismissRequest = { vm.cancelPending() }) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text(if (vm.lassoPurpose == LassoPurpose.STEM) "框选题干" else "套索选区已完成", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("选择如何处理这块选区：", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
                if (vm.lassoPurpose == LassoPurpose.STEM) {
                    Button(onClick = { vm.applyStemSelection(StemApplyMode.APPEND) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("追加到题干") }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.applyStemSelection(StemApplyMode.REPLACE) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("替换题干") }
                } else {
                    Button(onClick = { vm.applyReplace(pending) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("裁剪为错题 / 替换当前裁剪") }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.applyAdd(pending) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("补充为新错题") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { vm.applyStemSelection(StemApplyMode.APPEND) }, modifier = Modifier.fillMaxWidth()) { Text("框为题干（追加）") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.cancelPending() }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // 集合弹窗
    if (showGroup) {
        var checkedIds by remember { mutableStateOf(setOfNotNull(vm.selectedId)) }
        AlertDialog(
            onDismissRequest = { showGroup = false },
            title = { Text("集合为共享题干") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text("勾选 ≥2 道题，合并共用同一题干；保存后仍各自独立。", fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    vm.drafts.forEachIndexed { i, d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checkedIds.contains(d.id),
                                onCheckedChange = { c -> checkedIds = if (c) checkedIds + d.id else checkedIds - d.id }
                            )
                            Text("第${i + 1}题" + (if (!d.groupId.isNullOrBlank()) "（组）" else "") + " · ${d.numberText}", fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = checkedIds.size >= 2, onClick = { vm.groupDrafts(checkedIds.toList()); showGroup = false }) {
                    Text("集合所选(${checkedIds.size})")
                }
            },
            dismissButton = {
                Row {
                    val gid = vm.selected()?.groupId
                    if (!gid.isNullOrBlank()) {
                        TextButton(onClick = { vm.ungroup(gid); showGroup = false }) { Text("解散当前集合") }
                    }
                    TextButton(onClick = { showGroup = false }) { Text("取消") }
                }
            }
        )
    }

    // 修正题号/文本
    if (showEdit) {
        val sel = vm.selected()
        if (sel != null) {
            var num by remember(sel.id) { mutableStateOf(sel.numberText) }
            var stem by remember(sel.id) { mutableStateOf(sel.stem) }
            AlertDialog(
                onDismissRequest = { showEdit = false },
                title = { Text(if (!sel.groupId.isNullOrBlank()) "修正题号 / 文本（将同步题组题干）" else "修正题号 / 文本") },
                text = {
                    Column {
                        OutlinedTextField(value = num, onValueChange = { num = it }, label = { Text("题号") }, singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干 / 选项") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.updateNumber(sel.id, num); vm.updateStem(sel.id, stem); showEdit = false }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = { showEdit = false }) { Text("取消") } }
            )
        }
    }

    // 手动录入（含加图）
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
                    OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干 / 选项（可留空从图片补）") }, minLines = 3)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { manualAddLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text("添加图片（题干可能在其他页）")
                    }
                    if (manualPageIds.isNotEmpty()) {
                        Text("已添加 ${manualPageIds.size} 张图片，将作为题干图片", fontSize = 12.sp, color = GreenPrimary)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val sels = manualPageIds.map { StemSelection(UUID.randomUUID().toString(), it, NormRect(0.02f, 0.02f, 0.98f, 0.98f)) }
                    if (stem.isNotBlank() || sels.isNotEmpty()) {
                        vm.addManualDraft(num, stem, sels, manualPageIds.lastOrNull())
                        showManual = false
                    } else {
                        Toast.makeText(context, "请输入题干或添加图片", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showManual = false }) { Text("取消") } }
        )
    }
}
