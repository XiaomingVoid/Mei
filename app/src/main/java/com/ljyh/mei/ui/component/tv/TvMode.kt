package com.ljyh.mei.ui.component.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * 是否运行在电视 / 投屏盒子上（遥控器是唯一的指针，按大屏横屏处理）。
 *
 * 以系统 uiMode 为主；少量盒子和模拟器只声明 leanback 特性而不设置 television uiMode，
 * 因此补一次特性检查，同时要求没有触摸屏，避免把带触屏的 leanback 平板算成电视。
 */
fun Context.isTelevisionDevice(): Boolean {
    val modeType = (getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
    if (modeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    return packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) &&
        !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
}

/** 电视模式在整棵组合树里只读一次，供焦点高亮与按键处理决定是否生效。 */
val LocalIsTelevision = staticCompositionLocalOf { false }

@Composable
fun rememberIsTelevision(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val televisionMode =
        configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    return remember(context, televisionMode) { televisionMode || context.isTelevisionDevice() }
}
