package com.energiegemeinschaft.viewer.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App(vm) } }
        if (savedInstanceState == null) handleLink(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** Login link opened from the mail or shared to the app. */
    private fun handleLink(intent: android.content.Intent?) {
        // Reopened from "recent apps": Android hands over the old link again; it was already used.
        if (intent == null || intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val text = intent.dataString ?: intent.getStringExtra(android.content.Intent.EXTRA_TEXT) ?: return
        if (intent.action == android.content.Intent.ACTION_SEND) vm.loginWithSharedLink(text) else vm.loginWithLink(text)
    }
}

private enum class Tab(val label: String, val icon: String) {
    ENERGY("Energie", "⚡"), INSIGHTS("Auswertung", "◔"), MONEY("Geld", "€"), SETTINGS("Einstellungen", "⚙")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var exportKind by remember { mutableStateOf(ExportKind.ANALYSIS) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { vm.writeCsv(exportKind, it) }
    }
    fun export(kind: ExportKind) {
        exportKind = kind
        exporter.launch(vm.csvFileName(kind))
    }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.toast(null) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(if (state.configured) Tab.entries[tab].label else "Einrichten") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (state.configured) NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(t.icon) }, label = { Text(t.label) })
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            state.update?.let { UpdateBanner(it, onInstall = vm::installUpdate, onLater = vm::dismissUpdate) }
            Box(Modifier.weight(1f)) {
                if (!state.configured) {
                    SetupScreen(state.setup, vm)
                } else when (Tab.entries[tab]) {
                    Tab.ENERGY -> EnergyScreen(state, vm) { export(ExportKind.ANALYSIS) }
                    Tab.INSIGHTS -> InsightsScreen(state, vm)
                    Tab.MONEY ->MoneyScreen(state, vm) { export(ExportKind.TRANSACTIONS) }
                    Tab.SETTINGS -> SettingsScreen(state, vm)
                }
            }
        }
    }
}
