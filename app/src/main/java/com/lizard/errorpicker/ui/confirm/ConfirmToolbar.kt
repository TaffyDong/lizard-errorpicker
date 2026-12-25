package com.lizard.errorpicker.ui.confirm

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.ui.theme.GreenPrimary

/** 确认页常规工具栏：调整裁剪 / 套索 / 手动框选 / 拆分 / 合并 / 修正文本 */
@Composable
fun ConfirmToolbar(
    onAdjust: () -> Unit,
    onLasso: () -> Unit,
    onManualBox: () -> Unit,
    onSplit: () -> Unit,
    onMerge: () -> Unit,
    onEditText: () -> Unit,
    onStemBox: () -> Unit,
    onGroup: () -> Unit,
    modifier: Modifier = Modifier,
    lassoHint: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ToolChip("调整裁剪", Icons.Filled.Crop, onAdjust)
        // 套索入口（验收重点），首次进入轻量提示
        ToolChip(if (lassoHint) "套索 ✨" else "套索", Icons.Filled.Brush, onLasso, primary = true)
        ToolChip("手动框选", Icons.Filled.CropFree, onManualBox)
        ToolChip("拆分多题", Icons.Filled.CallSplit, onSplit)
        ToolChip("合并", Icons.Filled.Merge, onMerge)
        ToolChip("修正题号/文本", Icons.Filled.Edit, onEditText)
        ToolChip("框选题干", Icons.Filled.TextFields, onStemBox)
        ToolChip("集合", Icons.Filled.Group, onGroup)
    }
}

@Composable
private fun ToolChip(text: String, icon: ImageVector, onClick: () -> Unit, primary: Boolean = false) {
    AssistChip(
        onClick = onClick,
        label = { Text(text, fontSize = 13.sp) },
        leadingIcon = {
            Icon(icon, contentDescription = text, modifier = Modifier.size(18.dp))
        },
        shape = RoundedCornerShape(10.dp),
        colors = if (primary) AssistChipDefaults.assistChipColors(
            containerColor = com.lizard.errorpicker.ui.theme.GreenLight,
            labelColor = GreenPrimary,
            leadingIconContentColor = GreenPrimary
        ) else AssistChipDefaults.assistChipColors()
    )
}

/** 套索顶部：隐藏其他工具，仅显示模式选择 */
@Composable
fun LassoTopBar(
    lassoType: LassoType,
    onTypeChange: (LassoType) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "套索：",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 10.dp)
        )
        FilterChip(
            selected = lassoType == LassoType.FREEHAND,
            onClick = { onTypeChange(LassoType.FREEHAND) },
            label = { Text("自由绘制") },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = com.lizard.errorpicker.ui.theme.GreenLight)
        )
        FilterChip(
            selected = lassoType == LassoType.RECT,
            onClick = { onTypeChange(LassoType.RECT) },
            label = { Text("矩形") },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = com.lizard.errorpicker.ui.theme.GreenLight)
        )
        FilterChip(
            selected = lassoType == LassoType.ELLIPSE,
            onClick = { onTypeChange(LassoType.ELLIPSE) },
            label = { Text("椭圆") },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = com.lizard.errorpicker.ui.theme.GreenLight)
        )
    }
}

/** 套索底部：撤销 / 重做 / 清除 / 完成 */
@Composable
fun LassoBottomBar(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClear: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LassoActionButton("撤销", Icons.Filled.Undo, canUndo, onUndo, Modifier.weight(1f))
        LassoActionButton("重做", Icons.Filled.Redo, canRedo, onRedo, Modifier.weight(1f))
        LassoActionButton("清除", Icons.Filled.Delete, true, onClear, Modifier.weight(1f))
        Button(
            onClick = onFinish,
            modifier = Modifier.weight(1.2f),
            colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
        ) {
            Icon(Icons.Filled.Check, contentDescription = "完成", modifier = Modifier.size(18.dp))
            Text(" 完成", fontSize = 14.sp)
        }
    }
}

@Composable
private fun LassoActionButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = com.lizard.errorpicker.ui.theme.GreenLight,
            contentColor = GreenPrimary
        )
    ) {
        Icon(icon, contentDescription = text, modifier = Modifier.size(18.dp))
        Text(" $text", fontSize = 13.sp)
    }
}
