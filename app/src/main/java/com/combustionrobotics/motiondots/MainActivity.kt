package com.combustionrobotics.motiondots

import android.Manifest.permission.ACTIVITY_RECOGNITION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION
import android.provider.Settings.canDrawOverlays
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin

/** One settings screen, laid out like the Vehicle Motion Cues page in iOS Settings. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var page: LinearLayout
    private lateinit var preview: DotsView

    /** Set while we wait for the user to grant what this mode needs. */
    private var wanted: Mode? = null

    private val night get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private val textColor get() = if (night) Color.WHITE else Color.BLACK
    private val cardColor get() = if (night) Color.rgb(28, 28, 30) else Color.WHITE
    private val pageColor get() = if (night) Color.BLACK else Color.rgb(242, 242, 247)
    private val mutedColor = Color.rgb(142, 142, 147)
    private val blue = Color.rgb(0, 122, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        wanted = savedInstanceState?.getString("wanted")?.let(Mode::valueOf)
        preview = DotsView(this, settings) { demoRide(it) }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(pageColor)
            clipToPadding = false
            addView(page)
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
        }
        if (Build.VERSION.SDK_INT >= 30 && !night) {
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            window.decorView.post { window.insetsController?.setSystemBarsAppearance(light, light) }
        }
        setContentView(scroll)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("wanted", wanted?.name)
    }

    override fun onResume() {
        super.onResume()
        val mode = wanted
        wanted = null
        if (mode != null && canDrawOverlays(this)) choose(mode) else render()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        // Notifications are optional. Vehicle detection is not, for Automatic.
        val mode = Mode.entries[code]
        if (mode != Mode.AUTOMATIC || canDetectVehicle(this)) OverlayService.apply(this, mode)
        render()
    }

    private fun choose(mode: Mode) {
        if (mode != Mode.OFF && !canDrawOverlays(this)) {
            wanted = mode
            startActivity(Intent(ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val missing = buildList {
            if (mode == Mode.AUTOMATIC && !canDetectVehicle(this@MainActivity)) add(ACTIVITY_RECOGNITION)
            if (mode != Mode.OFF && Build.VERSION.SDK_INT >= 33 && !settings.prefs.contains("askedNotify")) {
                settings.prefs.edit().putBoolean("askedNotify", true).apply()
                add(POST_NOTIFICATIONS)
            }
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), mode.ordinal)
        } else {
            OverlayService.apply(this, mode)
            render()
        }
    }

    private fun render() {
        page.removeAllViews()
        page.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(4), dp(8), 0, dp(16))
        })
        group(
            null,
            listOf(Mode.OFF, Mode.ON, Mode.AUTOMATIC).map { m -> choice(m.label, settings.mode == m) { choose(m) } },
            "Moving dots at the edges of the screen show changes in vehicle motion, which may help reduce " +
                "motion sickness. Automatic shows them only while you ride in a vehicle. They work best when " +
                "you sit facing forward. Do not use while driving.",
        )
        (preview.parent as? FrameLayout)?.removeView(preview)
        group("PREVIEW", listOf(FrameLayout(this).apply {
            addView(preview, FrameLayout.LayoutParams(MATCH_PARENT, dp(260)))
        }), null)
        group(
            "PATTERN",
            listOf(
                choice("Regular", !settings.dynamic) { change { settings.dynamic = false } },
                choice("Dynamic", settings.dynamic) { change { settings.dynamic = true } },
            ),
            null,
        )
        group("COLOR", listOf(swatches()), null)
        group(
            "VISIBILITY",
            listOf(
                toggle("Larger Dots", settings.largerDots) { settings.largerDots = it },
                toggle("More Dots", settings.moreDots) { settings.moreDots = it },
            ),
            null,
        )
    }

    private fun change(edit: () -> Unit) {
        edit()
        preview.reload()
        render()
    }

    // region iOS-style building blocks

    private fun group(header: String?, rows: List<View>, footer: String?) {
        if (header != null) page.addView(caption(header))
        page.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
            }
            clipToOutline = true
            rows.forEachIndexed { i, row ->
                if (i > 0) addView(View(context).apply { setBackgroundColor(mutedColor); alpha = 0.3f },
                    LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { marginStart = dp(16) })
                addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
        })
        page.addView(caption(footer ?: "").apply { if (footer == null) textSize = 4f })
    }

    private fun caption(s: String) = TextView(this).apply {
        text = s
        textSize = 13f
        setTextColor(mutedColor)
        setPadding(dp(16), dp(8), dp(16), dp(8))
    }

    private fun label(s: String) = TextView(this).apply {
        text = s
        textSize = 17f
        setTextColor(textColor)
    }

    private fun choice(name: String, selected: Boolean, onClick: () -> Unit): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        addView(label(name), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (selected) addView(label("✓").apply { setTextColor(blue); typeface = Typeface.DEFAULT_BOLD })
        contentDescription = if (selected) "$name, selected" else name
        setOnClickListener { onClick() }
    }

    private fun toggle(name: String, on: Boolean, set: (Boolean) -> Unit): View = Switch(this).apply {
        text = name
        textSize = 17f
        setTextColor(textColor)
        minHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        isChecked = on
        setOnCheckedChangeListener { _, v ->
            set(v)
            preview.reload()
        }
    }

    private fun swatches(): View = LinearLayout(this).apply {
        setPadding(dp(8), dp(12), dp(8), dp(12))
        for (c in DotColor.entries) {
            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (c.rgb != null) {
                        setColor(c.rgb or (0xFF shl 24))
                    } else {
                        orientation = GradientDrawable.Orientation.LEFT_RIGHT
                        colors = intArrayOf(Color.DKGRAY, Color.LTGRAY)
                    }
                    if (c == settings.color) setStroke(dp(3), if (c == DotColor.BLUE) textColor else blue)
                }
            }
            addView(FrameLayout(context).apply {
                minimumHeight = dp(48)
                addView(dot, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
                contentDescription = c.label
                setOnClickListener { change { settings.color = c } }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // endregion

    companion object {
        fun canDetectVehicle(context: Context) = Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission(ACTIVITY_RECOGNITION) == PERMISSION_GRANTED

        /** A fake 12 second ride for the preview: speed up, turn right, turn left, brake. */
        fun demoRide(timeNanos: Long): Pair<Float, Float> {
            val t = timeNanos / 1e9 % 12
            val push = (sin(t % 3 / 3 * PI) * 130).toFloat()
            return when ((t / 3).toInt()) {
                0 -> 0f to push
                1 -> -push to 0f
                2 -> push to 0f
                else -> 0f to -push
            }
        }
    }
}
