package com.nandox.textureforge.engine

import android.content.Context
import android.net.Uri
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceView
import android.util.Base64
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Filament
import com.google.android.filament.utils.ModelViewer
import java.nio.ByteBuffer

/** Filament viewport for self-contained binary glTF (.glb) documents. */
@Composable
fun FilamentModelView(uri: Uri?, modifier: Modifier = Modifier, onStatus: (String) -> Unit = {}) {
    val context = LocalContext.current
    var holder by remember { mutableStateOf<ViewportHolder?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).also { surface ->
                FilamentBootstrap.ensureInitialized()
                holder = ViewportHolder(ctx, surface, onStatus)
            }
        },
        update = { surface ->
            val current = holder
            if (current != null && uri != null && current.loadedUri != uri) {
                try {
                    current.clearModel()
                    val displayName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: uri.lastPathSegment.orEmpty()
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    when (extension) {
                        "fbx" -> onStatus("FBX identificado. O conversor FBX ainda não está incluído nesta compilação.")
                        "gltf" -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("Não foi possível ler o arquivo")
                            require(bytes.size in 2..(64 * 1024 * 1024)) { "glTF JSON inválido ou maior que 64 MB" }
                            current.loadGltf(uri, ByteBuffer.wrap(bytes))
                        }
                        "glb" -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("Não foi possível ler o arquivo")
                            require(bytes.size >= 20 && bytes.size <= 512 * 1024 * 1024) { "GLB inválido ou maior que 512 MB" }
                            current.load(uri, ByteBuffer.wrap(bytes))
                        }
                        else -> onStatus("Formato .$extension não suportado pelo viewport. Selecione GLB.")
                    }
                } catch (e: Exception) {
                    onStatus("Falha ao abrir modelo: ${e.message ?: "arquivo inválido"}")
                }
            }
        }
    )
    DisposableEffect(Unit) { onDispose { holder?.destroy(); holder = null } }
}

private class ViewportHolder(context: Context, private val surface: SurfaceView, private val status: (String) -> Unit) : Choreographer.FrameCallback {
    private val viewer = ModelViewer(surface)
    var loadedUri: Uri? = null
        private set
    private var running = true

    init {
        surface.setOnTouchListener { _, event: MotionEvent -> viewer.onTouchEvent(event); true }
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun clearModel() {
        viewer.destroyModel()
        loadedUri = null
    }

    fun load(uri: Uri, data: ByteBuffer) {
        viewer.loadModelGlb(data)
        check(viewer.asset != null) { "Filament não reconheceu o GLB" }
        viewer.transformToUnitCube()
        loadedUri = uri
        status("GLB carregado no Filament")
    }

    fun loadGltf(uri: Uri, json: ByteBuffer) {
        viewer.loadModelGltf(json) { resource ->
            val comma = resource.indexOf(',')
            if (!resource.startsWith("data:") || comma < 0) null else {
                val metadata = resource.substring(0, comma)
                val payload = resource.substring(comma + 1)
                val bytes = if (metadata.endsWith(";base64", ignoreCase = true)) {
                    Base64.decode(payload, Base64.DEFAULT)
                } else {
                    android.net.Uri.decode(payload).toByteArray(Charsets.UTF_8)
                }
                ByteBuffer.wrap(bytes)
            }
        }
        check(viewer.asset != null) { "glTF possui recursos externos ausentes ou JSON inválido; tente converter para GLB" }
        viewer.transformToUnitCube()
        loadedUri = uri
        status("glTF carregado com recursos embutidos")
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        viewer.render(frameTimeNanos)
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun destroy() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        // ModelViewer registers its own detach listener and destroys the Filament engine
        // when Android removes this SurfaceView from the window.
    }
}


private object FilamentBootstrap {
    @Volatile
    private var initialized = false

    @Synchronized
    fun ensureInitialized() {
        if (!initialized) {
            Filament.init()
            initialized = true
        }
    }
}
