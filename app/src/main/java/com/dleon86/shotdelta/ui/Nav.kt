package com.dleon86.shotdelta.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dleon86.shotdelta.ui.home.HomeScreen
import com.dleon86.shotdelta.ui.settings.SettingsScreen
import com.dleon86.shotdelta.ui.setup.AmmoScreen
import com.dleon86.shotdelta.ui.setup.GunEditScreen
import com.dleon86.shotdelta.ui.setup.GunsScreen
import com.dleon86.shotdelta.ui.setup.ShootersScreen

/** Every screen and how they connect. Arguments are passed as route segments. */
@Composable
fun ShotDeltaNav() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }

    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onNewSession = { nav.navigate("newSession") },
                onOpenSession = { nav.navigate("session/$it") },
                onGuns = { nav.navigate("guns") },
                onAmmo = { nav.navigate("ammo") },
                onShooters = { nav.navigate("shooters") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("guns") { GunsScreen(onBack = back, onEdit = { nav.navigate("gun/$it") }) }
        composable("gun/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
            GunEditScreen(gunId = it.arguments!!.getLong("id"), onDone = back)
        }
        composable("ammo") { AmmoScreen(onBack = back) }
        composable("shooters") { ShootersScreen(onBack = back) }
        composable("settings") { SettingsScreen(onBack = back) }
    }
}
