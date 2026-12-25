package com.lizard.errorpicker.ui.camera

import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.lizard.errorpicker.data.model.Subjects
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.common.PrimaryActionButton
import com.lizard.errorpicker.ui.theme.AmberWarn
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import java.io.File

@Composable
fun CameraScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onRecognized: (String) -> Unit
) {
    val vm: CameraViewModel = viewModel()
    val state = vm.state
    val child by appVm.currentChild.collectAsStateWithLifecycle()
    var subject by remember { mutableStateOf("数学") }

    val context = LocalContext.current
    val pendingCapture = remember { mutableStateOf<File?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val f = pendingCapture.value
        if (success && f != null && f.exists() && f.length() > 0L) {
            vm.onCapturedImage(f)
        } else {
            // 取消或相机未写入：清理空占位文件
            f?.let { if (!it.exists() || it.length() == 0L) it.delete() }
        }
        pendingCapture.value = null
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.onUriPicked(uri)
    }
    val pickMultiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        uris.firstOrNull()?.let { vm.onUriPicked(it) }
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(
            Modifier.fillMaxWidth().background(GreenPrimary).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
            Text("拍照识题", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("学科：", fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            Subjects.ALL.forEach { s ->
                FilterChip(
                    selected = subject == s,
                    onClick = { subject = s },
                    label = { Text(s) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight)
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
            if (state.imagePath == null) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color(0xFF20241F), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("在错题题号前画红圈或红叉，再拍照", color = Color.White, fontSize = 15.sp)
                        Text("整张试卷拍全，避免反光和模糊", color = Color(0xFFB0B8AF), fontSize = 12.sp)
                    }
                }
            } else {
                AsyncImage(
                    model = File(state.imagePath!!),
                    contentDescription = "试卷预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color(0xFF20241F))
                )
            }

            if (state.running) {
                Box(Modifier.fillMaxSize().background(Color(0x99000000), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(14.dp))
                        listOf("检测红圈/红叉", "识别题号", "裁剪题目").forEachIndexed { i, label ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (i < state.step) "✅" else if (i == state.step) "⏳" else "⬜", fontSize = 14.sp)
                                Spacer(Modifier.width(6.dp))
                                Text(label, color = Color.White, fontSize = 14.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        state.message?.let {
            Text(it, fontSize = 12.sp, color = AmberWarn, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }

        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (state.imagePath == null) {
                PrimaryActionButton(text = "拍照", onClick = {
                    val dir = File(context.filesDir, "captures").apply { mkdirs() }
                    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
                    pendingCapture.value = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    // ActivityResultContracts.TakePicture 的 createIntent 不含 URI 授权标志，
                    // 这里显式给系统相机授予写权限，保证全分辨率 JPEG 写入该 FileProvider 文件。
                    val probe = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    val camPkg = context.packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName
                    if (camPkg != null) {
                        context.grantUriPermission(
                            camPkg, uri,
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    takePicture.launch(uri)
                })
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" 相册")
                    }
                    OutlinedButton(
                        onClick = { pickMultiple.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("批量导入") }
                }
            } else {
                PrimaryActionButton(
                    text = "开始识别",
                    enabled = !state.running,
                    onClick = {
                        val cid = child?.childId ?: return@PrimaryActionButton
                        vm.recognize(cid, subject) { draftId -> if (draftId != null) onRecognized(draftId) }
                    }
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { vm.reset() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text("重新拍摄 / 选择")
                }
            }
        }
    }
}
