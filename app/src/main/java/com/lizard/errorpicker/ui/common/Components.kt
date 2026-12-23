package com.lizard.errorpicker.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.ui.theme.AmberWarn
import com.lizard.errorpicker.ui.theme.AmberWarnBg
import com.lizard.errorpicker.ui.theme.DividerColor
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary

/** 主按钮：高度 >= 48dp，唯一醒目 */
@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
    ) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 低置信度橙色提示 */
@Composable
fun ConfidenceTag(low: Boolean, modifier: Modifier = Modifier) {
    if (low) {
        Box(
            modifier = modifier
                .background(AmberWarnBg, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text("请确认", color = AmberWarn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 空态：文案 + 下一步按钮 */
@Composable
fun EmptyState(
    title: String,
    hint: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🦎", fontSize = 48.sp)
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(hint, fontSize = 14.sp, color = TextSecondary, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(12.dp)) { Text(actionText) }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(Modifier.padding(14.dp)) { content() }
    }
}

/** 顶部孩子切换器 */
@Composable
fun ChildSwitcher(
    child: ChildProfile?,
    onSwitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onSwitch() }
            .background(GreenLight, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(child?.avatarEmoji ?: "🦎", fontSize = 22.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(child?.name ?: "未选择孩子", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(child?.grade ?: "", fontSize = 12.sp, color = TextSecondary)
        }
        Text("切换", fontSize = 13.sp, color = GreenPrimary, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Filled.ExpandMore, contentDescription = "切换孩子", tint = GreenPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildSwitchSheet(
    children: List<ChildProfile>,
    currentId: String?,
    onSelect: (ChildProfile) -> Unit,
    onDismiss: () -> Unit,
    onManage: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(20.dp)) {
            Text("选择孩子", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            children.forEach { c ->
                val selected = c.childId == currentId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(c) }
                        .background(if (selected) GreenLight else Color.Transparent, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).background(Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Text(c.avatarEmoji, fontSize = 24.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(c.grade, fontSize = 13.sp, color = TextSecondary)
                    }
                    if (selected) Text("当前", color = GreenPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onManage, modifier = Modifier.fillMaxWidth()) {
                Text("管理孩子档案 / 账号设置")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DividerColor))
}
