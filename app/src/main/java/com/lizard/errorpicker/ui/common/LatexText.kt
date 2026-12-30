package com.lizard.errorpicker.ui.common

import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin

/**
 * 离线 LaTeX 渲染文本：Markwon + JLaTeXMath（不依赖网络 CDN）。
 * 普通文本原样显示；$...$ / $$...$$ 由 Markwon LaTeX 插件渲染；失败自动回退原始文本。
 */
@Composable
fun LatexText(
    text: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 14f,
    color: Color = Color(0xFF1B2B1E)
) {
    val context = LocalContext.current
    val markwon = remember(context) {
        runCatching { Markwon.builder(context).usePlugin(JLatexMathPlugin.create(fontSizeSp)).build() }.getOrNull()
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextView(ctx).apply {
                textSize = fontSizeSp
                setTextColor(color.toArgb())
                setTextIsSelectable(true)
            }
        },
        update = { tv ->
            if (markwon != null) {
                runCatching { markwon.setMarkdown(tv, text) }.onFailure { tv.text = text }
            } else {
                tv.text = text
            }
        }
    )
}
