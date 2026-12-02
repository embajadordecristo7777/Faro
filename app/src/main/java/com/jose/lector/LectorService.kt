package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.media.AudioAttributes
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import java.util.concurrent.Executors

class LectorService : AccessibilityService(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var listo = false
    @Volatile private var ultimoTexto = ""
    @Volatile private var ignorarFocoHasta = 0L
    private val trabajo = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        super.onServiceConnected()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(estado: Int) {
        if (estado == TextToSpeech.SUCCESS) {
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts?.language = Locale("es", "MX")
            elegirVozRapida()
            tts?.setSpeechRate(1.3f)
            listo = true
            hablar("Faro activado")
        }
    }

    private fun elegirVozRapida(): Boolean {
        val voces = tts?.voices ?: return false
        val mejor = voces
            .filter { it.locale.language == "es" && !it.isNetworkConnectionRequired }
            .sortedWith(compareBy<Voice>({ it.locale.country != "MX" }, { it.latency }))
            .firstOrNull() ?: return false
        tts?.setVoice(mejor)
        return true
    }

    override fun onAccessibilityEvent(evento: AccessibilityEvent?) {
        if (evento == null || !listo) return

        when (evento.eventType) {
            AccessibilityEvent.TYPE_VIEW_HOVER_ENTER,
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                if (evento.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED &&
                    SystemClock.uptimeMillis() < ignorarFocoHasta
                ) return
                val rapido = textoRapido(evento)
                if (rapido != null && rapido == ultimoTexto) return
                val nodo = evento.source
                if (nodo != null && !esLegible(nodo)) return
                val texto = rapido ?: textoDelNodo(nodo, 0)
                if (texto.isNullOrBlank() || texto == ultimoTexto) return
                ultimoTexto = texto
                hablar(texto)
                if (evento.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER && nodo != null) {
                    trabajo.execute {
                        nodo.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                    }
                }
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val texto = textoRapido(evento) ?: textoDelNodo(evento.source, 0)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                ultimoTexto = ""
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val titulo = evento.text.map { it.toString() }.firstOrNull { it.isNotBlank() }
                    ?: evento.contentDescription?.toString()
                if (!titulo.isNullOrBlank()) hablar(titulo)
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val texto = textoDelEvento(evento)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
        }
    }

    override fun onGesture(gestureId: Int): Boolean {
        if (!listo) return false
        return when (gestureId) {
            GESTURE_SWIPE_RIGHT -> {
                trabajo.execute { moverFoco(true) }
                true
            }
            GESTURE_SWIPE_LEFT -> {
                trabajo.execute { moverFoco(false) }
                true
            }
            GESTURE_SWIPE_DOWN_AND_LEFT -> performGlobalAction(GLOBAL_ACTION_BACK)
            GESTURE_SWIPE_UP_AND_LEFT -> performGlobalAction(GLOBAL_ACTION_HOME)
            GESTURE_SWIPE_LEFT_AND_UP -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            GESTURE_SWIPE_RIGHT_AND_DOWN -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            else -> false
        }
    }

    private fun moverFoco(adelante: Boolean) {
        val raiz = rootInActiveWindow ?: return
        val actual = raiz.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        val destino = if (actual != null) {
            vecino(actual, adelante)
        } else {
            primeroLegible(raiz, adelante)
        }
        if (destino == null) return
        ignorarFocoHasta = SystemClock.uptimeMillis() + 300
        val texto = textoDelNodo(destino, 0)
        if (!texto.isNullOrBlank()) {
            ultimoTexto = texto
            hablar(texto)
        }
        destino.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
    }

    private fun vecino(inicio: AccessibilityNodeInfo, adelante: Boolean): AccessibilityNodeInfo? {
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

    private fun primeroLegible(nodo: AccessibilityNodeInfo, adelante: Boolean): AccessibilityNodeInfo? {
        if (!nodo.isVisibleToUser) return null
        if (esLegible(nodo)) return nodo
        val total = nodo.childCount
        val indices = if (adelante) 0 until total else (total - 1) downTo 0
        for (i in indices) {
            val hijo = nodo.getChild(i) ?: continue
            val hallado = primeroLegible(hijo, adelante)
            if (hallado != null) return hallado
        }
        return null
    }

    private fun esLegible(nodo: AccessibilityNodeInfo): Boolean {
        return nodo.isClickable || nodo.isCheckable ||
            !nodo.text.isNullOrBlank() || !nodo.contentDescription.isNullOrBlank()
    }

    private fun textoRapido(evento: AccessibilityEvent): String? {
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

    private fun textoDelNodo(nodo: AccessibilityNodeInfo?, profundidad: Int): String? {
        if (nodo == null) return null
        val partes = mutableListOf<String>()
        nodo.text?.let { partes.add(it.toString()) }
        if (partes.isEmpty()) {
            nodo.contentDescription?.let { partes.add(it.toString()) }
        }
        if (partes.isEmpty() && nodo.isClickable && profundidad < 2) {
            for (i in 0 until nodo.childCount) {
                val hijo = textoDelNodo(nodo.getChild(i), profundidad + 1)
                if (!hijo.isNullOrBlank()) partes.add(hijo)
            }
        }
        if (nodo.isCheckable) {
            partes.add(if (nodo.isChecked) "activado" else "desactivado")
        }
        if (nodo.isClickable && partes.isNotEmpty()) {
            partes.add("botón")
        }
        return partes.joinToString(", ").ifBlank { null }
    }

    private fun textoDelEvento(evento: AccessibilityEvent): String? {
        val partes = evento.text.map { it.toString() }.filter { it.isNotBlank() }.distinct()
        if (partes.isNotEmpty()) return partes.joinToString(", ")
        return evento.contentDescription?.toString()
    }

    private fun hablar(texto: String) {
        tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "lector")
    }

    override fun onInterrupt() {
        tts?.stop()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        trabajo.shutdown()
        super.onDestroy()
    }
}
