package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_ALWAYS_SHOW_CLEAR_ALL
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.Reflection
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import java.lang.ref.WeakReference
import java.lang.reflect.Method

/**
 * 总是显示"清除所有"按钮。
 *
 * 原生实现里，最近任务的清除按钮是一个叠在任务卡片左侧的 ClearAllButton，
 * 它的可见性完全由 alpha 驱动（RecentsView.isClearAllHidden = alpha != 1），
 * 而且只有把任务列表滑到最左边才会被点亮；在平板上更糟，RecentsState 的
 * getVisibleElements 根本不会点亮 CLEAR_ALL_BUTTON，原生按钮一直是 GONE，
 * 所以"不滑到最左也能清除任务"没法靠改原生按钮实现。
 *
 * 这里的做法：hook RecentsView.onAttachedToWindow，把自绘按钮加进它的容器
 * （DragLayer，FrameLayout），左侧垂直居中；每帧根据"最近任务是否显示中"
 * 和"原生按钮是否已经出现"来决定自己的可见性，点击直接调用
 * RecentsView.dismissAllTasks(View)。
 */
class AlwaysShowClearAllButton(context: Context) : ModPack(context) {

    private var alwaysShow = false
    private var recentsViewRef: WeakReference<View>? = null
    private var overlayButtonRef: WeakReference<TextView>? = null
    private var nativeButtonRef: WeakReference<TextView>? = null
    private var dismissAllTasks: Method? = null
    private var observerInstalled = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply { alwaysShow = getBoolean(RECENTS_ALWAYS_SHOW_CLEAR_ALL, false) }

        if (key.firstOrNull() == RECENTS_ALWAYS_SHOW_CLEAR_ALL) {
            Handler(Looper.getMainLooper()).post { syncVisibility() }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val recentsViewClass = findClass("com.android.quickstep.views.RecentsView") ?: return

        dismissAllTasks = Reflection.findMethodBestMatch(
            recentsViewClass,
            "dismissAllTasks",
            View::class.java
        )

        recentsViewClass
            .hookMethod("onAttachedToWindow")
            .runAfter { param ->
                val recentsView = param.thisObject as? View ?: return@runAfter

                recentsViewRef = WeakReference(recentsView)
                attachOverlayButton(recentsView)
            }
    }

    private fun attachOverlayButton(recentsView: View) {
        val container = findContainer(recentsView) ?: return

        val existing = overlayButtonRef?.get()
        if (existing?.parent === container) {
            installObserver(container)
            syncVisibility()
            return
        }

        existing?.let { (it.parent as? ViewGroup)?.removeView(it) }

        runCatching {
            val button = buildButton(recentsView, container)
            container.addView(
                button,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.START or Gravity.CENTER_VERTICAL
                ).apply { marginStart = dp(28) }
            )
            overlayButtonRef = WeakReference(button)
        }

        installObserver(container)
        syncVisibility()
    }

    /**
     * RecentsView 本身是 DragLayer（FrameLayout）的子控件，向上找最近的 FrameLayout。
     */
    private fun findContainer(recentsView: View): ViewGroup? {
        var parent: ViewGroup? = recentsView.parent as? ViewGroup
        var depth = 0

        while (parent != null && parent !is FrameLayout && depth < 4) {
            parent = parent.parent as? ViewGroup
            depth++
        }

        return parent
    }

    @SuppressLint("DiscouragedApi", "UseCompatLoadingForDrawables")
    private fun buildButton(recentsView: View, container: ViewGroup): TextView {
        val stock = resolveStockButton(recentsView)
        val child = TextView(container.context)

        child.id = View.generateViewId()
        child.text = stock?.text?.takeIf { it.isNotEmpty() }
            ?: modRes.getString(R.string.recents_clear_all)
        child.gravity = Gravity.CENTER
        child.isClickable = true
        child.isFocusable = true
        child.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        child.setPadding(dp(20), dp(12), dp(20), dp(12))
        child.minWidth = dp(96)
        child.minHeight = dp(48)
        child.elevation = dp(2).toFloat()

        if (stock != null) {
            child.setTextColor(stock.textColors)
            child.setTextSize(TypedValue.COMPLEX_UNIT_PX, stock.textSize)
            child.typeface = stock.typeface ?: Typeface.DEFAULT
            child.letterSpacing = stock.letterSpacing
            stock.background?.constantState?.newDrawable()?.mutate()?.let { drawable ->
                child.background = drawable
            }
        }

        if (child.background == null) {
            child.background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(0x3F, 0xFF, 0xFF, 0xFF))
            }
        }

        child.setOnClickListener { view ->
            val target = recentsViewRef?.get() ?: view
            runCatching { dismissAllTasks?.invoke(target, view) }
        }

        return child
    }

    private fun resolveStockButton(recentsView: View): TextView? {
        (nativeButtonRef?.get() as? TextView)?.let { return it }

        return (recentsView.callMethodSilently("getClearAllButton") as? TextView)?.also {
            nativeButtonRef = WeakReference(it)
        }
    }

    private fun installObserver(container: ViewGroup) {
        if (observerInstalled) return
        observerInstalled = true

        container.viewTreeObserver.addOnPreDrawListener(
            ViewTreeObserver.OnPreDrawListener {
                syncVisibility()
                true
            }
        )
    }

    private fun syncVisibility() {
        val button = overlayButtonRef?.get() ?: return
        val recentsView = recentsViewRef?.get() ?: return

        val shouldShow = alwaysShow &&
                recentsView.isShown &&
                recentsView.alpha > 0.99f &&
                !isStockClearAllVisible(recentsView)

        val visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (button.visibility != visibility) button.visibility = visibility

        if (visibility == View.VISIBLE) positionButton(button)
    }

    /**
     * DragLayer 用自己的 LayoutParams 重排子控件（gravity / margin 会被丢掉），
     * 所以位置改用 translation 手动对齐：左侧、垂直居中。
     */
    private fun positionButton(button: View) {
        val container = button.parent as? View ?: return
        if (button.height == 0 || container.height == 0) return

        val targetLeft = dp(32)
        val targetTop = ((container.height - button.height) / 2).coerceAtLeast(dp(24))

        val dx = (targetLeft - button.left).toFloat()
        val dy = (targetTop - button.top).toFloat()

        if (button.translationX != dx) button.translationX = dx
        if (button.translationY != dy) button.translationY = dy
    }

    private fun isStockClearAllVisible(recentsView: View): Boolean {
        val stock = resolveStockButton(recentsView) ?: return false

        return stock.isShown && stock.alpha >= 1f
    }

    private fun dp(value: Int): Int {
        return (value * mContext.resources.displayMetrics.density).toInt()
    }
}
