package com.nandox.textureforge

import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.nandox.textureforge.ui.TextureForgeScreen
import com.nandox.textureforge.util.TextureDocument
import com.nandox.textureforge.util.GltfExporter
import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    private var importCallback: ((Uri) -> Unit)? = null
    private var currentModelUri: Uri? = null

    private val openModel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            importCallback?.invoke(it)
        }
    }
    private val openImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching { TextureDocument.loadStamp(this, it) }
                .onSuccess { lastNotice.value = "Imagem aplicada ao canal ${TextureDocument.activeChannel}" }
                .onFailure { error -> lastNotice.value = "Falha ao importar imagem: ${error.message}" }
        }
    }
    private val saveTexture = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        uri?.let {
            runCatching { TextureDocument.writePng(this, it) }
                .onSuccess { lastNotice.value = "PNG exportado: ${TextureDocument.activeChannel}" }
                .onFailure { error -> lastNotice.value = "Falha ao exportar: ${error.message}" }
        }
    }

    private val saveGlb = registerForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { destination ->
        val source = currentModelUri
        if (destination != null && source != null) {
            runCatching { GltfExporter.export(this, source, destination) }
                .onSuccess { lastNotice.value = "GLB exportado com mapas PBR incorporados" }
                .onFailure { lastNotice.value = "Falha ao exportar GLB: ${it.message}" }
        }
    }

    private val lastNotice = mutableStateOf("Importe um GLB para começar")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var modelUri by remember { mutableStateOf<Uri?>(null) }
            var modelName by remember { mutableStateOf("Nenhum modelo carregado") }
            var notice by remember { lastNotice }
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFFB69CFF), secondary = Color(0xFF8D78D8),
                background = Color(0xFF101014), surface = Color(0xFF1B1B22)
            )) {
                TextureForgeScreen(
                    modelName = modelName,
                    modelUri = modelUri,
                    notice = notice,
                    onImportModel = {
                        importCallback = { uri ->
                            modelUri = uri
                            currentModelUri = uri
                            modelName = displayName(uri)
                            notice = "Arquivo selecionado: $modelName"
                        }
                        openModel.launch(arrayOf("*/*"))
                    },
                    onImportImage = { openImage.launch(arrayOf("image/png", "image/jpeg", "image/webp", "image/*")) },
                    onExport = { saveTexture.launch("textureforge_${TextureDocument.activeChannel.lowercase().replace(' ', '_')}.png") },
                    onExportGlb = {
                        if (currentModelUri == null) notice = "Importe primeiro um GLB para exportar o modelo alterado"
                        else saveGlb.launch("textureforge_edited.glb")
                    },
                    onNotice = { notice = it }
                )
            }
        }
    }

    private fun displayName(uri: Uri): String {
        var name: String? = null
        val cursor: Cursor? = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use { if (it.moveToFirst()) name = it.getString(0) }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Modelo 3D"
    }
}
