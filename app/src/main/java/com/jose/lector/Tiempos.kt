package com.jose.lector

object Tiempos {
    // Pausa entre revisiones después de desplazar una lista
    const val ESPERA_DESPLAZAR_MS = 9L

    // Cuántas revisiones hace antes de rendirse
    const val INTENTOS_DESPLAZAR = 30

    // Tiempo que ignora el aviso de foco después de moverlo
    const val IGNORAR_FOCO_MS = 800L

    // Tiempo en que no repite la misma frase
    const val REPETICION_MS = 1500L

    // Cuánto confía en el último elemento enfocado
    const val FOCO_RECIENTE_MS = 4000L

    // Espera máxima a que una aplicación lea por líneas
    const val ESPERA_MOVIMIENTO_MS = 700L
}
