package com.bolbuddy.ui.add

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bolbuddy.R
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ocr.BitmapLoader
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.theme.BolBuddyColors

private enum class CameraProblem { NOT_STARTED, NO_PHOTO }

/** Takes one photo of a page. It stays on the phone. */
@Composable
fun CameraScreen(onTaken: (Uri) -> Unit, onBack: () -> Unit, ttsEngine: TtsEngine? = null) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAllowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var problem by remember { mutableStateOf<CameraProblem?>(null) }
    var isTaking by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed = it }
    LaunchedEffect(Unit) { if (!isAllowed) permission.launch(Manifest.permission.CAMERA) }

    val help = stringResource(
        when (problem) {
            CameraProblem.NOT_STARTED -> R.string.camera_not_started
            CameraProblem.NO_PHOTO -> R.string.camera_no_photo
            null -> R.string.camera_help
        },
    )
    val title = stringResource(R.string.add_camera)
    StatusBarIcons(isLight = true)
    Column(Modifier.fillMaxSize().background(BolBuddyColors.NeutralInk).navigationBarsPadding()) {
        PageHeader(title = title, subtitle = if (isAllowed) help else null, pageText = "$title. $help", reader = rememberPageReader(ttsEngine), onBack = onBack)
        if (!isAllowed) {
            Box(Modifier.padding(16.dp)) {
                NoticeCard(stringResource(R.string.camera_needed_title), stringResource(R.string.camera_needed_text)) {
                    GoldButton(stringResource(R.string.camera_allow), { permission.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), R.drawable.ic_camera)
                    PlainButton(
                        text = stringResource(R.string.camera_settings),
                        onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            return@Column
        }

        val previewView = remember { PreviewView(context) }
        // Small print needs a sharp picture more than a quick one.
        val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
        val executor = remember { ContextCompat.getMainExecutor(context) }
        DisposableEffect(lifecycleOwner) {
            var provider: ProcessCameraProvider? = null
            val opening = ProcessCameraProvider.getInstance(context)
            opening.addListener(
                {
                    runCatching {
                        val preview = Preview.Builder().build().apply { surfaceProvider = previewView.surfaceProvider }
                        provider = opening.get().apply {
                            unbindAll()
                            bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                        }
                    }.onFailure { problem = CameraProblem.NOT_STARTED }
                },
                executor,
            )
            onDispose { runCatching { provider?.unbindAll() } }
        }
        AndroidView(factory = { previewView }, modifier = Modifier.weight(1f).fillMaxWidth())
        val take = stringResource(R.string.camera_take)
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(18.dp).size(80.dp).clip(CircleShape)
                .background(if (isTaking) BolBuddyColors.GoldEdge else BolBuddyColors.StarGold)
                .border(5.dp, Color.White, CircleShape)
                .clickable(enabled = !isTaking, role = Role.Button) {
                    isTaking = true
                    problem = null
                    val file = BitmapLoader.createCaptureOutputFile(context)
                    capture.takePicture(
                        ImageCapture.OutputFileOptions.Builder(file).build(),
                        executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                isTaking = false
                                onTaken(Uri.fromFile(file))
                            }

                            override fun onError(exception: ImageCaptureException) {
                                isTaking = false
                                problem = CameraProblem.NO_PHOTO
                            }
                        },
                    )
                }
                .semantics { contentDescription = take }
                .testTag("camera_take"),
        )
    }
}
