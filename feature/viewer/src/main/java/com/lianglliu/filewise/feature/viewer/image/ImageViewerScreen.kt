package com.lianglliu.filewise.feature.viewer.image

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val MIN_SCALE = 1f
private const val DOUBLE_TAP_SCALE = 2.5f
private const val MAX_SCALE = 6f

private enum class ImageBackdrop {
    CHECKERBOARD,
    DARK,
    LIGHT
}

/**
 * 图片查看器：
 * - 单击同步显隐顶部/底部浮层与 Android 系统状态栏/导航栏（退出时自动恢复）；
 * - 双指缩放以手势质心为焦点（1x–6x），双击在 1x ↔ 2.5x 弹簧缩放并自动取消冲突动画；
 * - 精准按 ContentScale.Fit 实际绘制宽高与 90°/270° 旋转适配缩放计算平移边界；
 * - 底部展示原始分辨率、体积与缩放比，支持背景切换（棋盘/纯黑/纯白）、90° 旋转与分享。
 */
@Composable
fun ImageViewerScreen(
    uiState: ImageViewerUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onSystemBarsDarkChange: (Boolean) -> Unit = {},
    onShare: (() -> Unit)? = null
) {
    when (uiState) {
        is ImageViewerUiState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color(0xFF0E1117)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        is ImageViewerUiState.Error -> Unit
        is ImageViewerUiState.Ready -> {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current
            val view = LocalView.current
            val window = remember(context) { context.findActivity()?.window }

            var scale by remember(uiState.bitmap) { mutableFloatStateOf(MIN_SCALE) }
            var offsetX by remember(uiState.bitmap) { mutableFloatStateOf(0f) }
            var offsetY by remember(uiState.bitmap) { mutableFloatStateOf(0f) }
            var animJob by remember(uiState.bitmap) { mutableStateOf<Job?>(null) }

            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            var chromeVisible by rememberSaveable { mutableStateOf(true) }
            var rotationTarget by rememberSaveable { mutableFloatStateOf(0f) }
            var backdropIndex by rememberSaveable { mutableIntStateOf(0) }

            val backdrop = ImageBackdrop.entries[backdropIndex % ImageBackdrop.entries.size]
            val isQuarterTurn = (((rotationTarget.roundToInt() % 180) + 180) % 180) == 90

            val bmpW = uiState.bitmap.width.coerceAtLeast(1).toFloat()
            val bmpH = uiState.bitmap.height.coerceAtLeast(1).toFloat()
            val viewW = containerSize.width.toFloat()
            val viewH = containerSize.height.toFloat()

            val targetRotationFit = remember(viewW, viewH, bmpW, bmpH, isQuarterTurn) {
                if (!isQuarterTurn || viewW <= 0f || viewH <= 0f) {
                    1f
                } else {
                    val fitScale = minOf(viewW / bmpW, viewH / bmpH)
                    val fitW = bmpW * fitScale
                    val fitH = bmpH * fitScale
                    if (fitW > 0f && fitH > 0f) minOf(viewW / fitH, viewH / fitW) else 1f
                }
            }

            val animatedRotation by animateFloatAsState(
                targetValue = rotationTarget,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "ImageRotation"
            )
            val animatedRotationFit by animateFloatAsState(
                targetValue = targetRotationFit,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "ImageRotationFit"
            )
            val painter = remember(uiState.bitmap) { BitmapPainter(uiState.bitmap.asImageBitmap()) }

            fun maxOffsetFor(targetScale: Float, quarterTurn: Boolean = isQuarterTurn): Pair<Float, Float> {
                if (viewW <= 0f || viewH <= 0f) return 0f to 0f
                val fitScale = minOf(viewW / bmpW, viewH / bmpH)
                val fitW = bmpW * fitScale
                val fitH = bmpH * fitScale
                val rotFit = if (quarterTurn && fitW > 0f && fitH > 0f) minOf(viewW / fitH, viewH / fitW) else 1f
                val visualW = (if (quarterTurn) fitH else fitW) * rotFit * targetScale
                val visualH = (if (quarterTurn) fitW else fitH) * rotFit * targetScale
                val maxX = ((visualW - viewW) / 2f).coerceAtLeast(0f)
                val maxY = ((visualH - viewH) / 2f).coerceAtLeast(0f)
                return maxX to maxY
            }

            // 旋转或视口尺寸变化时自动重约束平移偏移，避免画面留白或边界不可达
            LaunchedEffect(rotationTarget, containerSize) {
                val (maxX, maxY) = maxOffsetFor(scale)
                offsetX = offsetX.coerceIn(-maxX, maxX)
                offsetY = offsetY.coerceIn(-maxY, maxY)
            }

            // 同步 Android 系统状态栏/导航栏沉浸显隐，并在离开时强制恢复
            LaunchedEffect(chromeVisible, window) {
                val win = window ?: return@LaunchedEffect
                val controller = WindowCompat.getInsetsController(win, view)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (chromeVisible) {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            DisposableEffect(window) {
                onDispose {
                    val win = window ?: return@onDispose
                    WindowCompat.getInsetsController(win, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
            LaunchedEffect(backdrop, chromeVisible) {
                // 浮层显示时顶栏为深色半透明底，需白色图标；隐藏浮层且为浅色画布时切换深色系统栏图标
                onSystemBarsDarkChange(!(backdrop == ImageBackdrop.LIGHT && !chromeVisible))
            }

            val transformState = rememberTransformableState { centroid, zoomChange, panChange, _ ->
                animJob?.cancel()
                animJob = null
                val oldScale = scale
                val newScale = (oldScale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                if (newScale <= MIN_SCALE) {
                    scale = MIN_SCALE
                    offsetX = 0f
                    offsetY = 0f
                } else {
                    val ratio = newScale / oldScale
                    val centerX = viewW / 2f
                    val centerY = viewH / 2f
                    val focalX = if (centroid != Offset.Unspecified) centroid.x - centerX else 0f
                    val focalY = if (centroid != Offset.Unspecified) centroid.y - centerY else 0f
                    val (maxX, maxY) = maxOffsetFor(newScale)
                    val nextX = offsetX * ratio + focalX * (1f - ratio) + panChange.x
                    val nextY = offsetY * ratio + focalY * (1f - ratio) + panChange.y
                    scale = newScale
                    offsetX = nextX.coerceIn(-maxX, maxX)
                    offsetY = nextY.coerceIn(-maxY, maxY)
                }
            }

            val toggleControlsLabel = stringResource(R.string.action_toggle_controls)

            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(
                        when (backdrop) {
                            ImageBackdrop.CHECKERBOARD -> Color(0xFF14161A)
                            ImageBackdrop.DARK -> Color(0xFF000000)
                            ImageBackdrop.LIGHT -> Color(0xFFF8FAFC)
                        }
                    )
                    .onSizeChanged { containerSize = it }
            ) {
                if (backdrop == ImageBackdrop.CHECKERBOARD) {
                    CheckerboardBackground(Modifier.fillMaxSize())
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .semantics {
                            onClick(label = toggleControlsLabel) {
                                chromeVisible = !chromeVisible
                                true
                            }
                        }
                        .pointerInput(uiState.bitmap, containerSize, isQuarterTurn) {
                            detectTapGestures(
                                onTap = { chromeVisible = !chromeVisible },
                                onDoubleTap = { tapOffset ->
                                    animJob?.cancel()
                                    val startScale = scale
                                    val startX = offsetX
                                    val startY = offsetY
                                    val (targetScale, targetX, targetY) = if (startScale > 1.05f) {
                                        Triple(MIN_SCALE, 0f, 0f)
                                    } else {
                                        val target = DOUBLE_TAP_SCALE
                                        val (maxX, maxY) = maxOffsetFor(target, isQuarterTurn)
                                        val centerX = containerSize.width / 2f
                                        val centerY = containerSize.height / 2f
                                        val focusX = ((centerX - tapOffset.x) * (target - 1f)).coerceIn(-maxX, maxX)
                                        val focusY = ((centerY - tapOffset.y) * (target - 1f)).coerceIn(-maxY, maxY)
                                        Triple(target, focusX, focusY)
                                    }
                                    animJob = scope.launch {
                                        animate(
                                            initialValue = 0f,
                                            targetValue = 1f,
                                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                        ) { progress, _ ->
                                            scale = startScale + (targetScale - startScale) * progress
                                            offsetX = startX + (targetX - startX) * progress
                                            offsetY = startY + (targetY - startY) * progress
                                        }
                                    }
                                }
                            )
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
                                val effectiveScale = scale * animatedRotationFit
                                scaleX = effectiveScale
                                scaleY = effectiveScale
                                translationX = offsetX
                                translationY = offsetY
                                rotationZ = animatedRotation
                            }
                    )
                }

                // 顶部沉浸信息栏
                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .statusBarsPadding()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = Color.White
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = uiState.title.bidiIsolate(),
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 16.dp)
                            )
                        }
                    }
                }

                // 底部沉浸工具栏：原始分辨率 / 大小 / 缩放比 + 背景切换 + 旋转 + 分享
                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    val zoomPercent = (scale * 100f).roundToInt()
                    val sizeLabel = if (uiState.sizeBytes > 0L) formatBytes(uiState.sizeBytes) else "—"
                    val backdropDesc = when (backdrop) {
                        ImageBackdrop.CHECKERBOARD -> stringResource(R.string.image_bg_checker)
                        ImageBackdrop.DARK -> stringResource(R.string.image_bg_dark)
                        ImageBackdrop.LIGHT -> stringResource(R.string.image_bg_light)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.65f))
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.image_meta_format,
                                uiState.originalWidth,
                                uiState.originalHeight,
                                sizeLabel,
                                zoomPercent
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { backdropIndex = (backdropIndex + 1) % ImageBackdrop.entries.size }) {
                                Icon(
                                    imageVector = FwIcons.Palette,
                                    contentDescription = backdropDesc,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = { rotationTarget += 90f }) {
                                Icon(
                                    imageVector = FwIcons.RotateRight,
                                    contentDescription = stringResource(R.string.action_rotate_right),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (onShare != null) {
                                IconButton(onClick = onShare) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.action_share),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (chromeVisible) 64.dp else 12.dp)
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** 单次 drawRect 棋盘格背景：基于 2×2 瓦片 ImageShader 重复平铺，消除 1000+ 次循环绘制。 */
@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
    val tilePx = with(LocalDensity.current) { 12.dp.roundToPx().coerceAtLeast(4) }
    val brush = remember(tilePx) {
        val size = tilePx * 2
        val lightArgb = Color(0xFF23262D).toArgb()
        val darkArgb = Color(0xFF191B20).toArgb()
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val rowOffset = y * size
            val topHalf = y < tilePx
            for (x in 0 until size) {
                val leftHalf = x < tilePx
                pixels[rowOffset + x] = if (topHalf == leftHalf) lightArgb else darkArgb
            }
        }
        val tileBitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(tileBitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
    Canvas(modifier = modifier) {
        drawRect(brush = brush)
    }
}
