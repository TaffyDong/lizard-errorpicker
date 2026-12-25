package com.lizard.errorpicker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation test (requires device/emulator): verify bundled OCR models exist in assets
 * and that the engine reports availability without crashing.
 */
@RunWith(AndroidJUnit4::class)
class OcrAssetsInstrumentedTest {

    @Test
    fun bundledModelsPresent() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val list = ctx.assets.list("ocr_models")?.toList() ?: emptyList()
        val required = listOf(
            "det.onnx", "rec_cjk.onnx", "mathcls.onnx", "math_enc.onnx",
            "math_dec_init.onnx", "math_dec_step.onnx", "meta.json", "math_meta.json", "models.sha256"
        )
        for (f in required) assertTrue("缺少内置模型资源: $f", f in list)
    }

    @Test
    fun engineInitDoesNotCrash() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = com.lizard.errorpicker.domain.ocr.LocalOcrEngine(ctx)
        // 不强制断言 true（取决于设备 ABI/内存），只要求不抛异常
        engine.isAvailable()
    }
}
