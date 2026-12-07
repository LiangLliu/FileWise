package com.lianglliu.filewise.feature.viewer.image

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import kotlin.math.ceil

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f

/**
 * 图片查看器：双指缩放 + 边界受限拖拽平移 + 双击复位 + 透明棋盘底纹。
 * 单一根容器 `Box` 封装图像与顶部浮层，兼容任意父布局。
 */
@Composable
fun ImageViewerScreen(
    uiState: ImageViewerUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (uiState) {
        is ImageViewerUiState.Loading -> {
            Box(modifier.fillMaxSize().background(Color.Black))
        }
        // Error 态由宿主 ViewerUriHost 统一渲染（含操作出路）
        is ImageViewerUiState.Error -> Unit
        is ImageViewerUiState.Ready -> {
            var scale by remember(uiState.bitmap) { mutableFloatStateOf(MIN_SCALE) }
            var offset by remember(uiState.bitmap) { mutableStateOf(Offset.Zero) }
            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            val painter = remember(uiState.bitmap) { BitmapPainter(uiState.bitmap.asImageBitmap()) }

            val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
                val newScale = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                scale = newScale
                if (newScale <= MIN_SCALE) {
                    offset = Offset.Zero
                } else {
                    val maxX = (containerSize.width * (newScale - 1f)) / 2f
                    val maxY = (containerSize.height * (newScale - 1f)) / 2f
                    val next = offset + panChange
                    offset = Offset(
                        x = next.x.coerceIn(-maxX, maxX),
                        y = next.y.coerceIn(-maxY, maxY)
                    )
                }
            }

            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color(0xFF14161A))
                    .onSizeChanged { containerSize = it }
            ) {
                // 棋盘格透明背景（让带透明通道的深色 PNG 清晰可见）
                CheckerboardBackground(Modifier.fillMaxSize())

                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(uiState.bitmap) {
                            detectTapGestures(onDoubleTap = {
                                scale = MIN_SCALE
                                offset = Offset.Zero
                            })
                        }
                        .transformable(transformState)
                ) {
                    Image(
                        painter = painter,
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

                // 顶部半透明信息栏：返回 + 文件名（深色半透明底保证任何主题下高对比度）
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .statusBarsPadding()
                        .align(Alignment.TopCenter)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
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
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
    val lightTile = Color(0xFF23262D)
    val darkTile = Color(0xFF191B20)
    Canvas(modifier = modifier) {
        val tilePx = 12.dp.toPx()
        val cols = ceil(size.width / tilePx).toInt()
        val rows = ceil(size.height / tilePx).toInt()
        drawRect(color = darkTile)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 0) {
                    drawRect(
                        color = lightTile,
                        topLeft = Offset(c * tilePx, r * tilePx),
                        size = Size(tilePx, tilePx)
                    )
                }
            }
        }
    }
}
