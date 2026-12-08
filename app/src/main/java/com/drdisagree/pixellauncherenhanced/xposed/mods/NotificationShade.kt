package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.view.View
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SHADE_BACKGROUND_ALPHA
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SHADE_BACKGROUND_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SHADE_BLUR_DISABLE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SHADE_NO_BACKGROUND
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import kotlin.math.roundToInt

/**
 * 通知中心背景透明度 + 背景颜色开关 + 背景模糊开关（跑在 SystemUI 进程）。
 *
 * 下拉面板背景由 SystemUI 的 ScrimView 绘制，ScrimController 通过 setTint(color) 上色，
 * 动画阶段再叠加 viewAlpha。这里在 setTint 之前把颜色 alpha 按比例压低，
 * 面板就会透出壁纸；只处理 scrim_behind 这一层，锁屏/指纹（bouncer）那层不动。
 *
 * 关闭背景颜色：只把通知中心那一层（scrim_notifications）的 tint 抹成完全透明，
 * 控制中心共用的 scrim_behind 不动，因此两边的观感差异只出现在通知中心。
 *
 * 模糊：SystemUI 用 BlurUtils.applyBlur() 给窗口加背景模糊，让它的返回值为 false 即关掉。
 */
class NotificationShade(context: Context) : ModPack(context) {

    private var opacityEnabled = false
    /** 透明程度：0 = 保持原样，100 = 全透明 */
    private var transparencyPercent = 0
    private var blurDisabled = false
    /** 关掉通知中心背景颜色 */
    private var backgroundDisabled = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            opacityEnabled = getBoolean(SHADE_BACKGROUND_OPACITY, false)
            transparencyPercent = getSliderInt(SHADE_BACKGROUND_ALPHA, 0).coerceIn(0, 100)
            blurDisabled = getBoolean(SHADE_BLUR_DISABLE, false)
            backgroundDisabled = getBoolean(SHADE_NO_BACKGROUND, false)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val scrimViewClass = findClass(
            "com.android.systemui.scrim.ScrimView",
            "com.android.systemui.statusbar.ScrimView",
            "com.android.systemui.statusbar.phone.ScrimView",
            suppressError = true
        )

        scrimViewClass
            .hookMethod("setTint")
            .suppressError()
            .runBefore { param ->
                if (!opacityEnabled) return@runBefore

                val color = param.args.firstOrNull() as? Int ?: return@runBefore
                val view = param.thisObject as? View ?: return@runBefore
                if (!isShadeScrim(view)) return@runBefore

                val factor = (100 - transparencyPercent) / 100f
                val alpha = (((color ushr 24) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
                param.args[0] = (color and 0x00FFFFFF) or (alpha shl 24)
            }

        scrimViewClass
            .hookMethod("setViewAlpha")
            .suppressError()
            .runBefore { param ->
                if (!opacityEnabled) return@runBefore

                val alpha = param.args.firstOrNull() as? Float ?: return@runBefore
                val view = param.thisObject as? View ?: return@runBefore
                if (!isShadeScrim(view)) return@runBefore

                val factor = (100 - transparencyPercent) / 100f
                param.args[0] = (alpha * factor).coerceIn(0f, 1f)
            }

        scrimViewClass
            .hookMethod("setTint")
            .suppressError()
            .runBefore { param ->
                if (!backgroundDisabled) return@runBefore

                val view = param.thisObject as? View ?: return@runBefore
                if (!isNotificationScrim(view)) return@runBefore

                // 通知中心那层遮罩直接抹成完全透明；模糊由 BlurUtils 单独控制，不受影响
                param.args[0] = 0
            }

        val blurUtilsClass = findClass(
            "com.android.systemui.statusbar.BlurUtils",
            "com.android.systemui.blur.BlurUtils",
            "com.android.systemui.statusbar.phone.BlurUtils",
            "com.android.systemui.util.blur.BlurUtils",
            suppressError = true
        )

        blurUtilsClass
            .hookMethod("applyBlur")
            .suppressError()
            .runBefore { param ->
                if (!blurDisabled) return@runBefore

                val method = param.method
                if (method is java.lang.reflect.Method && method.returnType == java.lang.Boolean.TYPE) {
                    // 返回 false = 这次不应用模糊
                    param.result = false
                } else if (param.args.size >= 2 && param.args[1] is Int) {
                    // Android 15+ BlurUtils.applyBlur(ViewRootImpl, int radius, float scale) 为 void
                    param.args[1] = 0
                }
            }

        blurUtilsClass
            .hookMethod("supportsBlursOnWindows")
            .suppressError()
            .runBefore { param ->
                if (blurDisabled) param.result = false
            }
    }

    private fun isShadeScrim(view: View): Boolean {
        val id = view.id
        if (id == View.NO_ID) return false

        val name = runCatching { view.resources.getResourceEntryName(id) }.getOrNull()
        return name == "scrim_behind" || name == "scrim_notifications"
    }

    /**
     * 只看通知中心自己那一层遮罩；控制中心（QuickSettings）用的是 scrim_behind，
     * 不在这里处理，避免把左边的控制中心一起改花。
     */
    private fun isNotificationScrim(view: View): Boolean {
        val id = view.id
        if (id == View.NO_ID) return false

        val name = runCatching { view.resources.getResourceEntryName(id) }.getOrNull()
        return name == "scrim_notifications" || name == "scrim_shade"
    }
}
