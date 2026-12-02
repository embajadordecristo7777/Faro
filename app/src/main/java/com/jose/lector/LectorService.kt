package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class LectorService : AccessibilityService(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var listo = false
    private var ultimoTexto = ""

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
            tts?.setSpeechRate(1.3f)
            listo = true
            hablar("Faro activado")
        }
    }

    override fun onAccessibilityEvent(evento: AccessibilityEvent?) {
        if (evento == null || !listo) return

        when (evento.eventType) {
            AccessibilityEvent.TYPE_VIEW_HOVER_ENTER -> {
                val nodo = evento.source
                val texto = textoDelNodo(nodo, 0) ?: textoDelEvento(evento)
                if (!texto.isNullOrBlank() && texto != ultimoTexto) {
                    ultimoTexto = texto
                    hablar(texto)
                    nodo?.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                }
            }
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val texto = textoDelNodo(evento.source, 0) ?: textoDelEvento(evento)
                if (!texto.isNullOrBlank() && texto != ultimoTexto) {
                    ultimoTexto = texto
                    hablar(texto)
                }
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val texto = textoDelNodo(evento.source, 0) ?: textoDelEvento(evento)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                ultimoTexto = ""
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val texto = textoDelEvento(evento)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
        }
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
        val partes = evento.text.map { it.toString() }.filter { it.isNotBlank() }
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
        super.onDestroy()
    }
}
