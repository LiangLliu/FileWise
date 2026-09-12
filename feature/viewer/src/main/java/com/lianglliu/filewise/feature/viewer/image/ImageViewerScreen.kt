package com.lianglliu.filewise.feature.viewer.image

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f

/**
 * 图片查看器（最小可用版）：双指缩放 + 拖拽平移 + 双击复位。
 * 解码由 [BitmapLoader] 完成（T3 防护 + 降采样），此处只负责呈现。
 */
@Composable
fun ImageViewerScreen(
    uiState: ImageViewerUiState,
    onBack: () -> Unit
) {
    when (uiState) {
        is ImageViewerUiState.Loading -> {
            Box(Modifier.fillMaxSize().background(Color.Black))
        }
        // Error 态由宿主 ViewerUriHost 统一渲染（含操作出路）
        is ImageViewerUiState.Error -> Unit
        is ImageViewerUiState.Ready -> {
            var scale by remember { mutableFloatStateOf(MIN_SCALE) }
            var offset by remember { mutableStateOf(Offset.Zero) }

            val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
                scale = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                offset = if (scale > MIN_SCALE) offset + panChange else Offset.Zero
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(uiState.bitmap) {
                        detectTapGestures(onDoubleTap = {
                            scale = MIN_SCALE
                            offset = Offset.Zero
                        })
                    }
                    .transformable(transformState)
            ) {
                Image(
                    painter = BitmapPainter(uiState.bitmap.asImageBitmap()),
                    contentDescription = uiState.title.bidiIsolate(),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            // 顶部半透明信息栏：返回 + 文件名（黑底图片上保持可读）
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text(
                        text = uiState.title.bidiIsolate(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            }
        }
    }
}
