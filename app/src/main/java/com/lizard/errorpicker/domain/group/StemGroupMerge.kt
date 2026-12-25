package com.lizard.errorpicker.domain.group

import org.json.JSONArray

/**
 * 题组（共享题干）纯逻辑，便于单元测试：
 *  - mergeStems：把多份题干去重合并（以最长一份为基底，追加其它不重复的段落/行）
 *  - encodeStemImages / decodeStemImages：题干图片路径数组与 JSON 互转
 */
object StemGroupMerge {

    /** 去重合并多份题干；空行过滤；以最长一份为基底追加其它不重复行/段。 */
    fun mergeStems(stems: List<String>): String {
        val cleaned = stems.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        val base = cleaned.maxByOrNull { it.length } ?: ""
        val mergedLines = LinkedHashSet<String>()
        base.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { mergedLines.add(it) }
        for (s in cleaned) {
            if (s == base) continue
            s.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                if (mergedLines.none { it == line || it.contains(line) }) mergedLines.add(line)
            }
        }
        return mergedLines.joinToString("\n")
    }

    fun encodeStemImages(paths: List<String>): String {
        val arr = JSONArray()
        paths.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStemImages(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i, "").takeIf { it.isNotBlank() } }
        }.getOrDefault(emptyList())
    }
}
