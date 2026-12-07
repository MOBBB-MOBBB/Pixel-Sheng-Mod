package com.drdisagree.pixellauncherenhanced.xposed.core

import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER3_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.PIXEL_LAUNCHER_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SYSTEM_UI_PACKAGE
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppDrawerMode
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppDrawerTabs
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppShortcuts
import com.drdisagree.pixellauncherenhanced.xposed.mods.BlurPanels
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsStyles
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsMemInfo
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsAppLock
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsActionButtons
import com.drdisagree.pixellauncherenhanced.xposed.mods.AlwaysShowClearAllButton
import com.drdisagree.pixellauncherenhanced.xposed.mods.BroadcastHook
import com.drdisagree.pixellauncherenhanced.xposed.mods.DockCornerRadius
import com.drdisagree.pixellauncherenhanced.xposed.mods.DockIconCount
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerFolders
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerHandle
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerScrollFade
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerScrollbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerSearchbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.FreeformMod
import com.drdisagree.pixellauncherenhanced.xposed.mods.GestureMod
import com.drdisagree.pixellauncherenhanced.xposed.mods.DesktopSearchBar
import com.drdisagree.pixellauncherenhanced.xposed.mods.GridOptions
import com.drdisagree.pixellauncherenhanced.xposed.mods.HideApps
import com.drdisagree.pixellauncherenhanced.xposed.mods.HomePreviewAccess
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconGlass
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconLabels
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconPacks
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconShapes
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconTextSize
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherSettings
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils
import com.drdisagree.pixellauncherenhanced.xposed.mods.NotificationDots
import com.drdisagree.pixellauncherenhanced.xposed.mods.NotificationShade
import com.drdisagree.pixellauncherenhanced.xposed.mods.OpacityModifier
import com.drdisagree.pixellauncherenhanced.xposed.mods.QuickLaunch
import com.drdisagree.pixellauncherenhanced.xposed.mods.ShortcutBadge
import com.drdisagree.pixellauncherenhanced.xposed.mods.TaskbarOffsetFix
import com.drdisagree.pixellauncherenhanced.xposed.mods.ThemedIcons
import com.drdisagree.pixellauncherenhanced.xposed.mods.ThemedIconsColor

/**
 * 只挂用户点名的功能：
 *   1. Dock 动画偏移修复      -> TaskbarOffsetFix
 *   2. Dock 图标数量          -> DockIconCount
 *   3. 通知中心背景透明度/模糊 -> NotificationShade（SystemUI 进程）
 *   4. 文件夹修改             -> GridOptions / GestureMod / DrawerFolders / IconGlass ...
 *   5. 图标修改               -> IconShapes / IconPacks / ThemedIcons / IconTextSize / IconLabels / ShortcutBadge ...
 *   6. 抽屉修改               -> AppDrawerMode / AppDrawerTabs / Drawer* / HideApps / LauncherSettings ...
 * 其余（桌面行列、手势、最近任务、微件、壁纸、SmartSpace 等）暂不加载。
 */
object EntryList {

    private val launcherModPacks: List<Class<out ModPack>> = listOf(
        // 基础设施：设置广播 + 重启桌面/模型
        BroadcastHook::class.java,
        LauncherUtils::class.java,
        HomePreviewAccess::class.java,

        // 图标
        IconLabels::class.java,
        IconGlass::class.java,
        ThemedIcons::class.java,
        ThemedIconsColor::class.java,
        OpacityModifier::class.java,
        IconTextSize::class.java,
        IconPacks::class.java,
        IconShapes::class.java,
        ShortcutBadge::class.java,
        NotificationDots::class.java,

        // 文件夹
        GestureMod::class.java,
        GridOptions::class.java,
        DrawerFolders::class.java,

        // 应用抽屉
        BlurPanels::class.java,
        DrawerSearchbar::class.java,
        DrawerScrollbar::class.java,
        DrawerHandle::class.java,
        DrawerScrollFade::class.java,
        AppDrawerMode::class.java,
        AppDrawerTabs::class.java,
        HideApps::class.java,
        LauncherSettings::class.java,
        QuickLaunch::class.java,
        AppShortcuts::class.java,

        // 最近任务
        RecentsStyles::class.java,
        RecentsMemInfo::class.java,
        RecentsAppLock::class.java,
        RecentsActionButtons::class.java,
        AlwaysShowClearAllButton::class.java,
        FreeformMod::class.java,

        // Dock（只保留图标数量）+ 桌面搜索栏开关
        DockIconCount::class.java,
        DockCornerRadius::class.java,
        DesktopSearchBar::class.java,
        TaskbarOffsetFix::class.java,
    )

    private val systemUiModPacks: List<Class<out ModPack>> = listOf(
        NotificationShade::class.java,
    )

    fun getEntries(packageName: String): ArrayList<Class<out ModPack>> {
        val modPacks = ArrayList<Class<out ModPack>>()

        when (packageName) {
            PIXEL_LAUNCHER_PACKAGE,
            LAUNCHER3_PACKAGE -> {
                modPacks.addAll(launcherModPacks)
            }

            SYSTEM_UI_PACKAGE -> {
                modPacks.addAll(systemUiModPacks)
            }
        }

        return modPacks
    }
}
