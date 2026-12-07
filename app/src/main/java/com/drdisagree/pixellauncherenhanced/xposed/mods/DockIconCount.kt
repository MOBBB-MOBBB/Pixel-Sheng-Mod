package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_ICON_COUNT
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import kotlin.math.max

/**
 * Dock / 任务栏固定图标数量。
 *
 * Android 15 起 Launcher3 把 DeviceProfile 拆成了壳 + 子 profile：
 *   DeviceProfile.mHotseatProfile   -> HotseatProfile.numShownIcons
 *   DeviceProfile.inv               -> InvariantDeviceProfile.numShownHotseatIcons / numDatabaseHotseatIcons
 *   DeviceProfile.mWorkspaceProfile -> iconSizePx（Dock 图标也用这个尺寸）
 * 而且这些字段是在 DeviceProfile$Builder.build() 里才填好的，所以要在 build() 之后改。
 * Hotseat.resetLayout() 会重新读 numShownIcons，顺手在那里再补一刀，保证立刻重排。
 */
class DockIconCount(context: Context) : ModPack(context) {

    private var iconCount = 0
    private var lastProfile: Any? = null
    private val logged = HashSet<String>()

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            iconCount = getSliderInt(DOCK_ICON_COUNT, 0)
        }
        if (key.firstOrNull() == DOCK_ICON_COUNT) {
            reloadLauncher(mContext)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        findClass("com.android.launcher3.DeviceProfile\$Builder", suppressError = true)
            .hookMethod("build")
            .suppressError()
            .runAfter { param ->
                val profile = param.result
                if (profile != null) {
                    lastProfile = profile
                    apply(profile)
                }
            }

        findClass("com.android.launcher3.Hotseat", suppressError = true)
            .hookMethod("resetLayout")
            .suppressError()
            .runBefore {
                lastProfile?.let { profile -> apply(profile) }
            }
    }

    private fun apply(profile: Any) {
        if (iconCount <= 0) return

        val hotseat = profile.getFieldSilently("mHotseatProfile") ?: return
        val old = hotseat.getFieldSilently("numShownIcons") as? Int ?: 0
        val changed = hotseat.setFieldSilently("numShownIcons", iconCount)

        profile.getFieldSilently("inv")?.let { idp ->
            idp.setFieldSilently("numShownHotseatIcons", iconCount)
            idp.setFieldSilently("numDatabaseHotseatIcons", iconCount)
        }

        val workspace = profile.getFieldSilently("mWorkspaceProfile")
        val iconPx = workspace?.getFieldSilently("iconSizePx") as? Int ?: 0
        val width = hotseat.getFieldSilently("widthPx") as? Int ?: 0
        val edge = hotseat.getFieldSilently("barEdgePaddingPx") as? Int ?: 0
        if (width > 0 && iconPx > 0 && iconCount > 1) {
            // 总宽 = 个数*图标 + (个数-1)*间距 + 2*边距
            val space = max(0, (width - 2 * edge - iconPx * iconCount) / (iconCount - 1))
            hotseat.setFieldSilently("borderSpace", space)
        }

        if (changed && old != iconCount && logged.add("$old->$iconCount")) {
            log(
                "DockIconCount",
                "numShownIcons $old -> $iconCount (width=$width icon=$iconPx edge=$edge)"
            )
        }
    }
}
