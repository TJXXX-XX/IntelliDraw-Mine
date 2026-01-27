package com.futurecoders.intellidrawsolver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.futurecoders.intellidrawsolver.navigation.AppNavHost
import com.futurecoders.intellidrawsolver.ui.theme.IntelliDrawSolverTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IntelliDrawSolverTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // The AppNavHost is now the heart of our activity,
                    // controlling all screen transitions.
                    AppNavHost()
                }
            }
        }
    }
}
