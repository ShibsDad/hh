package com.stockfish.overlay

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var spinnerColor: Spinner
    private lateinit var spinnerDepth: Spinner

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            savePrefs()
            val serviceIntent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_START
                putExtra(OverlayService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(OverlayService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            tvStatus.text = "Status: Aktiv! Åbn Chess.com eller Lichess appen."
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "Skærmoptagelse afvist", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        spinnerColor = findViewById(R.id.spinnerColor)
        spinnerDepth = findViewById(R.id.spinnerDepth)

        val colors = listOf("Hvid (nederst)", "Sort (nederst)", "Begge sider")
        spinnerColor.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, colors)

        val depths = listOf("Dybde 10 (Hurtig)", "Dybde 13 (Standard)", "Dybde 16 (Dyb)")
        spinnerDepth.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, depths)
        spinnerDepth.setSelection(1)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay-tilladelse er allerede aktiv", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnCalibrate).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Giv først tilladelse til overlay (trin 1)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_CALIBRATE
            }
            startService(intent)
            moveTaskToBack(true)
        }

        findViewById<Button>(R.id.btnStartOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Giv først tilladelse til overlay (trin 1)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
        }

        findViewById<Button>(R.id.btnStopOverlay).setOnClickListener {
            val intent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_STOP
            }
            startService(intent)
            tvStatus.text = "Status: Stoppet"
        }
    }

    private fun savePrefs() {
        val prefs = getSharedPreferences("sf_overlay", Context.MODE_PRIVATE)
        val colorCode = when (spinnerColor.selectedItemPosition) {
            0 -> "w"
            1 -> "b"
            else -> "both"
        }
        val depth = when (spinnerDepth.selectedItemPosition) {
            0 -> 10
            1 -> 13
            else -> 16
        }
        prefs.edit()
            .putString("color_mode", colorCode)
            .putInt("depth", depth)
            .apply()
    }
}
