package com.nandox.textureforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import com.nandox.textureforge.engine.FilamentModelView
import com.nandox.textureforge.util.TextureDocument
import com.nandox.textureforge.util.MeshTopology
import com.nandox.textureforge.util.NodeShaderGraph
import androidx.compose.ui.platform.LocalContext

@Composable
fun TextureForgeScreen(
    modelName: String,
    modelUri: android.net.Uri?,
    notice: String,
    onImportModel: () -> Unit,
    onImportImage: () -> Unit,
    onExport: () -> Unit,
    onExportGlb: () -> Unit,
    onNotice: (String) -> Unit
) {
    var tab by remember { mutableStateOf("3D") }
    var tool by remember { mutableStateOf("Brush") }
    var color by remember { mutableLongStateOf(0xFFB69CFF) }
    var brush by remember { mutableFloatStateOf(18f) }
    var mirror by remember { mutableStateOf(false) }
    var channel by remember { mutableStateOf(TextureDocument.activeChannel) }
    val context = LocalContext.current
    var mesh by remember(modelUri) { mutableStateOf<MeshTopology.Mesh?>(null) }
    var selectedFace by remember(modelUri) { mutableIntStateOf(-1) }
    LaunchedEffect(modelUri) { mesh = modelUri?.let { runCatching { MeshTopology.read(context.contentResolver, it) }.getOrNull() } }
    val bg = Color(0xFF101014)

    Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TEXTUREFORGE", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("MOBILE MATERIAL WORKSPACE", color = Color(0xFF9A91AB), style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onImportModel) { Icon(Icons.Default.FolderOpen, "Importar modelo", tint = Color.White) }
            IconButton(onClick = onImportImage) { Icon(Icons.Default.AddPhotoAlternate, "Importar imagem", tint = Color.White) }
            IconButton(onClick = onExport) { Icon(Icons.Default.FileDownload, "Exportar PNG", tint = Color.White) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("3D", "Paint", "UV", "Materials", "Nodes", "Mesh").forEach { item ->
                FilterChip(selected = tab == item, onClick = { tab = item }, label = { Text(item) })
            }
        }
        when (tab) {
            "3D" -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF181820))) {
                    if (modelUri != null) FilamentModelView(modelUri, Modifier.fillMaxSize(), onNotice)
                    else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ViewInAr, null, tint = Color(0xFF82769C), modifier = Modifier.size(64.dp))
                        Text("Nenhum modelo carregado", color = Color.White)
                        Text("Importe um GLB para visualizar", color = Color.Gray)
                        Spacer(Modifier.height(8.dp)); Button(onClick = onImportModel) { Text("Abrir modelo") }
                    }
                    Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                        Text(modelName, color = Color.White)
                        Text("Filament · GLB / glTF embutido", color = Color(0xFFB69CFF), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text("Arraste para orbitar · use pinça para zoom", color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
            }
            "Paint", "UV" -> {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToolButton("Brush", tool == "Brush") { tool = "Brush" }
                    ToolButton("Eraser", tool == "Eraser") { tool = "Eraser" }
                    ToolButton("Fill", false) { TextureDocument.fill(Color(color).toArgb()); tool = "Brush"; onNotice("Canal $channel preenchido") }
                    ToolButton("Stamp", false) { onImportImage() }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(channel, color = Color.White, modifier = Modifier.weight(1f))
                    IconButton(onClick = { TextureDocument.undo() }) { Icon(Icons.Default.Undo, "Desfazer", tint = Color.White) }
                    IconButton(onClick = { TextureDocument.redo() }) { Icon(Icons.Default.Redo, "Refazer", tint = Color.White) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF25252E))) {
                    if (tab == "UV" && mesh != null) UvEditor(Modifier.fillMaxSize().padding(8.dp), mesh!!, selectedFace) { selectedFace = it }
                    else TextureCanvas(Modifier.fillMaxSize().padding(8.dp), Color(color), brush, mirror, tool == "Eraser")
                    Text(if (tab == "UV") (if (mesh?.hasUv == true) "UV ATLAS · TOQUE PARA SELECIONAR FACES" else "UV ATLAS · SEM UV ORIGINAL; USE UNWRAP PLANAR") else "2D TEXTURE CANVAS", color = Color(0xFFB7AEC8), modifier = Modifier.align(Alignment.TopStart).padding(12.dp), style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pincel", color = Color.White)
                    Slider(value = brush, onValueChange = { brush = it }, valueRange = 2f..120f, modifier = Modifier.weight(1f))
                    Text("${brush.toInt()}px", color = Color.Gray)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0xFFB69CFF, 0xFFFF6B6B, 0xFFFFC857, 0xFF69D5A5, 0xFF6BB7FF, 0xFFFFFFFF, 0xFF222222).forEach { swatch ->
                        Box(Modifier.padding(4.dp).size(27.dp).clip(RoundedCornerShape(50)).background(Color(swatch)).border(if (color == swatch) 2.dp else 0.dp, Color.White, RoundedCornerShape(50)).clickable { color = swatch })
                    }
                    Spacer(Modifier.width(8.dp)); Text("Espelho", color = Color.White)
                    Switch(checked = mirror, onCheckedChange = { mirror = it })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("1024 × 1024", color = Color.Gray)
                    TextButton(onClick = { TextureDocument.clear() }) { Text("Limpar") }
                    TextButton(onClick = onExport) { Text("Exportar PNG") }
                }
            }
            "Nodes" -> NodeShaderEditor(Modifier.weight(1f).fillMaxWidth(), channel, onNotice)
            "Materials" -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("PBR Texture Channels", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text("Cada canal mantém uma imagem independente de 1024 × 1024.", color = Color.Gray)
                    TextureDocument.channels.forEach { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = if (channel == item) Color(0xFF383047) else Color(0xFF20202A)), onClick = {
                            channel = item; TextureDocument.selectChannel(item); tab = "Paint"
                        }) {
                            Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Layers, null, tint = Color(0xFFB69CFF))
                                Text(item, color = Color.White, modifier = Modifier.weight(1f))
                                Text("Abrir", color = Color(0xFFB69CFF))
                            }
                        }
                    }
                    Divider(color = Color(0xFF393641))
                    Text("Geradores de textura", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text("Nós procedurais rasterizados: ruído, xadrez, listras, mármore, madeira, Voronoi e gradiente.", color = Color.Gray)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Noise", "Checker", "Stripes", "Marble", "Wood", "Voronoi", "Gradient").forEach { kind ->
                            OutlinedButton(onClick = { TextureDocument.generate(kind); onNotice("Padrão $kind gerado em $channel") }) { Text(kind) }
                        }
                    }
                    OutlinedButton(onClick = {
                        TextureDocument.bakeNormalFromHeight()
                        channel = "Normal"
                        onNotice("Normal map calculado a partir do Height map")
                    }) { Text("Gerar Normal a partir de Height") }
                    Text("Exportação GLB: incorpora Base Color, Normal, AO, Emissive e Metallic/Roughness (Roughness no canal G e Metallic no B) no primeiro material do arquivo.", color = Color(0xFF9DD6B2), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onExportGlb, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(8.dp)); Text("Exportar modelo GLB com PBR") }
                }
            }
            else -> {
                Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Mesh Inspector", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    if (mesh != null) {
                        val m = mesh!!
                        listOf("Vértices" to m.vertices.size, "Triângulos" to m.faces.size, "Ilhas UV" to (m.faces.maxOfOrNull { it.island }?.plus(1) ?: 0), "Primitivas" to m.primitiveNames.size).forEach { (label,value) ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF20202A))) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, color = Color.White); Text(value.toString(), color = Color(0xFFB69CFF)) }
                            }
                        }
                        Text(if (m.hasUv) "TEXCOORD_0 encontrado. Ilhas calculadas pela continuidade das arestas UV." else "O modelo não possui UV0. O unwrap planar de visualização está disponível, mas não altera a geometria exportada.", color = Color.Gray)
                        if (!m.hasUv) OutlinedButton(onClick = { mesh = MeshTopology.planarUnwrap(m); onNotice("Projeção planar gerada para visualização UV") }, modifier = Modifier.fillMaxWidth()) { Text("Gerar unwrap planar (visualização)") }
                        OutlinedButton(onClick = { selectedFace = -1; tab = "UV" }, modifier = Modifier.fillMaxWidth()) { Text("Abrir editor UV") }
                        Text("Seleção de face: ${if (selectedFace >= 0) selectedFace + 1 else "nenhuma"}", color = Color.White)
                    } else {
                        Text("Importe um GLB 2.0 para extrair vértices, triângulos, primitivas e ilhas UV.", color = Color.Gray)
                    }
                    Text("FBX binário/ASCII ainda não é convertido nesta versão. Importe GLB para inspeção e edição UV.", color = Color(0xFFFFC857))
                }
            }
        }
        Surface(color = Color(0xFF191920)) { Text(notice, color = Color(0xFFB9B1C7), modifier = Modifier.fillMaxWidth().padding(9.dp), style = MaterialTheme.typography.labelSmall, maxLines = 2) }
    }
}

@Composable private fun NodeShaderEditor(modifier: Modifier, channel: String, onNotice: (String) -> Unit) {
    NodeShaderGraph.revision.intValue
    val scope = rememberCoroutineScope()
    val nodes = NodeShaderGraph.nodes.toList()
    val selected = NodeShaderGraph.selected()
    var addMenu by remember { mutableStateOf(false) }
    var inputMenu by remember { mutableStateOf(false) }
    var editingInput by remember { mutableIntStateOf(0) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Shader Graph", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text("Nós procedurais conectáveis · saída escalar", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            }
            Box {
                OutlinedButton(onClick = { addMenu = true }) { Icon(Icons.Default.Add, null); Text(" Nó") }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    NodeShaderGraph.Kind.values().filter { it != NodeShaderGraph.Kind.OUTPUT }.forEach { kind ->
                        DropdownMenuItem(text = { Text(kind.title) }, onClick = { NodeShaderGraph.add(kind); addMenu = false })
                    }
                    DropdownMenuItem(text = { Text("Material Output") }, onClick = { NodeShaderGraph.add(NodeShaderGraph.Kind.OUTPUT); addMenu = false })
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF20202A))) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("GRAPH NODES", color = Color(0xFFB69CFF), style = MaterialTheme.typography.labelSmall)
                nodes.forEach { node ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (node.id == NodeShaderGraph.selectedNodeId) Color(0xFF403552) else Color(0xFF2B2B35)).clickable { NodeShaderGraph.select(node.id) }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (node.kind == NodeShaderGraph.Kind.OUTPUT) Icons.Default.Save else Icons.Default.Layers, null, tint = Color(0xFFC7B3FF))
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(node.label, color = Color.White)
                            Text("#${node.id} · ${node.kind.name}", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                        }
                        if (node.kind != NodeShaderGraph.Kind.OUTPUT) IconButton(onClick = { NodeShaderGraph.remove(node.id) }) { Icon(Icons.Default.Delete, "Remover nó", tint = Color(0xFFFF8A80)) }
                    }
                }
            }
        }
        if (selected != null) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF20202A))) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PROPRIEDADES · ${selected.label}", color = Color(0xFFB69CFF), style = MaterialTheme.typography.labelSmall)
                    if (selected.kind == NodeShaderGraph.Kind.OUTPUT || selected.kind.inputs > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Entrada A", color = Color.White, modifier = Modifier.weight(1f))
                            Box {
                                OutlinedButton(onClick = { editingInput = 1; inputMenu = true }) { Text(nodes.firstOrNull { it.id == selected.inputA }?.label ?: "Desconectado") }
                                DropdownMenu(expanded = inputMenu && editingInput == 1, onDismissRequest = { inputMenu = false }) {
                                    DropdownMenuItem(text = { Text("Desconectado") }, onClick = { NodeShaderGraph.update(selected.id) { it.copy(inputA = null) }; inputMenu = false })
                                    nodes.filter { it.id != selected.id && it.kind != NodeShaderGraph.Kind.OUTPUT }.forEach { source ->
                                        DropdownMenuItem(text = { Text(source.label) }, onClick = { NodeShaderGraph.update(selected.id) { it.copy(inputA = source.id) }; inputMenu = false })
                                    }
                                }
                            }
                        }
                    }
                    if (selected.kind.inputs == 2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Entrada B", color = Color.White, modifier = Modifier.weight(1f))
                            Box {
                                OutlinedButton(onClick = { editingInput = 2; inputMenu = true }) { Text(nodes.firstOrNull { it.id == selected.inputB }?.label ?: "Desconectado") }
                                DropdownMenu(expanded = inputMenu && editingInput == 2, onDismissRequest = { inputMenu = false }) {
                                    DropdownMenuItem(text = { Text("Desconectado") }, onClick = { NodeShaderGraph.update(selected.id) { it.copy(inputB = null) }; inputMenu = false })
                                    nodes.filter { it.id != selected.id && it.kind != NodeShaderGraph.Kind.OUTPUT }.forEach { source ->
                                        DropdownMenuItem(text = { Text(source.label) }, onClick = { NodeShaderGraph.update(selected.id) { it.copy(inputB = source.id) }; inputMenu = false })
                                    }
                                }
                            }
                        }
                    }
                    if (selected.kind == NodeShaderGraph.Kind.CONSTANT || selected.kind == NodeShaderGraph.Kind.MIX) {
                        Text("Valor: ${"%.2f".format(selected.value)}", color = Color.White)
                        Slider(value = selected.value, onValueChange = { value -> NodeShaderGraph.update(selected.id) { it.copy(value = value) } }, valueRange = 0f..1f)
                    }
                    if (selected.kind in listOf(NodeShaderGraph.Kind.NOISE, NodeShaderGraph.Kind.VORONOI, NodeShaderGraph.Kind.GRADIENT, NodeShaderGraph.Kind.CHECKER, NodeShaderGraph.Kind.STRIPES, NodeShaderGraph.Kind.MARBLE, NodeShaderGraph.Kind.WOOD)) {
                        Text("Escala: ${"%.1f".format(selected.scale)}", color = Color.White)
                        Slider(value = selected.scale, onValueChange = { value -> NodeShaderGraph.update(selected.id) { it.copy(scale = value) } }, valueRange = 1f..64f)
                        Text("Seed: ${selected.seed}", color = Color.Gray)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { NodeShaderGraph.update(selected.id) { it.copy(seed = it.seed - 1) } }) { Text("− Seed") }
                            OutlinedButton(onClick = { NodeShaderGraph.update(selected.id) { it.copy(seed = it.seed + 1) } }) { Text("+ Seed") }
                        }
                    }
                    Text("Operação: ${selected.kind.title}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onClick = {
            scope.launch {
                val success = NodeShaderGraph.bake()
                onNotice(if (success) "Shader graph avaliado e aplicado ao canal $channel" else "Adicione um nó de saída e conecte uma textura")
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Bolt, null); Spacer(Modifier.width(8.dp)); Text("Avaliar e aplicar no canal $channel")
        }
        Text("As conexões são avaliadas por pixel em segundo plano e geram uma textura 1024×1024 no canal PBR selecionado. Esta versão é um shader graph procedural com bake CPU; não é ainda um shader GPU em tempo real no viewport.", color = Color(0xFFFFD180), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable private fun UvEditor(modifier: Modifier, mesh: MeshTopology.Mesh, selectedFace: Int, onSelect: (Int) -> Unit) {
    Canvas(modifier.pointerInput(mesh) {
        detectTapGestures { p ->
            val side = minOf(size.width, size.height); val left=(size.width-side)/2f; val top=(size.height-side)/2f
            val u=((p.x-left)/side).coerceIn(0f,1f); val v=1f-((p.y-top)/side).coerceIn(0f,1f)
            fun inside(a: MeshTopology.Vertex,b: MeshTopology.Vertex,c: MeshTopology.Vertex): Boolean {
                val d=(b.v-c.v)*(a.u-c.u)+(c.u-b.u)*(a.v-c.v)
                if (kotlin.math.abs(d)<1e-8f) return false
                val x=((b.v-c.v)*(u-c.u)+(c.u-b.u)*(v-c.v))/d
                val y=((c.v-a.v)*(u-c.u)+(a.u-c.u)*(v-c.v))/d
                return x>=0f && y>=0f && x+y<=1f
            }
            val hit=mesh.faces.indexOfLast { f -> inside(mesh.vertices[f.a],mesh.vertices[f.b],mesh.vertices[f.c]) }
            if(hit>=0) onSelect(hit)
        }
    }) {
        val side=minOf(size.width,size.height); val left=(size.width-side)/2f; val top=(size.height-side)/2f
        drawRect(Color(0xFF292932), Offset(left,top), androidx.compose.ui.geometry.Size(side,side))
        val step=side/16f
        for(i in 0..16){ drawLine(Color(0xFF41414D),Offset(left+i*step,top),Offset(left+i*step,top+side),1f); drawLine(Color(0xFF41414D),Offset(left,top+i*step),Offset(left+side,top+i*step),1f) }
        mesh.faces.forEachIndexed { index,f ->
            val a=mesh.vertices[f.a]; val b=mesh.vertices[f.b]; val c=mesh.vertices[f.c]
            if(a.u.isFinite()&&b.u.isFinite()&&c.u.isFinite()) {
                fun pt(v:MeshTopology.Vertex)=Offset(left+v.u*side,top+(1f-v.v)*side)
                val color=if(index==selectedFace) Color(0x99FFB74D) else Color(0xFFB69CFF)
                drawLine(color,pt(a),pt(b),if(index==selectedFace) 3f else 1.2f); drawLine(color,pt(b),pt(c),if(index==selectedFace) 3f else 1.2f); drawLine(color,pt(c),pt(a),if(index==selectedFace) 3f else 1.2f)
            }
        }
    }
}

@Composable private fun ToolButton(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable private fun TextureCanvas(modifier: Modifier, brushColor: Color, brushSize: Float, mirror: Boolean, erase: Boolean) {
    val revision = TextureDocument.revision.intValue
    val bitmap = remember(revision) { TextureDocument.bitmap.asImageBitmap() }
    var points by remember { mutableStateOf(listOf<Offset>()) }
    Canvas(modifier.pointerInput(brushColor, brushSize, mirror, erase) {
        detectDragGestures(
            onDragStart = { points = listOf(it) },
            onDrag = { change, _ -> points = points + change.position; change.consume() },
            onDragEnd = {
                val side = minOf(size.width, size.height)
                if (side > 0f) {
                    val left = (size.width - side) / 2f
                    val top = (size.height - side) / 2f
                    val mapped = points.map { Offset(((it.x - left) / side * TextureDocument.SIZE).coerceIn(0f, 1024f), ((it.y - top) / side * TextureDocument.SIZE).coerceIn(0f, 1024f)) }
                    TextureDocument.stroke(mapped.map { it.x to it.y }, brushColor.toArgb(), brushSize * (TextureDocument.SIZE / side), mirror, erase)
                }
                points = emptyList()
            }
        )
    }) {
        val side = minOf(size.width, size.height)
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val cell = side / 16f
        for (y in 0..16) for (x in 0..16) {
            drawRect(if ((x+y)%2==0) Color(0xFF34343D) else Color(0xFF292932), Offset(left + x*cell, top + y*cell), androidx.compose.ui.geometry.Size(cell,cell))
        }
        drawImage(bitmap, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(side.toInt(), side.toInt()))
        if (points.size > 1) for (i in 1 until points.size) drawLine(brushColor, points[i-1], points[i], brushSize, cap = StrokeCap.Round)
    }
}
