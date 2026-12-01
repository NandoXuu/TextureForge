package com.nandox.textureforge.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Embeds the edited PBR maps into a GLB 2.0 file without changing mesh/accessor data. */
object GltfExporter {
    fun export(context: Context, source: Uri, destination: Uri) {
        val input = context.contentResolver.openInputStream(source)?.use { it.readBytes() }
            ?: error("Não foi possível ler o GLB original")
        require(input.size >= 20 && input.size <= 512 * 1024 * 1024) { "GLB inválido" }
        val header = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        require(header.int == 0x46546C67 && header.int == 2) { "O exportador exige GLB 2.0" }
        val declaredLength = header.int
        require(declaredLength <= input.size && declaredLength >= 20) { "Cabeçalho GLB inconsistente" }
        var json: JsonObject? = null
        var bin = ByteArray(0)
        while (header.position() + 8 <= declaredLength) {
            val length = header.int
            val type = header.int
            require(length >= 0 && header.position().toLong() + length <= declaredLength) { "Chunk GLB inválido" }
            val bytes = ByteArray(length); header.get(bytes)
            when (type) {
                0x4E4F534A -> json = JsonParser.parseString(bytes.toString(Charsets.UTF_8).trimEnd('\u0000', ' ')).asJsonObject
                0x004E4942 -> bin = bytes
            }
        }
        val root = json ?: error("Chunk JSON ausente")
        val buffers = root.getAsJsonArray("buffers") ?: JsonArray().also { root.add("buffers", it) }
        require(buffers.size() > 0) { "GLB sem buffer binário" }
        val buffer0 = buffers[0].asJsonObject
        val views = root.getAsJsonArray("bufferViews") ?: JsonArray().also { root.add("bufferViews", it) }
        val images = root.getAsJsonArray("images") ?: JsonArray().also { root.add("images", it) }
        val textures = root.getAsJsonArray("textures") ?: JsonArray().also { root.add("textures", it) }
        val materials = root.getAsJsonArray("materials") ?: JsonArray().also { root.add("materials", it) }
        require(materials.size() > 0) { "O modelo não possui material para receber as texturas" }

        fun appendPng(bitmap: Bitmap): Int {
            while (bin.size % 4 != 0) bin += 0.toByte()
            val offset = bin.size
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            val png = stream.toByteArray()
            bin += png
            val view = JsonObject().apply {
                addProperty("buffer", 0); addProperty("byteOffset", offset)
                addProperty("byteLength", png.size)
            }
            views.add(view)
            val imageIndex = images.size()
            images.add(JsonObject().apply { addProperty("bufferView", views.size() - 1); addProperty("mimeType", "image/png") })
            val textureIndex = textures.size()
            textures.add(JsonObject().apply { addProperty("source", imageIndex) })
            return textureIndex
        }
        val maps = TextureDocument.channels.associateWith { TextureDocument.snapshot(it) }
        val base = appendPng(maps.getValue("Base Color"))
        val normal = appendPng(maps.getValue("Normal"))
        val rough = maps.getValue("Roughness"); val metal = maps.getValue("Metallic")
        val packed = Bitmap.createBitmap(TextureDocument.SIZE, TextureDocument.SIZE, Bitmap.Config.ARGB_8888)
        val rp = IntArray(TextureDocument.SIZE * TextureDocument.SIZE)
        val mp = IntArray(rp.size)
        rough.getPixels(rp, 0, TextureDocument.SIZE, 0, 0, TextureDocument.SIZE, TextureDocument.SIZE)
        metal.getPixels(mp, 0, TextureDocument.SIZE, 0, 0, TextureDocument.SIZE, TextureDocument.SIZE)
        val out = IntArray(rp.size)
        for (i in out.indices) out[i] = Color.rgb(0, Color.red(rp[i]), Color.red(mp[i]))
        packed.setPixels(out, 0, TextureDocument.SIZE, 0, 0, TextureDocument.SIZE, TextureDocument.SIZE)
        val mr = appendPng(packed)
        val ao = appendPng(maps.getValue("AO")); val emissive = appendPng(maps.getValue("Emissive"))
        val material = materials[0].asJsonObject
        val pbr = material.getAsJsonObject("pbrMetallicRoughness") ?: JsonObject().also { material.add("pbrMetallicRoughness", it) }
        pbr.add("baseColorTexture", JsonObject().apply { addProperty("index", base) })
        pbr.add("metallicRoughnessTexture", JsonObject().apply { addProperty("index", mr) })
        pbr.addProperty("metallicFactor", 1.0); pbr.addProperty("roughnessFactor", 1.0)
        material.add("normalTexture", JsonObject().apply { addProperty("index", normal) })
        material.add("occlusionTexture", JsonObject().apply { addProperty("index", ao) })
        material.add("emissiveTexture", JsonObject().apply { addProperty("index", emissive) })
        material.add("emissiveFactor", JsonArray().apply { add(1); add(1); add(1) })
        buffer0.addProperty("byteLength", bin.size)
        val jsonBytes = root.toString().toByteArray(Charsets.UTF_8).let { raw ->
            val padded = raw.size + ((4 - raw.size % 4) % 4)
            raw.copyOf(padded).also { for (i in raw.size until padded) it[i] = 0x20 }
        }
        while (bin.size % 4 != 0) bin += 0.toByte()
        val total = 12 + 8 + jsonBytes.size + 8 + bin.size
        val output = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        output.putInt(0x46546C67); output.putInt(2); output.putInt(total)
        output.putInt(jsonBytes.size); output.putInt(0x4E4F534A); output.put(jsonBytes)
        output.putInt(bin.size); output.putInt(0x004E4942); output.put(bin)
        context.contentResolver.openOutputStream(destination)?.use { it.write(output.array()) }
            ?: error("Não foi possível gravar o GLB de saída")
        (maps.values + packed).forEach { if (!it.isRecycled) it.recycle() }
    }
}
