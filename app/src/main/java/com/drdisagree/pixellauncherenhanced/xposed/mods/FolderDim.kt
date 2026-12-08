package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_NO_DIM
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs

/**
 * 取消文件夹打开时的背景压暗。
 *
 * 实测（探针日志）Pixel Launcher 打开文件夹时会对 ScrimView 调
 * `setBackgroundColor(0xff000000)`，关闭时再调 `setBackgroundColor(0x0)`；
 * 压暗的深浅由 ScrimView 的 alpha 动画决定。
 *
 * 做法：文件夹打开期间把这次配色改成全透明（0x0），alpha 动画照旧跑，
 * 但乘出来是透明的，桌面就不会被压暗；关闭时的 0x0 调用不受影响。
 */
class FolderDim(context: Context) : ModPack(context) {

    private var enabled = false
    private var folderOpen = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(FOLDER_NO_DIM, false)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val folderClass = findClass("com.android.launcher3.folder.Folder", suppressError = true) ?: return

        folderClass
            .hookMethod("animateOpen")
            .suppressError()
            .runBefore {
                if (enabled) folderOpen = true
            }

        folderClass
            .hookMethod("closeComplete")
            .suppressError()
            .runAfter {
                folderOpen = false
            }

        // 文件夹被直接移除（比如拖走图标后自动关闭）时兜底复位
        folderClass
            .hookMethod("onDetachedFromWindow")
            .suppressError()
            .runAfter {
                folderOpen = false
            }

        findClass("com.android.launcher3.views.ScrimView", suppressError = true)
            ?.hookMethod("setBackgroundColor")
            ?.suppressError()
            ?.runBefore { param ->
                if (!enabled || !folderOpen) return@runBefore
                val color = param.args.getOrNull(0) as? Int ?: return@runBefore
                if (color != 0) param.args[0] = 0
            }
    }
}
