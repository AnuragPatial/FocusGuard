package com.example.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

enum class BannerTone {
    AMBER,
    RED,
    EMERALD
}

/**
 * Displays a compact, non-blocking pill banner using Android's supported
 * TYPE_ACCESSIBILITY_OVERLAY window type attached to the AccessibilityService context.
 * Does NOT require SYSTEM_ALERT_WINDOW.
 */
class AccessibilityOverlayController(
    private val serviceContext: Context
) {
    private val windowManager =
        serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeBannerView: View? = null

    private val dismissRunnable = Runnable { dismissBannerInternal() }

    fun showCompactBanner(
        title: String,
        subtitle: String,
        tone: BannerTone,
        durationMillis: Long = 4_500L
    ) {
        mainHandler.post {
            dismissBannerInternal()
            val banner = buildBannerView(title, subtitle, tone)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(44)
            }

            runCatching {
                windowManager.addView(banner, params)
                activeBannerView = banner
                mainHandler.postDelayed(dismissRunnable, durationMillis)
            }
        }
    }

    fun dismissBanner() {
        mainHandler.post { dismissBannerInternal() }
    }

    private fun dismissBannerInternal() {
        mainHandler.removeCallbacks(dismissRunnable)
        activeBannerView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
            activeBannerView = null
        }
    }

    private fun buildBannerView(title: String, subtitle: String, tone: BannerTone): View {
        val accentColor = when (tone) {
            BannerTone.AMBER -> Color.parseColor("#F59E0B")
            BannerTone.RED -> Color.parseColor("#EF4444")
            BannerTone.EMERALD -> Color.parseColor("#10B981")
        }

        val container = LinearLayout(serviceContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(18), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F2171A21"))
                setStroke(dp(1), accentColor)
            }
            elevation = dp(6).toFloat()
        }

        val dot = View(serviceContext).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(12)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentColor)
            }
        }

        val textColumn = LinearLayout(serviceContext).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleView = TextView(serviceContext).apply {
            text = title
            setTextColor(Color.parseColor("#F3F5F8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }

        val subtitleView = TextView(serviceContext).apply {
            text = subtitle
            setTextColor(Color.parseColor("#B5BDCB"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
        }

        textColumn.addView(titleView)
        textColumn.addView(subtitleView)
        container.addView(dot)
        container.addView(textColumn)
        return container
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            serviceContext.resources.displayMetrics
        ).toInt()
    }
}
