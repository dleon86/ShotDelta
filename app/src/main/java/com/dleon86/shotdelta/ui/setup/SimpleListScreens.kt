package com.dleon86.shotdelta.ui.setup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.Ammo
import com.dleon86.shotdelta.data.Shooter
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer
import kotlinx.coroutines.launch

@Composable
fun AmmoScreen(onBack: () -> Unit) {
    val repo = appContainer().repository
    val scope = rememberCoroutineScope()
    val ammo by repo.observeAmmo().collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Ammo?>(null) }

    ScreenScaffold(
        title = "Ammo",
        onBack = onBack,
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = Ammo(name = "") }) { Icon(Icons.Default.Add, contentDescription = "Add ammo") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            items(ammo, key = { it.id }) { a ->
                ListItem(
                    headlineContent = { Text(a.name) },
                    supportingContent = {
                        Text(listOfNotNull(a.brand.ifBlank { null }, "${a.caliberMm} mm", a.weightGrains?.let { "$it gr" }).joinToString(" · "))
                    },
                    modifier = Modifier.clickable { editing = a },
                )
            }
        }
    }

    editing?.let { start ->
        var name by remember(start) { mutableStateOf(start.name) }
        var brand by remember(start) { mutableStateOf(start.brand) }
        var caliber by remember(start) { mutableStateOf(start.caliberMm.toString()) }
        var weight by remember(start) { mutableStateOf(start.weightGrains?.toString() ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (start.id == 0L) "Add ammo" else "Edit ammo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") })
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand") })
                    OutlinedTextField(caliber, { caliber = it }, label = { Text("Caliber (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(weight, { weight = it }, label = { Text("Weight (grains, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repo.saveAmmo(start.copy(name = name.ifBlank { "Pellets" }, brand = brand,
                            caliberMm = caliber.toDoubleOrNull() ?: start.caliberMm, weightGrains = weight.toDoubleOrNull()))
                        editing = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ShootersScreen(onBack: () -> Unit) {
    val repo = appContainer().repository
    val scope = rememberCoroutineScope()
    val shooters by repo.observeShooters().collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Shooter?>(null) }

    ScreenScaffold(
        title = "Shooters",
        onBack = onBack,
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = Shooter(name = "") }) { Icon(Icons.Default.Add, contentDescription = "Add shooter") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            items(shooters, key = { it.id }) { s ->
                ListItem(headlineContent = { Text(s.name) }, modifier = Modifier.clickable { editing = s })
            }
        }
    }

    editing?.let { start ->
        var name by remember(start) { mutableStateOf(start.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (start.id == 0L) "Add shooter" else "Edit shooter") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repo.saveShooter(start.copy(name = name.ifBlank { "Shooter" })); editing = null }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
