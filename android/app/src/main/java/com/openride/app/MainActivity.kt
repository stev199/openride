package com.openride.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.unit.sp
import com.openride.app.ui.screens.AccountScreen
import com.openride.app.ui.screens.ActivityScreen
import com.openride.app.ui.screens.ChooseRideScreen
import com.openride.app.ui.screens.DriverScreen
import com.openride.app.ui.screens.LoginScreen
import com.openride.app.ui.screens.MainScreen
import com.openride.app.ui.screens.OfflineMapsScreen
import com.openride.app.ui.screens.OfflineNetworkScreen
import com.openride.app.ui.screens.RideProgressScreen
import com.openride.app.ui.screens.SearchScreen
import com.openride.app.ui.screens.WalletScreen
import com.openride.app.ui.theme.OpenRideTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        android.util.Log.d("OpenRide", "MainActivity.onCreate start")
        super.onCreate(savedInstanceState)
        android.util.Log.d("OpenRide", "MainActivity.onCreate after super")
        // Diagnostic canary modes (launch extras, for emulator render debugging):
        //   --ez openride.simple  true -> bare Text (no theme/VM/NavHost)  [KNOWN GOOD]
        //   --ez openride.theme   true -> theme + Manrope fonts, plain Text
        //   --ez openride.vm      true -> theme + AppViewModel read, plain Text
        //   --ez openride.nav     true -> theme + NavHost, one Text destination
        //   --ez openride.screens true -> theme + NavHost + real screens (no VM)
        val extra = intent?.extras
        val canary = extra?.getBoolean("openride.simple", false) == true
        val modeTheme = extra?.getBoolean("openride.theme", false) == true
        val modeVm = extra?.getBoolean("openride.vm", false) == true
        val modeNav = extra?.getBoolean("openride.nav", false) == true
        val modeScreens = extra?.getBoolean("openride.screens", false) == true
        setContent {
            when {
                canary -> {
                    android.util.Log.d("OpenRide", "CANARY composing bare Text")
                    androidx.compose.material3.Text(
                        "CANARY OK",
                        color = androidx.compose.ui.graphics.Color.Black,
                        fontSize = 30.sp,
                    )
                }
                modeTheme -> {
                    android.util.Log.d("OpenRide", "DIAG composing: theme+fonts only")
                    OpenRideTheme {
                        androidx.compose.material3.Text("THEME OK", fontFamily = com.openride.app.ui.theme.Manrope, style = com.openride.app.ui.theme.MonoType.title)
                    }
                }
                modeVm -> {
                    android.util.Log.d("OpenRide", "DIAG composing: theme + AppViewModel")
                    OpenRideTheme {
                        val vm: AppViewModel = viewModel()
                        androidx.compose.material3.Text("VM OK name=${vm.user?.name ?: "none"}", fontFamily = com.openride.app.ui.theme.Manrope, style = com.openride.app.ui.theme.MonoType.bodyStrong)
                    }
                }
                modeNav -> {
                    android.util.Log.d("OpenRide", "DIAG composing: theme + NavHost single destination")
                    OpenRideTheme {
                        val nav = androidx.navigation.compose.rememberNavController()
                        NavHost(navController = nav, startDestination = Routes.LOGIN) {
                            composable(Routes.LOGIN) {
                                androidx.compose.material3.Text("NAV OK", fontFamily = com.openride.app.ui.theme.Manrope, style = com.openride.app.ui.theme.MonoType.title)
                            }
                        }
                    }
                }
                modeScreens -> {
                    android.util.Log.d("OpenRide", "DIAG composing: theme + NavHost + real screens (no VM)")
                    OpenRideTheme {
                        val nav = androidx.navigation.compose.rememberNavController()
                        NavHost(navController = nav, startDestination = Routes.LOGIN) {
                            composable(Routes.LOGIN) {
                                LoginScreen(vm = viewModel(), onLoggedIn = { })
                            }
                        }
                    }
                }
                else -> {
                    android.util.Log.d("OpenRide", "MainActivity.setContent composing OpenRideApp")
                    val noEffects = extra?.getBoolean("openride.noeffects", false) == true
                    val noSnackbar = extra?.getBoolean("openride.nosnackbar", false) == true
                    val staticStart = extra?.getBoolean("openride.staticstart", false) == true
                    OpenRideTheme {
                        OpenRideApp(
                            withEffects = !noEffects,
                            withSnackbar = !noSnackbar,
                            dynamicStart = !staticStart,
                        )
                    }
                }
            }
        }
        android.util.Log.d("OpenRide", "MainActivity.onCreate done")
    }
}

object Routes {
    const val LOGIN = "login"
    const val MAIN = "main"
    const val SEARCH = "search"
    const val CHOOSE_RIDE = "choose_ride"
    const val RIDE = "ride"
    const val ACTIVITY = "activity"
    const val WALLET = "wallet"
    const val ACCOUNT = "account"
    const val OFFLINE_MAPS = "offline_maps"
    const val OFFLINE_NETWORK = "offline_network"
    const val DRIVER = "driver"
}

@Composable
fun OpenRideApp(
    vm: AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    // Diagnostic bisect switches (defaults = real app behaviour)
    withEffects: Boolean = true,
    withSnackbar: Boolean = true,
    dynamicStart: Boolean = true,
) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val toast = vm.toast

    if (withEffects) {
        LaunchedEffect(toast) {
            toast?.let {
                snackbar.showSnackbar(it)
                vm.showToast(null)
            }
        }

        // active ride => jump to ride screen
        LaunchedEffect(vm.activeRide, vm.token) {
            val ride = vm.activeRide
            if (ride != null && nav.currentDestination?.route != Routes.RIDE) {
                if (nav.currentDestination?.route != null && setOf(
                        Routes.MAIN, Routes.SEARCH, Routes.CHOOSE_RIDE,
                    ).contains(nav.currentDestination?.route)
                ) {
                    nav.navigate(Routes.RIDE) { launchSingleTop = true }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val start = if (dynamicStart && vm.token != null) Routes.MAIN else Routes.LOGIN
        NavHost(navController = nav, startDestination = start) {
            composable(Routes.LOGIN) {
                LoginScreen(vm = vm, onLoggedIn = { nav.navigate(Routes.MAIN) { popUpTo(Routes.LOGIN) { inclusive = true } } })
            }
            composable(Routes.MAIN) {
                MainScreen(
                    vm = vm,
                    onSearch = { nav.navigate(Routes.SEARCH) },
                    onTab = { tab ->
                        when (tab) {
                            Routes.ACTIVITY -> nav.navigate(Routes.ACTIVITY)
                            Routes.WALLET -> nav.navigate(Routes.WALLET)
                            Routes.ACCOUNT -> nav.navigate(Routes.ACCOUNT)
                            Routes.DRIVER -> nav.navigate(Routes.DRIVER)
                        }
                    },
                )
            }
            composable(Routes.SEARCH) {
                SearchScreen(vm = vm, onBack = { nav.popBackStack() }, onSelected = { nav.navigate(Routes.CHOOSE_RIDE) })
            }
            composable(Routes.CHOOSE_RIDE) {
                ChooseRideScreen(vm = vm, onBack = { nav.popBackStack() })
            }
            composable(Routes.RIDE) {
                RideProgressScreen(vm = vm, onDone = {
                    nav.popBackStack(Routes.MAIN, inclusive = false)
                })
            }
            composable(Routes.ACTIVITY) { ActivityScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable(Routes.WALLET) { WalletScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable(Routes.ACCOUNT) {
                AccountScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onOfflineMaps = { nav.navigate(Routes.OFFLINE_MAPS) },
                    onOfflineNetwork = { nav.navigate(Routes.OFFLINE_NETWORK) },
                    onDriverMode = { nav.navigate(Routes.DRIVER) },
                    onLogout = {
                        vm.logout()
                        nav.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } }
                    },
                )
            }
            composable(Routes.OFFLINE_MAPS) { OfflineMapsScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable(Routes.OFFLINE_NETWORK) { OfflineNetworkScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable(Routes.DRIVER) { DriverScreen(vm = vm, onBack = { nav.popBackStack() }) }
        }

        if (withSnackbar) {
            SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}
