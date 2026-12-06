package com.example.nfcmessage

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private var nfc: NfcAdapter? = null
    private lateinit var input: EditText
    private lateinit var speakBox: CheckBox
    private lateinit var checkView: CheckView
    private lateinit var output: TextView
    private lateinit var swatch: View
    private lateinit var sliderR: SeekBar
    private lateinit var sliderG: SeekBar
    private lateinit var sliderB: SeekBar
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var currentColor = Color.parseColor("#2E7D32")

    private val prefs by lazy { getSharedPreferences("nfc_msg", Context.MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfc = NfcAdapter.getDefaultAdapter(this)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(16))
        }

        input = EditText(this).apply {
            hint = "Текст для NFC-метки (например: Дверь открыта)"
            setText(prefs.getString("text", "Дверь открыта"))
        }

        speakBox = CheckBox(this).apply {
            text = "Озвучивать вслух"
            isChecked = prefs.getBoolean("speak", true)
        }

        root.addView(input)
        root.addView(speakBox)
        root.addView(TextView(this).apply {
            text = "Цвет"
            textSize = 16f
            setPadding(0, dp(12), 0, dp(4))
        })

        // --- быстрые цвета ---
        val presets = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf("#2E7D32", "#1976D2", "#F9A825", "#E53935", "#8E24AA", "#00897B", "#FB8C00")
            .forEach { hex ->
                val c = Color.parseColor(hex)
                presets.addView(View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(c)
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                        setMargins(0, 0, dp(10), 0)
                    }
                    setOnClickListener { applyColor(c, updateSliders = true) }
                })
            }
        root.addView(presets)

        // --- любой цвет: RGB-ползунки ---
        swatch = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(28)
            ).apply { setMargins(0, dp(12), 0, dp(4)) }
        }
        root.addView(swatch)

        sliderR = makeSlider(Color.RED).also { root.addView(it) }
        sliderG = makeSlider(Color.GREEN).also { root.addView(it) }
        sliderB = makeSlider(Color.BLUE).also { root.addView(it) }

        val buttons = LinearLayout(this).apply { setPadding(0, dp(8), 0, 0) }
        buttons.addView(Button(this).apply {
            text = "Сохранить"
            setOnClickListener {
                prefs.edit()
                    .putString("text", input.text.toString())
                    .putBoolean("speak", speakBox.isChecked)
                    .putInt("color", currentColor)
                    .apply()
                output.text = "Сохранено"
            }
        })
        buttons.addView(Button(this).apply {
            text = "Проверить"
            setOnClickListener { showResult() }
        })
        root.addView(buttons)

        checkView = CheckView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)
            )
        }
        root.addView(checkView)

        output = TextView(this).apply {
            textSize = 32f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(24))
            text = when {
                nfc == null -> "NFC не поддерживается на этом устройстве"
                nfc?.isEnabled == false -> "Включите NFC в настройках"
                else -> "Поднесите любую NFC-метку"
            }
        }
        root.addView(output)

        setContentView(ScrollView(this).apply { addView(root) })

        applyColor(prefs.getInt("color", currentColor), updateSliders = true)

        // Приложение могло быть запущено самой меткой
        if (savedInstanceState == null) handleIntent(intent)
    }

    private fun makeSlider(tint: Int) = SeekBar(this).apply {
        max = 255
        progressTintList = ColorStateList.valueOf(tint)
        thumbTintList = ColorStateList.valueOf(tint)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    applyColor(
                        Color.rgb(sliderR.progress, sliderG.progress, sliderB.progress),
                        updateSliders = false
                    )
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun applyColor(c: Int, updateSliders: Boolean) {
        currentColor = c
        checkView.color = c
        output.setTextColor(c)
        (swatch.background as? GradientDrawable ?: GradientDrawable().also {
            it.cornerRadius = dp(14).toFloat()
            swatch.background = it
        }).setColor(c)
        if (updateSliders) {
            sliderR.progress = Color.red(c)
            sliderG.progress = Color.green(c)
            sliderB.progress = Color.blue(c)
        }
        prefs.edit().putInt("color", c).apply()
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfc ?: return
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getActivity(
            this, 0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags
        )
        // null, null = ловим ЛЮБЫЕ метки, пока приложение открыто
        adapter.enableForegroundDispatch(this, pending, null, null)
    }

    override fun onPause() {
        super.onPause()
        nfc?.disableForegroundDispatch(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            NfcAdapter.ACTION_TAG_DISCOVERED,
            NfcAdapter.ACTION_TECH_DISCOVERED,
            NfcAdapter.ACTION_NDEF_DISCOVERED -> showResult()
        }
    }

    /** Сначала «проверяем…» с тремя точками, потом галочка, текст, вибрация и озвучка. */
    private fun showResult() {
        val message = prefs.getString("text", null) ?: input.text.toString()

        output.animate().cancel()
        output.text = "Проверяем…"
        output.setTextColor(Color.GRAY)
        output.alpha = 1f
        output.translationY = 0f

        checkView.color = currentColor
        checkView.onDotsFinished = {
            output.text = message
            output.setTextColor(currentColor)
            output.alpha = 0f
            output.translationY = dp(16).toFloat()
            output.animate().alpha(1f).translationY(0f)
                .setStartDelay(500).setDuration(400).start()

            vibrate()
            if (prefs.getBoolean("speak", true) && ttsReady && message.isNotBlank()) {
                tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "nfc_msg")
            }
        }
        checkView.play()
    }

    private fun vibrate() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(200)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("ru")
            ttsReady = true
        }
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }
}

// КОНЕЦ
