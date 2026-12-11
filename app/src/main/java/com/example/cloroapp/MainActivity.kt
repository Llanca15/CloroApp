package com.example.cloroapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.cloroapp.ui.CloroApp
import com.example.cloroapp.ui.theme.CloroAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CloroAppTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CloroApp()
                }
            }
        }
    }
}

// Estos se tienene que usar en el terminal para poder conectarse al celular

// adb reverse tcp:8081 tcp:8081
// adb reverse tcp:8082 tcp:8082

// & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8081 tcp:8081
// & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8082 tcp:8082

// Para conectarse al emulador de Android Studio Son los mismos pero si no funcionan hay que agregarles -e

// adb -e reverse tcp:8081 tcp:8081
// adb -e reverse tcp:8082 tcp:8082

// & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -e reverse tcp:8081 tcp:8081
// & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -e reverse tcp:8082 tcp:8082
