package com.ljyh.mei.ui.component.utils

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.platform.LocalConfiguration
import com.ljyh.mei.ui.component.tv.rememberIsTelevision
import kotlin.math.min

@Stable
data class DeviceInfo(
    val isTablet: Boolean,
    val isLandscape: Boolean,
    val isPortrait: Boolean,
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val smallestWidthDp: Int,
    val isTelevision: Boolean = false,
)

@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun rememberDeviceInfo(): DeviceInfo {
    val configuration = LocalConfiguration.current
    val isTelevision = rememberIsTelevision()

    val screenWidth = configuration.screenWidthDp
    val screenHeight = configuration.screenHeightDp
    val smallestWidth = min(screenWidth, screenHeight)

    return DeviceInfo(
        // 电视的 dp 尺寸接近手机，但排布按大屏处理，与 MeiApp 选择宽外层的判断保持一致。
        isTablet = smallestWidth >= 600 || isTelevision,
        isLandscape = screenWidth > screenHeight,
        isPortrait = screenHeight >= screenWidth,
        screenWidthDp = screenWidth,
        screenHeightDp = screenHeight,
        smallestWidthDp = smallestWidth,
        isTelevision = isTelevision,
    )
}
