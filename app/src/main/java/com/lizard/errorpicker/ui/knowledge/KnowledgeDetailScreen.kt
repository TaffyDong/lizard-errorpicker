package com.lizard.errorpicker.ui.knowledge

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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.lizard.errorpicker.data.model.ExplanationFavorite
import com.lizard.errorpicker.data.model.KnowledgeCard
import com.lizard.errorpicker.ui.common.SectionCard
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun KnowledgeDetailScreen(
    cardId: String,
    childId: String,
    onBack: () -> Unit,
    onGoPractice: (String) -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val scope = rememberCoroutineScope()

    val card by produceState<KnowledgeCard?>(null, cardId) { value = repo.card(cardId) }
    val fav by produceState<ExplanationFavorite?>(null, cardId, childId) { value = repo.db.favoriteDao().find(childId, cardId) }

    LaunchedEffect(cardId) { repo.markCardRead(cardId) }

    Column(Modifier.fillMaxSize().background(SoftBg).verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
            Text(card?.title ?: "讲解", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }

        card?.let { c ->
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${c.subject} · ${c.knowledgePoint}", fontSize = 13.sp, color = TextSecondary)
                // 讲解顺序：先思路、再步骤、后答案
                SectionCard { Section("思路（概念）", c.concept) }
                SectionCard { Section("步骤", c.steps) }
                SectionCard { Section("技巧口诀", c.tips) }
                SectionCard { Section("易错点", c.pitfalls) }
                SectionCard { Section("典型例题", c.examples) }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isFav = fav != null
                    Button(
                        onClick = {
                            scope.launch {
                                repo.toggleFavorite(childId, cardId)
                                // 重新读取
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                    ) {
                        Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null)
                        Text(if (isFav) " 已收藏" else " 收藏")
                    }
                    OutlinedButton(
                        onClick = { onGoPractice(c.knowledgePoint) },
                        modifier = Modifier.weight(1f)
                    ) { Text("去练习") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, body: String) {
    Column {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = GreenPrimary)
        Spacer(Modifier.height(4.dp))
        Text(body.ifBlank { "（暂无）" }, fontSize = 14.sp, color = TextPrimary)
    }
}
