package io.github.jlojkasek.wattarbeiter

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {
    private lateinit var preferences: IntervalPreferences
    private lateinit var form: LinearLayout
    private lateinit var trainerPicker: TrainerPicker
    private lateinit var trainerButton: Button

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withUiLocale(systemUiLocale()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = IntervalPreferences(this)
        trainerPicker = TrainerPicker(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            addView(ImageButton(this@SettingsActivity).apply {
                setImageResource(R.drawable.ic_arrow_back)
                contentDescription = getString(R.string.back)
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            addView(text(getString(R.string.app_name), 26f))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(ScrollView(this@SettingsActivity).apply {
                isFillViewport = true
                addView(content)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        content.addView(text(getString(R.string.settings_full_page), 15f))
        content.addView(Switch(this).apply {
            text = getString(R.string.mark_laps)
            isChecked = preferences.markLaps
            minHeight = dp(52)
            setOnCheckedChangeListener { _, enabled -> preferences.markLaps = enabled }
        })
        addCountdownSettings(content)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val betaControls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            trainerButton = Button(this).apply {
                text = trainerButtonLabel()
                setOnClickListener { selectTrainer() }
            }
            betaControls.addView(text(getString(R.string.trainer_beta_hint), 14f))
            betaControls.addView(trainerButton)
            content.addView(Switch(this).apply {
                text = getString(R.string.trainer_beta)
                minHeight = dp(52)
                isChecked = preferences.trainerBeta
                setOnCheckedChangeListener { _, enabled ->
                    preferences.trainerBeta = enabled
                    betaControls.visibility = if (enabled) View.VISIBLE else View.GONE
                }
            })
            betaControls.visibility = if (preferences.trainerBeta) View.VISIBLE else View.GONE
            content.addView(betaControls)
        }
        content.addView(text(getString(R.string.interval_preset), 18f))
        val presetPicker = Spinner(this).apply {
            minimumHeight = dp(48)
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item,
                Preset.entries.map { it.selectionLabel(this@SettingsActivity) })
        }
        content.addView(presetPicker)
        form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(form)
        showPreset(Preset.entries.first())
        presetPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                showPreset(Preset.entries[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun addCountdownSettings(content: LinearLayout) {
        val durations = IntervalPreferences.COUNTDOWN_DURATIONS
        val durationPicker = Spinner(this).apply {
            id = View.generateViewId()
            minimumHeight = dp(48)
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, durations.toList())
            setSelection(preferences.countdownDuration - durations.first)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    preferences.countdownDuration = durations.first + position
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
        val durationControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (preferences.countdownEnabled) View.VISIBLE else View.GONE
            addView(text(getString(R.string.countdown_duration), 14f).apply { labelFor = durationPicker.id })
            addView(durationPicker)
        }
        content.addView(Switch(this).apply {
            text = getString(R.string.work_countdown)
            minHeight = dp(52)
            isChecked = preferences.countdownEnabled
            setOnCheckedChangeListener { _, enabled ->
                preferences.countdownEnabled = enabled
                durationControls.visibility = if (enabled) View.VISIBLE else View.GONE
            }
        })
        content.addView(durationControls)
    }

    private fun trainerButtonLabel(): String =
        preferences.trainerName?.let { getString(R.string.change_trainer, it) } ?: getString(R.string.select_trainer)

    private fun selectTrainer() {
        if (!preferences.trainerBeta) return
        if (hasTrainerBluetoothPermissions()) {
            trainerPicker.show { address, name ->
                preferences.selectTrainer(address, name)
                trainerButton.text = trainerButtonLabel()
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT), 31)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 31 && hasTrainerBluetoothPermissions()) selectTrainer()
    }

    override fun onStop() {
        trainerPicker.close()
        super.onStop()
    }

    private fun showPreset(preset: Preset) {
        form.removeAllViews()
        val settings = preferences.get(preset)
        val guidance = when (preset) {
            Preset.FOUR -> getString(R.string.guide_vo2max)
            Preset.EIGHT -> getString(R.string.guide_aerobic)
            Preset.MICRO -> getString(R.string.guide_micro)
            Preset.SPRINT -> getString(R.string.guide_sprint)
            Preset.TEMPO, Preset.SWEET_SPOT -> getString(R.string.guide_practice)
            else -> getString(R.string.guide_ftp)
        }
        form.addView(text(guidance, 14f))
        val work = number(getString(R.string.work_seconds), settings.workSeconds)
        val lower = if (preset != Preset.SPRINT) number(getString(R.string.lower_ftp), settings.lowerFtp) else null
        val upper = if (preset != Preset.SPRINT) number(getString(R.string.upper_ftp), settings.upperFtp) else null
        val recovery = number(getString(R.string.recovery_seconds), settings.recoverySeconds)
        val recoveryFtp = number(getString(R.string.recovery_ftp), settings.recoveryFtp)
        val microSeconds = if (preset == Preset.MICRO) number(getString(R.string.short_recovery_seconds), settings.microRecoverySeconds) else null
        val microPercent = if (preset == Preset.MICRO) number(
            getString(R.string.short_recovery_limit), settings.microRecoveryPercentOfWork,
        ) else null
        val status = text("", 14f)
        form.addView(Button(this).apply {
            text = getString(R.string.save)
            setOnClickListener {
                val workValue = work.requireIn(5..3600)
                val lowerValue = lower?.requireIn(1..300) ?: if (lower == null) 0 else null
                val upperValue = upper?.requireIn(1..300) ?: if (upper == null) 0 else null
                val recoveryValue = recovery.requireIn(5..1800)
                val recoveryFtpValue = recoveryFtp.requireIn(1..100)
                val microSecondsValue = microSeconds?.requireIn(5..180) ?: if (microSeconds == null) 15 else null
                val microPercentValue = microPercent?.requireIn(1..100) ?: if (microPercent == null) 50 else null
                if (workValue == null || lowerValue == null || upperValue == null || recoveryValue == null ||
                    recoveryFtpValue == null || microSecondsValue == null || microPercentValue == null
                ) {
                    status.text = getString(R.string.check_values)
                    return@setOnClickListener
                }
                if (lowerValue > upperValue) {
                    upper?.error = getString(R.string.min_upper_target)
                    return@setOnClickListener
                }
                preferences.save(preset, IntervalSettings(
                    workValue, lowerValue, upperValue, recoveryValue, recoveryFtpValue, microSecondsValue, microPercentValue,
                ))
                status.text = getString(R.string.preset_saved)
            }
        })
        form.addView(Button(this).apply {
            text = getString(R.string.reset_preset)
            setOnClickListener {
                preferences.save(preset, IntervalSettings.defaults(preset))
                showPreset(preset)
            }
        })
        form.addView(status)
    }

    private fun number(label: String, value: Int): EditText {
        val input = EditText(this).apply {
            id = View.generateViewId()
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(value.toString())
            setSingleLine()
        }
        form.addView(text(label, 14f).apply { labelFor = input.id })
        form.addView(input)
        return input
    }

    private fun EditText.requireIn(range: IntRange): Int? {
        val value = text.toString().toIntOrNull()?.takeIf { it in range }
        error = if (value == null) getString(R.string.enter_range, range.first, range.last) else null
        return value
    }

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setPadding(0, dp(6), 0, dp(4))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
