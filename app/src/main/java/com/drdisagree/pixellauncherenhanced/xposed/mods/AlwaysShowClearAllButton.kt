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
import com.drdisagree.pixellauncherenhanced.xposed.hook.MethodHookHelper
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ViewFade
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
            Handler(Looper.getMainLooper()).post {
                if (!alwaysShow) restoreStockClearAll()
                syncVisibility()
            }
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
                hookTransitions(recentsView)
                attachOverlayButton(recentsView)
            }

        // 退场动画期间 RecentsView 仍然 isShown + VISIBLE，visibility 要到动画结束才翻，
        // 只靠它会让按钮在桌面上多停留一截。改为在状态切换开始时（还在显示就说明是退场）
        // 立刻淡出，入场照旧由轮询点亮。
    }

    private var transitionsHooked = false

    /**
     * `onStateTransitionStart` 不一定声明在 RecentsView 自己身上（本机在子类里），
     * 按名字在基类上找不到就静默不生效，所以拿到实例后沿类层次逐个声明处挂。
     */
    private fun hookTransitions(recentsView: View) {
        if (transitionsHooked) return
        transitionsHooked = true

        var type: Class<*>? = recentsView.javaClass
        while (type != null) {
            type.declaredMethods
                .filter { it.name == "onStateTransitionStart" || it.name == "onStateTransitionComplete" }
                .forEach { method ->
                    if (method.name == "onStateTransitionStart") {
                        MethodHookHelper(method).runBefore {
                            val button = overlayButtonRef?.get() ?: return@runBefore
                            val showing = button.visibility == View.VISIBLE &&
                                    button.alpha > 0f && button.isShown
                            if (showing) {
                                overviewLeaving = true
                                syncVisibility()
                            }
                        }
                    } else {
                        MethodHookHelper(method).runAfter {
                            overviewLeaving = false
                            syncVisibility()
                        }
                    }
                }

            type = type.superclass
        }
    }

    private var overviewLeaving = false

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
        nativeButtonRef?.get()?.let { return it }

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

        startTicker()
    }

    /**
     * 概览是"状态动画驱动"的：静止时没有新帧，preDraw 不会再来，单靠它会在打开动画的
     * 最后一帧错过判定，按钮就一直藏着。用 250ms 的轻量轮询兜底（只读几个属性）。
     */
    private fun startTicker() {
        tickHandler.removeCallbacks(ticker)
        tickHandler.post(ticker)
    }

    private val tickHandler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            syncVisibility()
            tickHandler.postDelayed(this, SYNC_INTERVAL_MS)
        }
    }

    private fun syncVisibility() {
        val recentsView = recentsViewRef?.get() ?: return

        // 打开本功能时把原生的 ClearAllButton 藏起来：它只会在列表滑到最左边时点亮，
        // 位置和自定义按钮并不一致，两侧都显示就会看到按钮"跳位置"。
        if (alwaysShow) hideStockClearAll(recentsView)

        val button = overlayButtonRef?.get() ?: return

        val shouldShow = alwaysShow &&
                !overviewLeaving &&
                recentsView.isShown &&
                recentsView.visibility == View.VISIBLE &&
                !isStockClearAllVisible(recentsView)

        ViewFade.fadeTo(button, shouldShow)
        if (shouldShow || button.visibility == View.VISIBLE) positionButton(button)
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

    /**
     * 隐藏原生按钮。用 INVISIBLE + alpha 0 双保险：launcher 会在滚动时反复写 alpha，
     * 每帧的 preDraw 会把我们的设置盖回去。
     */
    private fun hideStockClearAll(recentsView: View) {
        val stock = resolveStockButton(recentsView) ?: return

        if (stock.visibility != View.INVISIBLE) stock.visibility = View.INVISIBLE
        if (stock.alpha != 0f) stock.alpha = 0f
    }

    /**
     * 功能关闭时把原生按钮交还给 launcher：可见但 alpha 归零，由它自己在滚动时点亮。
     */
    private fun restoreStockClearAll() {
        val recentsView = recentsViewRef?.get() ?: return
        val stock = resolveStockButton(recentsView) ?: return

        if (stock.visibility != View.VISIBLE) stock.visibility = View.VISIBLE
        if (stock.alpha != 0f) stock.alpha = 0f
    }

    private fun dp(value: Int): Int {
        return (value * mContext.resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val SYNC_INTERVAL_MS = 100L
    }
}
