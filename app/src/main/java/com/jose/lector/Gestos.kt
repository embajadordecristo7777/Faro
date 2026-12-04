package com.jose.lector

import android.accessibilityservice.AccessibilityService

object Gestos {

    val acciones: List<Pair<String, String>> = listOf(
        "siguiente" to "Siguiente, según el modo",
        "anterior" to "Anterior, según el modo",
        "modo_siguiente" to "Modo de navegación siguiente",
        "modo_anterior" to "Modo de navegación anterior",
        "primero" to "Primer elemento",
        "ultimo" to "Último elemento",
        "desplazar_adelante" to "Desplazar hacia adelante",
        "desplazar_atras" to "Desplazar hacia atrás",
        "atras" to "Atrás",
        "inicio" to "Inicio",
        "recientes" to "Aplicaciones recientes",
        "notificaciones" to "Notificaciones",
        "ajustes_rapidos" to "Ajustes rápidos",
        "menu_apagado" to "Menú de apagado",
        "hora_bateria" to "Decir hora y batería",
        "detener" to "Detener la voz",
        "repetir" to "Repetir lo último",
        "info" to "Información del elemento",
        "latencia" to "Medir latencia",
        "menu" to "Abrir el menú de Faro",
        "ninguna" to "Ninguna, no hace nada"
    )

    val gestos: List<Triple<Int, String, String>> = listOf(
        Triple(AccessibilityService.GESTURE_SWIPE_RIGHT, "Deslizar a la derecha", "siguiente"),
        Triple(AccessibilityService.GESTURE_SWIPE_LEFT, "Deslizar a la izquierda", "anterior"),
        Triple(AccessibilityService.GESTURE_SWIPE_UP, "Deslizar hacia arriba", "modo_siguiente"),
        Triple(AccessibilityService.GESTURE_SWIPE_DOWN, "Deslizar hacia abajo", "modo_anterior"),
        Triple(AccessibilityService.GESTURE_SWIPE_RIGHT_AND_LEFT, "Derecha y luego izquierda", "desplazar_adelante"),
        Triple(AccessibilityService.GESTURE_SWIPE_LEFT_AND_RIGHT, "Izquierda y luego derecha", "desplazar_atras"),
        Triple(AccessibilityService.GESTURE_SWIPE_DOWN_AND_LEFT, "Abajo y luego izquierda", "atras"),
        Triple(AccessibilityService.GESTURE_SWIPE_UP_AND_LEFT, "Arriba y luego izquierda", "inicio"),
        Triple(AccessibilityService.GESTURE_SWIPE_LEFT_AND_UP, "Izquierda y luego arriba", "recientes"),
        Triple(AccessibilityService.GESTURE_SWIPE_RIGHT_AND_DOWN, "Derecha y luego abajo", "notificaciones"),
        Triple(AccessibilityService.GESTURE_SWIPE_DOWN_AND_RIGHT, "Abajo y luego derecha", "ajustes_rapidos"),
        Triple(AccessibilityService.GESTURE_SWIPE_UP_AND_RIGHT, "Arriba y luego derecha", "primero"),
        Triple(AccessibilityService.GESTURE_SWIPE_LEFT_AND_DOWN, "Izquierda y luego abajo", "ultimo"),
        Triple(AccessibilityService.GESTURE_SWIPE_RIGHT_AND_UP, "Derecha y luego arriba", "info"),
        Triple(AccessibilityService.GESTURE_SWIPE_UP_AND_DOWN, "Arriba y luego abajo", "detener"),
        Triple(AccessibilityService.GESTURE_SWIPE_DOWN_AND_UP, "Abajo y luego arriba", "repetir")
    )
}
