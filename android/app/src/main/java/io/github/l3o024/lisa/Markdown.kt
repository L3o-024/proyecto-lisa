package io.github.l3o024.lisa

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Bloques de un texto Markdown simple (lo que suelen mandar las personalidades). */
sealed interface Bloque {
    data class Parrafo(val texto: String, val titulo: Boolean = false) : Bloque
    data class Item(val marca: String, val texto: String) : Bloque
    data class Tabla(val filas: List<List<String>>) : Bloque
    data class Codigo(val texto: String) : Bloque
}

/** Parte el texto en bloques. Es código puro, así se puede probar sin celular. */
fun partirMarkdown(texto: String): List<Bloque> {
    val bloques = mutableListOf<Bloque>()
    val tabla = mutableListOf<List<String>>()
    var codigo: StringBuilder? = null
    fun cerrarTabla() { if (tabla.isNotEmpty()) { bloques.add(Bloque.Tabla(tabla.toList())); tabla.clear() } }

    for (linea in texto.lines()) {
        if (linea.trim().startsWith("```")) {
            cerrarTabla()
            codigo = if (codigo == null) StringBuilder() else { bloques.add(Bloque.Codigo(codigo.toString().trimEnd())); null }
            continue
        }
        if (codigo != null) { codigo.append(linea).append('\n'); continue }

        if (Regex("^\\s*\\|.*\\|\\s*$").matches(linea)) {
            val celdas = linea.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
            if (!celdas.all { Regex("^:?-+:?$").matches(it) }) tabla.add(celdas)
            continue
        }
        cerrarTabla()
        val titulo = Regex("^#{1,6}\\s+(.*)$").find(linea)
        val item = Regex("^\\s*([-*]|\\d+\\.)\\s+(.*)$").find(linea)
        when {
            titulo != null -> bloques.add(Bloque.Parrafo(titulo.groupValues[1], titulo = true))
            item != null -> bloques.add(Bloque.Item(item.groupValues[1].let { if (it == "*" || it == "-") "•" else it }, item.groupValues[2]))
            linea.isNotBlank() -> bloques.add(Bloque.Parrafo(linea.trim()))
        }
    }
    codigo?.let { bloques.add(Bloque.Codigo(it.toString().trimEnd())) }
    cerrarTabla()
    return bloques
}

/** **negrita**, `código` y [links](https://...) dentro de una línea. */
fun enLinea(texto: String, colorLink: Color): AnnotatedString = buildAnnotatedString {
    val patron = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^\\]]+)]\\((https?://[^\\s)]+)\\)")
    var desde = 0
    for (m in patron.findAll(texto)) {
        append(texto.substring(desde, m.range.first))
        when {
            m.groupValues[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            m.groupValues[2].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x33FFFFFF))) { append(m.groupValues[2]) }
            else -> withLink(LinkAnnotation.Url(m.groupValues[4],
                TextLinkStyles(SpanStyle(color = colorLink, textDecoration = TextDecoration.Underline)))) { append(m.groupValues[3]) }
        }
        desde = m.range.last + 1
    }
    append(texto.substring(desde))
}

@Composable
fun TextoMarkdown(texto: String, colorLink: Color, modifier: Modifier = Modifier) {
    SelectionContainer {
        Column(modifier) {
            for (b in partirMarkdown(texto)) when (b) {
                is Bloque.Parrafo -> Text(enLinea(b.texto, colorLink),
                    fontWeight = if (b.titulo) FontWeight.Bold else null,
                    modifier = Modifier.padding(vertical = 2.dp))
                is Bloque.Item -> Row(Modifier.padding(start = 4.dp, top = 1.dp, bottom = 1.dp)) {
                    Text(b.marca + " ", fontWeight = FontWeight.Bold)
                    Text(enLinea(b.texto, colorLink))
                }
                is Bloque.Codigo -> Text(b.texto, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 4.dp).background(Color(0x55000000)).padding(8.dp)
                        .horizontalScroll(rememberScrollState()))
                is Bloque.Tabla -> Column(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState())) {
                    val columnas = b.filas.maxOf { it.size }
                    b.filas.forEachIndexed { i, fila ->
                        Row(Modifier.height(IntrinsicSize.Min)) {
                            for (col in 0 until columnas) {
                                Text(enLinea(fila.getOrElse(col) { "" }, colorLink),
                                    fontWeight = if (i == 0) FontWeight.Bold else null, fontSize = 13.sp,
                                    modifier = Modifier.width(150.dp).fillMaxHeight()
                                        .border(0.5.dp, Color(0x44FFFFFF)).padding(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
