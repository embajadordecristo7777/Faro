package com.jose.lector

import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

const val LARGO_LINEA = 50

object Frases {
    private const val CIERRES = "\"'”’)]»"

    fun partir(texto: String, finales: String = ".!?…:;,"): List<IntRange> {
        val lista = mutableListOf<IntRange>()
        val n = texto.length
        var inicio = 0
        var i = 0
        while (i < n) {
            val c = texto[i]
            var corte = -1
            if (c == '\n') {
                corte = i
            } else if (finales.indexOf(c) != -1) {
                var j = i + 1
                while (j < n && finales.indexOf(texto[j]) != -1) j++
                while (j < n && CIERRES.indexOf(texto[j]) != -1) j++
                if (j >= n || texto[j].isWhitespace()) corte = j
                i = j - 1
            }
            if (corte != -1) {
                if (texto.substring(inicio, corte).isNotBlank()) lista.add(inicio until corte)
                inicio = corte
            }
            i++
        }
        if (inicio < n && texto.substring(inicio).isNotBlank()) lista.add(inicio until n)
        return lista
    }
}

object Arbol {

    fun esLegible(nodo: AccessibilityNodeInfo): Boolean {
        return nodo.isClickable || nodo.isCheckable ||
            !nodo.text.isNullOrBlank() || !nodo.contentDescription.isNullOrBlank()
    }

    fun esClaseHoja(clase: String?): Boolean {
        if (clase == null) return false
        return clase.contains("Button") || clase.contains("EditText") ||
            clase.contains("CheckBox") || clase.contains("Switch")
    }

    fun normalizar(texto: String): String {
        return texto.removeSuffix(", botón").removeSuffix(", desplegable").trim().lowercase()
    }

    fun textoDelEvento(evento: AccessibilityEvent): String? {
        val partes = evento.text.map { it.toString() }.filter { it.isNotBlank() }.distinct()
        if (partes.isNotEmpty()) return partes.joinToString(", ")
        return evento.contentDescription?.toString()
    }

    fun textoRapido(evento: AccessibilityEvent): String? {
        val base = textoDelEvento(evento) ?: return null
        val clase = evento.className?.toString() ?: ""
        val partes = mutableListOf(base)
        if (clase.contains("CheckBox") || clase.contains("Switch") || clase.contains("ToggleButton")) {
            partes.add(if (evento.isChecked) "activado" else "desactivado")
        }
        if (clase.contains("Button")) {
            partes.add("botón")
        }
        return partes.joinToString(", ")
    }

    private fun esEtiquetaDeFoto(descripcion: String): Boolean {
        val limpia = descripcion.trim().lowercase()
        return limpia == "foto" ||
            limpia.startsWith("foto de perfil") ||
            limpia.startsWith("foto del contacto") ||
            limpia.startsWith("foto de contacto") ||
            limpia.startsWith("foto del grupo") ||
            limpia.startsWith("foto de grupo")
    }

    fun esFoto(nodo: AccessibilityNodeInfo): Boolean {
        val clase = nodo.className?.toString() ?: return false
        if (!clase.contains("ImageView")) return false
        val descripcion = nodo.contentDescription?.toString() ?: return false
        return esEtiquetaDeFoto(descripcion)
    }

    private fun fotoDentro(nodo: AccessibilityNodeInfo, nivel: Int = 0): AccessibilityNodeInfo? {
        if (nivel > 2) return null
        for (i in 0 until nodo.childCount) {
            val hijo = nodo.getChild(i) ?: continue
            if (!hijo.isVisibleToUser) continue
            if (esFoto(hijo)) return hijo
            val dentro = fotoDentro(hijo, nivel + 1)
            if (dentro != null) return dentro
        }
        return null
    }

    private fun ancestroClicable(nodo: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var actual = nodo.parent
        var nivel = 0
        while (actual != null && nivel < 4) {
            if (actual.isClickable) return actual
            actual = actual.parent
            nivel++
        }
        return null
    }

    private fun recogerTextos(
        nodo: AccessibilityNodeInfo,
        nivel: Int,
        lista: MutableList<String>,
        conImagenes: Boolean
    ) {
        if (nivel > 4) return
        for (i in 0 until nodo.childCount) {
            if (lista.size >= 8) return
            val hijo = nodo.getChild(i) ?: continue
            if (!hijo.isVisibleToUser) continue
            val texto = hijo.text?.toString()
            val descripcion = hijo.contentDescription?.toString()
            val esImagen = hijo.className?.toString()?.contains("ImageView") == true
            val valor: String? = when {
                !texto.isNullOrBlank() -> texto
                esImagen && !conImagenes -> null
                !descripcion.isNullOrBlank() && (conImagenes || !esEtiquetaDeFoto(descripcion)) -> descripcion
                else -> null
            }
            if (valor != null) {
                if (lista.isEmpty() || lista.last() != valor) lista.add(valor)
            } else if (!esImagen) {
                recogerTextos(hijo, nivel + 1, lista, conImagenes)
            }
        }
    }

    fun textoDelNodo(nodo: AccessibilityNodeInfo?, profundidad: Int): String? {
        if (nodo == null) return null
        if (esFoto(nodo)) return nodo.contentDescription?.toString()?.trim()
        val clase = nodo.className?.toString() ?: ""
        val partes = mutableListOf<String>()
        var tieneTexto = false
        val propio = nodo.text?.toString()
        if (propio != null && propio.isNotBlank()) {
            partes.add(propio)
            tieneTexto = true
        } else {
            val descripcion = nodo.contentDescription?.toString()
            if (!descripcion.isNullOrBlank()) partes.add(descripcion)
        }
        var agregado = false
        if (partes.isEmpty() && nodo.isClickable) {
            recogerTextos(nodo, 0, partes, false)
            if (partes.isEmpty()) recogerTextos(nodo, 0, partes, true)
            agregado = partes.size > 1
        }
        if (nodo.isCheckable) {
            partes.add(if (nodo.isChecked) "activado" else "desactivado")
        }
        if (partes.isNotEmpty()) {
            if (clase.contains("Spinner")) {
                partes.add("desplegable")
            } else if (nodo.isClickable && !agregado && (clase.contains("Button") || !tieneTexto)) {
                partes.add("botón")
            }
        }
        return partes.joinToString(", ").ifBlank { null }
    }

    fun textoPlano(nodo: AccessibilityNodeInfo): String {
        val propio = nodo.text?.toString()
        if (!propio.isNullOrBlank()) return propio
        val descripcion = nodo.contentDescription?.toString()
        if (!descripcion.isNullOrBlank()) return descripcion
        val partes = mutableListOf<String>()
        for (i in 0 until nodo.childCount) {
            val hijo = nodo.getChild(i) ?: continue
            val t = hijo.text?.toString() ?: hijo.contentDescription?.toString()
            if (!t.isNullOrBlank()) partes.add(t)
        }
        return partes.joinToString("\n")
    }

    fun elementoDe(nodo: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var actual: AccessibilityNodeInfo = nodo
        var nivel = 0
        while (nivel < 6) {
            if (actual.isClickable) return actual
            if (!actual.contentDescription.isNullOrBlank() && actual.childCount > 0) return actual
            actual = actual.parent ?: return nodo
            nivel++
        }
        return nodo
    }

    fun esCeldaDeTabla(n: AccessibilityNodeInfo): Boolean {
        var celda: AccessibilityNodeInfo? = n
        var nivel = 0
        while (celda != null && celda.collectionItemInfo == null && nivel < 2) {
            celda = celda.parent
            nivel++
        }
        if (celda == null || celda.collectionItemInfo == null) return false
        var coleccion: AccessibilityNodeInfo? = celda.parent
        nivel = 0
        while (coleccion != null && coleccion.collectionInfo == null && nivel < 3) {
            coleccion = coleccion.parent
            nivel++
        }
        val info = coleccion?.collectionInfo ?: return false
        return info.columnCount > 1
    }

    fun contenedorDesplazable(inicio: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var n = inicio
        while (n != null && !n.isScrollable) {
            n = n.parent
        }
        return n
    }

    fun buscarDesplazable(nodo: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (nodo.isScrollable) return nodo
        for (i in 0 until nodo.childCount) {
            val hijo = nodo.getChild(i) ?: continue
            val hallado = buscarDesplazable(hijo)
            if (hallado != null) return hallado
        }
        return null
    }

    fun vecino(inicio: AccessibilityNodeInfo, adelante: Boolean): AccessibilityNodeInfo? {
        if (esFoto(inicio)) {
            val fila = ancestroClicable(inicio)
            if (fila != null) {
                return if (adelante) fila else vecinoNormal(fila, false)
            }
        }
        if (!adelante && inicio.isClickable && inicio.childCount > 0) {
            val foto = fotoDentro(inicio)
            if (foto != null) return foto
        }
        return vecinoNormal(inicio, adelante)
    }

    private fun vecinoNormal(inicio: AccessibilityNodeInfo, adelante: Boolean): AccessibilityNodeInfo? {
        var actual = inicio
        while (true) {
            val padre = actual.parent ?: return null
            val total = padre.childCount
            var posicion = -1
            for (i in 0 until total) {
                if (padre.getChild(i) == actual) {
                    posicion = i
                    break
                }
            }
            if (posicion != -1) {
                var j = if (adelante) posicion + 1 else posicion - 1
                while (j in 0 until total) {
                    val hermano = padre.getChild(j)
                    if (hermano != null) {
                        val hallado = primeroLegible(hermano, adelante)
                        if (hallado != null) return hallado
                    }
                    j += if (adelante) 1 else -1
                }
            }
            actual = padre
        }
    }

    fun primeroLegible(nodo: AccessibilityNodeInfo, adelante: Boolean): AccessibilityNodeInfo? {
        if (!nodo.isVisibleToUser) return null
        if (esLegible(nodo)) {
            if (adelante && nodo.isClickable && nodo.childCount > 0) {
                val foto = fotoDentro(nodo)
                if (foto != null) return foto
            }
            return nodo
        }
        val total = nodo.childCount
        val indices = if (adelante) 0 until total else (total - 1) downTo 0
        for (i in indices) {
            val hijo = nodo.getChild(i) ?: continue
            val hallado = primeroLegible(hijo, adelante)
            if (hallado != null) return hallado
        }
        return null
    }

    fun esBarra(ventana: AccessibilityWindowInfo): Boolean {
        val caja = Rect()
        ventana.getBoundsInScreen(caja)
        return caja.height() < caja.width() / 4
    }

    private fun recolectar(nodo: AccessibilityNodeInfo?, lista: MutableList<AccessibilityNodeInfo>) {
        if (nodo == null || !nodo.isVisibleToUser) return
        if (esLegible(nodo)) {
            lista.add(nodo)
            if (nodo.isClickable) return
        }
        for (i in 0 until nodo.childCount) {
            recolectar(nodo.getChild(i), lista)
        }
    }

    fun listaDeBarra(raiz: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val lista = mutableListOf<AccessibilityNodeInfo>()
        recolectar(raiz, lista)
        val caja = Rect()
        return lista.sortedBy {
            it.getBoundsInScreen(caja)
            caja.left
        }
    }

    fun lineasVisuales(nodo: AccessibilityNodeInfo, texto: String): List<IntRange>? {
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
                if (texto.substring(inicio, i).isNotBlank()) lineas.add(inicio until i)
                inicio = i
                referencia = caja.top
            }
        }
        if (texto.substring(inicio).isNotBlank()) lineas.add(inicio until texto.length)
        return if (lineas.isEmpty()) null else lineas
    }

    fun lineasAproximadas(texto: String, maximo: Int): List<IntRange> {
        val lista = mutableListOf<IntRange>()
        val n = texto.length
        var inicio = 0
        while (inicio < n) {
            if (texto[inicio] == '\n' || texto[inicio] == ' ') {
                inicio++
                continue
            }
            var fin = minOf(inicio + maximo, n)
            val salto = texto.indexOf('\n', inicio)
            if (salto != -1 && salto < fin) {
                fin = salto
            } else if (fin < n && texto[fin] != ' ' && texto[fin] != '\n') {
                val espacio = texto.lastIndexOf(' ', fin)
                if (espacio > inicio) fin = espacio
            }
            if (texto.substring(inicio, fin).isNotBlank()) lista.add(inicio until fin)
            inicio = fin
        }
        return lista
    }

    fun puntoDeCorte(texto: String): Int {
        if (texto.length < 140) return -1
        for (i in 40 until minOf(texto.length, 120)) {
            val c = texto[i]
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '\n') return i + 1
        }
        return -1
    }
}
