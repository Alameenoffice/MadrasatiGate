package com.madrasati.gate.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.madrasati.gate.biometric.FaceRecognitionEngine
import com.madrasati.gate.data.GateCloudRepository
import com.madrasati.gate.data.GateConfig
import com.madrasati.gate.data.GatePerson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

val EmeraldDark = Color(0xFF064E3B)
val EmeraldMain = Color(0xFF047857)
val GoldAccent = Color(0xFFF59E0B)
val BgDark = Color(0xFF0B141A)

@Composable
fun SetupSchoolScreen(
    initialConfig: GateConfig,
    repo: GateCloudRepository,
    onConfigured: (GateConfig, List<GatePerson>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var schoolId by remember { mutableStateOf(initialConfig.schoolId) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var adminPin by remember { mutableStateOf(initialConfig.adminPin.ifBlank { "1234" }) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(EmeraldDark, BgDark))).padding(24.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF112028))) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.VerifiedUser, null, tint = GoldAccent, modifier = Modifier.size(50.dp))
                Text("ربط بوابة مدرستي", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("سجّل دخول الإدارة مرة واحدة لربط التابلت بسحابة المدرسة وسحب الطلاب والكادر", fontSize = 12.sp, color = Color(0xFF94A3B8), textAlign = TextAlign.Center)
                OutlinedTextField(value = schoolId, onValueChange = { schoolId = it; errorMsg = "" }, label = { Text("كود المدرسة (schoolId)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = username, onValueChange = { username = it; errorMsg = "" }, label = { Text("اسم مستخدم المدير") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = password, onValueChange = { password = it; errorMsg = "" }, label = { Text("كلمة المرور") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = adminPin, onValueChange = { adminPin = it }, label = { Text("رمز PIN لحماية إعدادات البوابة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (errorMsg.isNotEmpty()) Text(errorMsg, color = Color(0xFFF87171), fontSize = 12.sp)
                Button(
                    onClick = {
                        scope.launch {
                            loading = true; errorMsg = ""
                            val res = repo.rosterService.verifyAdminAndFetchSchool(schoolId, username, password)
                            loading = false
                            res.onSuccess { (name, list) ->
                                val resolvedId = repo.store.loadConfig().schoolId.ifBlank { schoolId.trim() }
                                val cfg = initialConfig.copy(schoolId = resolvedId, schoolName = name, adminPin = adminPin.trim().ifBlank { "1234" })
                                repo.store.saveConfig(cfg)
                                onConfigured(cfg, list)
                            }.onFailure { errorMsg = it.message ?: "فشل التحقق" }
                        }
                    },
                    enabled = !loading, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White)
                    else Text("تفعيل البوابة ومزامنة المدرسة", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun FaceCameraAnalyzer(isFrontCamera: Boolean, forEnrollment: Boolean = false, onResult: (com.madrasati.gate.biometric.FaceAnalysisResult) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = context as LifecycleOwner
    val scope = rememberCoroutineScope()
    val latestCb by rememberUpdatedState(onResult)
    val latestEnroll by rememberUpdatedState(forEnrollment)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { FaceRecognitionEngine.init(context) }
    }
    androidx.compose.runtime.key(isFrontCamera) {
        val executor = remember { Executors.newSingleThreadExecutor() }
        val busy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
        var lastFrame by remember { mutableLongStateOf(0L) }
        DisposableEffect(Unit) {
            onDispose {
                runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
                executor.shutdown()
            }
        }
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
            val previewView = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                val wanted = if (isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val hasWanted = runCatching { provider.hasCamera(wanted) }.getOrDefault(true)
                val sel = if (hasWanted) wanted else if (isFrontCamera) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val actualFront = if (hasWanted) isFrontCamera else !isFrontCamera
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { proxy ->
                    val now = System.currentTimeMillis()
                    if (now - lastFrame < 140L || !busy.compareAndSet(false, true)) { proxy.close(); return@setAnalyzer }
                    lastFrame = now
                    val raw = runCatching { proxy.toBitmap() }.getOrNull()
                    val rot = proxy.imageInfo.rotationDegrees
                    proxy.close()
                    if (raw == null) { busy.set(false); return@setAnalyzer }
                    scope.launch(Dispatchers.Default) {
                        try {
                            FaceRecognitionEngine.init(ctx)
                            val aligned = FaceRecognitionEngine.rotateAndMirrorBitmap(raw, rot, actualFront)
                            raw.recycle()
                            val res = FaceRecognitionEngine.analyzeFrame(aligned, latestEnroll)
                            aligned.recycle()
                            withContext(Dispatchers.Main) { latestCb(res) }
                        } finally { busy.set(false) }
                    }
                }
                runCatching { provider.unbindAll(); provider.bindToLifecycle(lifecycleOwner, sel, preview, analysis) }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        })
    }
}
