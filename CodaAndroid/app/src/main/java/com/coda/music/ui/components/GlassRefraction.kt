package com.coda.music.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 液态玻璃渲染器 —— 逐像素复刻 https://github.com/bilalgursen/liquid-glass （MIT）的 WebGL2 片元着色器。
 *
 * 参考库的核心（engine.ts，约 1220–1700 行）不是「半透明白 + 渐变高光」，而是一个真正的透镜：
 *  1. SDF 圆角矩形给出每点到边缘的距离 d 与朝外的法向 dir；
 *  2. 高度场 h = sqrt(1 - (1 - t)^2)，t = clamp(-d/bevel)^(1/1.4)，bevel = 0.42 × 玻璃高度（圆角时 min(bevel, r·1.2)）；
 *  3. 边缘折射（bendMode edge）：边缘窄带 edge = 1 - smoothstep(0, 0.35·bevel, -d) 内，把背景采样点沿 -dir
 *     往玻璃内部推 refract · edge^1.6（refract = 44 设计单位，unit = 高度/120，即最多约 36.7% 高度）——
 *     这就是标志性的「厚玻璃棱边把背景压缩/掰弯」的透镜感；
 *  4. 色散：R/G/B 分别按 bend × (1 + split) / 1 / (1 - split) 采样（split = dispersion · 0.35），棱边出现彩边；
 *  5. 顶部反光 top reflection、白/深色 tint 覆盖层（clear 玻璃默认 0.6）、内阴影三条带（innerBand / deepBand / ring）、
 *     贴边 rim light 亮线（左、右、下力度不同，上边渐隐）、底边暖色 caustic；
 *  6. 最终以 SDF 抗锯齿覆盖度作为 alpha 输出。
 *
 * Android 9 / 12（车机 MT8666、MuMu SDK 32）都没有 AGSL（API 33）或 RenderEffect 模糊，所以用 Kotlin 在 CPU 上
 * 按同一套数学逐像素算，结果缓存为 Bitmap；元素位置/尺寸不变时不重算，滚动时按 8px 网格量化重算。
 */
object LiquidWallpaperRenderer {

    fun build(width: Int, height: Int, dark: Boolean): WallpaperImage {
        val w = width.coerceAtLeast(2)
        val h = height.coerceAtLeast(2)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val d = max(w, h).toFloat()

        fun alpha(rgb: Int, a: Float): Int =
            ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (rgb and 0xFFFFFF)

        fun gradientRect(shader: Shader) {
            paint.shader = shader
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        }

        fun disc(cx: Float, cy: Float, radius: Float, rgb: Int, a: Float) {
            gradientRect(
                RadialGradient(
                    w * cx, h * cy, radius,
                    intArrayOf(
                        alpha(rgb, a),
                        alpha(rgb, a * 0.94f),
                        alpha(rgb, a * 0.62f),
                        alpha(rgb, a * 0.22f),
                        alpha(rgb, 0f),
                    ),
                    floatArrayOf(0f, 0.60f, 0.76f, 0.88f, 1f),
                    Shader.TileMode.CLAMP,
                ),
            )
        }

        val m = min(w, h).toFloat()
        fun bubble(cx: Float, cy: Float, r: Float, rgb: Int, a: Float) {
            gradientRect(
                RadialGradient(
                    w * cx, h * cy, m * r,
                    intArrayOf(
                        alpha(rgb, a),
                        alpha(rgb, a * 0.88f),
                        alpha(rgb, a * 0.42f),
                        alpha(rgb, 0f),
                    ),
                    floatArrayOf(0f, 0.58f, 0.82f, 1f),
                    Shader.TileMode.CLAMP,
                ),
            )
        }

        if (dark) {
            gradientRect(
                LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF080D1C.toInt(), 0xFF17143C.toInt(), 0xFF0A1222.toInt()), null, Shader.TileMode.CLAMP),
            )
            disc(0.08f, 0.10f, d * 0.44f, 0x2F62FF, 0.88f)
            disc(0.30f, 0.80f, d * 0.30f, 0x00B8E6, 0.66f)
            disc(0.52f, 0.16f, d * 0.28f, 0x7C3AED, 0.70f)
            disc(0.72f, 0.64f, d * 0.36f, 0xFF2E7E, 0.74f)
            disc(0.93f, 0.18f, d * 0.30f, 0x00D2A0, 0.58f)
            disc(0.86f, 0.96f, d * 0.34f, 0xFF7A2E, 0.70f)
            disc(0.42f, 1.02f, d * 0.34f, 0x4F46E5, 0.70f)
            bubble(0.18f, 0.30f, 0.090f, 0x93C5FD, 0.34f)
            bubble(0.38f, 0.62f, 0.110f, 0x67E8F9, 0.32f)
            bubble(0.62f, 0.30f, 0.085f, 0xFDE68A, 0.30f)
            bubble(0.83f, 0.55f, 0.100f, 0xF9A8D4, 0.32f)
            bubble(0.55f, 0.85f, 0.090f, 0xC4B5FD, 0.30f)
            bubble(0.28f, 0.95f, 0.075f, 0x6EE7B7, 0.28f)
            bubble(0.72f, 0.12f, 0.070f, 0xFFFFFF, 0.24f)
            bubble(0.95f, 0.78f, 0.090f, 0xFDBA74, 0.30f)
        } else {
            gradientRect(
                LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(0xFFE9EEFF.toInt(), 0xFFFBE8F6.toInt(), 0xFFE6F2FF.toInt(), 0xFFFFF1E2.toInt()),
                    null, Shader.TileMode.CLAMP,
                ),
            )
            disc(0.10f, 0.14f, d * 0.44f, 0x3D7BFF, 0.80f)
            disc(0.30f, 0.80f, d * 0.30f, 0x22C8E8, 0.62f)
            disc(0.52f, 0.16f, d * 0.28f, 0x8B5CF6, 0.58f)
            disc(0.72f, 0.62f, d * 0.36f, 0xFF5CA8, 0.72f)
            disc(0.93f, 0.20f, d * 0.30f, 0xFF9838, 0.74f)
            disc(0.86f, 0.95f, d * 0.34f, 0xFFC24D, 0.68f)
            disc(0.42f, 1.02f, d * 0.34f, 0x35D6A4, 0.56f)
            disc(0.04f, 0.92f, d * 0.30f, 0x7C4DFF, 0.66f)
            // 左上角柔光
            gradientRect(
                LinearGradient(
                    0f, 0f, w * 0.55f, h * 0.75f,
                    intArrayOf(alpha(0xFFFFFF, 0.30f), alpha(0xFFFFFF, 0f)),
                    null, Shader.TileMode.CLAMP,
                ),
            )
            bubble(0.18f, 0.30f, 0.090f, 0xFFFFFF, 0.55f)
            bubble(0.38f, 0.62f, 0.110f, 0x7FE3FF, 0.52f)
            bubble(0.62f, 0.30f, 0.085f, 0xFFD86B, 0.52f)
            bubble(0.83f, 0.55f, 0.100f, 0xFF8FC2, 0.52f)
            bubble(0.55f, 0.85f, 0.090f, 0xC4A6FF, 0.48f)
            bubble(0.28f, 0.95f, 0.075f, 0x6EE7B7, 0.48f)
            bubble(0.72f, 0.12f, 0.070f, 0xFFFFFF, 0.42f)
            bubble(0.95f, 0.78f, 0.090f, 0xFFB36B, 0.48f)
            bubble(0.05f, 0.62f, 0.080f, 0x9DB8FF, 0.48f)
            bubble(0.45f, 0.45f, 0.060f, 0xFFFFFF, 0.40f)
        }
        paint.shader = null
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        return WallpaperImage(bmp.asImageBitmap(), pixels, w, h, dark)
    }
}

class WallpaperImage(
    val image: ImageBitmap,
    val pixels: IntArray,
    val width: Int,
    val height: Int,
    val dark: Boolean,
)

object LiquidGlassShader {

    /**
     * 把一块 [w]×[h] px（元素在窗口中的像素尺寸）的圆角玻璃渲染进 [out]（[rw]×[rh]，= ceil(w·outScale) × ceil(h·outScale)）。
     *
     * @param ox,oy 元素左上角在窗口中的像素坐标（与 [WallpaperImage] 的左上角同一坐标系）
     * @param radiusPx 圆角半径（px）；小于 0 或 ≥ 短边一半时按胶囊/圆处理（angle === null 的 pill 材质）
     * @param strength 光照强度（参考库 m.strength：rim 0.55×、top 0.3×、inner 0.1×、caustic 0.08×）
     * @param tintAlpha 白/深色覆盖比例（参考库 clear 玻璃默认 0.6）
     * @param dispersion 色散强度（默认 0.12）
     * @param refractionMul 折射倍率（默认 1）
     * @param density 设备密度（参考库的 uDevicePx，即 1dp 对应的 px）
     */
    fun render(
        wall: WallpaperImage,
        ox: Float,
        oy: Float,
        w: Float,
        h: Float,
        radiusPx: Float,
        dark: Boolean,
        strength: Float,
        tintAlpha: Float,
        dispersion: Float,
        refractionMul: Float,
        density: Float,
        wallOx: Float,
        wallOy: Float,
        /** ≥0 时走参考库的 tinted 玻璃：自身颜色铺满中间、棱边 20% 透回页面底色，不采样背景；-1 为 clear 折射玻璃。 */
        fillRgb: Int = -1,
        outScale: Float,
        rw: Int,
        rh: Int,
        out: IntArray,
    ) {
        val hx = w * 0.5f
        val hy = h * 0.5f
        val minHalf = min(hx, hy)
        val isPill = radiusPx < 0f || radiusPx >= minHalf - 0.5f
        val r = if (isPill) minHalf else radiusPx.coerceAtLeast(0f)
        val scale = h / 120f
        val refract = 44f * scale * refractionMul.coerceIn(0.2f, 2f)
        val bevel = max(2f, if (isPill) 0.42f * h else min(0.42f * h, r * 1.2f))
        val band = 0.35f * bevel
        val bendCurve = 1.6f
        val split = dispersion.coerceAtLeast(0f) * 0.35f
        val inner = 0.1f * strength
        val rimAmt = 0.55f * strength
        val caustic = 0.08f * strength
        val topRefl = 0.3f * strength
        val topBase = 0.02f * strength
        val tint = tintAlpha.coerceIn(0f, 1f)
        val tc = if (dark) 0x28 / 255f else 1f
        val isTinted = fillRgb >= 0
        val fillR = if (isTinted) ((fillRgb shr 16) and 0xFF) / 255f else 0f
        val fillG = if (isTinted) ((fillRgb shr 8) and 0xFF) / 255f else 0f
        val fillB = if (isTinted) (fillRgb and 0xFF) / 255f else 0f
        // tinted 玻璃的底色（页面表面）：边缘混回一点点页面颜色，像颜色在棱边变薄
        val surfR = if (dark) 0.105f else 0.955f
        val surfG = if (dark) 0.105f else 0.945f
        val surfB = if (dark) 0.118f else 0.975f
        val rimW = max(density * 1.1f, scale)
        val rimSoft = rimW * 1.6f
        val rimOff = rimW * 1.8f
        val ecx = ox + hx - wallOx
        val ecy = oy + hy - wallOy
        val imgW = wall.width
        val imgH = wall.height
        val pixels = wall.pixels
        val invS = 1f / outScale
        val aaScale = outScale

        for (y in 0 until rh) {
            val ly = (y + 0.5f) * invS - hy
            val qy = abs(ly) - (hy - r)
            val sy = if (ly >= 0f) 1f else -1f
            val rowBase = y * rw
            for (x in 0 until rw) {
                val lx = (x + 0.5f) * invS - hx
                val qx = abs(lx) - (hx - r)
                // ---- SDF ----
                val ax = if (qx > 0f) qx else 0f
                val ay = if (qy > 0f) qy else 0f
                val inside = if (qx > qy) qx else qy
                val dist: Float = if (ax > 0f || ay > 0f) {
                    sqrt(ax * ax + ay * ay) + min(inside, 0f) - r
                } else {
                    inside - r
                }
                val cov = (0.5f - dist * aaScale).coerceIn(0f, 1f)
                val idx = rowBase + x
                if (cov <= 0f) {
                    out[idx] = 0
                    continue
                }

                // ---- 朝外法向 dir（SDF 梯度）----
                var dx: Float
                var dy: Float
                if (qx > 0f && qy > 0f) {
                    val len = sqrt(qx * qx + qy * qy)
                    if (len > 1e-5f) {
                        dx = (if (lx >= 0f) 1f else -1f) * qx / len
                        dy = sy * qy / len
                    } else {
                        dx = 0f
                        dy = 0f
                    }
                } else if (qx > qy) {
                    dx = if (lx >= 0f) 1f else -1f
                    dy = 0f
                } else {
                    dx = 0f
                    dy = sy
                }

                // ---- 高度场（只取 depth，用于 caustic）----
                val tRaw = (-dist / bevel).coerceIn(0f, 1f)
                val tH = tRaw.pow(1f / 1.4f)
                val hgt = sqrt(1f - (1f - tH) * (1f - tH))
                val depth = (1f - hgt).coerceIn(0f, 1f)

                // ---- 边缘折射：bend = -dir · refract · edge^1.6 ----
                val edgeT = ((-dist) / band).coerceIn(0f, 1f)
                val edgeS = edgeT * edgeT * (3f - 2f * edgeT) // smoothstep(0, band, -dist)
                val edge = 1f - edgeS
                val edgePow = edge * sqrt(edge) // edge^1.5，贴近 1.6
                val pull = -refract * edgePow
                val bx = dx * pull
                val by = dy * pull

                // ---- 背景重采样（R/G/B 分读，带色散）----
                // 采样点 = 元素中心 + local + bend
                val wx = ecx + lx
                val wy = ecy + ly
                var cr: Float
                var cg: Float
                var cb: Float
                if (isTinted) {
                    // ---- tinted 玻璃：mix(uSurface, uColor, 1 - edge·0.2) ----
                    val mixT = 1f - edge * 0.2f
                    cr = surfR + (fillR - surfR) * mixT
                    cg = surfG + (fillG - surfG) * mixT
                    cb = surfB + (fillB - surfB) * mixT
                } else {
                    // ---- 背景重采样（R/G/B 分读，带色散）----
                    // 采样点 = 元素中心 + local + bend
                    val wx = ecx + lx
                    val wy = ecy + ly
                    run {
                        val ux = (wx + bx * (1f + split)) - 0.5f
                        val uy = (wy + by * (1f + split)) - 0.5f
                        cr = sampleChannel(pixels, imgW, imgH, ux, uy, 16)
                    }
                    run {
                        val ux = (wx + bx) - 0.5f
                        val uy = (wy + by) - 0.5f
                        cg = sampleChannel(pixels, imgW, imgH, ux, uy, 8)
                    }
                    run {
                        val ux = (wx + bx * (1f - split)) - 0.5f
                        val uy = (wy + by * (1f - split)) - 0.5f
                        cb = sampleChannel(pixels, imgW, imgH, ux, uy, 0)
                    }
                }

                // ---- 顶部反光 top reflection ----
                val ny = ly / hy
                val nx = lx / hx
                val topT = ((ny + 0.05f) / 0.80f).coerceIn(0f, 1f)
                val topSmooth = topT * topT * (3f - 2f * topT)
                val top = ((1f - topSmooth) * (1f - nx * 0.12f) * topRefl * 0.6f + topBase).coerceAtLeast(0f)
                cr *= dimF(1f - top)
                cg *= dimF(1f - top)
                cb *= dimF(1f - top * 0.72f)

                // ---- tint：白 / 深色覆盖层（tinted 玻璃自带颜色，不再罩白）----
                if (tint > 0f && !isTinted) {
                    cr += (tc - cr) * tint
                    cg += (tc - cg) * tint
                    cb += (tc - cb) * tint
                }

                // ---- 内阴影三条带 ----
                val up = if (dy < 0f) -dy else 0f
                val down = if (dy > 0f) dy else 0f
                val right = if (dx > 0f) dx else 0f
                val left = if (dx < 0f) -dx else 0f

                val ibT = ((dist + 0.19f * bevel) / (0.166f * bevel)).coerceIn(0f, 1f) // smoothstep(-0.19b, -0.024b, d)
                val ib = ibT * ibT * (3f - 2f * ibT)
                val k1 = dimF(1f - ib * (up + left * 0.6f + right * 0.3f + down * 0.15f) * inner * 2.2f)
                cr *= k1; cg *= k1; cb *= k1

                val dbT = ((dist + 0.73f * bevel) / (0.60f * bevel)).coerceIn(0f, 1f) // smoothstep(-0.73b, -0.13b, d)
                val db = dbT * dbT * (3f - 2f * dbT)
                val k2 = dimF(1f - db * left * inner * 2.0f)
                cr *= k2; cg *= k2; cb *= k2

                val hxr = (dist + 0.45f * bevel) / (0.26f * bevel)
                val ring = exp(-hxr * hxr)
                val k3 = dimF(1f - ring * (right * 0.9f + up * 0.5f + left * 0.4f + down * 0.3f) * inner * 1.5f)
                cr *= k3; cg *= k3; cb *= k3

                // ---- 贴边 rim light：一条紧贴内缘的白色亮线，左/右/下力度不同，上边渐隐 ----
                val rimLine = 1f - smoothstep(0f, rimSoft, abs(dist + rimOff))
                if (rimLine > 0f) {
                    val q = ly / (30f * scale)
                    val fall = exp(-q * q)
                    val studio = right * right * fall * 0.9f + down * down * 0.2f + left * left * 0.55f
                    val add = rimLine * studio * rimAmt
                    cr += add; cg += add; cb += add
                }

                // ---- 底边 caustic：暖色回光 ----
                if (down > 0f && depth > 0.72f) {
                    val cT = ((depth - 0.72f) / 0.26f).coerceIn(0f, 1f)
                    val cs = cT * cT * (3f - 2f * cT) * down * caustic
                    cr += cs
                    cg += cs * 0.92f
                    cb += cs * 0.86f
                }

                val rr = (cr.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val gg = (cg.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val bb = (cb.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val aa = (cov * 255f + 0.5f).toInt()
                out[idx] = (aa shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
    }

    private fun dimF(k: Float): Float {
        val c = k.coerceIn(0f, 1f)
        return c.pow(1f / 2.2f)
    }

    private fun smoothstep(e0: Float, e1: Float, v: Float): Float {
        val t = ((v - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 双线性采样壁纸某一通道（u,v 为像素中心坐标系中、未减 0.5 的像素坐标）。 */
    private fun sampleChannel(pixels: IntArray, w: Int, h: Int, u: Float, v: Float, shift: Int): Float {
        val maxX = (w - 1).toFloat()
        val maxY = (h - 1).toFloat()
        val fx = u.coerceIn(0f, maxX)
        val fy = v.coerceIn(0f, maxY)
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = if (x0 < w - 1) x0 + 1 else x0
        val y1 = if (y0 < h - 1) y0 + 1 else y0
        val tx = fx - x0
        val ty = fy - y0
        val c00 = ((pixels[y0 * w + x0] ushr shift) and 0xFF) / 255f
        val c10 = ((pixels[y0 * w + x1] ushr shift) and 0xFF) / 255f
        val c01 = ((pixels[y1 * w + x0] ushr shift) and 0xFF) / 255f
        val c11 = ((pixels[y1 * w + x1] ushr shift) and 0xFF) / 255f
        val top = c00 + (c10 - c00) * tx
        val bot = c01 + (c11 - c01) * tx
        return top + (bot - top) * ty
    }
}

/** 单个玻璃元素的结果缓存：位置（8px 量化）/尺寸/圆角不变就复用 Bitmap。 */
class GlassBitmapCache {
    private var key: RenderKey? = null
    private var bitmap: ImageBitmap? = null
    private var buffer: IntArray = IntArray(0)
    private var outW = 0
    private var outH = 0

    private data class RenderKey(
        val wall: WallpaperImage,
        val ox: Int,
        val oy: Int,
        val w: Int,
        val h: Int,
        val radius: Float,
        val dark: Boolean,
        val strength: Float,
        val tint: Float,
        val dispersion: Float,
        val density: Float,
        val fillRgb: Int,
    )

    fun obtain(
        wall: WallpaperImage,
        ox: Float,
        oy: Float,
        wPx: Int,
        hPx: Int,
        radiusPx: Float,
        dark: Boolean,
        strength: Float,
        tint: Float,
        dispersion: Float,
        density: Float,
        wallOx: Float = 0f,
        wallOy: Float = 0f,
        fillRgb: Int = -1,
    ): ImageBitmap? {
        if (wPx < 2 || hPx < 2) return null
        // 位置量化到 8px 网格：滚动时少重算，肉眼几乎看不出位移
        val qox = ((ox / 8f).toInt()) * 8
        val qoy = ((oy / 8f).toInt()) * 8
        val k = RenderKey(wall, qox, qoy, wPx, hPx, radiusPx, dark, strength, tint, dispersion, density, fillRgb)
        val cached = bitmap
        if (k == key && cached != null) return cached

        val outScale = if (wPx.toLong() * hPx > 90000L) 0.5f else 1f
        val rw = ceil(wPx * outScale).toInt().coerceAtLeast(2)
        val rh = ceil(hPx * outScale).toInt().coerceAtLeast(2)
        if (buffer.size != rw * rh) buffer = IntArray(rw * rh)
        LiquidGlassShader.render(
            wall = wall,
            ox = qox.toFloat(),
            oy = qoy.toFloat(),
            w = wPx.toFloat(),
            h = hPx.toFloat(),
            radiusPx = radiusPx,
            dark = dark,
            strength = strength,
            tintAlpha = tint,
            dispersion = dispersion,
            refractionMul = 1f,
            density = density,
            wallOx = wallOx,
            wallOy = wallOy,
            fillRgb = fillRgb,
            outScale = outScale,
            rw = rw,
            rh = rh,
            out = buffer,
        )
        val bmp = Bitmap.createBitmap(buffer, 0, rw, rw, rh, Bitmap.Config.ARGB_8888)
        val img = bmp.asImageBitmap()
        bitmap = img
        outW = rw
        outH = rh
        key = k
        return img
    }
}