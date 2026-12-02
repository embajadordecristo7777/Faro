package com.jose.lector

import android.graphics.RectF
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import java.text.BreakIterator
import java.util.Locale

object LecturaTexto {

    const val CARACTERES = 8
    const val PALABRAS = 9
    const val LINEAS = 10
    const val FRASES = 11
    const val PARRAFOS = 12

    private val idioma = Locale("es")

    fun segmentos(modo: Int, texto: String, nodo: AccessibilityNodeInfo?): List<IntRange> {
        return when (modo) {
            CARACTERES -> partir(texto, BreakIterator.getCharacterInstance(idioma)) { true }
            PALABRAS -> partir(texto, BreakIterator.getWordInstance(idioma)) { trozo ->
                trozo.any { it.isLetterOrDigit() }
            }
            FRASES -> partir(texto, BreakIterator.getSentenceInstance(idioma)) { it.isNotBlank() }
            PARRAFOS -> porSaltos(texto)
            else -> {
                val visuales = if (nodo != null) lineasVisuales(nodo, texto) else null
                visuales ?: porSaltos(texto)
            }
        }
    }

    private fun partir(
        texto: String,
        iterador: BreakIterator,
        aceptar: (String) -> Boolean
    ): List<IntRange> {
        iterador.setText(texto)
        val lista = mutableListOf<IntRange>()
        var inicio = iterador.first()
        var fin = iterador.next()
        while (fin != BreakIterator.DONE) {
            if (aceptar(texto.substring(inicio, fin))) {
                lista.add(inicio until fin)
            }
            inicio = fin
            fin = iterador.next()
        }
        return lista
    }

    private fun porSaltos(texto: String): List<IntRange> {
        val lista = mutableListOf<IntRange>()
        var inicio = 0
        for (i in 0..texto.length) {
            if (i == texto.length || texto[i] == '\n') {
                if (texto.substring(inicio, i).isNotBlank()) {
                    lista.add(inicio until i)
                }
                inicio = i + 1
            }
        }
        return lista
    }

    private fun lineasVisuales(nodo: AccessibilityNodeInfo, texto: String): List<IntRange>? {
        if (texto.isEmpty() || texto.length > 20000) return null
        val argumentos = Bundle()
        argumentos.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0)
        argumentos.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, texto.length)
        val disponible = nodo.refreshWithExtraData(
            AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY,
            argumentos
        )
        if (!disponible) return null
        val ubicaciones = nodo.extras.getParcelableArray(
            AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        ) ?: return null
        if (ubicaciones.size < texto.length) return null
        val lineas = mutableListOf<IntRange>()
        var inicio = 0
        var referencia = Float.NaN
        for (i in 0 until texto.length) {
            val caja = ubicaciones[i] as? RectF ?: continue
            if (referencia.isNaN()) {
                referencia = caja.top
                continue
            }
            if (caja.top > referencia + caja.height() / 2) {
                if (texto.substring(inicio, i).isNotBlank()) {
                    lineas.add(inicio until i)
                }
                inicio = i
                referencia = caja.top
            }
        }
        if (texto.substring(inicio).isNotBlank()) {
            lineas.add(inicio until texto.length)
        }
        return if (lineas.isEmpty()) null else lineas
    }

    fun describirCaracter(c: String): String {
        return when (c) {
            " " -> "espacio"
            "\n" -> "salto de línea"
            "\t" -> "tabulador"
            "." -> "punto"
            "," -> "coma"
            ";" -> "punto y coma"
            ":" -> "dos puntos"
            "!" -> "exclamación"
            "¡" -> "exclamación de apertura"
            "?" -> "interrogación"
            "¿" -> "interrogación de apertura"
            "-" -> "guion"
            "_" -> "guion bajo"
            "(" -> "abre paréntesis"
            ")" -> "cierra paréntesis"
            "\"" -> "comillas"
            "'" -> "apóstrofo"
            "/" -> "diagonal"
            "@" -> "arroba"
            "#" -> "numeral"
            "%" -> "por ciento"
            "&" -> "y"
            "*" -> "asterisco"
            "+" -> "más"
            "=" -> "igual"
            else -> if (c.length == 1 && c[0].isUpperCase()) "mayúscula $c" else c
        }
    }
}
