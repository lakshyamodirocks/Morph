package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.core.BlankAiHostKernel
import com.example.ui.BlankHostScreen
import com.example.ui.HostViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var kernel: BlankAiHostKernel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        kernel = BlankAiHostKernel(applicationContext)

        setContent {
            MyApplicationTheme {
                val viewModel = remember { HostViewModel(kernel) }
                Surface(modifier = Modifier.fillMaxSize()) {
                    BlankHostScreen(viewModel = viewModel)
                }
            }
        }
    }
}
