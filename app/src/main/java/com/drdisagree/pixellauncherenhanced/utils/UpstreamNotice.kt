package com.drdisagree.pixellauncherenhanced.utils

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.core.content.edit
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.net.toUri
import androidx.core.widget.TextViewCompat
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.google.android.material.color.MaterialColors
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

/**
 * First-launch open-source notice.
 *
 * The app is a fork of PixelLauncherEnhanced by Mahmud0808 (DrDisagree), which is licensed
 * under GPL-3.0. GPL-3.0 allows redistribution, but requires keeping the copyright notice,
 * marking modifications with a date and pointing to the source. This helper shows that
 * information once, right after the first launch, and remembers it was shown.
 */
object UpstreamNotice {

    const val AUTHOR_URL = "https://github.com/Mahmud0808"
    const val REPO_URL = "https://github.com/Mahmud0808/PixelLauncherEnhanced"
    const val FORK_REPO_URL = "https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod"

    private const val PREFS = "first_run"
    private const val KEY_SEEN = "upstream_notice_seen"
    private const val AVATAR_DP = 48

    fun shouldShow(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SEEN, false)

    fun markShown(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_SEEN, true)
        }
    }

    fun openProject(context: Context) {
        openUrl(context, REPO_URL)
    }

    fun openForkProject(context: Context) {
        openUrl(context, FORK_REPO_URL)
    }

    private fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: Exception) {
            // No browser installed; the repository URL is visible in the dialog anyway.
        }
    }

    /**
     * Author card shown under the dialog message: round avatar + nickname + repository line.
     */
    fun authorView(context: Context): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpToPx(24), dpToPx(8), dpToPx(24), dpToPx(8))

        addView(
            ImageView(context).apply {
                contentDescription = context.getString(R.string.upstream_author_name)
                setImageDrawable(
                    RoundedBitmapDrawableFactory.create(
                        context.resources,
                        BitmapFactory.decodeResource(context.resources, R.drawable.author_avatar)
                    ).apply { isCircular = true }
                )
            },
            LinearLayout.LayoutParams(dpToPx(AVATAR_DP), dpToPx(AVATAR_DP))
        )

        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(16), 0, 0, 0)

                addView(TextView(context).apply {
                    text = context.getString(R.string.upstream_author_name)
                    TextViewCompat.setTextAppearance(this, resolve(context, MaterialR.attr.textAppearanceTitleMedium))
                    setTextColor(MaterialColors.getColor(this, MaterialR.attr.colorOnSurface))
                })

                addView(TextView(context).apply {
                    text = context.getString(R.string.upstream_notice_repo)
                    TextViewCompat.setTextAppearance(this, resolve(context, MaterialR.attr.textAppearanceBodySmall))
                    setTextColor(MaterialColors.getColor(this, AppCompatR.attr.colorPrimary))
                    paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                    setOnClickListener { openProject(context) }
                })

                addView(TextView(context).apply {
                    text = context.getString(R.string.upstream_notice_meta)
                    TextViewCompat.setTextAppearance(this, resolve(context, MaterialR.attr.textAppearanceBodySmall))
                    setTextColor(MaterialColors.getColor(this, MaterialR.attr.colorOnSurfaceVariant))
                })

                addView(TextView(context).apply {
                    text = context.getString(R.string.upstream_notice_fork)
                    TextViewCompat.setTextAppearance(this, resolve(context, MaterialR.attr.textAppearanceBodySmall))
                    setTextColor(MaterialColors.getColor(this, AppCompatR.attr.colorPrimary))
                    paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                    setOnClickListener { openForkProject(context) }
                })
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
    }

    private fun resolve(context: Context, @AttrRes attr: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return value.resourceId
    }
}
