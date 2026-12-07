package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.os.SystemClock
import android.graphics.Rect
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_CORNER_RADIUS
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.Helpers.toPx
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently

/**
 * Dock 栏圆角（最近任务、应用内任务栏、桌面 Dock 全部生效）。
 *
 * Android 17 的 TaskbarBackgroundRenderer.draw() 在临时任务栏（transient taskbar）分支中
 * 不读取 cornerRadius 字段，而是调用 `Utilities.getShapedTaskbarRadius(context)` 后直接用
 * `canvas.drawRoundRect(lastDrawnTransientRect, radius, radius, paint/strokePaint)` 绘制；
 * 同时 `setCornerRoundness()` 在临时任务栏且 bounds 非空时会直接 return。
 *
 * 因此在 `TaskbarBackgroundRenderer.draw()` 执行期间通过 ThreadLocal 把目标半径注入给
 * `Utilities.getShapedTaskbarRadius(context)`（不影响 StashedHandleViewController 等其它调用方），
 * 并对非临时任务栏保留 `setCornerRoundness()` 回退。
 *
 * 注意：早期版本用 `isInOverviewUi()` 判断「桌面」并跳过，结果应用内的任务栏也被一起跳过
 * （应用内 uiController 仍是 LauncherTaskbarUIController，isInOverviewUi() 为 false），
 * 表现为只有最近任务里的 Dock 才会变圆角。现在不再做这个区分，全部按滑杆值绘制。
 */
class DockCornerRadius(context: Context) : ModPack(context) {

    private var radiusDp = SYSTEM_DEFAULT_DP
    private val appliedByRenderer = java.util.WeakHashMap<Any, Float>()
    private var lastContext: Any? = null
    private var lastPrefRead = 0L
    private val logged = HashSet<String>()
    private val activeDrawRadius = ThreadLocal<Float?>()

    override fun updatePrefs(vararg key: String) {
        readPrefs()
        if (key.firstOrNull() == DOCK_CORNER_RADIUS) requestRedraw()
    }

    private fun readPrefs() {
        val next = Xprefs.getSliderInt(DOCK_CORNER_RADIUS, SYSTEM_DEFAULT_DP).coerceIn(0, MAX_DP)
        if (next != radiusDp) {
            radiusDp = next
            appliedByRenderer.clear()
        }
    }

    /** 每秒最多回读一次设置：绕开 remote-prefs 本地快照的初始化延迟 */
    private fun refreshPrefsIfStale() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPrefRead < 1000L) return
        lastPrefRead = now
        runCatching { readPrefs() }
    }

    /** 滑杆动完让任务栏重画一帧，否则可能要等下一次手势才看到效果 */
    private fun requestRedraw() {
        val ctx = lastContext ?: return
        runCatching {
            val dragLayer = ctx.callMethodSilently("getDragLayer") as? android.view.View
            if (dragLayer != null) {
                dragLayer.postInvalidateOnAnimation()
                return
            }
            val window = ctx.callMethodSilently("getWindow") ?: return
            val decor = window.callMethodSilently("getDecorView") ?: return
            decor.callMethodSilently("postInvalidateOnAnimation")
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        findClass("com.android.launcher3.taskbar.Utilities", suppressError = true)
            ?.hookMethod("getShapedTaskbarRadius")
            ?.suppressError()
            ?.runBefore { param ->
                activeDrawRadius.get()?.let { param.result = it }
            }

        findClass("com.android.launcher3.taskbar.TaskbarBackgroundRenderer", suppressError = true)
            ?.hookMethod("draw")
            ?.suppressError()
            ?.runAround(
                before = { param ->
                    activeDrawRadius.remove()
                    val renderer = param.thisObject ?: return@runAround
                    refreshPrefsIfStale()
                    val context = renderer.getFieldSilently("context") ?: return@runAround
                    lastContext = context

                    val wanted = mContext.toPx(radiusDp).toFloat()
                    val barHeight =
                        (renderer.getFieldSilently("transientBackgroundBounds") as? Rect)?.height() ?: 0
                    // 半径不能超过条高的一半，否则角部路径会翻过来
                    val target = if (barHeight > 0) wanted.coerceAtMost(barHeight / 2f) else wanted
                    activeDrawRadius.set(target)

                    val full = (renderer.getFieldSilently("fullCornerRadius") as? Float) ?: 0f
                    if (full > 1f && appliedByRenderer[renderer] != target) {
                        appliedByRenderer[renderer] = target
                        runCatching {
                            val m = renderer.javaClass.getMethod(
                                "setCornerRoundness",
                                java.lang.Float.TYPE
                            )
                            m.isAccessible = true
                            m.invoke(renderer, target / full)
                        }
                        if (logged.add("radius:${radiusDp}:$target:${System.identityHashCode(renderer)}")) {
                            log(
                                "DockCornerRadius",
                                "radius ${radiusDp}dp -> ${target}px (full=$full bar=$barHeight " +
                                        "id=${System.identityHashCode(renderer)})"
                            )
                        }
                    }
                },
                after = {
                    activeDrawRadius.remove()
                }
            )
    }

    private companion object {
        /** 与系统的 taskbar_background_corner_radius 一致（本机 40px / 密度 2.5 = 16dp） */
        const val SYSTEM_DEFAULT_DP = 16
        const val MAX_DP = 28
    }
}
