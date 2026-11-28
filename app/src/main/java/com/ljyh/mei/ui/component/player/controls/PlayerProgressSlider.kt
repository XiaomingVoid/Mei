package com.ljyh.mei.ui.component.player.controls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ljyh.mei.constants.MusicQuality
import com.ljyh.mei.constants.MusicQualityKey
import com.ljyh.mei.ui.component.player.LocalPlayerForegroundColor
import com.ljyh.mei.ui.component.tv.LocalIsTelevision
import com.ljyh.mei.ui.component.tv.tvFocusRing
import com.ljyh.mei.utils.TimeUtils.makeTimeString
import com.ljyh.mei.utils.preferences.rememberEnumPreference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.delay

/** 遥控器左右键每次 seek 的步长。 */
private const val RemoteSeekStepMs = 5_000L

/** 播放位置与遥控器预览值相差在此范围内，就算真实位置已经追上。 */
private const val RemoteSeekToleranceMs = 1_000L

/** 预览值最长保持时间：seek 失败或位置回调丢失时也不会一直停在预览值上。 */
private const val RemoteSeekTimeoutMs = 1_500L


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerProgressSlider(
    position: Long,
    duration: Long,
    isPlaying: Boolean, // 新增：需要根据播放状态控制波浪滚动
    onPositionChange: (Long) -> Unit,
    onPositionPreview: (Long) -> Unit = {},
    onMusicQualityClick: () -> Unit,
    isBuffering: Boolean,
    showMusicQuality: Boolean = true,
    showRemainingTime: Boolean = false,
    modifier: Modifier = Modifier
) {
    val foreground = LocalPlayerForegroundColor.current
    val musicQuality by rememberEnumPreference(MusicQualityKey, MusicQuality.EXHIGH)
    val isDurationValid = remember(duration) { duration > 0 }
    val valueRange = remember(duration) { 0f..(duration.takeIf { it > 0 } ?: 1).toFloat() }

    // 交互状态
    val interactionSource = remember { MutableInteractionSource() }
    val isUserDragging by interactionSource.collectIsDraggedAsState()
    // 遥控器聚焦态：Slider 的焦点会通过同一个 interactionSource 发出来
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isTelevision = LocalIsTelevision.current
    val bufferingPhase = rememberBufferingSweep(isBuffering && !isUserDragging)

    // 内部拖拽位置状态
    var rawDragPosition by remember { mutableFloatStateOf(0f) }
    var hasScrubbed by remember { mutableStateOf(false) }
    // 遥控器 seek 后的预览位置：真实播放位置追上来之前先显示它，避免波浪闪回旧位置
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

    // 聚焦高亮：已播放轨道加粗并换成主题色，滑块加一圈光晕
    val focusColor = MaterialTheme.colorScheme.primary
    val activeTrackColor = if (isFocused) focusColor else foreground
    val activeTrackWidth = if (isFocused) 4.dp else 3.dp
    val inactiveTrackAlpha = if (isFocused) 0.45f else 0.3f

    // Preserve the existing externally controlled value with Material3's stateful custom track.
    val progressState = remember(valueRange) { SliderState(sliderPosition, trackRange = valueRange) }
    progressState.value = sliderPosition

    // 计算进度百分比 (0.0 - 1.0)
    val progressFraction = if (isDurationValid) {
        (sliderPosition / valueRange.endInclusive).coerceIn(0f, 1f)
    } else 0f

    // 动画：波浪的相位 (Phase) - 让波浪动起来
    val infiniteTransition = rememberInfiniteTransition(label = "wave_anim")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (isPlaying && !isBuffering) (2 * PI).toFloat() else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    // 如果暂停了，我们也可以让波浪慢慢变平，或者保持静止。
    // Android 原生行为是播放时波浪滚动，拖拽时波浪变直。
    // 这里做一个平滑过渡：拖拽时振幅(Amplitude)变小（变直），播放时振幅正常
    val targetAmplitude = if (isUserDragging) 0f else if (isPlaying && !isBuffering) 6f else 3f
    val amplitude by animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = tween(300),
        label = "amplitude"
    )

    Column(modifier = modifier) {
        // 自定义 Slider
        // 我们利用 Material3 Slider 的逻辑，但是完全重写 Track 和 Thumb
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
                .height(24.dp) // 增加一点高度给波浪
                // 遥控器：描边包住整条进度条，必须在 Slider 自己的焦点节点之外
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

            // 隐藏原本的 Thumb (圆球)，我们自己画在 Track 里，或者不需要 Thumb
            thumb = {
                // 如果你想要一个光标，可以在这里画。
                // 安卓原生波浪条通常末端是一条竖线。
                // 这里我们做一个透明的占位，把绘制逻辑统一放到 track 里
                Spacer(Modifier.size(1.dp))
            },

            // 自定义轨道绘制
            track = { sliderState ->
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp) // 确保有足够空间画波峰波谷
                ) {
                    val width = size.width
                    val height = size.height
                    val centerY = height / 2

                    // 1. 绘制未播放部分 (Inactive) - 直线
                    // 颜色：白色半透明 (适配所有背景)
                    drawLine(
                        color = foreground.copy(alpha = inactiveTrackAlpha),
                        start = Offset(0f, centerY),
                        end = Offset(width, centerY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // 2. 绘制已播放部分 (Active) - 波浪线
                    if (progressFraction > 0) {
                        val activeWidth = width * progressFraction

                        // 构建正弦波路径
                        val path = Path()
                        path.moveTo(0f, centerY)

                        // 采样精度：每隔多少像素计算一次正弦值
                        val step = 5f
                        var x = 0f

                        // 频率
                        val frequency = 0.05f

                        while (x < activeWidth) {
                            // y = A * sin(ωx - φ) + k
                            // 减去 phase 是为了让波浪向右移动
                            val y = centerY + amplitude * sin(x * frequency - phase)
                            path.lineTo(x, y)
                            x += step
                        }

                        // 确保最后一点连上
                        val finalY = centerY + amplitude * sin(activeWidth * frequency - phase)
                        path.lineTo(activeWidth, finalY)

                        // 绘制波浪
                        drawPath(
                            path = path,
                            color = activeTrackColor,
                            style = Stroke(
                                width = activeTrackWidth.toPx(), // 稍微粗一点
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        // 3. 绘制末端指示器 (光标)
                        // 在波浪结束的位置画一个小圆点或竖线
                        // 遥控器聚焦时先铺一层主题色光晕，让当前播放位置更醒目
                        if (isFocused) {
                            drawCircle(
                                color = focusColor.copy(alpha = 0.28f),
                                radius = 12.dp.toPx(),
                                center = Offset(activeWidth, finalY),
                            )
                        }
                        drawCircle(
                            color = activeTrackColor,
                            radius = 6.dp.toPx(), // 大小
                            center = Offset(activeWidth, finalY),
                            // 加一点阴影让它更明显
                        )
                    }
                    bufferingPhase?.let { phase ->
                        drawBufferingSweep(
                            playedFraction = progressFraction,
                            phase = phase,
                            color = foreground,
                            centerY = centerY,
                            strokeWidth = 3.dp.toPx(),
                        )
                    }
                }
            }
        )

        // 时间文字行
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp) // 稍微离波浪远一点
        ) {
            // 定义统一的时间文字样式
            val timeTextStyle = MaterialTheme.typography.labelMedium.copy(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.6f),
                    offset = Offset(0f, 1f),
                    blurRadius = 4f
                )
            )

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
