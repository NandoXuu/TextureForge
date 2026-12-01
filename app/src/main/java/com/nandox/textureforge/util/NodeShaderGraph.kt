package com.nandox.textureforge.util

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Editable scalar node graph. The graph is evaluated on CPU and baked into the active PBR map. */
object NodeShaderGraph {
    val revision = mutableIntStateOf(0)
    val nodes = mutableStateListOf<Node>()
    var selectedNodeId: Int = 1
        private set
    private var nextId = 1

    enum class Kind(val title: String, val inputs: Int) {
        OUTPUT("Material Output", 1), NOISE("Noise", 0), VORONOI("Voronoi", 0),
        GRADIENT("Gradient", 0), CHECKER("Checker", 0), STRIPES("Stripes", 0),
        MARBLE("Marble", 0), WOOD("Wood", 0), CONSTANT("Value", 0),
        ADD("Add", 2), SUBTRACT("Subtract", 2), MULTIPLY("Multiply", 2),
        DIVIDE("Divide", 2), MIN("Minimum", 2), MAX("Maximum", 2), MIX("Mix", 2)
    }

    data class Node(
        val id: Int,
        val kind: Kind,
        val label: String,
        val inputA: Int? = null,
        val inputB: Int? = null,
        val value: Float = 0.5f,
        val scale: Float = 8f,
        val seed: Int = 17
    )

    init {
        val source = Node(nextId++, Kind.NOISE, "Noise Texture", scale = 12f)
        val output = Node(nextId++, Kind.OUTPUT, "Material Output", inputA = source.id)
        nodes.add(source); nodes.add(output); selectedNodeId = output.id
    }

    fun selected(): Node? = nodes.firstOrNull { it.id == selectedNodeId }
    fun select(id: Int) { if (nodes.any { it.id == id }) { selectedNodeId = id; revision.intValue++ } }

    fun add(kind: Kind) {
        if (kind == Kind.OUTPUT) {
            nodes.firstOrNull { it.kind == Kind.OUTPUT }?.let { selectedNodeId = it.id; revision.intValue++; return }
        }
        val node = Node(nextId++, kind, kind.title)
        nodes.add(node)
        if (kind == Kind.OUTPUT) {
            val source = nodes.lastOrNull { it.id != node.id && it.kind != Kind.OUTPUT }
            if (source != null) nodes[nodes.lastIndex] = node.copy(inputA = source.id)
        }
        selectedNodeId = node.id
        revision.intValue++
    }

    fun update(id: Int, transform: (Node) -> Node) {
        val index = nodes.indexOfFirst { it.id == id }
        if (index >= 0) {
            val old = nodes[index]
            val changed = transform(old)
            // Prevent self-links and links to output nodes; only data nodes can feed inputs.
            val validA = changed.inputA?.takeIf { source -> source != id && nodes.any { it.id == source && it.kind != Kind.OUTPUT } }
            val validB = changed.inputB?.takeIf { source -> source != id && nodes.any { it.id == source && it.kind != Kind.OUTPUT } }
            nodes[index] = changed.copy(inputA = validA, inputB = validB)
            revision.intValue++
        }
    }

    fun remove(id: Int) {
        if (nodes.size <= 1) return
        nodes.removeAll { it.id == id }
        nodes.indices.forEach { i ->
            val n = nodes[i]
            nodes[i] = n.copy(inputA = n.inputA?.takeIf { source -> nodes.any { it.id == source } }, inputB = n.inputB?.takeIf { source -> nodes.any { it.id == source } })
        }
        if (selectedNodeId == id) selectedNodeId = nodes.last().id
        revision.intValue++
    }

    suspend fun bake(size: Int = TextureDocument.SIZE): Boolean {
        val graphSnapshot = nodes.toList()
        val pixels = withContext(Dispatchers.Default) { renderPixels(size, graphSnapshot) } ?: return false
        TextureDocument.replaceActivePixels(pixels)
        return true
    }

    private fun renderPixels(size: Int, graphNodes: List<Node>): IntArray? {
        val output = graphNodes.firstOrNull { it.kind == Kind.OUTPUT } ?: return null
        val sourceId = output.inputA ?: return null
        val byId = graphNodes.associateBy { it.id }
        val pixels = IntArray(size * size)
        fun hash(x: Int, y: Int, seed: Int): Float {
            var n = x * 374761393 + y * 668265263 + seed * 1442695041
            n = (n xor (n shr 13)) * 1274126177
            return ((n xor (n shr 16)) and 0x7fffffff) / 2147483647f
        }
        fun smoothNoise(x: Float, y: Float, seed: Int): Float {
            val ix = floor(x).toInt(); val iy = floor(y).toInt()
            val fx = x - ix; val fy = y - iy
            val sx = fx * fx * (3f - 2f * fx); val sy = fy * fy * (3f - 2f * fy)
            val a = hash(ix, iy, seed); val b = hash(ix + 1, iy, seed)
            val c = hash(ix, iy + 1, seed); val d = hash(ix + 1, iy + 1, seed)
            val top = a + (b - a) * sx; val bottom = c + (d - c) * sx
            return top + (bottom - top) * sy
        }
        fun evaluate(id: Int, u: Float, v: Float, depth: Int = 0): Float {
            if (depth > 24) return 0f
            val n = byId[id] ?: return 0f
            fun a() = n.inputA?.let { evaluate(it, u, v, depth + 1) } ?: n.value
            fun b() = n.inputB?.let { evaluate(it, u, v, depth + 1) } ?: n.value
            val s = n.scale.coerceIn(0.1f, 128f)
            return when (n.kind) {
                Kind.OUTPUT -> a()
                Kind.CONSTANT -> n.value
                Kind.NOISE -> smoothNoise(u * s, v * s, n.seed)
                Kind.VORONOI -> {
                    val x = u * s; val y = v * s; val gx = floor(x).toInt(); val gy = floor(y).toInt(); var nearest = 9f
                    for (oy in -1..1) for (ox in -1..1) {
                        val cx = gx + ox + hash(gx + ox, gy + oy, n.seed)
                        val cy = gy + oy + hash(gx + ox, gy + oy, n.seed + 91)
                        nearest = min(nearest, hypot(x - cx, y - cy))
                    }
                    (nearest / 0.707f).coerceIn(0f, 1f)
                }
                Kind.GRADIENT -> ((u * 0.7f + v * 0.3f) * s / 8f).coerceIn(0f, 1f)
                Kind.CHECKER -> if ((floor(u * s).toInt() + floor(v * s).toInt()) % 2 == 0) 0f else 1f
                Kind.STRIPES -> (0.5f + 0.5f * sin(u * s * 2f * PI.toFloat())).coerceIn(0f, 1f)
                Kind.MARBLE -> (0.5f + 0.5f * sin((u * s + sin(v * s * 0.7f) * 0.35f) * 2f * PI.toFloat())).coerceIn(0f, 1f)
                Kind.WOOD -> (0.5f + 0.5f * sin((hypot((u - .5f) * s, (v - .5f) * s) + sin(v * s) * .18f) * 18f)).coerceIn(0f, 1f)
                Kind.ADD -> (a() + b()).coerceIn(0f, 1f)
                Kind.SUBTRACT -> (a() - b()).coerceIn(0f, 1f)
                Kind.MULTIPLY -> (a() * b()).coerceIn(0f, 1f)
                Kind.DIVIDE -> (a() / b().coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
                Kind.MIN -> min(a(), b())
                Kind.MAX -> max(a(), b())
                Kind.MIX -> (a() * (1f - n.value.coerceIn(0f, 1f)) + b() * n.value.coerceIn(0f, 1f)).coerceIn(0f, 1f)
            }
        }
        // Evaluate once per pixel. Scalar output is represented as a grayscale map for every PBR channel.
        for (y in 0 until size) for (x in 0 until size) {
            val value = evaluate(sourceId, x.toFloat() / (size - 1), y.toFloat() / (size - 1)).coerceIn(0f, 1f)
            val c = (value * 255f).roundToInt().coerceIn(0, 255)
            pixels[y * size + x] = AndroidColor.rgb(c, c, c)
        }
        return pixels
    }
}
