package com.dleon86.shotdelta.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dleon86.shotdelta.ui.capture.CaptureScreen
import com.dleon86.shotdelta.ui.home.HomeScreen
import com.dleon86.shotdelta.ui.review.ReviewScreen
import com.dleon86.shotdelta.ui.session.ActiveSessionScreen
import com.dleon86.shotdelta.ui.session.NewSessionScreen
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
        composable("newSession") {
            NewSessionScreen(onBack = back, onStarted = { id ->
                nav.navigate("session/$id") { popUpTo("home") }
                nav.navigate("capture/$id")
            })
        }
        composable("session/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
            val id = it.arguments!!.getLong("id")
            ActiveSessionScreen(
                sessionId = id,
                onBack = back,
                onTakePhoto = { nav.navigate("capture/$id") },
                onRetakeBaseline = { nav.navigate("capture/$id?retake=true") },
                onReview = { photoId -> nav.navigate("review/$photoId") },
            )
        }
        composable(
            "capture/{sessionId}?retake={retake}",
            listOf(
                navArgument("sessionId") { type = NavType.LongType },
                navArgument("retake") { type = NavType.BoolType; defaultValue = false },
            ),
        ) {
            CaptureScreen(
                sessionId = it.arguments!!.getLong("sessionId"),
                retakeBaseline = it.arguments!!.getBoolean("retake"),
                onBaselineDone = back,
                onReview = { photoId -> nav.navigate("review/$photoId") { popUpTo("capture/{sessionId}?retake={retake}") { inclusive = true } } },
            )
        }
        composable("review/{photoId}", listOf(navArgument("photoId") { type = NavType.LongType })) {
            ReviewScreen(
                photoId = it.arguments!!.getLong("photoId"),
                onDone = back,
                // Swap this review for the neighbor's, so Back still returns straight to the session.
                onOpen = { other -> nav.navigate("review/$other") { popUpTo("review/{photoId}") { inclusive = true } } },
            )
        }
        composable("ammo") { AmmoScreen(onBack = back) }
        composable("shooters") { ShootersScreen(onBack = back) }
        composable("settings") { SettingsScreen(onBack = back) }
    }
}
