package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import com.arisoft.companion.AriSoftViewModel
import com.arisoft.companion.ui.MainScreen
import com.arisoft.companion.ui.theme.AriSoftTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AriSoftViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { _ -> }

            LaunchedEffect(Unit) {
                val candidates = mutableListOf(
                    Manifest.permission.RECORD_AUDIO
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    candidates.add(Manifest.permission.BLUETOOTH_SCAN)
                    candidates.add(Manifest.permission.BLUETOOTH_ADVERTISE)
                    candidates.add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    candidates.add(Manifest.permission.POST_NOTIFICATIONS)
                    candidates.add(Manifest.permission.NEARBY_WIFI_DEVICES)
                }
                val missing = candidates.filter {
                    ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) {
                    permissionLauncher.launch(missing.toTypedArray())
                }
            }

            AriSoftTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }
}
