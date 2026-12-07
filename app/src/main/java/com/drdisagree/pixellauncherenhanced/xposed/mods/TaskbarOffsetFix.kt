package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import com.drdisagree.pixellauncherenhanced.data.common.Constants.TASKBAR_OFFSET_FIX
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * 任务栏（Dock）动画偏移修复 —— 与「修复PixelOS桌面动画」原模块逐条对齐。
 *
 * 反汇编原模块（com.mark.shengtaskbarfix.TaskbarHook）得到的真实逻辑：
 *
 *   recordWorkspaceIconSize(dp):
 *       taskbar = dp.mTaskbarProfile; workspace = dp.mWorkspaceProfile
 *       任一为 null 就 return
 *       wsIcon = workspace.iconSizePx; tbIcon = taskbar.iconSize
 *       wsIcon <= 0 就 return
 *       wsIcon == tbIcon 就 return          ← 相等时不记录
 *       map[dimKey] = wsIcon                ← 只在两者不一致（异常态）时记录
 *
 *   getTaskbarOffsetY after:
 *       recordWorkspaceIconSize(dp)
 *       taskbar == null 或 !isTransientTaskbar 就 return
 *       ws = dp.mWorkspaceProfile; hs = dp.mHotseatProfile
 *       wsIcon != tbIcon 就 return          ← 修复的门槛是"两者相等"
 *       cached = map[dimKey]; cached == null || cached <= 0 就 return
 *       cached == wsIcon 就 return
 *       offset = hs.barBottomSpacePx - abs(hs.cellHeightPx - cached) / 2
 *                + min((hs.cellHeightPx - cached) / 2, ws.gridVisualizationPaddingY)
 *                - (taskbar.height - cached) / 2
 *
 * 之前两版都搞反了：一是把"记录条件"写成了相等，二是把修复门槛去掉。
 */
class TaskbarOffsetFix(context: Context) : ModPack(context) {

    private var enabled = true
    private val workspaceIconSizes = ConcurrentHashMap<String, Int>()
    private val logged = HashSet<String>()

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(TASKBAR_OFFSET_FIX, true)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        findClass("com.android.launcher3.DeviceProfile", suppressError = true)
            .hookMethod("getTaskbarOffsetY")
            .suppressError()
            .runAfter { param ->
                if (enabled) handleOffsetCall(param)
            }

        // Android 15+ 的 DeviceProfile 字段是在 Builder.build() 里填好的，
        // 空构造器上没有数据，所以记录点也挂在 build() 之后。
        findClass("com.android.launcher3.DeviceProfile\$Builder", suppressError = true)
            .hookMethod("build")
            .suppressError()
            .runAfter { param ->
                if (enabled) param.result?.let { recordWorkspaceIconSize(it) }
            }
    }

    private fun handleOffsetCall(param: com.drdisagree.pixellauncherenhanced.xposed.hook.HookParam) {
        val profile = param.thisObject ?: return
        recordWorkspaceIconSize(profile)

        val taskbar = profile.getFieldSilently("mTaskbarProfile") ?: return
        if (taskbar.getFieldSilently("isTransientTaskbar") != true) return

        val workspace = profile.getFieldSilently("mWorkspaceProfile") ?: return
        val hotseat = profile.getFieldSilently("mHotseatProfile") ?: return

        val workspaceIcon = workspace.getFieldSilently("iconSizePx") as? Int ?: return
        val taskbarIcon = taskbar.getFieldSilently("iconSize") as? Int ?: return
        if (workspaceIcon != taskbarIcon) return

        val key = dimensionKey(profile)
        val cached = workspaceIconSizes[key] ?: return
        if (cached <= 0 || cached == workspaceIcon) return

        val height = taskbar.getFieldSilently("height") as? Int ?: 0
        val barBottomSpace = hotseat.getFieldSilently("barBottomSpacePx") as? Int ?: 0
        val cellHeight = hotseat.getFieldSilently("cellHeightPx") as? Int ?: 0
        val paddingY = workspace.getFieldSilently("gridVisualizationPaddingY") as? Int ?: 0

        var offset = barBottomSpace - abs(cellHeight - cached) / 2
        offset += min((cellHeight - cached) / 2, paddingY)
        offset -= (height - cached) / 2

        val original = param.result as? Int ?: 0
        if (logged.add("calc:$key:$cached:$workspaceIcon:$original->$offset")) {
            log(
                "TaskbarOffsetFix",
                "calc $key cached=$cached ws=$workspaceIcon h=$height " +
                        "barBottom=$barBottomSpace cellH=$cellHeight padY=$paddingY " +
                        "orig=$original -> $offset"
            )
        }
        if (original != offset) {
            param.result = offset
        }
    }

    private fun recordWorkspaceIconSize(profile: Any) {
        val taskbar = profile.getFieldSilently("mTaskbarProfile") ?: return
        val workspace = profile.getFieldSilently("mWorkspaceProfile") ?: return

        val workspaceIcon = workspace.getFieldSilently("iconSizePx") as? Int ?: return
        val taskbarIcon = taskbar.getFieldSilently("iconSize") as? Int ?: return
        if (workspaceIcon <= 0) return
        if (workspaceIcon == taskbarIcon) return

        val key = dimensionKey(profile)
        workspaceIconSizes[key] = workspaceIcon
        if (logged.add("rec:$key:$workspaceIcon")) {
            log("TaskbarOffsetFix", "record $key wsIcon=$workspaceIcon tbIcon=$taskbarIcon")
        }
    }

    private fun dimensionKey(profile: Any): String {
        val properties = profile.getFieldSilently("mDeviceProperties") ?: return "default"
        val width = properties.getFieldSilently("widthPx") as? Int ?: return "default"
        val height = properties.getFieldSilently("heightPx") as? Int ?: return "default"
        return "${width}x$height"
    }
}
