package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class LectorService : AccessibilityService(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var listo = false
    private var anunciarCambio = false
    @Volatile private var ultimoTexto = ""
    @Volatile private var ignorarFocoHasta = 0L
    @Volatile private var ultimoNodo: AccessibilityNodeInfo? = null
    @Volatile private var focoPropio: AccessibilityNodeInfo? = null
    private var ultimoHablado = ""
    private var tiempoHablado = 0L
    private var vibrador: Vibrator? = null
    private var tono: ToneGenerator? = null
    private val trabajo = Executors.newSingleThreadExecutor()

    private var ajustes: SharedPreferences? = null
    private var motorActual: String? = null
    private var velocidad = 1.3f
    private var sonidosActivos = true
    private var vibracionActiva = true

    private val escucha = SharedPreferences.OnSharedPreferenceChangeListener { _, clave ->
        cargarAjustes()
        if (clave == "motor") {
            iniciarVoz(true)
        } else if (clave == "velocidad") {
            tts?.setSpeechRate(velocidad)
            hablar("Velocidad cambiada", true)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val preferencias = getSharedPreferences("faro", MODE_PRIVATE)
        ajustes = preferencias
        cargarAjustes()
        preferencias.registerOnSharedPreferenceChangeListener(escucha)
        vibrador = getSystemService(Vibrator::class.java)
        tono = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 40)
        } catch (e: RuntimeException) {
            null
        }
        iniciarVoz(false)
    }

    private fun cargarAjustes() {
        val p = ajustes ?: return
        motorActual = p.getString("motor", null)
        velocidad = p.getFloat("velocidad", 1.3f)
        sonidosActivos = p.getBoolean("sonidos", true)
        vibracionActiva = p.getBoolean("vibracion", true)
    }

    private fun iniciarVoz(anunciar: Boolean) {
        anunciarCambio = anunciar
        listo = false
        tts?.stop()
        tts?.shutdown()
        tts = TextToSpeech(this, this, motorActual)
    }

    override fun onInit(estado: Int) {
        if (estado != TextToSpeech.SUCCESS) {
            if (motorActual != null) {
                ajustes?.edit()?.remove("motor")?.apply()
            }
            return
        }
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        val resultado = tts?.setLanguage(Locale("es", "MX"))
        if (resultado == TextToSpeech.LANG_MISSING_DATA || resultado == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale("es"))
        }
        elegirVozRapida()
        tts?.setSpeechRate(velocidad)
        listo = true
        hablar(if (anunciarCambio) "Voz cambiada" else "Faro activado", true)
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
                avisoElemento()
                if (evento.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
                    ultimoNodo = nodo
                }
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val texto = textoRapido(evento) ?: textoDelNodo(evento.source, 0)
                if (!texto.isNullOrBlank()) hablar(texto, true)
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                ultimoTexto = ""
                val nodo = ultimoNodo
                ultimoNodo = null
                if (nodo != null) {
                    focoPropio = nodo
                    trabajo.execute {
                        ignorarFocoHasta = SystemClock.uptimeMillis() + 300
                        nodo.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                    }
                }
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
        ultimoNodo = null
        return when (gestureId) {
            GESTURE_SWIPE_RIGHT -> {
                trabajo.execute { moverFoco(true) }
                true
            }
            GESTURE_SWIPE_LEFT -> {
                trabajo.execute { moverFoco(false) }
                true
            }
            GESTURE_SWIPE_UP -> {
                trabajo.execute { irAlExtremo(true) }
                true
            }
            GESTURE_SWIPE_DOWN -> {
                trabajo.execute { irAlExtremo(false) }
                true
            }
            GESTURE_SWIPE_RIGHT_AND_LEFT -> {
                trabajo.execute { desplazar(true) }
                true
            }
            GESTURE_SWIPE_LEFT_AND_RIGHT -> {
                trabajo.execute { desplazar(false) }
                true
            }
            GESTURE_SWIPE_DOWN_AND_LEFT -> accionGlobal(GLOBAL_ACTION_BACK)
            GESTURE_SWIPE_UP_AND_LEFT -> accionGlobal(GLOBAL_ACTION_HOME)
            GESTURE_SWIPE_LEFT_AND_UP -> accionGlobal(GLOBAL_ACTION_RECENTS)
            GESTURE_SWIPE_RIGHT_AND_DOWN -> accionGlobal(GLOBAL_ACTION_NOTIFICATIONS)
            GESTURE_SWIPE_DOWN_AND_RIGHT -> accionGlobal(GLOBAL_ACTION_QUICK_SETTINGS)
            GESTURE_SWIPE_UP_AND_RIGHT -> accionGlobal(GLOBAL_ACTION_POWER_DIALOG)
            GESTURE_SWIPE_UP_AND_DOWN -> {
                tts?.stop()
                vibrar(25)
                true
            }
            GESTURE_SWIPE_DOWN_AND_UP -> {
                if (ultimoHablado.isNotBlank()) hablar(ultimoHablado, true)
                true
            }
            GESTURE_SWIPE_LEFT_AND_DOWN -> {
                decirHora()
                true
            }
            GESTURE_SWIPE_RIGHT_AND_UP -> {
                decirBateria()
                true
            }
            else -> false
        }
    }

    private fun accionGlobal(codigo: Int): Boolean {
        vibrar(25)
        return performGlobalAction(codigo)
    }

    private fun decirHora() {
        val formato = SimpleDateFormat("h:mm a", Locale("es", "MX"))
        hablar("Hora, " + formato.format(Date()), true)
    }

    private fun decirBateria() {
        val administrador = getSystemService(BatteryManager::class.java)
        val nivel = administrador?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (nivel >= 0) {
            hablar("Batería al $nivel por ciento", true)
        } else {
            hablar("Batería no disponible", true)
        }
    }

    private fun moverFoco(adelante: Boolean) {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return
        var posicionVentana = -1
        var actual: AccessibilityNodeInfo? = null
        for (i in ventanas.indices) {
            val encontrado = ventanas[i].root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (encontrado != null) {
                posicionVentana = i
                actual = encontrado
                break
            }
        }
        if (actual == null) {
            val propio = focoPropio
            if (propio != null && propio.refresh()) {
                val indice = ventanas.indexOfFirst { it.id == propio.windowId }
                if (indice != -1) {
                    posicionVentana = indice
                    actual = propio
                }
            }
        }
        var destino: AccessibilityNodeInfo?
        if (actual == null) {
            val activa = ventanas.firstOrNull { it.isActive } ?: ventanas[0]
            destino = primeroEnVentana(activa, adelante)
        } else {
            val ventana = ventanas[posicionVentana]
            destino = vecinoEnVentana(ventana, actual, adelante)
            if (destino == null && !esBarra(ventana)) {
                destino = desplazarYBuscar(ventana, actual, adelante)
            }
            var k = posicionVentana
            while (destino == null) {
                k += if (adelante) 1 else -1
                if (k !in ventanas.indices) break
                destino = primeroEnVentana(ventanas[k], adelante)
            }
        }
        if (destino == null) {
            avisoBorde()
            return
        }
        enfocarYHablar(destino)
    }

    private fun desplazarYBuscar(
        ventana: AccessibilityWindowInfo,
        actual: AccessibilityNodeInfo,
        adelante: Boolean
    ): AccessibilityNodeInfo? {
        var contenedor: AccessibilityNodeInfo? = actual.parent
        while (contenedor != null && !contenedor.isScrollable) {
            contenedor = contenedor.parent
        }
        if (contenedor == null) return null
        val accion = if (adelante) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (!contenedor.performAction(accion)) return null
        SystemClock.sleep(350)
        val raiz = ventana.root ?: return null
        val nuevoFoco = raiz.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        if (nuevoFoco != null) {
            val siguiente = vecino(nuevoFoco, adelante)
            if (siguiente != null && siguiente != actual) return siguiente
        }
        contenedor.refresh()
        return primeroLegible(contenedor, adelante)
    }

    private fun irAlExtremo(primero: Boolean) {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return
        val activa = ventanas.firstOrNull { it.isActive } ?: ventanas[0]
        val destino = primeroEnVentana(activa, primero)
        if (destino == null) {
            avisoBorde()
            return
        }
        enfocarYHablar(destino)
    }

    private fun desplazar(adelante: Boolean) {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return
        var foco: AccessibilityNodeInfo? = null
        for (v in ventanas) {
            foco = v.root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (foco != null) break
        }
        var buscado = foco
        while (buscado != null && !buscado.isScrollable) {
            buscado = buscado.parent
        }
        if (buscado == null) {
            val activa = ventanas.firstOrNull { it.isActive } ?: ventanas[0]
            val raiz = activa.root
            if (raiz != null) buscado = buscarDesplazable(raiz)
        }
        if (buscado == null) {
            avisoBorde()
            return
        }
        val accion = if (adelante) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (buscado.performAction(accion)) vibrar(25) else avisoBorde()
    }

    private fun buscarDesplazable(nodo: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (nodo.isScrollable) return nodo
        for (i in 0 until nodo.childCount) {
            val hijo = nodo.getChild(i) ?: continue
            val hallado = buscarDesplazable(hijo)
            if (hallado != null) return hallado
        }
        return null
    }

    private fun enfocarYHablar(destino: AccessibilityNodeInfo) {
        ignorarFocoHasta = SystemClock.uptimeMillis() + 300
        focoPropio = destino
        val texto = textoDelNodo(destino, 0)
        if (!texto.isNullOrBlank()) {
            ultimoTexto = texto
            hablar(texto, true)
        }
        avisoElemento()
        destino.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
    }

    private fun ventanasEnOrden(): List<AccessibilityWindowInfo> {
        val caja = Rect()
        return windows
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .sortedWith(
                compareBy<AccessibilityWindowInfo>(
                    { it.getBoundsInScreen(caja); caja.top },
                    { it.getBoundsInScreen(caja); caja.bottom }
                )
            )
    }

    private fun esBarra(ventana: AccessibilityWindowInfo): Boolean {
        val caja = Rect()
        ventana.getBoundsInScreen(caja)
        return caja.height() < caja.width() / 4
    }

    private fun listaDeBarra(raiz: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val lista = mutableListOf<AccessibilityNodeInfo>()
        recolectar(raiz, lista)
        val caja = Rect()
        return lista.sortedBy {
            it.getBoundsInScreen(caja)
            caja.left
        }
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

    private fun primeroEnVentana(ventana: AccessibilityWindowInfo, adelante: Boolean): AccessibilityNodeInfo? {
        val raiz = ventana.root ?: return null
        if (esBarra(ventana)) {
            val lista = listaDeBarra(raiz)
            return if (adelante) lista.firstOrNull() else lista.lastOrNull()
        }
        return primeroLegible(raiz, adelante)
    }

    private fun vecinoEnVentana(
        ventana: AccessibilityWindowInfo,
        actual: AccessibilityNodeInfo,
        adelante: Boolean
    ): AccessibilityNodeInfo? {
        val raiz = ventana.root ?: return null
        if (esBarra(ventana)) {
            val lista = listaDeBarra(raiz)
            val posicion = lista.indexOfFirst { it == actual }
            val nueva = if (posicion == -1) {
                if (adelante) 0 else lista.size - 1
            } else if (adelante) {
                posicion + 1
            } else {
                posicion - 1
            }
            return lista.getOrNull(nueva)
        }
        return vecino(actual, adelante)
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

    private fun hablar(texto: String, forzar: Boolean = false) {
        val ahora = SystemClock.uptimeMillis()
        if (!forzar && texto == ultimoHablado && ahora - tiempoHablado < 1200) return
        ultimoHablado = texto
        tiempoHablado = ahora
        tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "lector")
    }

    private fun vibrar(milisegundos: Long) {
        if (!vibracionActiva) return
        vibrador?.vibrate(
            VibrationEffect.createOneShot(milisegundos, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    }

    private fun sonar(tipo: Int, milisegundos: Int) {
        if (!sonidosActivos) return
        tono?.startTone(tipo, milisegundos)
    }

    private fun avisoElemento() {
        vibrar(12)
        sonar(ToneGenerator.TONE_PROP_BEEP, 25)
    }

    private fun avisoBorde() {
        vibrar(60)
        sonar(ToneGenerator.TONE_PROP_NACK, 80)
    }

    override fun onInterrupt() {
        tts?.stop()
    }

    override fun onDestroy() {
        ajustes?.unregisterOnSharedPreferenceChangeListener(escucha)
        tts?.stop()
        tts?.shutdown()
        tono?.release()
        trabajo.shutdown()
        super.onDestroy()
    }
}
