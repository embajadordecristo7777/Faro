package com.jose.lector

import android.accessibilityservice.AccessibilityService

object Gestos {

    val acciones: List<Pair<String, String>> = listOf(
        "siguiente" to "Siguiente, según el modo",
        "anterior" to "Anterior, según el modo",
        "modo_siguiente" to "Modo de navegación siguiente",
        "modo_anterior" to "Modo de navegación anterior",
        "texto_siguiente" to "Leer siguiente por nivel de lectura",
        "texto_anterior" to "Leer anterior por nivel de lectura",
        "granularidad_siguiente" to "Siguiente nivel de lectura",
        "granularidad_anterior" to "Anterior nivel de lectura",
        "primero" to "Primer elemento",
        "ultimo" to "Último elemento",
        "desplazar_adelante" to "Desplazar hacia adelante",
        "desplazar_atras" to "Desplazar hacia atrás",
        "cajon" to "Abrir el cajón de aplicaciones",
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

    val gestosVariosDedos: List<Triple<Int, String, String>> = listOf(
        Triple(AccessibilityService.GESTURE_2_FINGER_SINGLE_TAP, "Dos dedos, un toque", "detener"),
        Triple(AccessibilityService.GESTURE_2_FINGER_DOUBLE_TAP, "Dos dedos, doble toque", "ninguna"),
        Triple(AccessibilityService.GESTURE_2_FINGER_TRIPLE_TAP, "Dos dedos, triple toque", "ninguna"),
        Triple(AccessibilityService.GESTURE_2_FINGER_SWIPE_UP, "Dos dedos hacia arriba", "cajon"),
        Triple(AccessibilityService.GESTURE_2_FINGER_SWIPE_DOWN, "Dos dedos hacia abajo", "desplazar_atras"),
        Triple(AccessibilityService.GESTURE_2_FINGER_SWIPE_LEFT, "Dos dedos a la izquierda", "desplazar_adelante"),
        Triple(AccessibilityService.GESTURE_2_FINGER_SWIPE_RIGHT, "Dos dedos a la derecha", "desplazar_atras"),
        Triple(AccessibilityService.GESTURE_3_FINGER_SINGLE_TAP, "Tres dedos, un toque", "menu"),
        Triple(AccessibilityService.GESTURE_3_FINGER_DOUBLE_TAP, "Tres dedos, doble toque", "repetir"),
        Triple(AccessibilityService.GESTURE_3_FINGER_TRIPLE_TAP, "Tres dedos, triple toque", "ninguna"),
        Triple(AccessibilityService.GESTURE_3_FINGER_SWIPE_UP, "Tres dedos hacia arriba", "inicio"),
        Triple(AccessibilityService.GESTURE_3_FINGER_SWIPE_DOWN, "Tres dedos hacia abajo", "atras"),
        Triple(AccessibilityService.GESTURE_3_FINGER_SWIPE_LEFT, "Tres dedos a la izquierda", "recientes"),
        Triple(AccessibilityService.GESTURE_3_FINGER_SWIPE_RIGHT, "Tres dedos a la derecha", "notificaciones"),
        Triple(AccessibilityService.GESTURE_4_FINGER_SINGLE_TAP, "Cuatro dedos, un toque", "hora_bateria"),
        Triple(AccessibilityService.GESTURE_4_FINGER_DOUBLE_TAP, "Cuatro dedos, doble toque", "info"),
        Triple(AccessibilityService.GESTURE_4_FINGER_TRIPLE_TAP, "Cuatro dedos, triple toque", "latencia"),
        Triple(AccessibilityService.GESTURE_4_FINGER_SWIPE_UP, "Cuatro dedos hacia arriba", "ninguna"),
        Triple(AccessibilityService.GESTURE_4_FINGER_SWIPE_DOWN, "Cuatro dedos hacia abajo", "ninguna"),
        Triple(AccessibilityService.GESTURE_4_FINGER_SWIPE_LEFT, "Cuatro dedos a la izquierda", "ninguna"),
        Triple(AccessibilityService.GESTURE_4_FINGER_SWIPE_RIGHT, "Cuatro dedos a la derecha", "ninguna")
    )

    val todos: List<Triple<Int, String, String>>
        get() = gestos + gestosVariosDedos
}
