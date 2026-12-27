package com.lizard.errorpicker.domain.ocr.text

/** 混合文本分段：普通文本 / 行内公式($...$) / 块级公式($$...$$) */
sealed interface LatexSegment {
    data class Text(val value: String) : LatexSegment
    data class Math(val latex: String, val display: Boolean) : LatexSegment
}

object LatexSegmenter {
    fun split(text: String): List<LatexSegment> {
        val out = ArrayList<LatexSegment>()
        val sb = StringBuilder()
        fun flush() { if (sb.isNotEmpty()) { out.add(LatexSegment.Text(sb.toString())); sb.clear() } }
        var i = 0
        while (i < text.length) {
            if (i + 1 < text.length && text[i] == '$' && text[i + 1] == '$') {
                val end = text.indexOf("$$", i + 2)
                if (end < 0) { sb.append(text.substring(i)); i = text.length; break }
                flush(); out.add(LatexSegment.Math(text.substring(i + 2, end), display = true)); i = end + 2
            } else if (text[i] == '$') {
                val end = text.indexOf('$', i + 1)
                if (end < 0) { sb.append(text.substring(i)); i = text.length; break }
                flush(); out.add(LatexSegment.Math(text.substring(i + 1, end), display = false)); i = end + 1
            } else {
                sb.append(text[i]); i++
            }
        }
        flush()
        return out
    }
}
