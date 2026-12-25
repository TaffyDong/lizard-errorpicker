// Ported from radianceskills-dev/ocr (Apache-2.0), JSON parsing adapted to org.json.
// See app/src/main/assets/ocr_models/NOTICE.txt
package com.lizard.errorpicker.domain.ocr.onnx

import org.json.JSONObject
import java.text.Normalizer

/**
 * Token vocabulary for the Indra line recognizer.
 * Class 0 is CTC blank. Class i + 1 is chars[i].
 */
class Vocab(val chars: List<String>) {
    val index: Map<String, Int> = chars.withIndex().associate { (i, c) -> c to (i + 1) }
    val hasCommands: Boolean = chars.any { it.length > 1 }
    val isJamo: Boolean = "\u1100" in index

    fun decode(ids: List<Int>): String {
        val toks = ids.mapNotNull { id -> if (id > 0 && id <= chars.size) chars[id - 1] else null }
        if (isJamo) return Normalizer.normalize(toks.joinToString(""), Normalizer.Form.NFC)
        if (!hasCommands) return toks.joinToString("")
        val sb = StringBuilder()
        for (k in toks.indices) {
            val t = toks[k]
            sb.append(t)
            val nxt = if (k + 1 < toks.size) toks[k + 1] else ""
            if (t.length > 2 && t[0] == '\\' && t.substring(1).all { it.isLetter() } &&
                nxt.isNotEmpty() && nxt[0].isLetter()
            ) {
                sb.append(' ')
            }
        }
        return sb.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): Vocab {
            val obj = JSONObject(jsonStr)
            val blank = obj.optInt("blank", 0)
            require(blank == 0) { "Only blank=0 vocabularies are supported" }
            val arr = obj.getJSONArray("chars")
            val chars = (0 until arr.length()).map { arr.getString(it) }
            return Vocab(chars)
        }
    }
}
