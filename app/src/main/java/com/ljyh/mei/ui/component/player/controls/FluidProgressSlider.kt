package com.ljyh.mei.ui.component.player.controls

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ljyh.mei.constants.MusicQuality
import com.ljyh.mei.constants.MusicQualityKey
import com.ljyh.mei.playback.SmoothPlaybackPosition
import com.ljyh.mei.ui.component.player.LocalPlayerForegroundColor
import com.ljyh.mei.ui.component.tv.LocalIsTelevision
import com.ljyh.mei.ui.component.tv.tvFocusRing
import com.ljyh.mei.utils.TimeUtils.makeTimeString
import com.ljyh.mei.utils.preferences.rememberEnumPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToLong

/** 遥控器左右键每次 seek 的步长。 */
private const val RemoteSeekStepMs = 5_000L

/** 播放位置与遥控器预览值相差在此范围内，就算真实位置已经追上。 */
private const val RemoteSeekToleranceMs = 1_000L

/** 预览值最长保持时间：seek 失败或位置回调丢失时也不会一直停在预览值上。 */
private const val RemoteSeekTimeoutMs = 1_500L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidProgressSlider(
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    onPositionChange: (Long) -> Unit,
    onPositionPreview: (Long) -> Unit = {},
    onMusicQualityClick: () -> Unit,
    isBuffering: Boolean,
    showMusicQuality: Boolean = true,
    showRemainingTime: Boolean = false,
    playbackSpeed: Float = 1f,
    mediaKey: String? = null,
    modifier: Modifier = Modifier
) {
    val foreground = LocalPlayerForegroundColor.current
    val musicQuality by rememberEnumPreference(MusicQualityKey, MusicQuality.EXHIGH)
    val isDurationValid = remember(duration) { duration > 0 }
    val valueRange = remember(duration) { 0f..(duration.takeIf { it > 0 } ?: 1).toFloat() }

    // 交互状态监听
    val interactionSource = remember { MutableInteractionSource() }
    val isUserDragging by interactionSource.collectIsDraggedAsState()
    val isUserPressed by interactionSource.collectIsPressedAsState()
    // 遥控器聚焦态：Slider 的焦点会通过同一个 interactionSource 发出来
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isTelevision = LocalIsTelevision.current
    val bufferingPhase = rememberBufferingSweep(isBuffering && !isUserDragging)

    // 按住或拖拽时只提高已播放部分的不透明度，轨道高度保持不变。
    val isInteracting = isUserDragging || isUserPressed

    // 内部拖拽位置状态
    var rawDragPosition by remember { mutableFloatStateOf(0f) }
    var hasScrubbed by remember { mutableStateOf(false) }
    // 遥控器 seek 后的预览位置：真实播放位置追上来之前先显示它，避免连发时位置跳回去
    var remoteSeekPosition by remember { mutableStateOf<Float?>(null) }

    // 计算当前显示的值（拖拽优先，其次是还没被真实位置追上的遥控器预览值）
    val sliderPosition = if (isUserDragging && hasScrubbed) {
        rawDragPosition
    } else {
        remoteSeekPosition ?: position.toFloat()
    }.coerceIn(valueRange)

    // 真实 position 追上预览值就交回外部状态
    LaunchedEffect(position, remoteSeekPosition) {
        val pending = remoteSeekPosition ?: return@LaunchedEffect
        if (abs(position - pending.toLong()) <= RemoteSeekToleranceMs) remoteSeekPosition = null
    }
    // 兜底：seek 没生效或回调丢失时，不要一直停在预览值上
    LaunchedEffect(remoteSeekPosition) {
        if (remoteSeekPosition == null) return@LaunchedEffect
        delay(RemoteSeekTimeoutMs)
        remoteSeekPosition = null
    }

    // 聚焦高亮：已播放轨道换成主题色、略微加粗，末端带一圈光晕
    val focusColor = MaterialTheme.colorScheme.primary
    val activeTrackColor = if (isFocused) focusColor else foreground
    val inactiveTrackAlpha = if (isFocused) 0.45f else 0.3f
    val drawnPosition = rememberSmoothSliderPosition(
        position = sliderPosition,
        duration = duration,
        playing = isPlaying && !isBuffering && isDurationValid,
        interacting = isInteracting || hasScrubbed,
        speed = playbackSpeed,
        mediaKey = mediaKey,
    )

    // Preserve the existing externally controlled value with Material3's stateful custom track.
    val progressState = remember(valueRange) { SliderState(sliderPosition, trackRange = valueRange) }
    progressState.value = sliderPosition

    val trackHeight = 6.dp
    val activeTrackAlpha by animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0.65f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "activeTrackAlpha",
    )

    val textAlpha = 0.6f

    Column(modifier = modifier) {

        // Slider 组件
        // 固定容器高度，按压和拖拽都不改变布局。
        Box(
            modifier = Modifier.height(20.dp), // 容器高度固定，保证触摸区域一致
            contentAlignment = Alignment.Center
        ) {
            Slider(
                state = progressState,
                onValueChange = {
                    rawDragPosition = it
                    hasScrubbed = true
                    onPositionPreview(it.roundToLong())
                },
                onValueChangeFinished = {
                    if (isDurationValid) {
                        onPositionChange(rawDragPosition.roundToLong())
                    }
                    hasScrubbed = false
                },
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    // 遥控器：描边必须在 Slider 自己的焦点节点之外，形状覆盖整条进度条
                    .tvFocusRing(shape = RoundedCornerShape(12.dp), enabled = isDurationValid)
                    // 遥控器：左右键按 5 秒步进。预览事件先于 Slider 自己的按键处理，
                    // 这里返回 true 就不会再按 1% 步进拖一次。
                    .onPreviewKeyEvent { event ->
                        if (!isTelevision || !isDurationValid) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val delta = when (event.key) {
                            Key.DirectionLeft -> -RemoteSeekStepMs
                            Key.DirectionRight -> RemoteSeekStepMs
                            else -> return@onPreviewKeyEvent false
                        }
                        val target = (sliderPosition.toLong() + delta).coerceIn(0L, duration)
                        rawDragPosition = target.toFloat()
                        remoteSeekPosition = target.toFloat()
                        onPositionPreview(target)
                        onPositionChange(target)
                        true
                    },
                enabled = isDurationValid,

                // 去掉默认的颜色处理，完全在 track/thumb 中自定义
                colors = SliderDefaults.colors(
                    thumbColor = foreground,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                thumb = {},
                track = { sliderState ->
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(trackHeight)
                    ) {
                        val width = size.width
                        val height = size.height
                        val centerY = height / 2

                        // Read frame updates only while drawing; keep the Slider's gestures
                        // and time labels on the authoritative playback/drag position.
                        val trackPosition = if (isInteracting || hasScrubbed) sliderState.value
                            else drawnPosition.value
                        val fraction = ((trackPosition - valueRange.start) /
                            (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)

                        val activeWidth = width * fraction

                        // 1. 绘制背景轨道 (Inactive) - 半透明灰色/白色
                        drawRoundRect(
                            color = foreground.copy(alpha = inactiveTrackAlpha),
                            topLeft = Offset(0f, 0f),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(height / 2, height / 2) // 完全圆角
                        )

                        // 2. 已播放轨道仅在交互时提高不透明度；聚焦时换成主题色并略微加粗。
                        if (activeWidth > 0) {
                            val barHeight = if (isFocused) height + 3.dp.toPx() else height
                            // 遥控器聚焦：先在末端铺一层光晕，再由轨道盖住中心
                            if (isFocused) {
                                drawCircle(
                                    color = focusColor.copy(alpha = 0.30f),
                                    radius = 7.dp.toPx(),
                                    center = Offset(activeWidth, centerY),
                                )
                            }
                            drawRoundRect(
                                color = activeTrackColor.copy(alpha = activeTrackColor.alpha * activeTrackAlpha),
                                topLeft = Offset(0f, centerY - barHeight / 2),
                                size = Size(activeWidth, barHeight),
                                cornerRadius = CornerRadius(barHeight / 2, barHeight / 2)
                            )
                        }
                        bufferingPhase?.let { phase ->
                            drawBufferingSweep(
                                playedFraction = fraction,
                                phase = phase,
                                color = foreground,
                                centerY = centerY,
                                strokeWidth = height,
                            )
                        }
                    }
                }
            )
        }

        // 时间文字行
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp) // Apple Music 的文字离进度条有一点距离
        ) {
            val timeTextStyle = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium, // 字重稍微粗一点点
                fontSize = 12.sp,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.2f),
                    offset = Offset(0f, 1f),
                    blurRadius = 2f
                )
            )

            // 左侧：当前时间
            Text(
                modifier = Modifier.weight(1f),
                text = makeTimeString(sliderPosition.toLong()),
                style = timeTextStyle,
                color = foreground.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start
            )

                // 中间：音质 (复用你原本的逻辑)
            if (showMusicQuality) {
                PlayerQualityLabel(
                    modifier = Modifier.weight(1f),
                    quality = musicQuality,
                    textStyle = timeTextStyle,
                    color = foreground.copy(alpha = 0.8f),
                    onClick = onMusicQualityClick,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Text(
                modifier = Modifier.weight(1f),
                text = if (duration > 0) {
                    if (showRemainingTime) {
                        "-" + makeTimeString(
                            (duration - sliderPosition.toLong()).coerceAtLeast(0L)
                        )
                    } else {
                        makeTimeString(duration)
                    }
                } else "-:--",
                style = timeTextStyle,
                color = foreground.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End
            )
        }
    }
}

/** Smooth the track locally, without recomposing the whole player on every display frame. */
@Composable
private fun rememberSmoothSliderPosition(
    position: Float,
    duration: Long,
    playing: Boolean,
    interacting: Boolean,
    speed: Float,
    mediaKey: String?,
): State<Float> {
    val latestPosition = rememberUpdatedState(position)
    val latestDuration by rememberUpdatedState(duration)
    val latestSpeed by rememberUpdatedState(speed)
    val clock = remember(mediaKey) { SmoothPlaybackPosition() }
    val drawnPosition = remember(mediaKey) { mutableFloatStateOf(position) }
    val animate = playing && !interacting
    LaunchedEffect(clock, animate) {
        if (!animate) return@LaunchedEffect
        clock.reset()
        drawnPosition.floatValue = latestPosition.value
        var previousRawPosition = latestPosition.value.toLong()
        while (isActive) {
            withFrameNanos { frameTime ->
                val rawPosition = latestPosition.value.toLong()
                // Even a small backward seek must bypass the clock's monotonic playback rule.
                if (rawPosition < previousRawPosition) clock.reset()
                previousRawPosition = rawPosition
                drawnPosition.floatValue = clock.sample(
                    rawPositionMs = rawPosition,
                    frameTimeNanos = frameTime,
                    isPlaying = true,
                    speed = latestSpeed,
                    durationMs = latestDuration,
                ).toFloat()
            }
        }
    }
    return if (animate) drawnPosition else latestPosition
}
