package org.fossify.home.activities

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.fossify.home.extensions.config
import org.fossify.home.helpers.LiquidGlass
import java.io.File

class GlassSettingsActivity : SimpleActivity() {

    private lateinit var preview: PreviewView

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) saveWallpaper(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Folder kính lỏng"
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        preview = PreviewView(this)
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)))

        val enable = Switch(this).apply {
            text = "Bật folder kính lỏng (Android 13 trở lên)"
            isChecked = config.glassEnabled
            setOnCheckedChangeListener { _, on -> config.glassEnabled = on; preview.invalidate() }
        }
        root.addView(enable, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        fun slider(label: String, max: Int, get: () -> Int, set: (Int) -> Unit) {
            val tv = TextView(this).apply { text = "$label: ${get()}" }
            val sb = SeekBar(this).apply {
                this.max = max
                progress = get()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        set(p); tv.text = "$label: $p"; preview.invalidate()
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            root.addView(tv, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            root.addView(sb, LinearLayout.LayoutParams(-1, -2))
        }
        slider("Độ mờ", 100, { config.glassBlur }, { config.glassBlur = it })
        slider("Độ khúc xạ", 100, { config.glassRefraction }, { config.glassRefraction = it })
        slider("Độ rộng mép kính", 60, { config.glassBevel }, { config.glassBevel = it })
        slider("Tách màu ở viền", 30, { config.glassChroma }, { config.glassChroma = it })
        slider("Độ trắng của kính", 60, { config.glassTint }, { config.glassTint = it })
        slider("Bo góc ô folder (%)", 50, { config.glassCorner }, { config.glassCorner = it })

        val tip = TextView(this).apply {
            text = "Để kính bẻ cong đúng hình nền, hãy chọn ĐÚNG ảnh bạn đang dùng làm hình nền. " +
                "Nếu máy cho đọc hình nền hệ thống thì không cần chọn."
        }
        root.addView(tip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })

        val pick = Button(this).apply {
            text = "Chọn ảnh nền cho kính"
            setOnClickListener { pickImage.launch("image/*") }
        }
        root.addView(pick, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val clear = Button(this).apply {
            text = "Dùng hình nền hệ thống"
            setOnClickListener {
                File(filesDir, LiquidGlass.WALLPAPER_FILE).delete()
                LiquidGlass.invalidate(); preview.invalidate()
            }
        }
        root.addView(clear, LinearLayout.LayoutParams(-1, -2))
    }

    private fun saveWallpaper(uri: Uri) {
        runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            val dm = resources.displayMetrics
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= dm.widthPixels && bounds.outHeight / (sample * 2) >= dm.heightPixels) sample *= 2
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
            if (bmp != null) {
                File(filesDir, LiquidGlass.WALLPAPER_FILE).outputStream().use {
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
                }
            }
        }
        LiquidGlass.invalidate()
        preview.invalidate()
    }

    /** Ô xem trước: vẽ một folder kính ở giữa màn hình. */
    private class PreviewView(context: Context) : View(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!LiquidGlass.isActive(context)) return
            val s = height * 0.7f
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            val rect = RectF((width - s) / 2f, (height - s) / 2f, (width + s) / 2f, (height + s) / 2f)
            LiquidGlass.draw(canvas, this, rect, s * context.config.glassCorner / 100f)
        }
    }
}
