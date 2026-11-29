package com.bolbuddy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bolbuddy.di.AppContainer
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeViewModel
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeViewModel
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupViewModel
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Entry activity hosting the BolBuddy Compose navigation graph.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as BolBuddyApplication).container
        setContent {
            BolBuddyTheme {
                BolBuddyApp(container = container)
            }
        }
    }
}

private object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val LICENSES = "licenses"
    const val PRACTICE = "practice/{tableNumber}/{modelDir}"
    fun practice(tableNumber: Int, modelDir: String): String {
        val encoded = URLEncoder.encode(modelDir, Charsets.UTF_8.name())
        return "practice/$tableNumber/$encoded"
    }
}

@Composable
fun BolBuddyApp(container: AppContainer) {
    val navController = rememberNavController()
    val setupViewModel: ModelSetupViewModel = viewModel(
        factory = ModelSetupViewModel.Factory(container.modelRepository),
    )
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(container.dataRepository, container.preferences),
    )
    val setupState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()

    // Preload Parakeet 110M + Silero VAD weights in background once installed so table practice starts fast.
    LaunchedEffect(setupState.modelDirPath) {
        setupState.modelDirPath?.let { container.preloadAsrModel(it) }
    }

    NavHost(navController = navController, startDestination = Routes.SETUP) {
        composable(Routes.SETUP) {
            ModelSetupScreen(
                uiState = setupState,
                onStartDownload = setupViewModel::startDownload,
                onCancelDownload = setupViewModel::cancelDownload,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                onModelReady = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.SETUP) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.HOME) {
            HomeScreen(
                uiState = homeState,
                onSelectTable = { tableNumber ->
                    val modelDir = setupState.modelDirPath
                    if (modelDir != null) {
                        navController.navigate(Routes.practice(tableNumber, modelDir))
                    } else {
                        navController.navigate(Routes.SETUP)
                    }
                },
                onRenameProfile = homeViewModel::renameKidProfile,
                onToggleWaitOnMistake = homeViewModel::setWaitOnMistake,
                onToggleHaptics = homeViewModel::setHapticsEnabled,
                onToggleDebugTranscript = homeViewModel::setDebugTranscriptEnabled,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
            )
        }

        composable(
            route = Routes.PRACTICE,
            arguments = listOf(
                navArgument("tableNumber") { type = NavType.IntType },
                navArgument("modelDir") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val tableNumber = backStackEntry.arguments?.getInt("tableNumber") ?: 2
            val encodedDir = backStackEntry.arguments?.getString("modelDir").orEmpty()
            val modelDir = URLDecoder.decode(encodedDir, Charsets.UTF_8.name())

            val practiceViewModel: TablePracticeViewModel = viewModel(
                key = "table_$tableNumber",
                factory = TablePracticeViewModel.Factory(
                    tableNumber = tableNumber,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = homeState.profile?.id ?: 1L,
                    modelDirPath = modelDir,
                    asrEngine = container.createAsrEngine(),
                    dataRepository = container.dataRepository,
                ),
            )
            val practiceState by practiceViewModel.uiState.collectAsStateWithLifecycle()

            TablePracticeRouteScreen(
                uiState = practiceState,
                hapticsEnabled = homeState.preferences.hapticsEnabled,
                showDebugTranscript = homeState.preferences.debugTranscriptEnabled,
                onStartListening = practiceViewModel::startListening,
                onStopListening = practiceViewModel::stopListening,
                onFinish = practiceViewModel::finishSession,
                onPracticeAgain = practiceViewModel::resetAndRestart,
                onBackHome = { navController.popBackStack() },
            )
        }

        composable(Routes.LICENSES) {
            LicensesScreen(onBack = { navController.popBackStack() })
        }
    }
}
