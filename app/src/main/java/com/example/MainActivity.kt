package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.StudioDestination
import com.example.ui.StudioHubScreen
import com.example.ui.StudioViewModel
import com.example.ui.StudioWorkspaceScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PulseCanvasTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PulseCanvasTheme {
                PulseCanvasApp()
            }
        }
    }
}

@Composable
fun PulseCanvasApp(
    studioViewModel: StudioViewModel = viewModel()
) {
    val destination by studioViewModel.destination.collectAsStateWithLifecycle()
    val savedProjects by studioViewModel.savedProjects.collectAsStateWithLifecycle()
    val project by studioViewModel.project.collectAsStateWithLifecycle()
    val statusMessage by studioViewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            studioViewModel.clearStatusMessage()
        }
    }

    val importPackageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) studioViewModel.importProjectPackage(uri)
    }

    val exportPackageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) studioViewModel.exportProjectPackage(uri)
    }

    val launchPackageExport = {
        val cleanName = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "project" }
        exportPackageLauncher.launch("${cleanName}.pulsecanvas")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (destination) {
                StudioDestination.HUB -> {
                    StudioHubScreen(
                        projects = savedProjects,
                        onStartPreset = { preset, target ->
                            studioViewModel.createNewFromPreset(preset, target)
                        },
                        onOpenProject = studioViewModel::openSavedProject,
                        onRenameProject = studioViewModel::renameSavedProject,
                        onDuplicateProject = studioViewModel::duplicateSavedProject,
                        onDeleteProject = studioViewModel::deleteSavedProject,
                        onImportPackageClick = {
                            importPackageLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    )
                }
                StudioDestination.WORKSPACE -> {
                    StudioWorkspaceScreen(
                        viewModel = studioViewModel,
                        onExportPackageClick = launchPackageExport,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
