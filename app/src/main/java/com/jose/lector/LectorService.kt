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
