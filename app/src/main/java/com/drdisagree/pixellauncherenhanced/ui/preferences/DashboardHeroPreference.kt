package com.drdisagree.pixellauncherenhanced.ui.preferences

import androidx.appcompat.R as AppCompatR
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER3_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.PIXEL_LAUNCHER_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.XPOSED_HOOK_CHECK
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.ui.widgets.LauncherPreviewView
import com.drdisagree.pixellauncherenhanced.utils.LauncherUtils.restartLauncher
import com.drdisagree.pixellauncherenhanced.utils.LauncherUtils.restartSystemUi
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as MaterialR

class DashboardHeroPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    init {
        layoutResource = R.layout.preference_dashboard_hero
        isSelectable = false
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val root = holder.itemView
        val active = RPrefs.getBoolean(XPOSED_HOOK_CHECK, false)

        bindStatus(root, active)
        bindLauncher(root)
        bindSurface(root, active)
        bindButtonLayout(root)

        root.findViewById<TextView>(R.id.status_detail).apply {
            visibility = if (active) View.GONE else View.VISIBLE
            setText(
                if (HookCheckPreference.bootlooped) R.string.xposed_module_bootlooped_desc
                else R.string.xposed_module_disabled_desc
            )
        }
        root.findViewById<MaterialButton>(R.id.restart_button).setOnClickListener {
            context.restartLauncher()
        }
        root.findViewById<MaterialButton>(R.id.restart_systemui_button).setOnClickListener {
            context.restartSystemUi()
        }
        root.findViewById<ImageButton>(R.id.status_info).apply {
            visibility = if (active) View.GONE else View.VISIBLE
            imageTintList = ColorStateList.valueOf(MaterialColors.getColor(root, MaterialR.attr.colorOnErrorContainer))
            setOnClickListener { HookCheckPreference.showHelp(context) }
        }
        root.findViewById<LauncherPreviewView>(R.id.launcher_preview).refresh()
    }

    /**
     * 手机（窄屏）上两个按钮并排会被压缩到显示不全，这里改成上下两行各占满宽度；
     * 平板等宽屏并排显示，且两个按钮取相同的宽度（等于两者文字宽度中的较大值）。
     */
    private fun bindButtonLayout(root: View) {
        val row = root.findViewById<LinearLayout>(R.id.restart_buttons) ?: return
        val stacked = row.resources.configuration.screenWidthDp < COMPACT_WIDTH_DP
        row.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL

        val buttons = listOf(R.id.restart_button, R.id.restart_systemui_button)
            .mapNotNull { row.findViewById<MaterialButton>(it) }
        val gap = (BUTTON_GAP_DP * row.resources.displayMetrics.density).toInt()

        buttons.forEachIndexed { index, button ->
            val params = button.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            val margin = if (index == 0) 0 else gap

            params.height = LinearLayout.LayoutParams.WRAP_CONTENT
            params.weight = 0f
            if (stacked) {
                params.width = LinearLayout.LayoutParams.MATCH_PARENT
                params.topMargin = margin
                params.marginStart = 0
            } else {
                params.width = LinearLayout.LayoutParams.WRAP_CONTENT
                params.topMargin = 0
                params.marginStart = margin
            }
            button.layoutParams = params
        }

        row.requestLayout()

        if (!stacked) {
            // 先按文字自然宽度排一次，量出两者中较宽的那个，再把两个都设成同一宽度
            row.post {
                val widest = buttons.maxOfOrNull { it.width } ?: 0
                if (widest <= 0) return@post
                buttons.forEach { button ->
                    val params = button.layoutParams as LinearLayout.LayoutParams
                    if (params.width != widest) {
                        params.width = widest
                        button.layoutParams = params
                    }
                }
            }
        }
    }

    private fun bindStatus(root: View, active: Boolean) {
        root.findViewById<TextView>(R.id.status_text).apply {
            setText(if (active) R.string.dashboard_status_active else R.string.dashboard_status_inactive)
            setTextColor(
                MaterialColors.getColor(
                    root,
                    if (active) AppCompatR.attr.colorPrimary else AppCompatR.attr.colorError
                )
            )
        }
    }

    private fun bindSurface(root: View, active: Boolean) {
        val surface = MaterialColors.getColor(
            root,
            if (active) MaterialR.attr.colorSurfaceContainer else MaterialR.attr.colorErrorContainer
        )
        val content = MaterialColors.getColor(
            root,
            if (active) MaterialR.attr.colorOnSurface else MaterialR.attr.colorOnErrorContainer
        )
        val secondary = MaterialColors.getColor(
            root,
            if (active) MaterialR.attr.colorOnSurfaceVariant else MaterialR.attr.colorOnErrorContainer
        )

        root.findViewById<MaterialCardView>(R.id.hero_card).apply {
            setCardBackgroundColor(surface)
            if (active) {
                setOnClickListener(null)
                isClickable = false
            } else {
                setOnClickListener { HookCheckPreference.showHelp(context) }
            }
        }
        root.findViewById<TextView>(R.id.launcher_name).setTextColor(content)
        root.findViewById<TextView>(R.id.launcher_version).setTextColor(content)
        root.findViewById<TextView>(R.id.status_detail).setTextColor(secondary)
        if (!active) root.findViewById<TextView>(R.id.status_text).setTextColor(content)
        root.findViewById<LauncherPreviewView>(R.id.launcher_preview).alpha = if (active) 1f else INACTIVE_PREVIEW_ALPHA

        applyButtonTint(root, R.id.restart_button, active)
        applyButtonTint(root, R.id.restart_systemui_button, active)
    }

    /** 模块未激活时把两个重启按钮都染成错误色，激活后恢复默认的 tonal / outlined 配色 */
    private fun applyButtonTint(root: View, buttonId: Int, active: Boolean) {
        root.findViewById<MaterialButton>(buttonId)?.apply {
            if (getTag(buttonId) == null) {
                setTag(buttonId, listOf(backgroundTintList, textColors, iconTint))
            }
            @Suppress("UNCHECKED_CAST")
            val defaults = getTag(buttonId) as List<ColorStateList?>

            if (active) {
                backgroundTintList = defaults[0]
                setTextColor(defaults[1])
                iconTint = defaults[2]
            } else {
                val onError = ColorStateList.valueOf(MaterialColors.getColor(root, MaterialR.attr.colorOnError))
                backgroundTintList = ColorStateList.valueOf(MaterialColors.getColor(root, AppCompatR.attr.colorError))
                setTextColor(onError)
                iconTint = onError
            }
        }
    }

    private fun bindLauncher(root: View) {
        val packageManager = context.packageManager
        val info = listOf(PIXEL_LAUNCHER_PACKAGE, LAUNCHER3_PACKAGE).firstNotNullOfOrNull { packageName ->
            runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        }

        root.findViewById<TextView>(R.id.launcher_name).text = info?.applicationInfo
            ?.loadLabel(packageManager)
            ?: context.getString(R.string.dashboard_launcher_missing)
        root.findViewById<TextView>(R.id.launcher_version).apply {
            visibility = if (info?.versionName != null) View.VISIBLE else View.GONE
            text = context.getString(R.string.dashboard_launcher_version, info?.versionName.orEmpty())
        }
    }

    companion object {
        private const val INACTIVE_PREVIEW_ALPHA = 0.45f

        /** 屏幕宽度低于该值（dp）视为手机，两个重启按钮改为上下排列 */
        private const val COMPACT_WIDTH_DP = 600
        private const val BUTTON_GAP_DP = 8f
    }
}
