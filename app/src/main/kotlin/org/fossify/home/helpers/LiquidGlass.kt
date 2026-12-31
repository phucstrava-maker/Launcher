package org.fossify.home.helpers

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.graphics.drawable.toBitmap
import org.fossify.home.extensions.config
import java.io.File

/**
 * Folder kính lỏng: port từ shader WebGL của file demo sang AGSL (Android 13+).
 * Dưới Android 13 trả về false từ isActive() và launcher vẽ folder như cũ.
 */
object LiquidGlass {
    const val WALLPAPER_FILE = "glass_wallpaper.jpg"

    private const val AGSL = """
uniform shader image;
uniform float2 h;
uniform float2 c;
uniform float2 o;
uniform float r;
uniform float H;
uniform float A;
uniform float B;
uniform float C;
uniform float D;
uniform float4 tint;

float sd(float2 p, float R) {
    float2 q = abs(p) - (h - float2(R));
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - R;
}

float2 gr(float2 p, float R) {
    float2 q = abs(p) - (h - float2(R));
    if (q.x >= 0.0 || q.y >= 0.0) {
        return sign(p) * normalize(max(q, float2(0.0)) + float2(1e-5));
    }
    float g = step(q.y, q.x);
    return sign(p) * float2(g, 1.0 - g);
}

half4 main(float2 f) {
    float2 p = f - c;
    float s = sd(p, r);
    if (s > 1.0) return half4(0.0);
    float2 uv = f;
    float m = min(s, 0.0);
    if (-m < H) {
        float x = 1.0 + m / H;
        float d = (1.0 - sqrt(max(1.0 - x * x, 0.0))) * -A;
        uv += d * normalize(gr(p, min(r * 1.5, min(h.x, h.y))) + D * normalize(p + float2(1e-5)));
    }
    float3 col = float3(0.0);
    for (int i = -2; i <= 2; i++) {
        for (int j = -2; j <= 2; j++) {
            col += float3(image.eval(uv + float2(float(i), float(j)) * B * 0.5 + o).rgb);
        }
    }
    col /= 25.0;
    if (C > 0.0) {
        float2 off = (uv - f) * C;
        col.r = mix(col.r, float(image.eval(uv + off + o).r), 0.8);
        col.b = mix(col.b, float(image.eval(uv - off + o).b), 0.8);
    }
    float l = dot(col, float3(0.213, 0.715, 0.072));
    col = mix(float3(l), col, 1.5);
    col = mix(col, tint.rgb, tint.a);
    float2 n = gr(p, r);
    float e = abs(dot(n, float2(0.6, 0.8)));
    col += (1.0 - smoothstep(0.0, 1.8, -s)) * (0.12 + 0.85 * e * e * e);
    col += (1.0 - smoothstep(0.0, 14.0, -s)) * e * e * 0.1;
    col = clamp(col, 0.0, 1.0);
    float a = 1.0 - smoothstep(-0.5, 0.5, s);
    return half4(half3(col * a), half(a));
}
"""

    private var cached: Bitmap? = null
    private var cachedShader: BitmapShader? = null
    private var cachedKey = ""

    fun isActive(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && context.config.glassEnabled

    /** Gọi khi đổi ảnh nền hoặc cần nạp lại. */
    fun invalidate() {
        cached = null
        cachedShader = null
        cachedKey = ""
    }

    private fun shaderFor(context: Context): BitmapShader {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val file = File(context.filesDir, WALLPAPER_FILE)
        val key = "$w x $h x ${file.lastModified()}"
        val ready = cachedShader
        if (ready != null && key == cachedKey) return ready

        val src = loadSource(context, file)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (src != null) {
            // center-crop như hình nền hệ thống
            val k = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
            val m = Matrix().apply {
                postScale(k, k)
                postTranslate((w - src.width * k) / 2f, (h - src.height * k) / 2f)
            }
            canvas.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawColor(Color.rgb(90, 100, 120))
        }
        val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        cached = bmp
        cachedShader = sh
        cachedKey = key
        return sh
    }

    private fun loadSource(context: Context, file: File): Bitmap? {
        if (file.exists()) {
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()?.let { return it }
        }
        // Thử hình nền hệ thống; nhiều máy không cho đọc nếu thiếu quyền, khi đó dùng ảnh người dùng chọn.
        return runCatching {
            WallpaperManager.getInstance(context).drawable?.toBitmap()
        }.getOrNull()
    }

    /**
     * Vẽ một ô kính lỏng vào [rect] (toạ độ của [view]) với bo góc [radius].
     */
    fun draw(canvas: Canvas, view: View, rect: RectF, radius: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        drawApi33(canvas, view, rect, radius)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawApi33(canvas: Canvas, view: View, rect: RectF, radius: Float) {
        val ctx = view.context
        val cfg = ctx.config
        val d = ctx.resources.displayMetrics.density
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)

        val rs = RuntimeShader(AGSL)
        rs.setInputShader("image", shaderFor(ctx))
        rs.setFloatUniform("h", rect.width() / 2f, rect.height() / 2f)
        rs.setFloatUniform("c", rect.centerX(), rect.centerY())
        rs.setFloatUniform("o", loc[0].toFloat(), loc[1].toFloat())
        rs.setFloatUniform("r", radius.coerceAtMost(minOf(rect.width(), rect.height()) / 2f))
        rs.setFloatUniform("H", cfg.glassBevel * d)
        rs.setFloatUniform("A", cfg.glassRefraction * d)
        rs.setFloatUniform("B", cfg.glassBlur / 100f * 8f * d)
        rs.setFloatUniform("C", cfg.glassChroma / 100f)
        rs.setFloatUniform("D", 0.3f)
        rs.setFloatUniform("tint", 1f, 1f, 1f, cfg.glassTint / 100f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = rs
        canvas.drawRoundRect(rect, radius, radius, paint)
    }
}
