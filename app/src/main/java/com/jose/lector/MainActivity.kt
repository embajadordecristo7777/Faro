package com.jose.lector

import android.app.Activity
import android.content.Context
import android.content.Intent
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

class MainActivity : Activity() {

    private var motorTemporal: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ajustes = getSharedPreferences("faro", Context.MODE_PRIVATE)

        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        val titulo = TextView(this).apply {
            text = "Faro, ajustes"
            textSize = 24f
        }

        val etiquetaMotor = TextView(this).apply {
            text = "Motor de voz"
            setPadding(0, 48, 0, 0)
        }
        val selectorMotor = Spinner(this)
        selectorMotor.id = View.generateViewId()
        etiquetaMotor.labelFor = selectorMotor.id
        selectorMotor.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            listOf("Cargando motores")
        )

        val velocidades = listOf(0.8f, 1.0f, 1.3f, 1.6f, 2.0f, 2.5f, 3.0f)
        val etiquetaVelocidad = TextView(this).apply {
            text = "Velocidad de la voz"
            setPadding(0, 48, 0, 0)
        }
        val selectorVelocidad = Spinner(this)
        selectorVelocidad.id = View.generateViewId()
        etiquetaVelocidad.labelFor = selectorVelocidad.id
        val adaptadorVelocidad = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            velocidades.map { "Velocidad $it" }
        )
        adaptadorVelocidad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        selectorVelocidad.adapter = adaptadorVelocidad
        val velocidadGuardada = ajustes.getFloat("velocidad", 1.3f)
        val posicionVelocidad = velocidades.indexOfFirst { it == velocidadGuardada }
        selectorVelocidad.setSelection(if (posicionVelocidad == -1) 2 else posicionVelocidad)
        selectorVelocidad.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(padre: AdapterView<*>?, vista: View?, posicion: Int, id: Long) {
                val elegida = velocidades[posicion]
                if (elegida != ajustes.getFloat("velocidad", 1.3f)) {
                    ajustes.edit().putFloat("velocidad", elegida).apply()
                }
            }

            override fun onNothingSelected(padre: AdapterView<*>?) {}
        }

        val interruptorSonidos = Switch(this).apply {
            text = "Sonidos"
            isChecked = ajustes.getBoolean("sonidos", true)
            setOnCheckedChangeListener { _, activado ->
                ajustes.edit().putBoolean("sonidos", activado).apply()
            }
        }

        val interruptorVibracion = Switch(this).apply {
            text = "Vibración"
            isChecked = ajustes.getBoolean("vibracion", true)
            setOnCheckedChangeListener { _, activado ->
                ajustes.edit().putBoolean("vibracion", activado).apply()
            }
        }

        val boton = Button(this).apply {
            text = "Abrir ajustes de accesibilidad"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        capa.addView(titulo)
        capa.addView(etiquetaMotor)
        capa.addView(selectorMotor)
        capa.addView(etiquetaVelocidad)
        capa.addView(selectorVelocidad)
        capa.addView(interruptorSonidos)
        capa.addView(interruptorVibracion)
        capa.addView(boton)
        setContentView(ScrollView(this).apply { addView(capa) })

        motorTemporal = TextToSpeech(this) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                val motores = motorTemporal?.engines ?: emptyList()
                val paquetes: List<String?> = listOf<String?>(null) + motores.map { it.name }
                val nombres: List<String> =
                    listOf("Predeterminado del teléfono") + motores.map { it.label }
                runOnUiThread {
                    val adaptador = ArrayAdapter(
                        this,
                        android.R.layout.simple_spinner_item,
                        nombres
                    )
                    adaptador.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    selectorMotor.adapter = adaptador
                    val indice = paquetes.indexOf(ajustes.getString("motor", null))
                    selectorMotor.setSelection(if (indice == -1) 0 else indice)
                    selectorMotor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(padre: AdapterView<*>?, vista: View?, posicion: Int, id: Long) {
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

                        override fun onNothingSelected(padre: AdapterView<*>?) {}
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        motorTemporal?.shutdown()
        super.onDestroy()
    }
}
