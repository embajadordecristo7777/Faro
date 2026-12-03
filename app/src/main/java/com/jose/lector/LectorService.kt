else if finales indexOf c 1 
 var j i 1
 while j n finales indexOf texto j 1 j 
 while j n CIERRES indexOf texto j 1 j 
 if j n texto j isWhitespace corte j
 i j 1
 
 if corte 1 
 if texto substring inicio, corte isNotBlank lista add inicio until corte 
 inicio corte
 
 i 
 
 if inicio n texto substring inicio isNotBlank lista add inicio until n 
 return lista
 
 

class LectorService AccessibilityService TextToSpeech OnInitListener 

 private class Ubicacion val indice: Int, val nodo: AccessibilityNodeInfo 

 private val modos listOf 
 Elementos, Encabezados, Botones, Elementos de lista, Celdas de tabla,Principal
"Campos de texto", "Casillas e interruptores", "Imágenes",
        "Caracteres", "Palabras", "Líneas", "Párrafos", "Frases"
    )
    @Volatile private var modo = 0
@Volatile private var modo = 0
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
