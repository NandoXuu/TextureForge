package com.nandox.textureforge.util

import android.content.ContentResolver
import android.net.Uri
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** CPU-side glTF topology reader. Reads triangle primitives and TEXCOORD_0 for UV inspection. */
object MeshTopology {
    data class Vertex(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)
    data class Face(val a: Int, val b: Int, val c: Int, val primitive: Int, val island: Int)
    data class Mesh(val vertices: List<Vertex>, val faces: List<Face>, val primitiveNames: List<String>, val hasUv: Boolean)

    fun read(resolver: ContentResolver, uri: Uri): Mesh {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Não foi possível ler o modelo")
        require(bytes.size >= 20 && ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int == 0x46546C67) { "A inspeção de malha exige GLB 2.0" }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.position(12)
        val jsonLength = b.int; val jsonType = b.int
        require(jsonType == 0x4E4F534A && jsonLength > 0 && jsonLength <= b.remaining()) { "Chunk JSON GLB inválido" }
        val root = JsonParser.parseString(ByteArray(jsonLength).also { b.get(it) }.toString(Charsets.UTF_8).trimEnd('\u0000',' ')).asJsonObject
        var bin = ByteArray(0)
        while (b.remaining() >= 8) {
            val n = b.int; val type = b.int
            require(n >= 0 && n <= b.remaining()) { "Chunk binário inválido" }
            val data = ByteArray(n); b.get(data); if (type == 0x004E4942) bin = data
        }
        val views = root.getAsJsonArray("bufferViews")
        val accessors = root.getAsJsonArray("accessors")
        fun accessor(index: Int): Pair<JsonObject, ByteBuffer> {
            val a = accessors[index].asJsonObject
            val vi = a.get("bufferView").asInt
            val view = views[vi].asJsonObject
            val offset = (view.get("byteOffset")?.asInt ?: 0) + (a.get("byteOffset")?.asInt ?: 0)
            val length = view.get("byteLength").asInt
            require(offset >= 0 && length >= 0 && offset + length <= bin.size) { "Accessor fora do buffer" }
            val bb = ByteBuffer.wrap(bin, offset, length).slice().order(ByteOrder.LITTLE_ENDIAN)
            return a to bb
        }
        fun components(a: JsonObject) = when (a.get("type").asString) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; else -> error("Accessor não suportado") }
        fun floatValues(index: Int): List<Float> {
            val (a, bb) = accessor(index); require(a.get("componentType").asInt == 5126) { "Atributo não está em float32" }
            val count = a.get("count").asInt * components(a)
            return List(count) { bb.float }
        }
        fun indexValues(index: Int): List<Int> {
            val (a, bb) = accessor(index); val count = a.get("count").asInt
            return List(count) { when (a.get("componentType").asInt) { 5121 -> bb.get().toInt() and 255; 5123 -> bb.short.toInt() and 65535; 5125 -> bb.int; else -> error("Índice de malha não suportado") } }
        }
        val meshes = root.getAsJsonArray("meshes") ?: error("GLB sem malhas")
        val vertices = mutableListOf<Vertex>(); val rawFaces = mutableListOf<Triple<Int,Int,Int>>(); val facePrims = mutableListOf<Int>(); val names = mutableListOf<String>()
        var primitiveId = 0; var anyUv = false
        meshes.forEach { meshEl ->
            val mesh = meshEl.asJsonObject
            mesh.getAsJsonArray("primitives").forEach { primEl ->
                val p = primEl.asJsonObject; val attrs = p.getAsJsonObject("attributes")
                val posId = attrs.get("POSITION")?.asInt ?: error("Primitive sem POSITION")
                val pos = floatValues(posId); val uvId = attrs.get("TEXCOORD_0")?.asInt
                val uv = uvId?.let(::floatValues); if (uv != null) anyUv = true
                val base = vertices.size
                for (i in pos.indices step 3) vertices += Vertex(pos[i],pos[i+1],pos[i+2], uv?.getOrNull((i/3)*2) ?: Float.NaN, uv?.getOrNull((i/3)*2+1) ?: Float.NaN)
                val idx = p.get("indices")?.asInt?.let(::indexValues) ?: (0 until pos.size/3).toList()
                require((p.get("mode")?.asInt ?: 4) == 4) { "Somente primitivas TRIANGLES são suportadas na inspeção" }
                for (i in 0 until idx.size-2 step 3) { rawFaces += Triple(base+idx[i],base+idx[i+1],base+idx[i+2]); facePrims += primitiveId }
                names += "Mesh ${names.size+1} · Primitive ${primitiveId+1}"; primitiveId++
            }
        }
        val islandIds = IntArray(rawFaces.size) { -1 }; val edgeOwners = HashMap<String,Int>(); var island = 0
        fun key(x: Float,y: Float) = "${(x*100000).roundToInt()}:${(y*100000).roundToInt()}"
        val parent = IntArray(rawFaces.size) { it }
        fun find(x0:Int):Int { var x=x0; while(parent[x]!=x) { parent[x]=parent[parent[x]]; x=parent[x] }; return x }
        fun union(a:Int,c:Int) { val x=find(a); val y=find(c); if(x!=y) parent[y]=x }
        if (anyUv) rawFaces.forEachIndexed { fi, f ->
            val vs = listOf(vertices[f.first],vertices[f.second],vertices[f.third]); for (e in 0..2) {
                val a=vs[e]; val c=vs[(e+1)%3]; val ka=key(a.u,a.v); val kc=key(c.u,c.v); val edge=if(ka<kc) "$ka|$kc" else "$kc|$ka"
                edgeOwners.put(edge,fi)?.let { union(fi,it) }
            }
        }
        val islandMap=linkedMapOf<Int,Int>(); rawFaces.indices.forEach { i -> val rootId=find(i); islandIds[i]=islandMap.getOrPut(rootId){islandMap.size} }
        val faces=rawFaces.mapIndexed { i,f -> Face(f.first,f.second,f.third,facePrims[i],islandIds[i]) }
        return Mesh(vertices,faces,names,anyUv)
    }

    /** Simple deterministic planar unwrap for meshes that have no TEXCOORD_0. */
    fun planarUnwrap(mesh: Mesh): Mesh {
        if (mesh.hasUv) return mesh
        val minX=mesh.vertices.minOfOrNull{it.x}?:0f; val maxX=mesh.vertices.maxOfOrNull{it.x}?:1f
        val minY=mesh.vertices.minOfOrNull{it.y}?:0f; val maxY=mesh.vertices.maxOfOrNull{it.y}?:1f
        val dx=(maxX-minX).coerceAtLeast(0.0001f); val dy=(maxY-minY).coerceAtLeast(0.0001f)
        return mesh.copy(vertices=mesh.vertices.map { it.copy(u=((it.x-minX)/dx).coerceIn(0f,1f),v=(1f-(it.y-minY)/dy).coerceIn(0f,1f)) },hasUv=true)
    }
}
