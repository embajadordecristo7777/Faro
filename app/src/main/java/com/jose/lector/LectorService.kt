package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.jose.lector.Arbol.buscarDesplazable
import com.jose.lector.Arbol.contenedorDesplazable
import com.jose.lector.Arbol.elementoDe
import com.jose.lector.Arbol.esBarra
import com.jose.lector.Arbol.esCeldaDeTabla
import com.jose.lector.Arbol.esClaseHoja
import com.jose.lector.Arbol.esLegible
import com.jose.lector.Arbol.lineasAproximadas
import com.jose.lector.Arbol.lineasVisuales
import com.jose.lector.Arbol.listaDeBarra
import com.jose.lector.Arbol.normalizar
import com.jose.lector.Arbol.primeroLegible
import com.jose.lector.Arbol.puntoDeCorte
import com.jose.lector.Arbol.textoDelEvento
import com.jose.lector.Arbol.textoDelNodo
import com.jose.lector.Arbol.textoPlano
import com.jose.lector.Arbol.textoRapido
import com.jose.lector.Arbol.vecino
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private const val MODO_CARACTERES = 8
private const val MODO_PALABRAS = 9
private const val MODO_LINEAS = 10
private const val MODO_PARRAFOS = 11
private const val MODO_FRASES = 12

class LectorService : AccessibilityService(), TextToSpeech.OnInitListener {

    private class Ubicacion(val indice: Int, val nodo: AccessibilityNodeInfo)

    private val modos = listOf(
        "Elementos", "Encabezados", "Botones", "Elementos de lista", "Celdas de tabla",
        "Campos de texto", "Casillas e interruptores", "Imágenes",
        "Caracteres", "Palabras", "Líneas", "Párrafos", "Frases"
    )
    @Volatile private var modo = 0
    @Volatile private var granularidad = MODO_CARACTERES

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
    @Volatile private var desplazoSinHallar = false
    private var ultimoHablado = ""
    private var ultimoHabladoNorm = ""
    private var tiempoHablado = 0L
    private var vibrador: Vibrator? = null
    private var tono: ToneGenerator? = null
    private val trabajo = Executors.newSingleThreadExecutor()
    private val voz = Executors.newSingleThreadExecutor()
    private val foco = Executors.newSingleThreadExecutor()
    private val pendiente = AtomicReference<String?>(null)
    private val focoPedido = AtomicReference<AccessibilityNodeInfo?>(null)
    private val flicksPendientes = AtomicInteger(0)
    @Volatile private var silencioso = false

    private val principal = Handler(Looper.getMainLooper())
    @Volatile private var maxAtascoMs = 0L
    private val vigilante = object : Runnable {
        private var previsto = 0L

        override fun run() {
            val ahora = SystemClock.uptimeMillis()
            if (previsto > 0) {
                val atraso = ahora - previsto
                if (atraso > maxAtascoMs) maxAtascoMs = atraso
            }
            previsto = ahora + 30
            principal.postDelayed(this, 30)
        }
    }

    @Volatile private var inicioMs = 0L
    @Volatile private var ordenMs = 0L
    @Volatile private var medidaFaro = -1L
    @Volatile private var medidaMotor = -1L
    @Volatile private var sinMedir = false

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
        principal.post(vigilante)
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
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId != "lector") return
                if (sinMedir) {
                    sinMedir = false
                } else if (ordenMs > 0) {
                    medidaMotor = SystemClock.uptimeMillis() - ordenMs
                }
            }

            override fun onDone(utteranceId: String?) {}

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {}
        })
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
                val hoja = esClaseHoja(evento.className?.toString())
                var texto: String? = null
                var elemento: AccessibilityNodeInfo? = null
                if (hoja && rapido != null) {
                    texto = rapido
                } else {
                    val fuente = evento.source
                    if (fuente != null) {
                        val candidato = elementoDe(fuente)
                        if (!esLegible(candidato)) return
                        elemento = candidato
                        texto = textoDelNodo(candidato, 0) ?: rapido
                    } else {
                        texto = rapido
                    }
                }
                if (texto.isNullOrBlank() || texto == ultimoTexto) return
                if (esFoco && ahora < ignorarTextoHasta && normalizar(texto) == textoFocoIgnorado) return
                ultimoTexto = texto
                inicioMs = evento.eventTime
                hablar(texto)
                avisoElemento()
                if (evento.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
                    val objetivo = elemento ?: evento.source
                    ultimoNodo = objetivo
                    if (objetivo != null) {
                        fijarFoco(objetivo)
                        textoFocoIgnorado = normalizar(texto)
                        ignorarTextoHasta = ahora + 2000
                        ignorarFocoHasta = ahora + Tiempos.IGNORAR_FOCO_MS
                        pedirFoco(objetivo)
                    }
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
                    ignorarFocoHasta = SystemClock.uptimeMillis() + Tiempos.IGNORAR_FOCO_MS
                    pedirFoco(nodo)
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

    private fun pedirFoco(nodo: AccessibilityNodeInfo) {
        focoPedido.set(nodo)
        foco.execute {
            val pedido = focoPedido.getAndSet(null) ?: return@execute
            pedido.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        }
    }

    override fun onGesture(gestureId: Int): Boolean {
        if (!listo) return false
        inicioMs = SystemClock.uptimeMillis()
        ultimoNodo = null
        val clave = ajustes?.getString("gesto_$gestureId", null)
            ?: Gestos.todos.firstOrNull { it.first == gestureId }?.third
            ?: return false
        return ejecutar(clave)
    }

    private fun ejecutar(clave: String): Boolean {
        when (clave) {
            "siguiente" -> encolarMovimiento(true, false)
            "anterior" -> encolarMovimiento(false, false)
            "modo_siguiente" -> cambiarModo(1)
            "modo_anterior" -> cambiarModo(-1)
            "texto_siguiente" -> encolarMovimiento(true, true)
            "texto_anterior" -> encolarMovimiento(false, true)
            "granularidad_siguiente" -> cambiarGranularidad(1)
            "granularidad_anterior" -> cambiarGranularidad(-1)
            "primero" -> trabajo.execute { irAlExtremo(true) }
            "ultimo" -> trabajo.execute { irAlExtremo(false) }
            "desplazar_adelante" -> trabajo.execute { desplazar(true) }
            "desplazar_atras" -> trabajo.execute { desplazar(false) }
            "cajon" -> return accionGlobal(GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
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
            "latencia" -> decirLatencia()
            "menu" -> abrirMenu()
            "ninguna" -> {}
            else -> return false
        }
        return true
    }

    private fun encolarMovimiento(adelante: Boolean, porTexto: Boolean) {
        flicksPendientes.incrementAndGet()
        trabajo.execute {
            val restantes = flicksPendientes.decrementAndGet()
            silencioso = restantes > 0
            try {
                if (porTexto) {
                    moverPorTexto(adelante, granularidad)
                } else {
                    moverSegunModo(adelante)
                }
            } finally {
                silencioso = false
            }
        }
    }

    private fun accionGlobal(codigo: Int): Boolean {
        inicioMs = 0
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

    private fun cambiarGranularidad(sentido: Int) {
        val total = MODO_FRASES - MODO_CARACTERES + 1
        granularidad = MODO_CARACTERES + (granularidad - MODO_CARACTERES + sentido + total) % total
        vibrar(20)
        hablar(modos[granularidad], true)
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

    private fun decirLatencia() {
        val faro = medidaFaro
        val motor = medidaMotor
        val atasco = maxAtascoMs
        maxAtascoMs = 0
        if (faro < 0 || motor < 0) {
            hablar("Todavía no hay medida. Explora o desliza y vuelve a intentar", true)
            return
        }
        sinMedir = true
        inicioMs = 0
        hablar(
            "Faro tardó $faro milisegundos en pedir la voz. " +
                "El motor tardó $motor milisegundos en empezar a sonar. " +
                "El hilo principal se atascó hasta $atasco milisegundos.",
            true
        )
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
        if (!esperaTravesia.await(Tiempos.ESPERA_MOVIMIENTO_MS, TimeUnit.MILLISECONDS)) return false
        val linea = travesia?.trim()
        if (linea.isNullOrBlank()) return false
        ultimaLecturaMs = SystemClock.uptimeMillis()
        if (!silencioso) {
            hablar(linea, true)
            avisoElemento()
        }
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
            else -> moverPorTexto(adelante, modo)
        }
    }

    private fun localizarActual(ventanas: List<AccessibilityWindowInfo>): Ubicacion? {
        val propio = focoPropio
        if (propio != null) {
            val indice = ventanas.indexOfFirst { it.id == propio.windowId }
            val reciente = SystemClock.uptimeMillis() - focoDesde < Tiempos.FOCO_RECIENTE_MS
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
        if (destino == null && !esBarra(ventana) && !actual.refresh()) {
            val real = ventana.root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (real != null) destino = vecinoEnVentana(ventana, real, adelante)
        }
        if (destino == null && !esBarra(ventana)) {
            destino = desplazarYBuscar(ventana, actual, adelante)
            if (destino == null && desplazoSinHallar) return null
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
            if (!silencioso) avisoBorde()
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
        if (!silencioso) {
            avisoBorde()
            hablar("No hay más " + modos[modo].lowercase(), true)
        }
    }

    private fun prepararLectura(nodo: AccessibilityNodeInfo, adelante: Boolean, modoTexto: Int) {
        val texto = textoPlano(nodo)
        if (lecturaNodo == nodo && lecturaTexto == texto && lecturaModo == modoTexto) return
        lecturaNodo = nodo
        lecturaTexto = texto
        lecturaModo = modoTexto
        lecturaMovimiento = false
        lecturaMovimientoVisto = false
        lecturaSegmentos = when {
            texto.isBlank() -> emptyList()
            modoTexto == MODO_FRASES -> Frases.partir(texto)
            modoTexto == MODO_LINEAS -> {
                val visuales = lineasVisuales(nodo, texto)
                val admite =
                    (nodo.movementGranularities and AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE) != 0
                if (visuales == null && admite) lecturaMovimiento = true
                visuales ?: lineasAproximadas(texto, LARGO_LINEA)
            }
            modoTexto == MODO_CARACTERES -> LecturaTexto.segmentos(LecturaTexto.CARACTERES, texto, nodo)
            modoTexto == MODO_PALABRAS -> LecturaTexto.segmentos(LecturaTexto.PALABRAS, texto, nodo)
            modoTexto == MODO_PARRAFOS -> LecturaTexto.segmentos(LecturaTexto.PARRAFOS, texto, nodo)
            else -> emptyList()
        }
        lecturaIndice = if (adelante) -1 else lecturaSegmentos.size
    }

    private fun hayAlgoQueLeer(adelante: Boolean): Boolean {
        val nuevo = if (adelante) lecturaIndice + 1 else lecturaIndice - 1
        return nuevo >= 0 && nuevo < lecturaSegmentos.size
    }

    private fun moverPorTexto(adelante: Boolean, modoTexto: Int) {
        val ventanas = ventanasEnOrden()
        if (ventanas.isEmpty()) return
        val ubicacion = localizarActual(ventanas)
        if (ubicacion == null) {
            avisoBorde()
            hablar("No hay un elemento seleccionado", true)
            return
        }
        var nodo = ubicacion.nodo
        fijarFoco(nodo)
        prepararLectura(nodo, adelante, modoTexto)
        if (lecturaMovimiento) {
            if (leerLineaPorMovimiento(nodo, adelante)) {
                lecturaMovimientoVisto = true
                return
            }
            if (lecturaMovimientoVisto) {
                avisoBorde()
                hablar(if (adelante) "Fin del documento" else "Inicio del documento", true)
                return
            }
            lecturaMovimiento = false
        }
        var saltos = 0
        while (!hayAlgoQueLeer(adelante) && saltos < 25) {
            val siguiente = buscarVecino(adelante)
            if (siguiente == null) {
                avisoBorde()
                hablar(if (adelante) "Fin del documento" else "Inicio del documento", true)
                return
            }
            fijarFoco(siguiente)
            nodo = siguiente
            prepararLectura(nodo, adelante, modoTexto)
            saltos++
        }
        if (!hayAlgoQueLeer(adelante)) {
            avisoBorde()
            return
        }
        val nuevo = if (adelante) lecturaIndice + 1 else lecturaIndice - 1
        lecturaIndice = nuevo
        if (silencioso) return
        val rango = lecturaSegmentos[nuevo]
        val trozo = lecturaTexto.substring(rango.first, rango.last + 1)
        val leido = if (modoTexto == MODO_CARACTERES) {
            LecturaTexto.describirCaracter(trozo)
        } else {
            trozo.trim()
        }
        ultimaLecturaMs = SystemClock.uptimeMillis()
        hablar(leido, true)
        avisoElemento()
        if (saltos > 0) {
            ignorarFocoHasta = SystemClock.uptimeMillis() + Tiempos.IGNORAR_FOCO_MS
            pedirFoco(nodo)
        }
    }

    private fun desplazarYBuscar(
        ventana: AccessibilityWindowInfo,
        actual: AccessibilityNodeInfo,
        adelante: Boolean
    ): AccessibilityNodeInfo? {
        desplazoSinHallar = false
        val contenedor = contenedorDesplazable(actual.parent) ?: return null
        val accion = if (adelante) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (!contenedor.performAction(accion)) return null
        val raiz = ventana.root ?: return null
        var intento = 0
        while (intento < Tiempos.INTENTOS_DESPLAZAR) {
            SystemClock.sleep(Tiempos.ESPERA_DESPLAZAR_MS)
            intento++
            val base = if (actual.refresh()) {
                actual
            } else {
                raiz.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            }
            if (base != null) {
                val siguiente = vecino(base, adelante)
                if (siguiente != null && siguiente != actual) return siguiente
            }
        }
        desplazoSinHallar = true
        return null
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
        var buscado = contenedorDesplazable(localizarActual(ventanas)?.nodo)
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

    private fun enfocarYHablar(destino: AccessibilityNodeInfo) {
        val ahora = SystemClock.uptimeMillis()
        fijarFoco(destino)
        if (silencioso) return
        ignorarFocoHasta = ahora + Tiempos.IGNORAR_FOCO_MS
        val texto = textoDelNodo(destino, 0)
        if (!texto.isNullOrBlank()) {
            ultimoTexto = texto
            textoFocoIgnorado = normalizar(texto)
            ignorarTextoHasta = ahora + 2000
            hablar(texto, true)
        }
        avisoElemento()
        pedirFoco(destino)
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
        if (!esBarra(ventana)) return vecino(actual, adelante)
        val raiz = ventana.root ?: return null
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

    private fun hablar(texto: String, forzar: Boolean = false) {
        val ahora = SystemClock.uptimeMillis()
        val limpio = normalizar(texto)
        if (!forzar && limpio == ultimoHabladoNorm && ahora - tiempoHablado < Tiempos.REPETICION_MS) return
        ultimoHablado = texto
        ultimoHabladoNorm = limpio
        tiempoHablado = ahora
        pendiente.set(texto)
        voz.execute { decirPendiente() }
    }

    private fun decirPendiente() {
        val texto = pendiente.getAndSet(null) ?: return
        val motor = tts ?: return
        ordenMs = SystemClock.uptimeMillis()
        if (!sinMedir && inicioMs > 0) {
            medidaFaro = ordenMs - inicioMs
        }
        inicioMs = 0
        val corte = puntoDeCorte(texto)
        if (corte == -1) {
            motor.speak(texto, TextToSpeech.Q
