package com.lizard.errorpicker.ui.confirm

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
import com.lizard.errorpicker.domain.imaging.ImageOrientation
import com.lizard.errorpicker.domain.pipeline.RecognitionPipeline
import com.lizard.errorpicker.work.DraftBundle
import com.lizard.errorpicker.work.DraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 可编辑的待确认题目 */
data class EditableDraft(
    val id: String,
    val numberText: String,
    val stem: String,
    val crop: NormRect,
    val confidence: Float,
    val lowConfidence: Boolean,
    val redCircles: List<RedCircleCandidate>,
    val lassoPolygons: List<LassoPolygon> = emptyList()
)

/** 确认页状态与业务：草稿加载、套索增删改、边界调整、保存入库 */
class ConfirmViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as App).repository
    private val prefs = (app as App).prefs
    private val pipeline = RecognitionPipeline(app)

    var bundle by mutableStateOf<DraftBundle?>(null); private set
    var childId by mutableStateOf(""); private set
    var subject by mutableStateOf("数学")
    var drafts by mutableStateOf<List<EditableDraft>>(emptyList()); private set
    var originalBitmap by mutableStateOf<Bitmap?>(null); private set
    var message by mutableStateOf(""); private set
    var qualityProblems by mutableStateOf<List<String>>(emptyList()); private set
    var selectedId by mutableStateOf<String?>(null); private set
    var saving by mutableStateOf(false); private set
    var savedCount by mutableStateOf<Int?>(null); private set
    var imageRotated by mutableStateOf(false); private set
    var replacingQuestionId by mutableStateOf<String?>(null); private set

    // 套索状态
    var lassoMode by mutableStateOf(false); private set
    var lassoType by mutableStateOf(LassoType.FREEHAND); private set
    var currentPoints by mutableStateOf<List<NormPoint>>(emptyList()); private set
    var pendingPolygon by mutableStateOf<LassoPolygon?>(null); private set

    private val undoStack = mutableListOf<List<EditableDraft>>()
    private val redoStack = mutableListOf<List<EditableDraft>>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    fun selected(): EditableDraft? = drafts.firstOrNull { it.id == selectedId }

    fun load(draftId: String, childIdIn: String) {
        childId = childIdIn
        val b = DraftStore.load(getApplication(), draftId)
        if (b == null) {
            message = "草稿不存在或已失效，请重新拍照"
            return
        }
        bundle = b
        imageRotated = false
        subject = b.subject.ifBlank { "数学" }
        message = b.message
        qualityProblems = b.qualityProblems
        originalBitmap = runCatching {
            BitmapFactory.decodeFile(b.imagePath)?.let { ImageOrientation.applyExifOrientation(it, b.imagePath) }
        }.getOrNull()
        drafts = b.drafts.map {
            EditableDraft(
                id = UUID.randomUUID().toString(),
                numberText = it.numberText,
                stem = it.stem,
                crop = it.crop,
                confidence = it.confidence,
                lowConfidence = it.lowConfidence,
                redCircles = it.redCircles
            )
        }
        selectedId = drafts.firstOrNull()?.id
        resetHistory()
    }

    /** 错题详情页 -> 再次套索重裁：加载既有题目与原图 */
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
            imageRotated = false
            originalBitmap = runCatching {
                val p = img?.originalImagePath ?: ""
                BitmapFactory.decodeFile(p)?.let { ImageOrientation.applyExifOrientation(it, p) }
            }.getOrNull()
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
                    lassoPolygons = img?.lassoPolygons ?: emptyList()
                )
            )
            selectedId = drafts.first().id
            resetHistory()
        }
    }

    fun resetHistory() {
        undoStack.clear(); redoStack.clear(); updateFlags()
    }

    private fun snapshot() {
        undoStack.add(drafts.map { it.copy() })
        redoStack.clear()
        updateFlags()
    }

    private fun updateFlags() {
        canUndo = undoStack.isNotEmpty() || currentPoints.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    // ---------- 撤销 / 重做 ----------
    fun undo() {
        if (currentPoints.isNotEmpty()) {
            currentPoints = currentPoints.dropLast(1); updateFlags(); return
        }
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

    // ---------- 套索 ----------
    fun enterLasso() {
        lassoMode = true
        currentPoints = emptyList()
        pendingPolygon = null
        updateFlags()
    }

    fun exitLasso() {
        lassoMode = false
        currentPoints = emptyList()
        pendingPolygon = null
        updateFlags()
    }

    fun chooseLassoType(type: LassoType) { lassoType = type }

    fun addPoint(p: NormPoint) {
        if (!lassoMode) return
        currentPoints = currentPoints + p
        updateFlags()
    }

    fun replacePoints(points: List<NormPoint>) {
        currentPoints = points
        updateFlags()
    }

    fun clearPoints() {
        currentPoints = emptyList()
        updateFlags()
    }

    /** 自由曲线松手完成 -> 生成待确认多边形 */
    fun finishFreehand() {
        if (currentPoints.size >= 3) {
            pendingPolygon = LassoProcessor.createPolygon(LassoType.FREEHAND, LassoProcessor.freehandPolygon(currentPoints))
        }
    }

    fun finishShape(start: NormPoint, end: NormPoint) {
        val points = if (lassoType == LassoType.ELLIPSE) LassoProcessor.ellipsePolygon(start, end)
        else LassoProcessor.rectPolygon(start, end)
        pendingPolygon = LassoProcessor.createPolygon(lassoType, points)
    }

    fun cancelPending() {
        pendingPolygon = null
        currentPoints = emptyList()
        updateFlags()
    }

    /** 替换当前裁剪 */
    fun applyReplace(poly: LassoPolygon) {
        val id = selectedId ?: return
        snapshot()
        drafts = drafts.map {
            if (it.id == id) it.copy(
                crop = poly.bounds,
                lowConfidence = false,
                lassoPolygons = it.lassoPolygons + poly.copy(action = LassoAction.REPLACE)
            ) else it
        }
        message = "已用套索替换裁剪"
        pendingPolygon = null; lassoMode = false; currentPoints = emptyList(); updateFlags()
    }

    /** 补充为新错题 */
    fun applyAdd(poly: LassoPolygon) {
        snapshot()
        val newDraft = EditableDraft(
            id = UUID.randomUUID().toString(),
            numberText = "?",
            stem = "",
            crop = poly.bounds,
            confidence = 1f,
            lowConfidence = false,
            redCircles = emptyList(),
            lassoPolygons = listOf(poly.copy(action = LassoAction.ADD))
        )
        drafts = drafts + newDraft
        selectedId = newDraft.id
        message = "已用套索补充一道错题"
        pendingPolygon = null; lassoMode = false; currentPoints = emptyList(); updateFlags()
    }

    // ---------- 编辑 ----------
    fun select(id: String) { selectedId = id }

    fun updateNumber(id: String, v: String) {
        snapshot(); drafts = drafts.map { if (it.id == id) it.copy(numberText = v) else it }
    }

    fun updateStem(id: String, v: String) {
        snapshot(); drafts = drafts.map { if (it.id == id) it.copy(stem = v) else it }
    }

    fun updateCrop(id: String, rect: NormRect) {
        drafts = drafts.map { if (it.id == id) it.copy(crop = rect) else it }
    }

    /** 顺时针旋转 90°：旋转位图并同步变换所有归一化坐标（crop / 套索 / 红圈 / 当前套索点）。 */
    fun rotateClockwise() {
        val src = originalBitmap ?: return
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        originalBitmap = rotated
        drafts = drafts.map { d ->
            d.copy(
                crop = RotationTransform.rotateRect90CW(d.crop),
                redCircles = d.redCircles.map { RotationTransform.rotateCircle90CW(it) },
                lassoPolygons = d.lassoPolygons.map { RotationTransform.rotatePolygon90CW(it) }
            )
        }
        if (currentPoints.isNotEmpty()) {
            currentPoints = currentPoints.map { RotationTransform.rotatePoint90CW(it) }
        }
        pendingPolygon = pendingPolygon?.let { RotationTransform.rotatePolygon90CW(it) }
        imageRotated = true
        resetHistory()
        message = "已顺时针旋转 90°"
    }

    fun deleteDraft(id: String) {
        snapshot()
        drafts = drafts.filterNot { it.id == id }
        if (selectedId == id) selectedId = drafts.firstOrNull()?.id
    }

    /** 拆分当前题目为上下两题 */
    fun splitSelected() {
        val d = selected() ?: return
        snapshot()
        val mid = (d.crop.top + d.crop.bottom) / 2f
        val topHalf = d.copy(id = UUID.randomUUID().toString(), crop = NormRect(d.crop.left, d.crop.top, d.crop.right, mid))
        val bottomHalf = d.copy(id = UUID.randomUUID().toString(), crop = NormRect(d.crop.left, mid, d.crop.right, d.crop.bottom))
        val idx = drafts.indexOfFirst { it.id == d.id }
        val mutable = drafts.toMutableList()
        mutable.removeAt(idx)
        mutable.add(idx, bottomHalf)
        mutable.add(idx, topHalf)
        drafts = mutable
        selectedId = topHalf.id
        message = "已拆分为两题，可分别调整裁剪"
        updateFlags()
    }

    /** 合并当前题目到上一题 */
    fun mergeSelectedWithPrev() {
        val d = selected() ?: return
        val idx = drafts.indexOfFirst { it.id == d.id }
        if (idx <= 0) { message = "没有可合并的上一题"; return }
        snapshot()
        val prev = drafts[idx - 1]
        val union = NormRect(
            minOf(prev.crop.left, d.crop.left),
            minOf(prev.crop.top, d.crop.top),
            maxOf(prev.crop.right, d.crop.right),
            maxOf(prev.crop.bottom, d.crop.bottom)
        )
        val merged = prev.copy(
            crop = union,
            stem = (prev.stem + "\n" + d.stem).trim(),
            lassoPolygons = prev.lassoPolygons + d.lassoPolygons
        )
        val mutable = drafts.toMutableList()
        mutable[idx - 1] = merged
        mutable.removeAt(idx)
        drafts = mutable
        selectedId = merged.id
        message = "已合并到上一题"
        updateFlags()
    }

    fun addManualDraft(number: String, stem: String) {
        snapshot()
        val d = EditableDraft(
            id = UUID.randomUUID().toString(),
            numberText = number.ifBlank { "?" },
            stem = stem,
            crop = NormRect(0.04f, 0.04f, 0.96f, 0.96f),
            confidence = 1f,
            lowConfidence = false,
            redCircles = emptyList()
        )
        drafts = drafts + d
        selectedId = d.id
    }

    fun retry() {
        val bmp = originalBitmap ?: return
        viewModelScope.launch {
            message = "重新识别中…"
            val r = withContext(Dispatchers.Default) { pipeline.process(bmp) }
            message = r.message
            qualityProblems = r.quality.problems()
            drafts = r.drafts.map {
                EditableDraft(UUID.randomUUID().toString(), it.numberText, it.stem, it.crop, it.confidence, it.lowConfidence, it.redCircles)
            }
            selectedId = drafts.firstOrNull()?.id
            resetHistory()
        }
    }

    // ---------- 保存 ----------
    fun save(onDone: (Int) -> Unit) {
        val bmp = originalBitmap
        if (bmp == null || drafts.isEmpty()) {
            savedCount = if (drafts.isEmpty()) -1 else null
            onDone(0); return
        }
        saving = true
        viewModelScope.launch {
            // 再次套索重裁：更新既有题目，而非新增
            if (replacingQuestionId != null) {
                val d = drafts.firstOrNull()
                if (d != null) {
                    val qid = replacingQuestionId!!
                    val cropped = runCatching {
                        if (d.lassoPolygons.isNotEmpty()) BitmapCropper.cropPolygon(bmp, d.lassoPolygons.last().points, d.crop)
                        else BitmapCropper.cropRect(bmp, d.crop)
                    }.getOrElse { BitmapCropper.cropRect(bmp, d.crop) }
                    val croppedPath = withContext(Dispatchers.IO) { repo.images.saveCropped(childId, qid, cropped) }
                    val oldImg = repo.imageOf(qid)
                    val oldQ = repo.question(qid)
                    val now = System.currentTimeMillis()
                    val originalPath = if (imageRotated) {
                        withContext(Dispatchers.IO) { repo.images.saveOriginal(childId, qid, bmp) }
                    } else {
                        oldImg?.originalImagePath ?: (bundle?.imagePath ?: "")
                    }
                    if (oldQ != null) {
                        repo.saveQuestion(
                            oldQ.copy(
                                number = d.numberText,
                                stem = d.stem,
                                confidence = d.confidence,
                                lowConfidence = d.lowConfidence,
                                updatedAt = now
                            ),
                            QuestionImage(
                                imageId = oldImg?.imageId ?: UUID.randomUUID().toString(),
                                questionId = qid,
                                childId = childId,
                                originalImagePath = originalPath,
                                croppedImagePath = croppedPath,
                                redCircleJson = encodeCircles(d.redCircles),
                                questionNumberText = d.numberText,
                                boundaryLeft = d.crop.left,
                                boundaryTop = d.crop.top,
                                boundaryRight = d.crop.right,
                                boundaryBottom = d.crop.bottom,
                                confidence = d.confidence,
                                lassoPolygons = d.lassoPolygons,
                                createdAt = oldImg?.createdAt ?: now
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
                val qid = UUID.randomUUID().toString()
                val cropped = runCatching {
                    if (d.lassoPolygons.isNotEmpty())
                        BitmapCropper.cropPolygon(bmp, d.lassoPolygons.last().points, d.crop)
                    else BitmapCropper.cropRect(bmp, d.crop)
                }.getOrElse { BitmapCropper.cropRect(bmp, d.crop) }
                val croppedPath = withContext(Dispatchers.IO) { repo.images.saveCropped(childId, qid, cropped) }
                // 若旋转过，必须以旋转后的位图落盘作为原图，保证详情/再次套索朝向一致
                val originalPath = if (imageRotated) {
                    withContext(Dispatchers.IO) { repo.images.saveOriginal(childId, qid, bmp) }
                } else {
                    bundle?.imagePath ?: withContext(Dispatchers.IO) { repo.images.saveOriginal(childId, qid, bmp) }
                }
                val now = System.currentTimeMillis()
                val q = Question(
                    questionId = qid,
                    childId = childId,
                    subject = subject,
                    number = d.numberText,
                    stem = d.stem,
                    source = "拍照识题",
                    masteryStatus = com.lizard.errorpicker.data.model.MasteryStatus.PENDING_REVIEW,
                    createdAt = now,
                    updatedAt = now,
                    confidence = d.confidence,
                    lowConfidence = d.lowConfidence
                )
                val img = QuestionImage(
                    imageId = UUID.randomUUID().toString(),
                    questionId = qid,
                    childId = childId,
                    originalImagePath = originalPath,
                    croppedImagePath = croppedPath,
                    redCircleJson = encodeCircles(d.redCircles),
                    questionNumberText = d.numberText,
                    boundaryLeft = d.crop.left,
                    boundaryTop = d.crop.top,
                    boundaryRight = d.crop.right,
                    boundaryBottom = d.crop.bottom,
                    confidence = d.confidence,
                    lassoPolygons = d.lassoPolygons,
                    createdAt = now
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
}
