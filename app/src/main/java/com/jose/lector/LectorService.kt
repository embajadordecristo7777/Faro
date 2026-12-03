package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val MODO_CARACTERES = 8
private const val MODO_PALABRAS = 9
private const val MODO_LINEAS = 10
private const val MODO_PARRAFOS = 11
private const val MODO_FRASES = 12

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

class LectorService : AccessibilityService(), TextToSpeech.OnInitListener {

    private class Ubicacion(val indice: Int, val nodo: AccessibilityNodeInfo)

    private val modos = listOf(
        "Elementos", "Encabezados", "Botones", "Elementos de lista", "Celdas de tabla",
        "Campos de texto", "Casillas e interruptores", "Imágenes",
        "Caracteres", "Palabras", "Líneas", "Párrafos", "Frases"
    )
    @Volatile private var modo = 0

    private var lecturaNodo: AccessibilityNodeInfo? = null
    private var lecturaTexto = ""
    private var lecturaModo = -1
    private var lecturaSegmentos: List<IntRange> = emptyList()
    private var lecturaIndice = -1
    private var lecturaMovimiento = false
    private var lecturaMovimientoVisto = false
    @Volatile private var travesia: String? = null
    @Volatile private var esperaTravesia = CountDownLatch(1)

    private var tts: TextToSpeech? = null
    private var listo = false
    private var anunciarCambio = false
    @Volatile private var ultimoTexto = ""
    @Volatile private var ignorarFocoHasta = 0L
    @Volatile private var textoFocoIgnorado = ""
    @Volatile private var ignorarTextoHasta = 0L
    @Volatile private var ultimaLecturaMs = 0L
    @Volatile private var ultimoNodo: AccessibilityNodeInfo? = null
    @Volatile private var focoPropio: AccessibilityNodeInfo? = null
    @Volatile private var focoDesde = 0L
    private var ultimoHablado = ""
    private var ultimoHabladoNorm = ""
    private var tiempoHablado = 0L
    private var vibrador: Vibrator? = null
    private var tono: ToneGenerator? = null
    private val trabajo = Executors.newSingleThreadExecutor()
    private val voz = Executors.newSingleThreadExecutor()
    private val pendiente = AtomicReference<String?>(null)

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
            .sortedWith(compareBy<Voice>({ it.latency }, { it.locale.country != "MX" }))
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
                val ahora = SystemClock.uptimeMillis()
                val esFoco = evento.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED
                if (esFoco && ahora < ignorarFocoHasta) return
                val rapido = textoRapido(evento)
                if (rapido != null && rapido == ultimoTexto) return
                var nodo: AccessibilityNodeInfo? = null
                if (rapido == null || !esClaseHoja(evento.className?.toString())) {
                    nodo = evento.source
                    if (nodo != null && !esLegible(nodo)) return
                }
                val texto = rapido ?: textoDelNodo(nodo, 0)
                if (texto.isNullOrBlank() || texto == ultimoTexto) return
                if (esFoco && ahora < ignorarTextoHasta && normalizar(texto) == textoFocoIgnorado) return
                ultimoTexto = texto
                hablar(texto)
                avisoElemento()
                if (evento.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
                    ultimoNodo = nodo ?: evento.source
                }
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val texto = textoRapido(evento) ?: textoDelNodo(evento.source, 0)
                if (!texto.isNullOrBlank()) hablar(texto, true)
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                val nodo = ultimoNodo
                ultimoNodo = null
                if (nodo != null) {
                    fijarFoco(nodo)
                    textoFocoIgnorado = normalizar(ultimoTexto)
                    ignorarTextoHasta = SystemClock.uptimeMillis() + 2000
                    trabajo.execute {
                        ignorarFocoHasta = SystemClock.uptimeMillis() + 800
                        nodo.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                    }
                }
                ultimoTexto = ""
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val titulo = evento.text.map { it.toString() }.firstOrNull { it.isNotBlank() }
                    ?: evento.contentDescription?.toString()
                if (!titulo.isNullOrBlank()) hablar(titulo)
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val texto = textoDelEvento(evento)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (SystemClock.uptimeMillis() - ultimaLecturaMs < 1500) return
                val texto = textoDelEvento(evento)
                if (!texto.isNullOrBlank()) hablar(texto)
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_TRAVERSED_AT_MOVEMENT_GRANULARITY -> {
                val completo = evento.text.firstOrNull()?.toString() ?: lecturaTexto
                val desde = evento.fromIndex.coerceIn(0, completo.length)
                val hasta = evento.toIndex.coerceIn(0, completo.length)
                if (hasta > desde) {
                    travesia = completo.substring(desde, hasta)
                    esperaTravesia.countDown()
                }
            }
        }
    }

    private fun fijarFoco(nodo: AccessibilityNodeInfo) {
        focoPropio = nodo
        focoDesde = SystemClock.uptimeMillis()
    }

    override fun onGesture(gestureId: Int): Boolean {
        if (!listo) return false
        ultimoNodo = null
        val clave = ajustes?.getString("gesto_$gestureId", null)
            ?: Gestos.gestos.firstOrNull { it.first == gestureId }?.third
            ?: return false
        return ejecutar(clave)
    }

    private fun ejecutar(clave: String): Boolean {
        when (clave) {
            "siguiente" -> trabajo.execute { moverSegunModo(true) }
            "anterior" -> trabajo.execute { moverSegunModo(false) }
            "modo_siguiente" -> cambiarModo(1)
            "modo_anterior" -> cambiarModo(-1)
            "primero" -> trabajo.execute { irAlExtremo(true) }
            "ultimo" -> trabajo.execute { irAlExtremo(false) }
            "desplazar_adelante" -> trabajo.execute { desplazar(true) }
            "desplazar_atras" -> trabajo.execute { desplazar(false) }
            "atras" -> return accionGlobal(GLOBAL_ACTION_BACK)
            "inicio" -> return accionGlobal(GLOBAL_ACTION_HOME)
            "recientes" -> return accionGlobal(GLOBAL_ACTION_RECENTS)
            "notificaciones" -> return accionGlobal(GLOBAL_ACTION_NOTIFICATIONS)
            "ajustes_rapidos" -> return accionGlobal(GLOBAL_ACTION_QUICK_SETTINGS)
            "menu_apagado" -> return accionGlobal(GLOBAL_ACTION_POWER_DIALOG)
            "hora_bateria" -> decirHoraYBateria()
            "detener" -> {
                pendiente.set(null)
                tts?.stop()
                vibrar(25)
            }
            "repetir" -> if (ultimoHablado.isNotBlank()) hablar(ultimoHablado, true)
            "info" -> trabajo.execute { describirElemento() }
            "menu" -> abrirMenu()
            "ninguna" -> {}
            else -> return false
        }
        return true
    }

    private fun accionGlobal(codigo: Int): Boolean {
        vibrar(25)
        return performGlobalAction(codigo)
    }

    private fun abrirMenu() {
        vibrar(25)
        val intento = Intent(this, MainActivity::class.java)
        intento.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intento)
    }

    private fun cambiarModo(sentido: Int) {
        modo = (modo + sentido + modos.size) % modos.size
        vibrar(20)
        hablar(modos[modo], true)
    }

    private fun decirHoraYBateria() {
        val formato = SimpleDateFormat("h:mm a", Locale("es", "MX"))
        val administrador = getSystemService(BatteryManager::class.java)
        val nivel = administrador?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        var frase = "Hora, " + formato.format(Date())
        if (nivel >= 0) {
            frase += ". Batería al $nivel por ciento"
        }
        hablar(frase, true)
    }

    private fun describirElemento() {
        val ubicacion = localizarActual(ventanasEnOrden())
        if (ubicacion == null) {
            hablar("No hay un elemento seleccionado", true)
            return
        }
        val nodo = ubicacion.nodo
        val texto = textoPlano(nodo)
        val clase = nodo.className?.toString()?.substringAfterLast('.') ?: "desconocida"
        val visuales = lineasVisuales(nodo, texto)
        val accionLineas = nodo.actionList.any {
            it.id == AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY
        }
        hablar(
            "Clase $clase. ${texto.length} caracteres. " +
                (if (visuales != null) "Líneas ${visuales.size}. " else "Sin posiciones de línea. ") +
                (if (accionLineas) "Tiene acción de movimiento. " else "Sin acción de movimiento. ") +
                "Frases ${Frases.partir(texto).size}.",
            true
        )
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
                if (texto.substring(inicio, i).isNotBlank()) lineas.add(inicio until i)
                inicio = i
                referencia = caja.top
            }
        }
        if (texto.substring(inicio).isNotBlank()) lineas.add(inicio until texto.length)
        return if (lineas.isEmpty()) null else lineas
    }

    private fun lineasAproximadas(texto: String, maximo: Int): List<IntRange> {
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

    private fun leerLineaPorMovimiento(nodo: AccessibilityNodeInfo, adelante: Boolean): Boolean {
        travesia = null
        esperaTravesia = CountDownLatch(1)
        val argumentos = Bundle()
        argumentos.putInt(
            AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT,
            AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE
        )
        argumentos.putBoolean(AccessibilityNodeInfo.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN, false)
        val accion = if (adelante) {
            AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY
        } else {
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY
        }
        if (!nodo.performAction(accion, argumentos)) return false
        if (!esperaTravesia.await(700, TimeUnit.MILLISECONDS)) return false
        val linea = travesia?.trim()
        if (linea.isNullOrBlank()) return false
        ultimaLecturaMs = SystemClock.uptimeMillis()
        hablar(linea, true)
        avisoElemento()
        return true
    }

    private fun moverSegunModo(adelante: Boolean) {
        when (modo) {
            0 -> moverFoco(adelante)
            1 -> moverPorTipo(adelante) { AccessibilityNodeInfoCompat.wrap(it).isHeading }
            2 -> moverPorTipo(adelante) { it.className?.toString()?.contains("Button") == true }
            3 -> moverPorTipo(adelante) {
                it.collectionItemInfo != null || it.parent?.collectionItemInfo != null
            }
            4 -> moverPorTipo(adelante) { esCeldaDeTabla(it) }
            5 -> moverPorTipo(adelante) { it.isEditable }
            6 -> moverPorTipo(adelante) { it.isCheckable }
            7 -> moverPorTipo(adelante) {
                val clase = it.className?.toString() ?: ""
                clase.contains("Image") && !clase.contains("Button")
            }
            else -> moverPorTexto(adelante)
        }
    }

    private fun esCeldaDeTabla(n: AccessibilityNodeInfo): Boolean {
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

    private fun localizarActual(ventanas: List<AccessibilityWindowInfo>): Ubicacion? {
        val propio = focoPropio
        if (propio != null) {
            val indice = ventanas.indexOfFirst { it.id == propio.windowId }
            val reciente = SystemClock.uptimeMillis() - focoDesde < 4000
            if (indice != -1 && (reciente || propio.refresh())) return Ubicacion(indice, propio)
        }
        for (i in ventanas.indices) {
            val encontrado = ventanas[i].root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (encontrado != null) return Ubicacion(i, encontrado)
        }
        return null
    }

    private fun buscarVecino(adelante: Boolean): AccessibilityNodeInfo? {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return null
        val ubicacion = localizarActual(ventanas)
        if (ubicacion == null) {
            val activa = ventanas.firstOrNull { it.isActive } ?: ventanas[0]
            return primeroEnVentana(activa, adelante)
        }
        val ventana = ventanas[ubicacion.indice]
        val actual = ubicacion.nodo
        var destino = vecinoEnVentana(ventana, actual, adelante)
        if (destino == null && !esBarra(ventana)) {
            destino = desplazarYBuscar(ventana, actual, adelante)
        }
        var k = ubicacion.indice
        while (destino == null) {
            k += if (adelante) 1 else -1
            if (k !in ventanas.indices) break
            destino = primeroEnVentana(ventanas[k], adelante)
        }
        return destino
    }

    private fun moverFoco(adelante: Boolean) {
        val destino = buscarVecino(adelante)
        if (destino == null) {
            avisoBorde()
            return
        }
        enfocarYHablar(destino)
    }

    private fun moverPorTipo(adelante: Boolean, predicado: (AccessibilityNodeInfo) -> Boolean) {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return
        val ubicacion = localizarActual(ventanas)
        val ventana: AccessibilityWindowInfo
        var actual: AccessibilityNodeInfo?
        if (ubicacion == null) {
            ventana = ventanas.firstOrNull { it.isActive } ?: ventanas[0]
            actual = primeroEnVentana(ventana, adelante)
            if (actual != null && predicado(actual)) {
                enfocarYHablar(actual)
                return
            }
        } else {
            ventana = ventanas[ubicacion.indice]
            actual = ubicacion.nodo
        }
        var pasos = 0
        var desplazamientos = 0
        while (actual != null && pasos < 300) {
            var siguiente = vecinoEnVentana(ventana, actual, adelante)
            if (siguiente == null && !esBarra(ventana) && desplazamientos < 3) {
                desplazamientos++
                siguiente = desplazarYBuscar(ventana, actual, adelante)
            }
            if (siguiente == null) break
            if (predicado(siguiente)) {
                enfocarYHablar(siguiente)
                return
            }
            actual = siguiente
            pasos++
        }
        avisoBorde()
        hablar("No hay más " + modos[modo].lowercase(), true)
    }

    private fun prepararLectura(nodo: AccessibilityNodeInfo, adelante: Boolean) {
        val texto = textoPlano(nodo)
        if (lecturaNodo == nodo && lecturaTexto == texto && lecturaModo == modo) return
        lecturaNodo = nodo
        lecturaTexto = texto
        lecturaModo = modo
        lecturaMovimiento = false
        lecturaMovimientoVisto = false
        lecturaSegmentos = when {
            texto.isBlank() -> emptyList()
            modo == MODO_FRASES -> Frases.partir(texto)
            modo == MODO_L
