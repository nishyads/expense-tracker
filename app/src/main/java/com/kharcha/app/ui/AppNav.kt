package com.kharcha.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kharcha.app.sms.SmsReader
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.home.HomeScreen
import com.kharcha.app.ui.insights.InsightsScreen
import com.kharcha.app.ui.more.AccountsScreen
import com.kharcha.app.ui.more.CategoriesScreen
import com.kharcha.app.ui.more.MoreScreen
import com.kharcha.app.ui.more.NotTrackedScreen
import com.kharcha.app.ui.more.OnboardingScreen
import com.kharcha.app.ui.people.PeopleScreen
import com.kharcha.app.ui.people.PersonScreen
import com.kharcha.app.ui.review.ReviewScreen
import com.kharcha.app.ui.txns.TxnEditScreen
import com.kharcha.app.ui.txns.TxnsScreen
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val TXNS = "txns?account={account}&cycle={cycle}"
    const val TXNS_TAB = "txns?account=-1&cycle=false"
    const val PEOPLE = "people"
    const val MORE = "more"
    const val REVIEW = "review"
    const val TXN = "txn/{id}"
    const val PERSON = "person/{id}"
    const val INSIGHTS = "insights"
    const val ACCOUNTS = "accounts"
    const val CATEGORIES = "categories"
    const val NOT_TRACKED = "not_tracked"

    fun txns(account: Long, cycle: Boolean) = "txns?account=$account&cycle=$cycle"
    fun txn(id: Long) = "txn/$id"
    fun person(id: Long) = "person/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Default.Home),
    Tab(Routes.TXNS_TAB, "Spends", Icons.AutoMirrored.Filled.List),
    Tab(Routes.PEOPLE, "People", Icons.Default.Person),
    Tab(Routes.MORE, "More", Icons.Default.Settings),
)

@Composable
fun AppNav(openReview: Boolean, onReviewOpened: () -> Unit) {
    val app = app()
    var onboarded by remember { mutableStateOf(app.settings.onboarded) }
    if (!onboarded) {
        OnboardingScreen(onDone = { app.settings.onboarded = true; onboarded = true })
        return
    }

    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Catch up on messages every time the app comes to the front.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                app.appScope.launch { SmsReader.scan(context, app.repository, app.settings) }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val tabRoute = if (route == Routes.TXNS) {
        if ((backStack?.arguments?.getLong("account") ?: -1L) == -1L) Routes.TXNS_TAB else null
    } else route
    val showBar = tabs.any { it.route == tabRoute }

    LaunchedEffect(openReview) {
        if (openReview) {
            nav.navigate(Routes.REVIEW) { launchSingleTop = true }
            onReviewOpened()
        }
    }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = tabRoute == tab.route,
                            onClick = { nav.goToTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(bottom = inner.calculateBottomPadding()),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenTxn = { nav.navigate(Routes.txn(it)) },
                    onOpenCardSpends = { nav.navigate(Routes.txns(it, true)) },
                    onOpenAccount = { nav.navigate(Routes.txns(it, false)) },
                    onReview = { nav.navigate(Routes.REVIEW) },
                    onPeople = { nav.goToTab(Routes.PEOPLE) },
                    onPerson = { nav.navigate(Routes.person(it)) },
                    onInsights = { nav.navigate(Routes.INSIGHTS) },
                    onAccounts = { nav.navigate(Routes.ACCOUNTS) },
                )
            }
            composable(
                Routes.TXNS,
                arguments = listOf(
                    navArgument("account") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("cycle") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val account = entry.arguments?.getLong("account") ?: -1L
                TxnsScreen(
                    initialAccount = account.takeIf { it >= 0 },
                    initialCycle = entry.arguments?.getBoolean("cycle") ?: false,
                    showBack = account >= 0,
                    onBack = { nav.popBackStack() },
                    onOpenTxn = { nav.navigate(Routes.txn(it)) },
                    onAdd = { nav.navigate(Routes.txn(0)) },
                    onInsights = { nav.navigate(Routes.INSIGHTS) },
                )
            }
            composable(Routes.PEOPLE) {
                PeopleScreen(onOpenPerson = { nav.navigate(Routes.person(it)) })
            }
            composable(Routes.MORE) {
                MoreScreen(
                    onAccounts = { nav.navigate(Routes.ACCOUNTS) },
                    onCategories = { nav.navigate(Routes.CATEGORIES) },
                    onMyEmis = { nav.navigate(Routes.person(0)) },
                    onNotTracked = { nav.navigate(Routes.NOT_TRACKED) },
                )
            }
            composable(Routes.REVIEW) {
                ReviewScreen(onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate(Routes.txn(it)) })
            }
            composable(Routes.TXN, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                TxnEditScreen(id = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
            }
            composable(Routes.PERSON, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                PersonScreen(
                    personId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onOpenTxn = { nav.navigate(Routes.txn(it)) },
                )
            }
            composable(Routes.INSIGHTS) {
                InsightsScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.ACCOUNTS) {
                AccountsScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.NOT_TRACKED) {
                NotTrackedScreen(onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate(Routes.txn(it)) })
            }
            composable(Routes.CATEGORIES) {
                CategoriesScreen(onBack = { nav.popBackStack() })
            }
        }
    }
}

private fun NavHostController.goToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
