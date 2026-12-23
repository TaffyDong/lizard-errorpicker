package com.lizard.errorpicker.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary

private data class Step(val emoji: String, val title: String, val desc: String)

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    val steps = listOf(
        Step("👶", "第 1 步：创建孩子档案", "为每个孩子建立独立档案，切换后数据互不干扰。"),
        Step("✏️", "第 2 步：题号前画红圈再拍照", "在错题题号前或题号上画红圈，App 会以红圈定位整道题。"),
        Step("✅", "第 3 步：确认后保存", "自动裁剪整道错题，确认无误后保存进错题本。")
    )
    Column(
        Modifier.fillMaxSize().background(SoftBg).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.indices.forEach { i ->
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .size(if (i == step) 28.dp else 10.dp)
                        .background(if (i == step) GreenPrimary else GreenLight, CircleShape)
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(steps[step].emoji, fontSize = 80.sp)
        Spacer(Modifier.height(20.dp))
        Text(steps[step].title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(steps[step].desc, fontSize = 15.sp, color = TextSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Button(
            onClick = { if (step < steps.size - 1) step++ else onDone() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
        ) { Text(if (step < steps.size - 1) "下一步" else "开始使用", fontSize = 17.sp) }
        TextButton(onClick = onDone) { Text("跳过引导") }
    }
}
