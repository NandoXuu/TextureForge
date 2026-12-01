package com.nandox.textureforge.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import java.util.ArrayDeque
import kotlin.random.Random

/** CPU texture document. Each PBR channel owns an independent editable bitmap. */
object TextureDocument {
    const val SIZE = 1024
    private const val HISTORY_LIMIT = 6
    val revision = mutableIntStateOf(0)
    val channels = listOf("Base Color", "Normal", "Roughness", "Metallic", "AO", "Height", "Emissive")
    var activeChannel: String = "Base Color"
        private set
    private val maps = linkedMapOf<String, Bitmap>()
    private val undo = ArrayDeque<Bitmap>()
    private val redo = ArrayDeque<Bitmap>()
    var stamp: Bitmap? = null
        private set

    init { channels.forEach { maps[it] = defaultMap(it) } }

    val bitmap: Bitmap get() = maps.getValue(activeChannel)

    /** Returns an independent snapshot for render/export pipelines. */
    @Synchronized fun snapshot(channel: String): Bitmap {
        require(channel in channels) { "Canal PBR desconhecido: $channel" }
        return maps.getValue(channel).copy(Bitmap.Config.ARGB_8888, false)
    }

    @Synchronized fun selectChannel(channel: String) {
        if (channel !in channels || channel == activeChannel) return
        activeChannel = channel
        clearHistory()
        revision.intValue++
    }

    private fun defaultMap(channel: String): Bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).apply {
        val c = when (channel) {
            "Normal" -> android.graphics.Color.rgb(128, 128, 255)
            "Roughness", "AO", "Height" -> android.graphics.Color.WHITE
            "Metallic" -> android.graphics.Color.BLACK
            "Emissive" -> android.graphics.Color.BLACK
            else -> android.graphics.Color.TRANSPARENT
        }
        eraseColor(c)
    }

    private fun clearHistory() {
        while (undo.isNotEmpty()) undo.removeLast().recycle()
        while (redo.isNotEmpty()) redo.removeLast().recycle()
    }

    private fun checkpoint() {
        undo.addLast(bitmap.copy(Bitmap.Config.ARGB_8888, true))
        while (undo.size > HISTORY_LIMIT) undo.removeFirst().recycle()
        while (redo.isNotEmpty()) redo.removeLast().recycle()
    }

    @Synchronized fun undo() {
        if (undo.isEmpty()) return
        redo.addLast(bitmap.copy(Bitmap.Config.ARGB_8888, true))
        maps[activeChannel] = undo.removeLast()
        revision.intValue++
    }

    @Synchronized fun redo() {
        if (redo.isEmpty()) return
        undo.addLast(bitmap.copy(Bitmap.Config.ARGB_8888, true))
        maps[activeChannel] = redo.removeLast()
        revision.intValue++
    }

    @Synchronized fun stroke(points: List<Pair<Float, Float>>, color: Int, width: Float, mirror: Boolean, erase: Boolean) {
        if (points.isEmpty()) return
        checkpoint()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; strokeWidth = width.coerceIn(1f, 300f)
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE
            if (erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        val canvas = Canvas(bitmap)
        fun draw(path: List<Pair<Float, Float>>) {
            if (path.size == 1) canvas.drawCircle(path[0].first, path[0].second, width / 2f, paint)
            else for (i in 1 until path.size) canvas.drawLine(path[i-1].first, path[i-1].second, path[i].first, path[i].second, paint)
        }
        draw(points)
        if (mirror) draw(points.map { (x, y) -> (SIZE - 1f - x) to y })
        revision.intValue++
    }

    @Synchronized fun clear() {
        checkpoint()
        bitmap.eraseColor(defaultColor(activeChannel))
        revision.intValue++
    }

    @Synchronized fun fill(color: Int) {
        checkpoint(); bitmap.eraseColor(color); revision.intValue++
    }

    /** Replaces the active map with a fully evaluated procedural graph result. */
    @Synchronized fun replaceActivePixels(pixels: IntArray) {
        require(pixels.size == SIZE * SIZE) { "A textura precisa conter ${SIZE * SIZE} pixels" }
        checkpoint()
        bitmap.setPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        revision.intValue++
    }

    @Synchronized fun loadStamp(context: Context, uri: Uri) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri) ?: return
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return
        val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (largest / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return
        stamp = decoded
        checkpoint()
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val max = SIZE * .72f
        val scale = minOf(max / decoded.width, max / decoded.height)
        val w = decoded.width * scale; val h = decoded.height * scale
        val left = (SIZE - w) / 2f; val top = (SIZE - h) / 2f
        canvas.drawBitmap(decoded, null, RectF(left, top, left + w, top + h), paint)
        revision.intValue++
    }

    @Synchronized fun bakeNormalFromHeight(strength: Float = 3.0f) {
        val heightMap = maps.getValue("Height")
        val source = IntArray(SIZE * SIZE)
        heightMap.getPixels(source, 0, SIZE, 0, 0, SIZE, SIZE)
        val output = IntArray(SIZE * SIZE)
        fun h(x: Int, y: Int): Float {
            val sx = x.coerceIn(0, SIZE - 1)
            val sy = y.coerceIn(0, SIZE - 1)
            return android.graphics.Color.red(source[sy * SIZE + sx]) / 255f
        }
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val dx = (h(x + 1, y - 1) + 2f * h(x + 1, y) + h(x + 1, y + 1)) -
                (h(x - 1, y - 1) + 2f * h(x - 1, y) + h(x - 1, y + 1))
            val dy = (h(x - 1, y + 1) + 2f * h(x, y + 1) + h(x + 1, y + 1)) -
                (h(x - 1, y - 1) + 2f * h(x, y - 1) + h(x + 1, y - 1))
            val nx = -dx * strength
            val ny = -dy * strength
            val nz = 1f
            val length = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            val r = (((nx / length) * .5f + .5f) * 255f).toInt().coerceIn(0, 255)
            val g = (((ny / length) * .5f + .5f) * 255f).toInt().coerceIn(0, 255)
            val b = (((nz / length) * .5f + .5f) * 255f).toInt().coerceIn(0, 255)
            output[y * SIZE + x] = android.graphics.Color.rgb(r, g, b)
        }
        selectChannel("Normal")
        checkpoint()
        bitmap.setPixels(output, 0, SIZE, 0, 0, SIZE, SIZE)
        revision.intValue++
    }

    @Synchronized fun generate(kind: String, seed: Int = 42) {
        checkpoint()
        val bmp = bitmap
        val pixels = IntArray(SIZE * SIZE)
        val random = Random(seed)
        val c1 = when (activeChannel) {
            "Normal" -> android.graphics.Color.rgb(128,128,255)
            "Metallic" -> android.graphics.Color.rgb(30,30,30)
            "Roughness" -> android.graphics.Color.rgb(150,150,150)
            else -> android.graphics.Color.rgb(90,90,100)
        }
        val c2 = when (activeChannel) {
            "Normal" -> android.graphics.Color.rgb(138,138,250)
            "Metallic" -> android.graphics.Color.rgb(220,220,220)
            "Roughness" -> android.graphics.Color.rgb(220,220,220)
            else -> android.graphics.Color.rgb(190,170,135)
        }
        val cell = 64
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val color = when (kind) {
                "Checker" -> if (((x / cell) + (y / cell)) % 2 == 0) c1 else c2
                "Stripes" -> if ((x / 48) % 2 == 0) c1 else c2
                "Gradient" -> {
                    val t = (x.toFloat() / (SIZE - 1) * .65f + y.toFloat() / (SIZE - 1) * .35f).coerceIn(0f,1f)
                    android.graphics.Color.rgb((android.graphics.Color.red(c1)*(1-t)+android.graphics.Color.red(c2)*t).toInt(), (android.graphics.Color.green(c1)*(1-t)+android.graphics.Color.green(c2)*t).toInt(), (android.graphics.Color.blue(c1)*(1-t)+android.graphics.Color.blue(c2)*t).toInt())
                }
                "Marble" -> {
                    val wave = kotlin.math.sin((x * .018f + y * .006f + kotlin.math.sin(y * .012f) * 5f))
                    val t = ((wave + 1f) * .5f).coerceIn(0f,1f)
                    val n = random.nextInt(-8,9)
                    val v = (35 + t * 190 + n).toInt().coerceIn(0,255)
                    android.graphics.Color.rgb(v, (v*.98f).toInt(), (v*.94f).toInt())
                }
                "Wood" -> {
                    val rings = kotlin.math.sin(kotlin.math.sqrt(((x-SIZE/2f)*(x-SIZE/2f)*.7f + (y-SIZE/2f)*(y-SIZE/2f))) * .12f + kotlin.math.sin(y*.025f)*2f)
                    val v = (105 + (rings+1f)*42f + random.nextInt(-5,6)).toInt().coerceIn(0,255)
                    android.graphics.Color.rgb(v, (v*.68f).toInt(), (v*.39f).toInt())
                }
                "Voronoi" -> {
                    val cellSize=96f; val gx=(x/cellSize).toInt(); val gy=(y/cellSize).toInt(); var nearest=Float.MAX_VALUE
                    for(oy in -1..1) for(ox in -1..1) { val hx=(gx+ox)*cellSize+((gx+ox)*37%61+61)%61; val hy=(gy+oy)*cellSize+((gy+oy)*53%67+67)%67; val dx=x-hx; val dy=y-hy; nearest=minOf(nearest,dx*dx+dy*dy) }
                    val v=(80f + kotlin.math.sqrt(nearest).coerceAtMost(90f)*1.5f).toInt().coerceIn(0,255)
                    android.graphics.Color.rgb(v,(v*.94f).toInt(),(v*.86f).toInt())
                }
                else -> {
                    val n = (random.nextInt(0, 28) - 14)
                    val base = android.graphics.Color.red(c1)
                    val v = (base + n + ((x * 13 + y * 7) % 17)).coerceIn(0,255)
                    android.graphics.Color.rgb(v, (v * .96f).toInt().coerceIn(0,255), (v * .9f).toInt().coerceIn(0,255))
                }
            }
            pixels[y * SIZE + x] = color
        }
        bmp.setPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        revision.intValue++
    }

    fun writePng(context: Context, uri: Uri) {
        context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun defaultColor(channel: String) = when (channel) {
        "Normal" -> android.graphics.Color.rgb(128,128,255)
        "Roughness", "AO", "Height" -> android.graphics.Color.WHITE
        "Metallic", "Emissive" -> android.graphics.Color.BLACK
        else -> android.graphics.Color.TRANSPARENT
    }
}
