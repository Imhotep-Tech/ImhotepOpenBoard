package com.imhoteptech.openboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.imhoteptech.openboard.ui.OpenBoardRoot
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.theme.ImhotepOpenBoardTheme

class MainActivity : ComponentActivity() {
    private val viewModel: OpenBoardViewModel by viewModels {
        OpenBoardViewModel.Factory((application as OpenBoardApp).container)
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val windowSizeClass = calculateWindowSizeClass(this)

            ImhotepOpenBoardTheme(themeMode = uiState.themeMode) {
                OpenBoardRoot(
                    viewModel = viewModel,
                    uiState = uiState,
                    windowSizeClass = windowSizeClass,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }
}
