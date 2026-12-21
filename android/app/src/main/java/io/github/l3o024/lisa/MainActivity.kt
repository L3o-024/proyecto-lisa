package io.github.l3o024.lisa

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

internal val FONDO = Color(0xFF141420)
private val TARJETA = Color(0xFF22222F)
internal val TEXTO = Color(0xFFEDEDF5)
internal val GRIS = Color(0xFF9A9AB0)

class MainActivity : ComponentActivity() {
    private val charla: Charla by viewModels()
    private var esperaPermiso: CompletableDeferred<Boolean>? = null
    private val pedidor = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        esperaPermiso?.complete(it)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        charla.pedirPermiso = { permiso ->
            if (ContextCompat.checkSelfPermission(this, permiso) == PackageManager.PERMISSION_GRANTED) true
            else CompletableDeferred<Boolean>().also { esperaPermiso = it; pedidor.launch(permiso) }.await()
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = FONDO, surface = FONDO,
                onBackground = TEXTO, onSurface = TEXTO)) {
                Surface(Modifier.fillMaxSize(), color = FONDO) { PantallaLisa(charla) }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        WidgetLisa.actualizarTodos(this)
    }
}

@Composable
fun PantallaLisa(c: Charla) {
    val color = Color(c.personalidad.color)
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Encabezado(c, color)
        if (c.mostrarConfig) {
            BackHandler { c.mostrarConfig = false }
            Configuracion(c)
        } else if (c.mostrarCharlas) {
            BackHandler { c.mostrarCharlas = false }
            ListaCharlas(c)
        } else {
            ListaChat(c, Modifier.weight(1f))
            BarraEscribir(c, color)
        }
    }
}

@Composable
fun Encabezado(c: Charla, color: Color) {
    Row(Modifier.fillMaxWidth().background(color.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Esfera(color, c.esfera, Modifier.size(60.dp))
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(c.personalidad.nombre, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TEXTO)
            SelectorModelo(c)
        }
        if (c.personalidad != Equipo.lisa) {
            TextButton(onClick = { c.volverConLisa() }) { Text("↩ Lisa", color = TEXTO) }
        }
        IconButton(onClick = { if (c.mostrarCharlas) c.mostrarCharlas = false else c.abrirListaCharlas() }) {
            Text("💬", fontSize = 22.sp)
        }
        IconButton(onClick = { c.mostrarConfig = !c.mostrarConfig }) { Text("⚙️", fontSize = 22.sp) }
    }
}

@Composable
fun SelectorModelo(c: Charla) {
    if (c.listaModelos.isEmpty()) return
    var abierto by remember { mutableStateOf(false) }
    val agotados = remember(abierto) { c.modelos.agotados() }
    Box {
        Text((c.modeloEnUso ?: "sin modelo") + " ▾", fontSize = 12.sp, color = GRIS,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickableSinEfecto { abierto = true })
        DropdownMenu(abierto, onDismissRequest = { abierto = false }) {
            for (m in c.listaModelos) {
                val agotado = m in agotados
                DropdownMenuItem(
                    text = { Text(m + if (agotado) " (no disponible por ahora)" else "") },
                    enabled = !agotado,
                    onClick = { c.elegirModelo(m); abierto = false })
            }
        }
    }
}

@Composable
fun ListaChat(c: Charla, modifier: Modifier) {
    val estado = rememberLazyListState()
    val cantidad = c.burbujas.size + if (c.pensando != null) 1 else 0
    LaunchedEffect(cantidad) { if (cantidad > 0) estado.animateScrollToItem(cantidad - 1) }
    LazyColumn(modifier.fillMaxWidth(), state = estado, contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(c.burbujas) { i, b -> VistaBurbuja(c, i, b) }
        if (c.pensando != null) item { Pensando(c) }
    }
}

@Composable
fun VistaBurbuja(c: Charla, indice: Int, b: Burbuja) {
    val p = Equipo.buscar(b.quien)
    val colorP = p?.let { Color(it.color) } ?: Color(0xFF8A4FFF)
    when (b.tipo) {
        Tipo.USUARIO -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF3A3A55)).padding(10.dp),
                horizontalAlignment = Alignment.End) {
                b.foto?.let { Miniatura(it, Modifier.size(180.dp)) }
                if (b.texto.isNotBlank()) TextoMarkdown(b.texto, Color(0xFFB9A2FF))
            }
        }
        Tipo.IA -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TARJETA)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(colorP))
            Column(Modifier.padding(10.dp)) {
                if (p != null && b.segundos != null) Text(p.nombre, color = colorP, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                TextoMarkdown(b.texto, claroLink(colorP))
                if (b.fuentes.isNotEmpty()) Fuentes(b.fuentes, claroLink(colorP))
                b.segundos?.let { Text("⏱ $it", fontSize = 11.sp, color = GRIS) }
            }
        }
        Tipo.AVISO -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(b.texto, fontSize = 13.sp, color = GRIS)
            if (b.reintentar) OutlinedButton(onClick = { c.reintentar(indice) }) { Text("Reintentar") }
        }
        // Memoria automática: la personalidad propone guardar un dato y el usuario decide
        Tipo.RECORDAR -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(colorP.copy(alpha = 0.15f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("💾 ¿Lo guardo en Sobre mí?", fontSize = 13.sp, color = GRIS)
            Text(b.texto, color = TEXTO)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { c.responderRecordar(indice, true) }) { Text("Guardar", color = claroLink(colorP)) }
                TextButton(onClick = { c.responderRecordar(indice, false) }) { Text("No", color = GRIS) }
            }
        }
        Tipo.ERROR -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x55B00020)).padding(10.dp)) {
            TextoMarkdown(b.texto, Color.White)
            b.segundos?.let { Text("⏱ $it", fontSize = 11.sp, color = GRIS) }
        }
    }
}

private fun claroLink(c: Color) = androidx.compose.ui.graphics.lerp(c, Color.White, 0.45f)

@Composable
fun Fuentes(fuentes: List<Fuente>, colorLink: Color) {
    var abiertas by remember { mutableStateOf(false) }
    Text("ⓘ Fuentes (${fuentes.size})" + if (abiertas) " ▴" else " ▾", fontSize = 13.sp, color = GRIS,
        modifier = Modifier.padding(top = 6.dp).clickableSinEfecto { abiertas = !abiertas })
    if (abiertas) {
        val texto = fuentes.mapIndexed { i, f ->
            "${i + 1}. [${f.titulo.ifBlank { "fuente" }.replace("[", "(").replace("]", ")")}](${f.link}) · ${f.fecha}"
        }.joinToString("\n")
        TextoMarkdown(texto, colorLink)
    }
}

@Composable
fun Pensando(c: Charla) {
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { ahora = System.currentTimeMillis(); delay(100) } }
    val seg = String.format(java.util.Locale.forLanguageTag("es-AR"), "%.1f", (ahora - c.inicioPensando) / 1000.0)
    Text("${c.pensando} ⏱ $seg s", color = GRIS, fontSize = 14.sp, modifier = Modifier.padding(6.dp))
}

/** Foto chiquita (en la burbuja o arriba de la barra). */
@Composable
fun Miniatura(ruta: String, modifier: Modifier) {
    val imagen = remember(ruta) { Fotos.miniatura(ruta)?.asImageBitmap() }
    if (imagen == null) Text("📷 (foto borrada)", color = GRIS, fontSize = 13.sp)
    else Image(imagen, "Foto que mandaste", modifier.clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
}

/** Botón 📷: abre un menú para sacar una foto o elegir una de la galería. */
@Composable
fun BotonFoto(c: Charla, habilitado: Boolean) {
    val contexto = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    // Galería: el selector de fotos de Android, no necesita permisos
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) c.ponerFoto(uri)
    }
    // Cámara: la app de cámara del celu guarda la foto en un archivo nuestro
    val uriCamara = remember {
        lazy { FileProvider.getUriForFile(contexto, contexto.packageName + ".fotos", Fotos.archivoCamara(contexto)) }
    }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) c.ponerFoto(uriCamara.value)
    }
    Box {
        IconButton(onClick = { menu = true }, enabled = habilitado, modifier = Modifier.size(52.dp)) {
            Text("📷", fontSize = 22.sp)
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Sacar una foto") }, onClick = {
                menu = false
                try { camara.launch(uriCamara.value) } catch (_: ActivityNotFoundException) { }
            })
            DropdownMenuItem(text = { Text("Elegir de la galería") }, onClick = {
                menu = false
                galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
        }
    }
}

@Composable
fun BarraEscribir(c: Charla, color: Color) {
    var texto by rememberSaveable { mutableStateOf("") }
    val ocupado = c.pensando != null
    val foto = c.fotoPendiente
    if (foto != null || c.preparandoFoto) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (foto != null) {
                Miniatura(foto, Modifier.size(64.dp))
                TextButton(onClick = { c.sacarFoto() }) { Text("✕ Sacar foto", color = GRIS) }
            } else Text("Preparando la foto...", color = GRIS, fontSize = 13.sp)
        }
    }
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
        BotonFoto(c, !ocupado)
        OutlinedTextField(texto, { texto = it }, Modifier.weight(1f), maxLines = 5,
            placeholder = { Text("Escribile a ${c.personalidad.nombre}...") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = RoundedCornerShape(20.dp))
        Spacer(Modifier.width(6.dp))
        if (texto.isBlank() && foto == null) {
            val escuchando = c.esfera == EstadoEsfera.ESCUCHANDO
            FilledIconButton(onClick = { if (escuchando) c.dejarDeEscuchar() else c.escuchar() },
                enabled = !ocupado, modifier = Modifier.size(52.dp), shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = color)) {
                Text(if (escuchando) "■" else "🎤", fontSize = 22.sp)
            }
        } else {
            Button(onClick = { c.enviar(texto); texto = "" }, enabled = !ocupado,
                colors = ButtonDefaults.buttonColors(containerColor = color), modifier = Modifier.height(52.dp)) {
                Text("Enviar")
            }
        }
    }
}

/** Pantalla con las charlas guardadas: tocar una la abre, 🗑 la borra. */
@Composable
fun ListaCharlas(c: Charla) {
    val formato = remember { java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.forLanguageTag("es-AR")) }
    var aBorrar by remember { mutableStateOf<ResumenCharla?>(null) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Charlas", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { c.nuevaCharla() }, enabled = c.pensando == null) { Text("+ Nueva") }
        }
        if (c.listaCharlas.isEmpty()) Text("Todavía no hay charlas guardadas.", color = GRIS, modifier = Modifier.padding(top = 12.dp))
        LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(c.listaCharlas.size) { i ->
                val r = c.listaCharlas[i]
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TARJETA)
                    .clickable { c.abrirCharla(r.id) }.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text(r.titulo, color = TEXTO, maxLines = 1)
                        Text(formato.format(java.util.Date(r.actualizada)), fontSize = 12.sp, color = GRIS)
                    }
                    IconButton(onClick = { aBorrar = r }) { Text("🗑", fontSize = 18.sp) }
                }
            }
        }
    }
    aBorrar?.let { r ->
        AlertDialog(onDismissRequest = { aBorrar = null },
            title = { Text("¿Borrar esta charla?") },
            text = { Text(r.titulo) },
            confirmButton = { TextButton(onClick = { c.borrarCharla(r.id); aBorrar = null }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { aBorrar = null }) { Text("Cancelar") } })
    }
}

@Composable
fun Configuracion(c: Charla) {
    val a = c.ajustes
    var clave by remember { mutableStateOf(a.claveGemini) }
    var claveTavily by remember { mutableStateOf(a.claveTavily) }
    var sobreMi by remember { mutableStateOf(a.sobreMi) }
    var leer by remember { mutableStateOf(a.leerEnVozAlta) }
    var mensaje by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Configuración", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Pegá tus claves de Gemini (Google AI Studio) y de Tavily (tavily.com). Se guardan cifradas, solo en este celular.", color = GRIS)
        OutlinedTextField(clave, { clave = it }, Modifier.fillMaxWidth(), label = { Text("Clave de Gemini") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), placeholder = { Text("AIza...") })
        OutlinedTextField(claveTavily, { claveTavily = it }, Modifier.fillMaxWidth(), label = { Text("Clave de Tavily (buscador)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), placeholder = { Text("tvly-...") })
        OutlinedTextField(sobreMi, { sobreMi = it }, Modifier.fillMaxWidth().heightIn(min = 160.dp),
            label = { Text("Sobre mí (lo leen todas las personalidades)") },
            placeholder = { Text("Ej: Vivo en Rosario, Santa Fe. Tengo una Yamaha YBR 125 2012. Uso Debian 13 con KDE.") })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(leer, { leer = it })
            Text("  Leer las respuestas en voz alta")
        }
        var estadoVoz by remember { mutableStateOf("") }
        OutlinedButton(onClick = { estadoVoz = c.probarVoz() }) { Text("Probar voz") }
        if (estadoVoz.isNotEmpty()) Text(estadoVoz, fontSize = 13.sp, color = GRIS)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (clave.isBlank() || claveTavily.isBlank()) { mensaje = "Faltan claves: hacen falta las dos."; return@Button }
                a.claveGemini = clave.trim(); a.claveTavily = claveTavily.trim(); a.sobreMi = sobreMi.trim()
                a.leerEnVozAlta = leer
                c.mostrarConfig = false
                c.prepararSelector()
            }) { Text("Guardar") }
            OutlinedButton(onClick = { c.mostrarConfig = false }) { Text("Cerrar") }
            OutlinedButton(onClick = { a.borrarClaves(); clave = ""; claveTavily = ""; mensaje = "Claves borradas de este celular." }) {
                Text("Borrar claves")
            }
        }
        if (mensaje.isNotEmpty()) Text(mensaje, color = Color(0xFFFFB4AB))

        OutlinedButton(onClick = { c.nuevaCharla(); c.mostrarConfig = false }) { Text("Nueva charla") }
        val contexto = LocalContext.current
        OutlinedButton(onClick = {
            // Cada widget tiene su estilo: se abre el del primero que tengas puesto.
            val gestor = android.appwidget.AppWidgetManager.getInstance(contexto)
            val ids = gestor.getAppWidgetIds(android.content.ComponentName(contexto, WidgetLisa::class.java))
            if (ids.isEmpty()) mensaje = "Primero poné el widget de Lisa en la pantalla de inicio."
            else contexto.startActivity(android.content.Intent(contexto, ConfigWidget::class.java)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, ids.first()))
        }) {
            Text("Estilo del widget")
        }
        Text("Versión de la app: ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = GRIS)

        HorizontalDivider()
        Text("Modelos", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Le manda un \"hola\" corto a cada modelo. Gasta una pregunta por modelo.", fontSize = 13.sp, color = GRIS)
        OutlinedButton(onClick = { c.probarModelos() }) { Text("Probar modelos") }
        c.resultadoPrueba?.let { TextoMarkdown(it, Color(0xFFB9A2FF)) }
    }
}

/** clickable sin la onda gris de Material (para textos chiquitos). */
@Composable
fun Modifier.clickableSinEfecto(accion: () -> Unit): Modifier =
    this.then(Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null, onClick = accion))
