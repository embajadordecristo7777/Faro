package com.jose.lector

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat

class MainActivity : Activity() {

    private lateinit var ajustes: SharedPreferences
    private var motorTemporal: TextToSpeech? = null
    private var motoresDisponibles: List<TextToSpeech.EngineInfo>? = null
    private var pantalla = "menu"
    private val velocidades = listOf(0.8f, 1.0f, 1.3f, 1.6f, 2.0f, 2.5f, 3.0f)

    private val estiloTalkBack = listOf(
        AccessibilityService.GESTURE_SWIPE_UP to "texto_anterior",
        AccessibilityService.GESTURE_SWIPE_DOWN to "texto_siguiente",
        AccessibilityService.GESTURE_SWIPE_DOWN_AND_UP to "granularidad_siguiente",
        AccessibilityService.GESTURE_SWIPE_UP_AND_DOWN to "granularidad_anterior"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ajustes = getSharedPreferences("faro", Context.MODE_PRIVATE)
        motorTemporal = TextToSpeech(this) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                motoresDisponibles = motorTemporal?.engines
                runOnUiThread {
                    if (pantalla == "voz") mostrarVoz()
                }
            }
        }
        mostrarMenu()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (pantalla == "menu") {
            super.onBackPressed()
        } else {
            mostrarMenu()
        }
    }

    override fun onDestroy() {
        motorTemporal?.shutdown()
        super.onDestroy()
    }

    private fun nuevaPantalla(titulo: String): LinearLayout {
        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        val encabezado = TextView(this).apply {
            text = titulo
            textSize = 24f
        }
        ViewCompat.setAccessibilityHeading(encabezado, true)
        capa.addView(encabezado)
        setContentView(ScrollView(this).apply { addView(capa) })
        return capa
    }

    private fun boton(texto: String, accion: () -> Unit): Button {
        return Button(this).apply {
            text = texto
            setOnClickListener { accion() }
        }
    }

    private fun selector(
        capa: LinearLayout,
        etiqueta: String,
        opciones: List<String>,
        seleccion: Int,
        alElegir: (Int) -> Unit
    ) {
        val lista = Spinner(this)
        val adaptador = ArrayAdapter(this, android.R.layout.simple_spinner_item, opciones)
        adaptador.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        lista.adapter = adaptador
        lista.setSelection(seleccion)
        lista.setPadding(0, 40, 0, 40)
        lista.contentDescription = etiqueta + ", " + opciones[seleccion]
        lista.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(padre: AdapterView<*>?, vista: View?, posicion: Int, id: Long) {
                lista.contentDescription = etiqueta + ", " + opciones[posicion]
                alElegir(posicion)
            }

            override fun onNothingSelected(padre: AdapterView<*>?) {}
        }
        capa.addView(lista)
    }

    private fun mostrarMenu() {
        pantalla = "menu"
        val capa = nuevaPantalla("Menú de Faro")
        capa.addView(boton("Voz y velocidad") { mostrarVoz() })
        capa.addView(boton("Sonidos y vibración") { mostrarSonidos() })
        capa.addView(boton("Estilo de lectura") { mostrarEstilo() })
        capa.addView(boton("Personalizar gestos") { mostrarGestos() })
        capa.addView(boton("Gestos de varios dedos") { mostrarVariosDedos() })
        capa.addView(boton("Abrir ajustes de accesibilidad") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
    }

    private fun mostrarVoz() {
        pantalla = "voz"
        val capa = nuevaPantalla("Voz y velocidad")
        val motores = motoresDisponibles
        if (motores == null) {
            capa.addView(TextView(this).apply {
                text = "Cargando motores de voz"
                setPadding(0, 48, 0, 0)
            })
        } else {
            val paquetes: List<String?> = listOf<String?>(null) + motores.map { it.name }
            val nombres: List<String> =
                listOf("Predeterminado del teléfono") + motores.map { it.label }
            val indice = paquetes.indexOf(ajustes.getString("motor", null))
            selector(capa, "Motor de voz", nombres, if (indice == -1) 0 else indice) { posicion ->
                val elegido = paquetes[posicion]
                if (elegido != ajustes.getString("motor", null)) {
                    val editor = ajustes.edit()
                    if (elegido == null) {
                        editor.remove("motor")
                    } else {
                        editor.putString("motor", elegido)
                    }
                    editor.apply()
                }
            }
        }
        val posicionVelocidad = velocidades.indexOfFirst { it == ajustes.getFloat("velocidad", 1.3f) }
        selector(
            capa,
            "Velocidad de la voz",
            velocidades.map { "Velocidad $it" },
            if (posicionVelocidad == -1) 2 else posicionVelocidad
        ) { posicion ->
            val elegida = velocidades[posicion]
            if (elegida != ajustes.getFloat("velocidad", 1.3f)) {
                ajustes.edit().putFloat("velocidad", elegida).apply()
            }
        }
        capa.addView(boton("Volver al menú") { mostrarMenu() })
    }

    private fun mostrarSonidos() {
        pantalla = "sonidos"
        val capa = nuevaPantalla("Sonidos y vibración")
        capa.addView(Switch(this).apply {
            text = "Sonidos"
            isChecked = ajustes.getBoolean("sonidos", true)
            setOnCheckedChangeListener { _, activado ->
                ajustes.edit().putBoolean("sonidos", activado).apply()
            }
        })
        capa.addView(Switch(this).apply {
            text = "Vibración"
            isChecked = ajustes.getBoolean("vibracion", true)
            setOnCheckedChangeListener { _, activado ->
                ajustes.edit().putBoolean("vibracion", activado).apply()
            }
        })
        capa.addView(boton("Volver al menú") { mostrarMenu() })
    }

    private fun estiloActivo(): Boolean {
        return estiloTalkBack.all { ajustes.getString("gesto_${it.first}", null) == it.second }
    }

    private fun mostrarEstilo() {
        pantalla = "estilo"
        val capa = nuevaPantalla("Estilo de lectura")
        capa.addView(TextView(this).apply {
            text = "Con el estilo TalkBack, deslizar un dedo hacia abajo lee lo siguiente " +
                "y hacia arriba lo anterior, por caracteres, palabras, líneas, párrafos o frases. " +
                "Abajo y luego arriba pasa al siguiente nivel de lectura. " +
                "Arriba y luego abajo, al anterior."
            setPadding(0, 32, 0, 32)
        })
        capa.addView(Switch(this).apply {
            text = "Estilo TalkBack"
            isChecked = estiloActivo()
            setOnCheckedChangeListener { _, activado ->
                val editor = ajustes.edit()
                for (par in estiloTalkBack) {
                    if (activado) {
                        editor.putString("gesto_${par.first}", par.second)
                    } else {
                        editor.remove("gesto_${par.first}")
                    }
                }
                editor.apply()
            }
        })
        capa.addView(boton("Volver al menú") { mostrarMenu() })
    }

    private fun mostrarGestos() {
        mostrarLista("Personalizar gestos", "gestos", Gestos.gestos)
    }

    private fun mostrarVariosDedos() {
        mostrarLista("Gestos de varios dedos", "dedos", Gestos.gestosVariosDedos)
    }

    private fun mostrarLista(
        titulo: String,
        clavePantalla: String,
        lista: List<Triple<Int, String, String>>
    ) {
        pantalla = clavePantalla
        val capa = nuevaPantalla(titulo)
        val nombres = Gestos.acciones.map { it.second }
        for (gesto in lista) {
            val id = gesto.first
            val vigente = ajustes.getString("gesto_$id", gesto.third) ?: gesto.third
            val indice = Gestos.acciones.indexOfFirst { it.first == vigente }
            selector(capa, gesto.second, nombres, if (indice == -1) 0 else indice) { posicion ->
                val clave = Gestos.acciones[posicion].first
                val actual = ajustes.getString("gesto_$id", gesto.third)
                if (clave != actual) {
                    ajustes.edit().putString("gesto_$id", clave).apply()
                }
            }
        }
        capa.addView(boton("Restablecer estos gestos") {
            val editor = ajustes.edit()
            for (gesto in lista) {
                editor.remove("gesto_${gesto.first}")
            }
            editor.apply()
            mostrarLista(titulo, clavePantalla, lista)
        })
        capa.addView(boton("Volver al menú") { mostrarMenu() })
    }
}
