package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.view.View
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DESKTOP_SEARCH_BAR
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.ResourceHookManager
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently

/**
 * 隐藏桌面搜索栏（Dock 上方那条 Google 搜索胶囊）。
 *
 * 这就是 PLEnhanced HotseatMod 里「隐藏桌面搜索栏」那一段，原样抽出来，不含任何 Dock 几何改动
 * （Dock 间距 / 禁用 Dock / 搜索条上移 / reserveDockDrawingSpace 全部去掉）。
 *
 * 光把 mQsb 设 GONE 不够，必须同时做三件事：
 *   1. Hotseat 构造 / setInsets 之后把 mQsb 设为 GONE；
 *   2. ResourceHookManager 把 dimen `qsb_widget_height` 改成 0；
 *   3. HotseatProfile 构造后把 qsbSpace / qsbVisualHeight 从 barSizePx 里扣掉并置 0，
 *      否则搜索栏虽然看不见，占位还在。
 */
class DesktopSearchBar(context: Context) : ModPack(context) {

    private var hidden = false
    private var searchBar: View? = null

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            hidden = getBoolean(DESKTOP_SEARCH_BAR, false)
        }
        if (key.firstOrNull() == DESKTOP_SEARCH_BAR) {
            applyVisibility()
            reloadLauncher(mContext)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val hotseatClass = findClass("com.android.launcher3.Hotseat")

        hotseatClass
            .hookConstructor()
            .runAfter { param ->
                searchBar = param.thisObject.getFieldSilently("mQsb") as? View
                applyVisibility()
                log("DesktopSearchBar", "hotseat created, qsb=$searchBar hidden=$hidden")
            }

        hotseatClass
            .hookMethod("setInsets")
            .suppressError()
            .runAfter { param ->
                searchBar = param.thisObject.getFieldSilently("mQsb") as? View
                applyVisibility()
            }

        findClass("com.android.launcher3.deviceprofile.HotseatProfile", suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param ->
                collapseSearchBarSpace(param.thisObject)
            }

        ResourceHookManager
            .hookDimen()
            .whenCondition { hidden }
            .forPackageName(loadedPackage.packageName)
            .addResource("qsb_widget_height") { 0 }
            .apply()
    }

    private fun applyVisibility() {
        val view = searchBar ?: return
        view.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    /** 把搜索栏占用的高度从 hotseat 条高里扣掉，避免留下空档 */
    private fun collapseSearchBarSpace(profile: Any) {
        if (!hidden) return

        val inline = profile.getFieldSilently("isQsbInline") as? Boolean ?: false
        if (inline) return

        val barSize = profile.getFieldSilently("barSizePx") as? Int ?: return
        val qsbSpace = profile.getFieldSilently("qsbSpace") as? Int ?: 0
        val qsbVisualHeight = profile.getFieldSilently("qsbVisualHeight") as? Int ?: 0
        if (qsbSpace == 0 && qsbVisualHeight == 0) return

        profile.setFieldSilently("qsbSpace", 0)
        profile.setFieldSilently("qsbVisualHeight", 0)
        profile.setFieldSilently("barSizePx", (barSize - qsbSpace - qsbVisualHeight).coerceAtLeast(0))
    }
}
