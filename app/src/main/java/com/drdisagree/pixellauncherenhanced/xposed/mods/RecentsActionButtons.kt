package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_DISABLE_SELECTION
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_REMOVE_SCREENSHOT_BUTTON
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.MethodHookHelper
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import java.lang.ref.WeakReference

/**
 * 最近任务界面操作按钮：隐藏截图按钮 / 隐藏选择按钮并关闭预览里的图文选择。
 *
 * 之前这里还负责"把清除所有按钮塞进 OverviewActionsView"和"固定每个按钮宽度"，
 * 这两个功能依赖往原生的 action_buttons 行里注入控件；实测在很多设备（尤其是
 * 平板）上这一行会被 RecentsState.getVisibleElements 关掉，注入进去的按钮永远
 * 不显示，所以两个开关被移除，改由 [AlwaysShowClearAllButton] 单独实现常驻清除按钮。
 */
class RecentsActionButtons(context: Context) : ModPack(context) {

    private var removeScreenshotButton = false
    private var disableSelection = false
    private val hookedOverlayClasses = mutableSetOf<Class<*>>()
    private var actionButtonsRef: WeakReference<ViewGroup>? = null
    private var lastSkippedFrame = 0L

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            removeScreenshotButton = getBoolean(RECENTS_REMOVE_SCREENSHOT_BUTTON, false)
            disableSelection = getBoolean(RECENTS_DISABLE_SELECTION, false)
        }

        when (key.firstOrNull()) {
            RECENTS_REMOVE_SCREENSHOT_BUTTON,
            RECENTS_DISABLE_SELECTION -> Handler(Looper.getMainLooper()).post { updateVisibility() }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val overviewActionsViewClass = findClass("com.android.quickstep.views.OverviewActionsView")
        val taskOverlayClass = findClass(
            $$"com.android.quickstep.TaskOverlayFactory$TaskOverlay",
            suppressError = true
        )

        taskOverlayClass
            .hookConstructor()
            .runAfter { param ->
                val overlayClass = param.thisObject::class.java
                if (overlayClass == taskOverlayClass || !hookedOverlayClasses.add(overlayClass)) {
                    return@runAfter
                }

                overlayClass.declaredMethods
                    .filter {
                        it.name == "initOverlay" &&
                                it.parameterTypes.lastOrNull() == Boolean::class.javaPrimitiveType
                    }
                    .forEach { method ->
                        MethodHookHelper(method)
                            .runBefore { param2 ->
                                if (!disableSelection) return@runBefore

                                param2.args[param2.args.size - 1] = true
                            }
                    }
            }

        overviewActionsViewClass
            .hookMethod("onFinishInflate")
            .runAfter { param ->
                val container = param.thisObject as? ViewGroup ?: return@runAfter

                val row = container.getFieldSilently("mActionButtons") as? ViewGroup
                    ?: container.findViewById(
                        mContext.resources.getIdentifier(
                            "action_buttons",
                            "id",
                            mContext.packageName
                        )
                    )

                if (row != null) {
                    actionButtonsRef = WeakReference(row)
                }

                updateVisibility()
            }
    }

    private val View.buttonContainer: ViewGroup?
        get() = (parent as? ViewGroup)?.takeIf { it.tag == CONTAINER_TAG }

    private fun updateVisibility() {
        val row = actionButtonsRef?.get() ?: return

        row.setHidden("action_screenshot", removeScreenshotButton)
        row.setHidden("action_select", disableSelection)
    }

    @SuppressLint("DiscouragedApi")
    private fun ViewGroup.setHidden(idName: String, hidden: Boolean) {
        val id = mContext.resources.getIdentifier(idName, "id", mContext.packageName)
        if (id == 0) return
        val view = findViewById<View>(id) ?: return

        view.setExtraField(FORCE_HIDDEN, hidden)
        val existingListener =
            view.getExtraFieldSilently(HIDE_LISTENER) as? ViewTreeObserver.OnPreDrawListener

        if (hidden) {
            if (existingListener == null) view.setExtraField(STOCK_VISIBILITY, view.visibility)
            view.visibility = View.GONE
            view.buttonContainer?.visibility = View.GONE
            if (existingListener == null) {
                val listener = ViewTreeObserver.OnPreDrawListener {
                    var changed = false
                    if (view.visibility != View.GONE) {
                        view.setExtraField(STOCK_VISIBILITY, view.visibility)
                        view.visibility = View.GONE
                        changed = true
                    }
                    view.buttonContainer?.let { container ->
                        if (container.visibility != View.GONE) {
                            container.visibility = View.GONE
                            changed = true
                        }
                    }
                    !(changed && allowSkipFrame())
                }
                view.viewTreeObserver.addOnPreDrawListener(listener)
                view.setExtraField(HIDE_LISTENER, listener)
            }
        } else if (existingListener != null) {
            view.viewTreeObserver.removeOnPreDrawListener(existingListener)
            view.setExtraField(HIDE_LISTENER, null)
            val stockVisibility =
                view.getExtraFieldSilently(STOCK_VISIBILITY) as? Int ?: View.VISIBLE
            view.visibility = stockVisibility
            view.buttonContainer?.visibility = stockVisibility
        }
    }

    private fun allowSkipFrame(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastSkippedFrame < SKIP_FRAME_COOLDOWN_MS) return false
        lastSkippedFrame = now
        return true
    }

    companion object {
        private const val CONTAINER_TAG = "action_button_container"
        private const val FORCE_HIDDEN = "pleForceHidden"
        private const val STOCK_VISIBILITY = "pleStockVisibility"
        private const val HIDE_LISTENER = "pleHideListener"
        private const val SKIP_FRAME_COOLDOWN_MS = 200L
    }
}
