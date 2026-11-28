package com.ljyh.mei.ui.component.tv

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 遥控器焦点描边。触摸设备上不生效，界面与原来一致。
 *
 * 必须放在 `clickable` / `selectable` 等可聚焦修饰符**之前**，`onFocusChanged`
 * 才能观察到同一个节点上的焦点事件；放在之后收不到任何回调。
 */
fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(20.dp),
    ringWidth: Dp = 3.dp,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || !LocalIsTelevision.current) return@composed this
    var focused by remember { mutableStateOf(false) }
    val ringColor = MaterialTheme.colorScheme.primary
    val haloColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
    this
        .onFocusChanged { focused = it.hasFocus }
        .drawWithContent {
            drawContent()
            if (!focused) return@drawWithContent
            val outline = shape.createOutline(size, layoutDirection, this)
            // 先画深色外圈，再画主题色内圈：封面、玻璃白底上都看得见。
            drawOutlineStroke(outline, haloColor, ringWidth.toPx() * 2f, size)
            drawOutlineStroke(outline, ringColor, ringWidth.toPx(), size)
        }
}

/** 描边整体画在边界内侧，避免被列表的裁剪边界切掉一半。 */
private fun DrawScope.drawOutlineStroke(outline: Outline, color: Color, width: Float, size: Size) {
    val inset = width / 2f
    val innerSize = Size(
        width = (size.width - width).coerceAtLeast(0f),
        height = (size.height - width).coerceAtLeast(0f),
    )
    val topLeft = Offset(inset, inset)
    val stroke = Stroke(width = width)
    when (outline) {
        is Outline.Rectangle -> drawRect(color, topLeft, innerSize, style = stroke)
        is Outline.Rounded -> drawRoundRect(
            color = color,
            topLeft = topLeft,
            size = innerSize,
            cornerRadius = outline.roundRect.topLeftCornerRadius,
            style = stroke,
        )
        is Outline.Generic -> drawPath(outline.path, color, style = stroke)
    }
}
