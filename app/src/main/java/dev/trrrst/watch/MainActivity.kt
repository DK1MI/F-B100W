package dev.trrrst.watch

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trrrst.watch.data.StepCsv
import dev.trrrst.watch.ui.*
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: WatchViewModel = viewModel()
            TrrrstTheme(accentIndex = vm.accentIndex) {
                var permitted by remember { mutableStateOf(hasPermissions()) }
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { permitted = it.values.all { v -> v } }
                LaunchedEffect(Unit) {
                    if (!permitted) {
                        val perms = mutableListOf<String>()
                        if (Build.VERSION.SDK_INT >= 31) {
                            perms += Manifest.permission.BLUETOOTH_SCAN
                            perms += Manifest.permission.BLUETOOTH_CONNECT
                        } else {
                            perms += Manifest.permission.ACCESS_FINE_LOCATION
                        }
                        launcher.launch(perms.toTypedArray())
                    }
                }
                if (permitted) AppScaffold(vm)
                else Box(Modifier.fillMaxSize()) {
                    Text(
                        "TRRRST Watch needs Bluetooth permission",
                        modifier = Modifier.fillMaxSize().wrapContentSize()
                    )
                }
            }
        }
    }

    private fun hasPermissions(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= 31)
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return perms.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }
}

private enum class Tab(val label: String) { WATCH("Watch"), ALARMS("Alarms"), WORLD("World"), SETTINGS("Settings") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(vm: WatchViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.WATCH) }
    // Registered here, not in Settings: turning the phone while the file picker is open
    // recreates the screen, and the picked file only reaches a launcher that is there
    // right away. In Settings it got lost, leaving an empty export (found 2026-12-13).
    val exportSteps = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportSteps(uri)
    }
    val importSteps = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSteps(uri)
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        // The Watch tab shows these in its card. A newer result replaces the one showing.
        vm.results.collectLatest {
            if (tab != Tab.WATCH) snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                CenterAlignedTopAppBar(title = {
                    Text("TRRRST WATCH", style = MaterialTheme.typography.titleMedium)
                })
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it, onClick = { tab = it },
                        icon = {}, label = { Text(it.label) })
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.WATCH -> WatchHome(vm)
                Tab.ALARMS -> AlarmsScreen(vm)
                Tab.WORLD -> WorldScreen(vm)
                Tab.SETTINGS -> SettingsScreen(
                    vm,
                    onExport = { exportSteps.launch(StepCsv.fileName(LocalDate.now())) },
                    // Any type: file apps label CSV files in different ways.
                    onImport = { importSteps.launch(arrayOf("*/*")) },
                )
            }
        }
    }
    vm.pendingWatch?.let { NotYourWatchDialog(vm, it) }
}

/** A different F-B100W connected (PLAN Phase 2). Nothing has been written to it yet. */
@Composable
private fun NotYourWatchDialog(vm: WatchViewModel, other: SavedWatch) {
    AlertDialog(
        onDismissRequest = { vm.rejectWatch() },   // back button = Cancel
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("This isn't your saved watch") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The app is connected to a different F-B100W. If you reset your watch, " +
                        "its Bluetooth address changes, so this may still be yours."
                )
                Text("If you use it, the app will set its time and download its steps.")
                Text(
                    "Saved watch: ${vm.savedWatch?.address ?: "none"}\nThis watch: ${other.address}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { vm.useThisWatch() }) { Text("Use this watch") } },
        dismissButton = { TextButton(onClick = { vm.rejectWatch() }) { Text("Cancel") } },
    )
}
