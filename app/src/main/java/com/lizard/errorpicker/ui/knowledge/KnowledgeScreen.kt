package com.lizard.errorpicker.ui.knowledge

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.ExplanationFavorite
import com.lizard.errorpicker.data.model.KnowledgeCard
import com.lizard.errorpicker.domain.explanation.ExplanationManager
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.EmptyState
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary

@Composable
fun KnowledgeScreen(
    appVm: AppViewModel,
    onOpenCard: (String) -> Unit,
    onOpenProfile: () -> Unit
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as App).repository
    val child by appVm.currentChild.collectAsStateWithLifecycle()

    val cards by produceState(emptyList<KnowledgeCard>(), Unit) {
        repo.observeCards().collect { value = it }
    }
    val favorites by produceState(emptyList<ExplanationFavorite>(), child?.childId) {
        val cid = child?.childId ?: return@produceState
        repo.observeFavorites(cid).collect { value = it }
    }
    val favIds = favorites.map { it.cardId }.toSet()

    var query by remember { mutableStateOf("") }
    var subjectFilter by remember { mutableStateOf("全部") }
    var favOnly by remember { mutableStateOf(false) }

    val subjects = listOf("全部") + cards.map { it.subject }.distinct().sorted()
    var filtered = ExplanationManager.search(cards, query, if (subjectFilter == "全部") "" else subjectFilter)
    if (favOnly) filtered = filtered.filter { it.cardId in favIds }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("知识点讲解", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("预置 / 导入讲解卡", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp)
            }
            IconButton(onClick = onOpenProfile) { Icon(Icons.Filled.Settings, "设置", tint = androidx.compose.ui.graphics.Color.White) }
        }

        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("搜索知识点 / 关键词") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                subjects.forEach { s ->
                    FilterChip(
                        selected = subjectFilter == s, onClick = { subjectFilter = s }, label = { Text(s, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                    )
                }
                FilterChip(
                    selected = favOnly, onClick = { favOnly = !favOnly },
                    label = { Text("只看收藏", fontSize = 12.sp) },
                    leadingIcon = { Icon(if (favOnly) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, modifier = Modifier.padding(0.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                title = "暂无讲解卡",
                hint = "可手动添加或导入讲解卡（assets/knowledge_cards）",
                actionText = null
            )
        } else {
            LazyColumn(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.cardId }) { c ->
                    Card(
                        Modifier.fillMaxWidth().clickable { onOpenCard(c.cardId) },
                        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                Text("${c.subject} · ${c.knowledgePoint}", fontSize = 12.sp, color = TextSecondary)
                                if (c.readAt != null) Text("已读", fontSize = 11.sp, color = GreenPrimary)
                            }
                            if (c.cardId in favIds) Icon(Icons.Filled.Favorite, "已收藏", tint = GreenPrimary)
                        }
                    }
                }
            }
        }
    }
}
