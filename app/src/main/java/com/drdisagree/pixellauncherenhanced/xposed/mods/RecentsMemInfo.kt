package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_MEMINFO
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_MEMINFO_CHIP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_MEMINFO_ZRAM
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.core.RootProxyClient.connectRootProxy
import com.drdisagree.pixellauncherenhanced.xposed.core.RootProxyClient.enqueueProxyCommand
import com.drdisagree.pixellauncherenhanced.xposed.hook.MethodHookHelper
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ViewFade
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * 最近任务底部的内存信息。
 *
 * 位置：概览（DragLayer）的右上角。DragLayer 会用自己的 LayoutParams 重排子控件，
 * gravity/margin 不一定生效，所以位置靠 translation 手动对齐，每个 preDraw 覆盖一次。
 *
 * 显示时机：只有 RecentsView 真正处于"可见的概览"状态才淡入；桌面上那个常驻的
 * action 容器不会参与，避免内存信息跟到桌面。
 */
class RecentsMemInfo(context: Context) : ModPack(context) {

    private var showMemInfo = false
    private var showZram = false
    private var showChip = false
    private var memInfoViewRef: WeakReference<MemInfoView>? = null
    private var recentsViewRef: WeakReference<View>? = null

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            showMemInfo = getBoolean(RECENTS_MEMINFO, false)
            showZram = getBoolean(RECENTS_MEMINFO_ZRAM, false)
            showChip = getBoolean(RECENTS_MEMINFO_CHIP, false)
        }

        when (key.firstOrNull()) {
            RECENTS_MEMINFO,
            RECENTS_MEMINFO_ZRAM,
            RECENTS_MEMINFO_CHIP -> memInfoViewRef?.get()?.applyPrefs()
        }

        if (showMemInfo) connectRootProxy()
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val recentsView = findClass("com.android.quickstep.views.RecentsView", suppressError = true)

        recentsView
            ?.hookMethod("onAttachedToWindow")
            ?.suppressError()
            ?.runAfter { param ->
                val view = param.thisObject as? View ?: return@runAfter
                recentsViewRef = WeakReference(view)
                hookTransitions(view)
                attachMemInfo(view)
            }
    }

    private var transitionsHooked = false

    /**
     * 状态切换回调不一定声明在 RecentsView 本身（本机在子类里），
     * 在基类上按名字找不到就会静默失效，所以拿到实例后沿类层次挂到真正的声明处。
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
                            val info = memInfoViewRef?.get()
                            if (info?.isShowing() == true) {
                                overviewLeaving = true
                                info.syncVisibility()
                            }
                        }
                    } else {
                        MethodHookHelper(method).runAfter {
                            overviewLeaving = false
                            memInfoViewRef?.get()?.syncVisibility()
                        }
                    }
                }

            type = type.superclass
        }
    }

    private var overviewLeaving = false

    private fun attachMemInfo(recentsView: View) {
        val container = findContainer(recentsView) ?: return

        val existing = memInfoViewRef?.get()
        if (existing != null && existing.parent === container) {
            existing.applyPrefs()
            return
        }

        existing?.let { (it.parent as? ViewGroup)?.removeView(it) }

        val view = MemInfoView(container.context, container)
        container.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        )
        memInfoViewRef = WeakReference(view)
        log("meminfo: attached to ${container.javaClass.simpleName} (enabled=$showMemInfo)")
        view.applyPrefs()
    }

    /** RecentsView 是 DragLayer（FrameLayout）的子控件，向上找最近的 FrameLayout。 */
    private fun findContainer(recentsView: View): ViewGroup? {
        var parent: ViewGroup? = recentsView.parent as? ViewGroup
        var depth = 0

        while (parent != null && parent !is FrameLayout && depth < 4) {
            parent = parent.parent as? ViewGroup
            depth++
        }

        return parent
    }

    @SuppressLint("ViewConstructor")
    private inner class MemInfoView(context: Context, private val container: View) : TextView(context) {

        private val activityManager = context.getSystemService(ActivityManager::class.java)
        private val memoryInfo = ActivityManager.MemoryInfo()
        private val totalResult = formatTotalMemory()
        private val textColor = overviewButtonColor()
        private var handler: Handler? = null
        private val worker = MemoryWorker(this)

        init {
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP)
            gravity = Gravity.CENTER
            alpha = 1f
            visibility = GONE
            setOnClickListener { openRunningServices() }
        }

        fun applyPrefs() {
            background = if (showChip) actionButtonBackground() ?: chipBackground() else null
            val horizontal = if (showChip) dp(CHIP_PADDING_HORIZONTAL_DP) else 0
            val vertical = if (showChip) dp(CHIP_PADDING_VERTICAL_DP) else 0
            setPadding(horizontal, vertical, horizontal, vertical)
            syncVisibility()
            positionAtTopEnd()
            if (showMemInfo) refreshText()
            if (isAggregatedVisible && showMemInfo) restartMonitoring() else stopMonitoring()
        }

        /** 只有"最近任务真正显示中"才露出文字；桌面、抽屉里 RecentsView 不可见，必须藏起来。 */
        fun syncVisibility() {
            val visible = showMemInfo && isOverviewVisible()
            ViewFade.fadeTo(this, visible)
            if (visible) positionAtTopEnd()
        }

        fun isShowing(): Boolean = visibility == View.VISIBLE && alpha > 0f && isShown

        private fun isOverviewVisible(): Boolean {
            if (overviewLeaving) return false

            val recentsView = recentsViewRef?.get() ?: return false

            return recentsView.isShown && recentsView.visibility == View.VISIBLE
        }

        /**
         * 右上角对齐：DragLayer 忽略 gravity/margin，用 translation 落位。
         * 顶部让出状态栏高度，右侧留 END_GAP_DP。
         */
        fun positionAtTopEnd() {
            val parentView = parent as? View ?: return
            if (parentView.width == 0 || width == 0) return

            val targetLeft = parentView.width - width - dp(END_GAP_DP)
            val targetTop = statusBarHeight() + dp(TOP_GAP_DP)

            val dx = (targetLeft - left).toFloat()
            val dy = (targetTop - top).toFloat()

            if (translationX != dx) translationX = dx
            if (translationY != dy) translationY = dy
        }

        private fun statusBarHeight(): Int {
            val insets = container.rootWindowInsets
                ?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())
                ?.top
                ?: 0

            return if (insets > 0) insets else dp(STATUS_BAR_FALLBACK_DP)
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            positionAtTopEnd()
            return super.onApplyWindowInsets(insets)
        }

        private var isAggregatedVisible = false

        override fun onVisibilityAggregated(isVisible: Boolean) {
            super.onVisibilityAggregated(isVisible)
            isAggregatedVisible = isVisible
            if (isVisible && showMemInfo) startMonitoring() else stopMonitoring()
        }

        private val actionButtonsId by lazy {
            container.resources.getIdentifier("action_buttons", "id", container.context.packageName)
        }

        private val actionButtons: View?
            get() = actionButtonsId.takeIf { it != 0 }?.let { container.findViewById(it) }
                ?: container.getFieldSilently("mActionButtons") as? View

        private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
            positionAtTopEnd()
            syncVisibility()
            true
        }

        private fun refreshText() {
            val text = runCatching { buildText() }.getOrNull() ?: return
            setText(text)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            positionAtTopEnd()
            syncVisibility()
            refreshText()
            startTicker()
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            tickHandler.removeCallbacks(ticker)
            ViewFade.forget(this)
            stopMonitoring()
            super.onDetachedFromWindow()
        }

        /**
         * 概览静止时不会再有新帧，preDraw 不再触发；用 250ms 的轻量轮询保证
         * "进概览就淡入、回桌面就淡出"不会错过判定。
         */
        private val tickHandler = Handler(Looper.getMainLooper())

        private val ticker = object : Runnable {
            override fun run() {
                positionAtTopEnd()
                syncVisibility()
                tickHandler.postDelayed(this, SYNC_INTERVAL_MS)
            }
        }

        private fun startTicker() {
            tickHandler.removeCallbacks(ticker)
            tickHandler.post(ticker)
        }

        private fun restartMonitoring() {
            stopMonitoring()
            if (showMemInfo) startMonitoring()
        }

        private fun startMonitoring() {
            if (handler != null) return
            handler = Handler(workerLooper()).also { it.post(worker) }
        }

        private fun stopMonitoring() {
            handler?.removeCallbacks(worker)
            handler = null
        }

        private fun formatTotalMemory(): String {
            activityManager?.getMemoryInfo(memoryInfo)
            val totalGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            return "${roundToKnownRamSize(totalGb)} GB"
        }

        private fun roundToKnownRamSize(memoryGb: Double): Int {
            if (memoryGb <= 0) return 1
            return KNOWN_RAM_SIZES.firstOrNull { memoryGb <= it } ?: KNOWN_RAM_SIZES.last()
        }

        private fun freeMemory(): Long {
            val meminfo = readMemInfo()
            val free = meminfo["MemFree"] ?: 0L
            val cached = (meminfo["Buffers"] ?: 0L) +
                    (meminfo["Cached"] ?: 0L) +
                    (meminfo["KReclaimable"] ?: meminfo["SReclaimable"] ?: 0L) -
                    (meminfo["Mapped"] ?: 0L)

            return (free + cached.coerceAtLeast(0L)) * 1024L + totalBackgroundMemory()
        }

        private fun readMemInfo(): Map<String, Long> = runCatching {
            File("/proc/meminfo").readLines().mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                val name = parts.getOrNull(0)?.removeSuffix(":") ?: return@mapNotNull null
                val value = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                name to value
            }.toMap()
        }.getOrDefault(emptyMap())

        private fun totalBackgroundMemory(): Long {
            val processes = runCatching { activityManager?.runningAppProcesses }.getOrNull().orEmpty()
            if (processes.isEmpty()) return 0L

            val memoryInfos = runCatching {
                activityManager?.getProcessMemoryInfo(processes.map { it.pid }.toIntArray())
            }.getOrNull() ?: return 0L

            return processes.indices.sumOf { index ->
                if (processes[index].importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED) {
                    (memoryInfos.getOrNull(index)?.totalPss ?: 0) * 1024L
                } else 0L
            }
        }

        private fun zramSize(): Long {
            if (!showZram) return 0L

            runCatching { File("/sys/block/zram0/disksize").readText().trim().toLong() }
                .getOrNull()
                ?.takeIf { it > 0 }
                ?.let { return it }

            return runCatching {
                File("/proc/swaps").readLines()
                    .firstOrNull { it.contains("zram0") }
                    ?.split(Regex("\\s+"))
                    ?.getOrNull(2)
                    ?.toLongOrNull()
                    ?.times(1024L)
            }.getOrNull() ?: 0L
        }

        fun buildText(): String {
            val available = Formatter.formatShortFileSize(context, freeMemory())
            val zram = zramSize()
            val total = if (zram > 0) "$totalResult + ${Formatter.formatShortFileSize(context, zram)}" else totalResult
            return String.format(Locale.getDefault(), modRes.getString(R.string.meminfo_text), available, total)
        }

        fun postText(text: String) {
            post { setText(text) }
        }

        fun reschedule(task: Runnable) {
            handler?.let {
                it.removeCallbacks(task)
                it.postDelayed(task, REFRESH_INTERVAL_MS)
            }
        }

        val isMonitoring: Boolean
            get() = handler != null

        private fun openRunningServices() {
            enqueueProxyCommand { proxy ->
                val output = proxy.runCommand(RUNNING_SERVICES_COMMAND).joinToString(" ")
                if (output.contains("Error", ignoreCase = true) || output.contains("Exception")) {
                    post { openAppList() }
                }
            }
        }

        private fun openAppList() {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            } catch (_: ActivityNotFoundException) {
            }
        }

        @SuppressLint("DiscouragedApi")
        private fun overviewButtonColor(): Int {
            val id = context.resources.getIdentifier("overview_button", "color", context.packageName)
            return if (id != 0) context.getColor(id) else currentTextColor
        }

        private fun actionButtonBackground(): Drawable? {
            val buttons = actionButtons as? ViewGroup ?: return null
            val reference = (0 until buttons.childCount)
                .map { buttons.getChildAt(it) }
                .firstOrNull { it is Button && it.background != null }
                ?: return null

            return reference.background.constantState?.newDrawable(resources)?.mutate()
        }

        private fun chipBackground() = GradientDrawable().apply {
            cornerRadius = dp(CHIP_RADIUS_DP).toFloat()
            setColor(ColorUtils.setAlphaComponent(textColor, CHIP_ALPHA))
        }

        private fun dp(value: Int): Int =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
    }

    private class MemoryWorker(view: MemInfoView) : Runnable {
        private val viewRef = WeakReference(view)

        override fun run() {
            val view = viewRef.get() ?: return
            if (!view.isMonitoring) return

            runCatching { view.buildText() }.getOrNull()?.let { view.postText(it) }
            view.reschedule(this)
        }
    }

    companion object {
        private const val TEXT_SIZE_SP = 12f
        private const val TOP_GAP_DP = 5
        private const val END_GAP_DP = 28
        private const val STATUS_BAR_FALLBACK_DP = 24
        private const val CHIP_PADDING_HORIZONTAL_DP = 12
        private const val CHIP_PADDING_VERTICAL_DP = 4
        private const val CHIP_RADIUS_DP = 100
        private const val CHIP_ALPHA = 38
        private const val SYNC_INTERVAL_MS = 100L
        private const val REFRESH_INTERVAL_MS = 3000L
        private const val RUNNING_SERVICES_COMMAND = "am start -n com.android.settings/.SubSettings " +
                "--es :settings:show_fragment com.android.settings.applications.RunningServices"
        private val KNOWN_RAM_SIZES = intArrayOf(1, 2, 3, 4, 6, 8, 10, 12, 16, 24, 32, 48, 64)

        @Volatile
        private var workerThread: HandlerThread? = null

        private fun workerLooper(): Looper = workerThread?.looper ?: synchronized(this) {
            workerThread?.looper ?: HandlerThread("PLEMemInfo").also {
                it.start()
                workerThread = it
            }.looper
        }
    }
}
