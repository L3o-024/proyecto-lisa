package io.github.l3o024.lisa

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Pantalla para elegir cómo se ve el widget. Aparece al poner el widget,
 * al mantenerlo apretado -> ajustes, y desde ⚙️ de la app.
 */
class ConfigWidget : ComponentActivity() {
    private var idWidget = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        idWidget = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Si se sale sin guardar al poner un widget nuevo, Android no lo agrega
        setResult(RESULT_CANCELED, resultado())
        val inicial = EstiloWidget.leer(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = FONDO, surface = FONDO,
                onBackground = TEXTO, onSurface = TEXTO)) {
                Surface(Modifier.fillMaxSize(), color = FONDO) {
                    PantallaEstiloWidget(inicial,
                        guardar = { e ->
                            e.guardar(this)
                            WidgetLisa.actualizarTodos(this)
                            setResult(RESULT_OK, resultado())
                            finish()
                        },
                        cancelar = { finish() })
                }
            }
        }
    }

    private fun resultado() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, idWidget)
}

@Composable
fun PantallaEstiloWidget(inicial: EstiloWidget, guardar: (EstiloWidget) -> Unit, cancelar: () -> Unit) {
    var e by remember { mutableStateOf(inicial) }
    val p = remember { Equipo.deTurno(System.currentTimeMillis()) }

    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Estilo del widget", fontSize = 22.sp, fontWeight = FontWeight.Bold)

        // Vista previa sobre un fondo a cuadros, para notar la transparencia
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF3A5A7A)).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            VistaPreviaWidget(e, p, chico = true, Modifier.size(80.dp))
            VistaPreviaWidget(e, p, chico = false, Modifier.size(width = 110.dp, height = 140.dp))
        }

        Text("Opacidad del fondo: ${e.opacidad} %")
        Slider(e.opacidad.toFloat(), { e = e.copy(opacidad = it.roundToInt()) }, valueRange = 0f..100f)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(e.pastillas, { e = e.copy(pastillas = it) })
            Text("  Palabras en pastillas")
        }

        Text("Línea del borde: " + if (e.borde == 0) "sin línea" else "${e.borde} dp")
        Slider(e.borde.toFloat(), { e = e.copy(borde = it.roundToInt()) },
            valueRange = 0f..EstiloWidget.BORDE_MAXIMO.toFloat(), steps = EstiloWidget.BORDE_MAXIMO - 1)

        SelectorColor("Color de las palabras", e.colorTexto, conAuto = false, p) { e = e.copy(colorTexto = it) }
        SelectorColor("Color de la línea", e.colorBorde, conAuto = true, p) { e = e.copy(colorBorde = it) }
        SelectorColor("Color de las pastillas", e.colorPastilla, conAuto = true, p) { e = e.copy(colorPastilla = it) }
        SelectorColor("Color del fondo", e.colorFondo, conAuto = false, p) { e = e.copy(colorFondo = it) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { guardar(e) }) { Text("Guardar") }
            OutlinedButton(onClick = cancelar) { Text("Cancelar") }
            OutlinedButton(onClick = { e = EstiloWidget() }) { Text("Restablecer") }
        }
        Text("Para volver a esta pantalla: mantené apretado el widget y tocá el lápiz (o ⚙️ en la app).",
            fontSize = 12.sp, color = GRIS)
    }
}

@Composable
fun SelectorColor(titulo: String, actual: Int, conAuto: Boolean, p: Personalidad, elegir: (Int) -> Unit) {
    Text(titulo + if (conAuto && actual == EstiloWidget.AUTO) ": el de la personalidad de turno" else "")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val opciones = (if (conAuto) listOf("Personalidad" to EstiloWidget.AUTO) else emptyList()) + EstiloWidget.paleta
        opciones.forEach { (nombre, color) ->
            val muestra = Color(if (color == EstiloWidget.AUTO) p.color.toInt() else color)
            val elegido = color == actual
            Box(Modifier.size(34.dp).clip(CircleShape).background(muestra)
                .border(if (elegido) 3.dp else 1.dp, if (elegido) Color.White else Color(0x55FFFFFF), CircleShape)
                .clickable { elegir(color) }.semantics { contentDescription = nombre }, contentAlignment = Alignment.Center) {
                if (color == EstiloWidget.AUTO) Text("A", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                else if (elegido) Text("✓", fontSize = 14.sp,
                    color = if (muestra.luminancia() > 0.6f) Color.Black else Color.White)
            }
        }
    }
}

private fun Color.luminancia() = 0.299f * red + 0.587f * green + 0.114f * blue

/** Imita el widget de la pantalla de inicio con el estilo elegido. */
@Composable
fun VistaPreviaWidget(e: EstiloWidget, p: Personalidad, chico: Boolean, modifier: Modifier) {
    // Las mismas esquinas que el sistema usa para los widgets, así se ve igual que en la pantalla de inicio
    val forma = RoundedCornerShape(dimensionResource(android.R.dimen.system_app_widget_background_radius))
    val esfera = remember(p) { WidgetLisa.dibujarEsfera(p.color.toInt(), 256).asImageBitmap() }
    val texto = Color(e.colorTexto)
    val pastilla = Color(e.real(e.colorPastilla, p))
    Box(modifier.clip(forma).background(Color(e.fondoConOpacidad))
        .then(if (e.borde > 0) Modifier.border(BorderStroke(e.borde.dp, Color(e.real(e.colorBorde, p))), forma) else Modifier)
        .padding((if (chico) 5 else 8).dp + e.borde.dp)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(esfera, null, Modifier.weight(1f).fillMaxWidth())
            Palabra(p.nombre, texto, pastilla, e.pastillas, if (chico) 13.sp else 15.sp, true, false)
            if (!chico) {
                Spacer(Modifier.height(3.dp))
                Palabra(p.especialidad.substringBefore(":"), texto, pastilla, e.pastillas, 11.sp, false, true)
            }
        }
    }
}

@Composable
private fun Palabra(valor: String, texto: Color, pastilla: Color, enPastilla: Boolean,
                    tam: androidx.compose.ui.unit.TextUnit, negrita: Boolean, tenue: Boolean) {
    Text(valor, color = if (tenue && !enPastilla) texto.copy(alpha = 0.69f) else texto, fontSize = tam,
        fontWeight = if (negrita) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.then(if (enPastilla) Modifier.clip(CircleShape).background(pastilla) else Modifier)
            .padding(horizontal = 8.dp, vertical = 1.dp))
}
