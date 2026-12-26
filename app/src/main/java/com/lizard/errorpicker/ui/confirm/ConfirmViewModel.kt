package com.lizard.errorpicker.ui.confirm

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.LassoAction
import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.data.model.QuestionImage
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.BitmapCropper
import com.lizard.errorpicker.domain.crop.LassoProcessor
import com.lizard.errorpicker.domain.crop.RotationTransform
import com.lizard.errorpicker.domain.group.StemGroupMerge
import com.lizard.errorpicker.domain.imaging.ImageOrientation
import com.lizard.errorpicker.domain.layout.LayoutAnalyzer
import com.lizard.errorpicker.domain.ocr.OcrEngineFactory
import com.lizard.errorpicker.domain.pipeline.RecognitionPipeline
import com.lizard.errorpicker.work.DraftBundle
import com.lizard.errorpicker.work.DraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 套索用途：裁剪错题 / 框选题干 */
enum class LassoPurpose { CROP, STEM }

/** 框选题干的应用方式：追加 / 替换 */
enum class StemApplyMode { APPEND, REPLACE }

/** 多页图片（一页 = 一张位图） */
data class PageImage(
    val id: String,
    val bitmap: Bitmap,
    val sourcePath: String?,
    val isOriginal: Boolean = false,
    val isRotated: Boolean = false
)

/** 框选题干记录（按页 + 归一化 bounds） */
data class StemSelection(
    val id: String,
    val pageId: String,
    val bounds: NormRect,
    val ocrText: String = ""
)

/** 可编辑的待确认题目 */
data class EditableDraft(
    val id: String,
    val numberText: String,
    val stem: String,
    val crop: NormRect,
    val confidence: Float,
    val lowConfidence: Boolean,
    val redCircles: List<RedCircleCandidate>,
    val lassoPolygons: List<LassoPolygon> = emptyList(),
    val pageId: String = "",
    val groupId: String? = null,
    val stemSelections: List<StemSelection> = emptyList()
)

/** 确认页状态与业务：多页图片、草稿、套索/框选题干、题组集合、保存入库 */
class ConfirmViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as App).repository
    private val prefs = (app as App).prefs
    private val pipeline = RecognitionPipeline(app)

    var bundle by mutableStateOf<DraftBundle?>(null); private set
    var childId by mutableStateOf(""); private set
    var subject by mutableStateOf("数学")
    var drafts by mutableStateOf<List<EditableDraft>>(emptyList()); private set
    var pages by mutableStateOf<List<PageImage>>(emptyList()); private set
    var currentPageId by mutableStateOf<String?>(null); private set
    var message by mutableStateOf(""); private set
    var qualityProblems by mutableStateOf<List<String>>(emptyList()); private set
    var selectedId by mutableStateOf<String?>(null); private set
    var saving by mutableStateOf(false); private set
    var savedCount by mutableStateOf<Int?>(null); private set
    var replacingQuestionId by mutableStateOf<String?>(null); private set

    /** 重裁时保留的旧题干图片路径 */
    private var oldStemImages: List<String> = emptyList()

    // 套索状态
    var lassoMode by mutableStateOf(false); private set
    var lassoType by mutableStateOf(LassoType.FREEHAND); private set
    var lassoPurpose by mutableStateOf(LassoPurpose.CROP); private set
    var currentPoints by mutableStateOf<List<NormPoint>>(emptyList()); private set
    var pendingPolygon by mutableStateOf<LassoPolygon?>(null); private set

    private val undoStack = mutableListOf<List<EditableDraft>>()
    private val redoStack = mutableListOf<List<EditableDraft>>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    val currentBitmap: Bitmap? get() = pages.firstOrNull { it.id == currentPageId }?.bitmap

    fun selected(): EditableDraft? = drafts.firstOrNull { it.id == selectedId }

    fun draftsOnCurrentPage(): List<EditableDraft> = drafts.filter { it.pageId == currentPageId }

    // ---------------- 加载 ----------------
    fun load(draftId: String, childIdIn: String) {
        childId = childIdIn
        val b = DraftStore.load(getApplication(), draftId)
        if (b == null) {
            message = "草稿不存在或已失效，请重新拍照"
            return
        }
        bundle = b
        subject = b.subject.ifBlank { "数学" }
        message = b.message
        qualityProblems = b.qualityProblems
        oldStemImages = emptyList()
        replacingQuestionId = null
        val bmp = runCatching {
            BitmapFactory.decodeFile(b.imagePath)?.let { ImageOrientation.applyExifOrientation(it, b.imagePath) }
        }.getOrNull()
        val pid = UUID.randomUUID().toString()
        pages = if (bmp != null) listOf(PageImage(pid, bmp, b.imagePath, isOriginal = true)) else emptyList()
        currentPageId = if (bmp != null) pid else null
        drafts = b.drafts.map {
            EditableDraft(
                id = UUID.randomUUID().toString(),
                numberText = it.numberText,
                stem = it.stem,
                crop = it.crop,
                confidence = it.confidence,
                lowConfidence = it.lowConfidence,
                redCircles = it.redCircles,
                pageId = pid
            )
        }
        selectedId = drafts.firstOrNull()?.id
        resetHistory()
    }

    /** 错题详情页 -> 再次套索重裁：加载既有题目与原图（保留既有题干图片） */
    fun loadForRecrop(questionId: String, childIdIn: String) {
        childId = childIdIn
        viewModelScope.launch {
            val q = repo.question(questionId)
            val img = repo.imageOf(questionId)
            if (q == null) { message = "错题不存在"; return@launch }
            replacingQuestionId = questionId
            subject = q.subject
            message = "可用套索重新圈选裁剪，或调整后保存"
            bundle = null
            oldStemImages = StemGroupMerge.decodeStemImages(q.stemImagesJson)
            val p = img?.originalImagePath ?: ""
            val bmp = runCatching {
                BitmapFactory.decodeFile(p)?.let { ImageOrientation.applyExifOrientation(it, p) }
            }.getOrNull()
            val pid = UUID.randomUUID().toString()
            pages = if (bmp != null) listOf(PageImage(pid, bmp, p, isOriginal = true)) else emptyList()
            currentPageId = if (bmp != null) pid else null
            val rect = if (img != null) NormRect(img.boundaryLeft, img.boundaryTop, img.boundaryRight, img.boundaryBottom)
            else NormRect(0.04f, 0.04f, 0.96f, 0.96f)
            drafts = listOf(
                EditableDraft(
                    id = UUID.randomUUID().toString(),
                    numberText = q.number,
                    stem = q.stem,
                    crop = rect,
                    confidence = q.confidence,
                    lowConfidence = false,
                    redCircles = emptyList(),
                    lassoPolygons = img?.lassoPolygons ?: emptyList(),
                    pageId = pid,
                    groupId = q.groupId.ifBlank { null }
                )
            )
            selectedId = drafts.first().id
            resetHistory()
        }
    }

    // ---------------- 撤销 / 重做 ----------------
    fun resetHistory() { undoStack.clear(); redoStack.clear(); updateFlags() }

    private fun snapshot() {
        undoStack.add(drafts.map { it.copy() })
        redoStack.clear(); updateFlags()
    }

    private fun updateFlags() {
        canUndo = undoStack.isNotEmpty() || currentPoints.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun undo() {
        if (currentPoints.isNotEmpty()) { currentPoints = currentPoints.dropLast(1); updateFlags(); return }
        if (undoStack.isNotEmpty()) {
            redoStack.add(drafts.toList())
            drafts = undoStack.removeAt(undoStack.lastIndex)
            if (selectedId == null || drafts.none { it.id == selectedId }) selectedId = drafts.firstOrNull()?.id
            updateFlags()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(drafts.toList())
            drafts = redoStack.removeAt(redoStack.lastIndex)
            if (selectedId == null || drafts.none { it.id == selectedId }) selectedId = drafts.firstOrNull()?.id
            updateFlags()
        }
    }

    // ---------------- 页面 ----------------
    fun switchPage(pageId: String) { if (pages.any { it.id == pageId }) currentPageId = pageId }

    fun addPages(uris: List<Uri>, onAdded: (List<String>) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val newPages = mutableListOf<PageImage>()
            var fail = 0
            for (u in uris) {
                val bmp = withContext(Dispatchers.IO) { decodeUriSampled(u) }
                if (bmp != null) newPages.add(PageImage(UUID.randomUUID().toString(), bmp, null, isOriginal = false))
                else fail++
            }
            if (newPages.isNotEmpty()) {
                pages = pages + newPages
                currentPageId = newPages.first().id
                message = "已添加 ${newPages.size} 张图片" + if (fail > 0) "（$fail 张解码失败）" else ""
                onAdded(newPages.map { it.id })
            } else {
                message = "图片解码失败，请重试"
            }
        }
    }

    fun removePage(pageId: String) {
        if (pages.size <= 1) { message = "至少保留一页，不能删除"; return }
        snapshot()
        pages = pages.filterNot { it.id == pageId }
        drafts = drafts.filterNot { it.pageId == pageId }
        if (selectedId == null || drafts.none { it.id == selectedId }) selectedId = draftsOnCurrentPage().firstOrNull()?.id ?: drafts.firstOrNull()?.id
        if (currentPageId == pageId) currentPageId = pages.firstOrNull()?.id
        message = "已删除该页及其上的题目"
    }

    // ---------------- 套索 / 框选 ----------------
    fun enterLasso(purpose: LassoPurpose = LassoPurpose.CROP) {
        lassoMode = true; lassoPurpose = purpose; currentPoints = emptyList(); pendingPolygon = null; updateFlags()
    }

    fun exitLasso() {
        lassoMode = false; lassoPurpose = LassoPurpose.CROP; currentPoints = emptyList(); pendingPolygon = null; updateFlags()
    }

    fun chooseLassoType(type: LassoType) { lassoType = type }

    fun addPoint(p: NormPoint) { if (!lassoMode) return; currentPoints = currentPoints + p; updateFlags() }

    fun replacePoints(points: List<NormPoint>) { currentPoints = points; updateFlags() }

    fun clearPoints() { currentPoints = emptyList(); updateFlags() }

    fun finishFreehand() {
        if (currentPoints.size >= 3) pendingPolygon = LassoProcessor.createPolygon(LassoType.FREEHAND, LassoProcessor.freehandPolygon(currentPoints))
    }

    fun finishShape(start: NormPoint, end: NormPoint) {
        val points = if (lassoType == LassoType.ELLIPSE) LassoProcessor.ellipsePolygon(start, end) else LassoProcessor.rectPolygon(start, end)
        pendingPolygon = LassoProcessor.createPolygon(lassoType, points)
    }

    fun cancelPending() { pendingPolygon = null; currentPoints = emptyList(); updateFlags() }

    /** 替换当前裁剪（CROP 用途） */
    fun applyReplace(poly: LassoPolygon) {
        val id = selectedId ?: return
        snapshot()
        drafts = drafts.map {
            if (it.id == id) it.copy(crop = poly.bounds, lowConfidence = false, lassoPolygons = it.lassoPolygons + poly.copy(action = LassoAction.REPLACE)) else it
        }
        message = "已用套索替换裁剪"
        pendingPolygon = null; lassoMode = false; lassoPurpose = LassoPurpose.CROP; currentPoints = emptyList(); updateFlags()
    }

    /** 补充为新错题（CROP 用途）：先加入列表并执行 OCR 自动填题干/题号 */
    fun applyAdd(poly: LassoPolygon) {
        snapshot()
        val page = pages.firstOrNull { it.id == currentPageId }
        val newId = UUID.randomUUID().toString()
        val newDraft = EditableDraft(
            id = newId, numberText = "?", stem = "", crop = poly.bounds,
            confidence = 1f, lowConfidence = false, redCircles = emptyList(),
            lassoPolygons = listOf(poly.copy(action = LassoAction.ADD)), pageId = currentPageId ?: ""
        )
        drafts = drafts + newDraft; selectedId = newId
        message = "正在识别…"
        pendingPolygon = null; lassoMode = false; lassoPurpose = LassoPurpose.CROP; currentPoints = emptyList(); updateFlags()
        if (page == null) { message = "已补充新错题，未识别出文字，可手动修正"; return }
        viewModelScope.launch {
            val cropped = runCatching { BitmapCropper.cropPolygon(page.bitmap, poly.points, poly.bounds) }.getOrElse {
                runCatching { BitmapCropper.cropRect(page.bitmap, poly.bounds) }.getOrNull()
            }
            var text = ""
            var number: String? = null
            if (cropped != null) {
                val layout = withContext(Dispatchers.Default) { OcrEngineFactory.local(getApplication()).recognize(cropped) }
                val sorted = layout.lines.sortedBy { it.top }
                text = sorted.joinToString("\n") { it.text.trim() }.trim()
                number = sorted.firstOrNull()?.let { LayoutAnalyzer.extractNumber(it.text.trim()) }
            }
            drafts = drafts.map {
                if (it.id == newId) it.copy(
                    stem = text,
                    numberText = number?.takeIf { n -> n.isNotBlank() } ?: it.numberText,
                    lowConfidence = text.isBlank()
                ) else it
            }
            message = if (text.isBlank()) "已补充新错题，未识别出文字，可手动修正" else "已补充新错题并识别文字"
        }
    }

    /** 框选题干：裁剪区域 -> OCR -> 追加/替换到当前 draft 题干，并保留框选图片 */
    fun applyStemSelection(mode: StemApplyMode) {
        val poly = pendingPolygon ?: return
        val page = pages.firstOrNull { it.id == currentPageId } ?: return
        val targetId = selectedId
        val bounds = poly.bounds
        pendingPolygon = null; lassoMode = false; lassoPurpose = LassoPurpose.CROP; currentPoints = emptyList(); updateFlags()
        viewModelScope.launch {
            val cropped = runCatching { BitmapCropper.cropRect(page.bitmap, bounds) }.getOrNull()
            var text = ""
            if (cropped != null) {
                val layout = withContext(Dispatchers.Default) { OcrEngineFactory.local(getApplication()).recognize(cropped) }
                text = layout.lines.sortedBy { it.top }.joinToString("\n") { it.text.trim() }.trim()
            }
            val sel = StemSelection(UUID.randomUUID().toString(), page.id, bounds, text)
            snapshot()
            if (targetId != null) {
                drafts = drafts.map { d ->
                    if (d.id == targetId) {
                        val newStem = when (mode) {
                            StemApplyMode.APPEND -> if (d.stem.isBlank()) text else listOf(d.stem.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
                            StemApplyMode.REPLACE -> text
                        }
                        d.copy(stem = newStem, lowConfidence = false, stemSelections = d.stemSelections + sel)
                    } else d
                }
                syncGroupStem(targetId)
                message = if (text.isBlank()) "未识别出文字，已保留框选图片，可手动修正题干" else "已框选题干"
            } else {
                val nd = EditableDraft(
                    id = UUID.randomUUID().toString(), numberText = "?", stem = text, crop = bounds,
                    confidence = 1f, lowConfidence = false, redCircles = emptyList(),
                    pageId = page.id, stemSelections = listOf(sel)
                )
                drafts = drafts + nd; selectedId = nd.id
                message = if (text.isBlank()) "未识别出文字，已保留框选图片，可手动修正题干" else "已框选题干"
            }
        }
    }

    // ---------------- 题组 ----------------
    private fun syncGroupStem(id: String) {
        val d = drafts.firstOrNull { it.id == id } ?: return
        val gid = d.groupId ?: return
        val stem = d.stem
        drafts = drafts.map { if (it.groupId == gid) it.copy(stem = stem) else it }
    }

    fun groupDrafts(ids: List<String>) {
        val uniq = ids.distinct()
        if (uniq.size < 2) { message = "至少选择 2 题才能集合"; return }
        snapshot()
        val gid = UUID.randomUUID().toString()
        val chosen = drafts.filter { it.id in uniq }
        val mergedStem = StemGroupMerge.mergeStems(chosen.map { it.stem })
        val mergedSel = chosen.flatMap { it.stemSelections }.distinctBy {
            it.pageId + "|" + it.bounds.left + "," + it.bounds.top + "," + it.bounds.right + "," + it.bounds.bottom
        }
        drafts = drafts.map { if (it.id in uniq) it.copy(groupId = gid, stem = mergedStem, stemSelections = mergedSel) else it }
        message = "已集合 ${uniq.size} 题共享题干"
    }

    fun ungroup(groupId: String?) {
        if (groupId.isNullOrBlank()) return
        snapshot()
        drafts = drafts.map { if (it.groupId == groupId) it.copy(groupId = null) else it }
        message = "已解散集合"
    }

    fun groupSiblings(groupId: String?): List<EditableDraft> =
        if (groupId.isNullOrBlank()) emptyList() else drafts.filter { it.groupId == groupId }

    // ---------------- 编辑 ----------------
    fun select(id: String) {
        selectedId = id
        val d = drafts.firstOrNull { it.id == id }
        if (d != null && d.pageId.isNotBlank() && d.pageId != currentPageId) currentPageId = d.pageId
    }

    fun updateNumber(id: String, v: String) {
        snapshot(); drafts = drafts.map { if (it.id == id) it.copy(numberText = v) else it }
    }

    fun updateStem(id: String, v: String) {
        snapshot()
        val d = drafts.firstOrNull { it.id == id }
        val gid = d?.groupId
        drafts = drafts.map {
            if (it.id == id || (!gid.isNullOrBlank() && it.groupId == gid)) it.copy(stem = v) else it
        }
    }

    fun updateCrop(id: String, rect: NormRect) {
        drafts = drafts.map { if (it.id == id) it.copy(crop = rect) else it }
    }

    /** 顺时针旋转 90°：只旋转当前页，并同步该页草稿与该页 stemSelections。 */
    fun rotateClockwise() {
        val page = pages.firstOrNull { it.id == currentPageId } ?: return
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(page.bitmap, 0, 0, page.bitmap.width, page.bitmap.height, matrix, true)
        pages = pages.map { if (it.id == page.id) it.copy(bitmap = rotated, isRotated = true) else it }
        drafts = drafts.map { d ->
            if (d.pageId == page.id) d.copy(
                crop = RotationTransform.rotateRect90CW(d.crop),
                redCircles = d.redCircles.map { RotationTransform.rotateCircle90CW(it) },
                lassoPolygons = d.lassoPolygons.map { RotationTransform.rotatePolygon90CW(it) },
                stemSelections = d.stemSelections.map { if (it.pageId == page.id) it.copy(bounds = RotationTransform.rotateRect90CW(it.bounds)) else it }
            ) else d
        }
        if (currentPoints.isNotEmpty()) currentPoints = currentPoints.map { RotationTransform.rotatePoint90CW(it) }
        pendingPolygon = pendingPolygon?.let { RotationTransform.rotatePolygon90CW(it) }
        resetHistory()
        message = "已顺时针旋转 90°"
    }

    fun deleteDraft(id: String) {
        snapshot()
        val remaining = drafts.filterNot { it.id == id }
        val groups = remaining.filter { !it.groupId.isNullOrBlank() }.groupBy { it.groupId }
        drafts = remaining.map { d ->
            val gid = d.groupId
            if (!gid.isNullOrBlank() && groups[gid]?.size == 1) d.copy(groupId = null) else d
        }
        if (selectedId == id) selectedId = draftsOnCurrentPage().firstOrNull()?.id ?: drafts.firstOrNull()?.id
    }

    fun splitSelected() {
        val d = selected() ?: return
        snapshot()
        val mid = (d.crop.top + d.crop.bottom) / 2f
        val topHalf = d.copy(id = UUID.randomUUID().toString(), crop = NormRect(d.crop.left, d.crop.top, d.crop.right, mid), groupId = null)
        val bottomHalf = d.copy(id = UUID.randomUUID().toString(), crop = NormRect(d.crop.left, mid, d.crop.right, d.crop.bottom), groupId = null)
        val idx = drafts.indexOfFirst { it.id == d.id }
        val mutable = drafts.toMutableList(); mutable.removeAt(idx); mutable.add(idx, bottomHalf); mutable.add(idx, topHalf)
        drafts = mutable; selectedId = topHalf.id
        message = "已拆分为两题，可分别调整裁剪"; updateFlags()
    }

    fun mergeSelectedWithPrev() {
        val d = selected() ?: return
        val idx = drafts.indexOfFirst { it.id == d.id }
        if (idx <= 0) { message = "没有可合并的上一题"; return }
        snapshot()
        val prev = drafts[idx - 1]
        val union = NormRect(minOf(prev.crop.left, d.crop.left), minOf(prev.crop.top, d.crop.top), maxOf(prev.crop.right, d.crop.right), maxOf(prev.crop.bottom, d.crop.bottom))
        val merged = prev.copy(crop = union, stem = (prev.stem + "\n" + d.stem).trim(), lassoPolygons = prev.lassoPolygons + d.lassoPolygons, groupId = null)
        val mutable = drafts.toMutableList(); mutable[idx - 1] = merged; mutable.removeAt(idx)
        drafts = mutable; selectedId = merged.id; message = "已合并到上一题"; updateFlags()
    }

    fun addManualDraft(number: String, stem: String, stemSelections: List<StemSelection> = emptyList(), pageId: String? = null) {
        snapshot()
        val pid = pageId ?: currentPageId ?: pages.firstOrNull()?.id ?: ""
        val d = EditableDraft(
            id = UUID.randomUUID().toString(), numberText = number.ifBlank { "?" }, stem = stem,
            crop = NormRect(0.02f, 0.02f, 0.98f, 0.98f), confidence = 1f, lowConfidence = false,
            redCircles = emptyList(), pageId = pid, stemSelections = stemSelections
        )
        drafts = drafts + d; selectedId = d.id
        if (pid.isNotBlank() && pid != currentPageId) currentPageId = pid
    }

    fun retry() {
        val page = pages.firstOrNull { it.id == currentPageId } ?: return
        viewModelScope.launch {
            message = "重新识别中…"
            val r = withContext(Dispatchers.Default) { pipeline.process(page.bitmap) }
            message = r.message
            qualityProblems = r.quality.problems()
            snapshot()
            val newDrafts = r.drafts.map {
                EditableDraft(UUID.randomUUID().toString(), it.numberText, it.stem, it.crop, it.confidence, it.lowConfidence, it.redCircles, pageId = page.id)
            }
            drafts = drafts.filterNot { it.pageId == page.id } + newDrafts
            selectedId = newDrafts.firstOrNull()?.id
            resetHistory()
        }
    }

    // ---------------- 保存 ----------------
    fun save(onDone: (Int) -> Unit) {
        if (drafts.isEmpty()) { savedCount = -1; onDone(0); return }
        saving = true
        viewModelScope.launch {
            // 再次套索重裁：更新既有题目
            if (replacingQuestionId != null) {
                val d = drafts.firstOrNull()
                val page = d?.let { pages.firstOrNull { p -> p.id == it.pageId } }
                if (d != null && page != null) {
                    val qid = replacingQuestionId!!
                    val cropped = runCatching {
                        if (d.lassoPolygons.isNotEmpty()) BitmapCropper.cropPolygon(page.bitmap, d.lassoPolygons.last().points, d.crop)
                        else BitmapCropper.cropRect(page.bitmap, d.crop)
                    }.getOrElse { BitmapCropper.cropRect(page.bitmap, d.crop) }
                    val croppedPath = withContext(Dispatchers.IO) { repo.images.saveCropped(childId, qid, cropped) }
                    val oldImg = repo.imageOf(qid)
                    val oldQ = repo.question(qid)
                    val now = System.currentTimeMillis()
                    val originalPath = if (page.isOriginal && !page.isRotated && page.sourcePath != null) page.sourcePath
                    else withContext(Dispatchers.IO) { repo.images.saveOriginal(childId, qid, page.bitmap) }
                    val newStemPaths = saveStemImages(d, qid, oldStemImages.size)
                    val stemImages = (oldStemImages + newStemPaths).distinct()
                    if (oldQ != null) {
                        repo.saveQuestion(
                            oldQ.copy(
                                number = d.numberText, stem = d.stem, confidence = d.confidence,
                                lowConfidence = d.lowConfidence, groupId = d.groupId ?: oldQ.groupId,
                                stemImagesJson = StemGroupMerge.encodeStemImages(stemImages), updatedAt = now
                            ),
                            QuestionImage(
                                imageId = oldImg?.imageId ?: UUID.randomUUID().toString(), questionId = qid, childId = childId,
                                originalImagePath = originalPath, croppedImagePath = croppedPath,
                                redCircleJson = encodeCircles(d.redCircles), questionNumberText = d.numberText,
                                boundaryLeft = d.crop.left, boundaryTop = d.crop.top, boundaryRight = d.crop.right, boundaryBottom = d.crop.bottom,
                                confidence = d.confidence, lassoPolygons = d.lassoPolygons, createdAt = oldImg?.createdAt ?: now
                            )
                        )
                        saving = false; savedCount = 1
                        withContext(Dispatchers.Main) { onDone(1) }
                        return@launch
                    }
                }
            }
            var count = 0
            for (d in drafts) {
                val page = pages.firstOrNull { it.id == d.pageId } ?: pages.firstOrNull() ?: continue
                val qid = UUID.randomUUID().toString()
                val cropped = runCatching {
                    if (d.lassoPolygons.isNotEmpty()) BitmapCropper.cropPolygon(page.bitmap, d.lassoPolygons.last().points, d.crop)
                    else BitmapCropper.cropRect(page.bitmap, d.crop)
                }.getOrElse { BitmapCropper.cropRect(page.bitmap, d.crop) }
                val croppedPath = withContext(Dispatchers.IO) { repo.images.saveCropped(childId, qid, cropped) }
                val originalPath = if (page.isOriginal && !page.isRotated && page.sourcePath != null) page.sourcePath
                else withContext(Dispatchers.IO) { repo.images.saveOriginal(childId, qid, page.bitmap) }
                val stemPaths = saveStemImages(d, qid, 0)
                val now = System.currentTimeMillis()
                val q = Question(
                    questionId = qid, childId = childId, subject = subject, number = d.numberText, stem = d.stem,
                    source = "拍照识题", masteryStatus = com.lizard.errorpicker.data.model.MasteryStatus.PENDING_REVIEW,
                    createdAt = now, updatedAt = now, confidence = d.confidence, lowConfidence = d.lowConfidence,
                    groupId = d.groupId ?: "", stemImagesJson = StemGroupMerge.encodeStemImages(stemPaths)
                )
                val img = QuestionImage(
                    imageId = UUID.randomUUID().toString(), questionId = qid, childId = childId,
                    originalImagePath = originalPath, croppedImagePath = croppedPath,
                    redCircleJson = encodeCircles(d.redCircles), questionNumberText = d.numberText,
                    boundaryLeft = d.crop.left, boundaryTop = d.crop.top, boundaryRight = d.crop.right, boundaryBottom = d.crop.bottom,
                    confidence = d.confidence, lassoPolygons = d.lassoPolygons, createdAt = now
                )
                repo.saveQuestion(q, img)
                count++
            }
            bundle?.let { DraftStore.delete(getApplication(), it.draftId) }
            saving = false
            savedCount = count
            withContext(Dispatchers.Main) { onDone(count) }
        }
    }

    /** 保存该 draft 的框选题干图片（按 selection 的顺序），返回路径（从 startIndex 编号）。 */
    private suspend fun saveStemImages(d: EditableDraft, qid: String, startIndex: Int): List<String> {
        val paths = mutableListOf<String>()
        var idx = startIndex
        for (sel in d.stemSelections) {
            val p = pages.firstOrNull { it.id == sel.pageId } ?: continue
            val bmp = runCatching { BitmapCropper.cropRect(p.bitmap, sel.bounds) }.getOrNull() ?: continue
            val path = withContext(Dispatchers.IO) { repo.images.saveStemImage(childId, qid, idx, bmp) }
            paths.add(path); idx++
        }
        return paths
    }

    private fun encodeCircles(circles: List<RedCircleCandidate>): String {
        val arr = JSONArray()
        circles.forEach { c ->
            arr.put(
                JSONObject()
                    .put("cx", c.centerX.toDouble()).put("cy", c.centerY.toDouble())
                    .put("rx", c.radiusX.toDouble()).put("ry", c.radiusY.toDouble())
                    .put("conf", c.confidence.toDouble())
                    .put("cross", c.isCross)
            )
        }
        return arr.toString()
    }

    /** 从相册 Uri 采样解码（最长边<=2000）并应用 EXIF 方向。 */
    private fun decodeUriSampled(uri: Uri): Bitmap? = runCatching {
        val cr = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@runCatching null
        val rot = runCatching {
            cr.openInputStream(uri)?.use { input ->
                ImageOrientation.exifOrientationToRotation(
                    ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                )
            } ?: 0
        }.getOrDefault(0)
        if (rot == 0) bmp else runCatching {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }.getOrDefault(bmp)
    }.getOrNull()
}
