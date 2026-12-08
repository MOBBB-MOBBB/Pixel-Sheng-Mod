package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import android.view.View
import java.util.WeakHashMap

/**
 * 淡入淡出显示/隐藏。
 *
 * 每帧的 preDraw 都会调用，所以必须幂等：只有"目标状态变了"才启动动画，否则会把
 * 正在进行中的动画反复打断（表现为闪一下）。
 */
object ViewFade {

    const val DURATION_MS = 180L

    private val targets = WeakHashMap<View, Boolean>()

    fun fadeTo(view: View, visible: Boolean, duration: Long = DURATION_MS) {
        if (targets[view] == visible) return
        targets[view] = visible

        view.animate().cancel()

        if (visible) {
            if (view.visibility != View.VISIBLE) {
                view.visibility = View.VISIBLE
                view.alpha = 0f
            }
            view.animate().alpha(1f).setDuration(duration).start()
            return
        }

        if (view.visibility != View.VISIBLE) return

        view.animate()
            .alpha(0f)
            .setDuration(duration)
            .withEndAction {
                if (targets[view] != true) {
                    view.visibility = View.GONE
                    view.alpha = 1f
                }
            }
            .start()
    }

    fun forget(view: View) {
        targets.remove(view)
    }
}
