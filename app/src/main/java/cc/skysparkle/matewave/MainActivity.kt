package cc.skysparkle.matewave

import androidx.compose.foundation.layout.fillMaxSize

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import cc.skysparkle.matewave.audio.SoundManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.network.TransportType
import cc.skysparkle.matewave.ui.screens.AccountScreen
import cc.skysparkle.matewave.ui.screens.ConnectionScreen
import cc.skysparkle.matewave.ui.screens.FriendsScreen
import cc.skysparkle.matewave.ui.screens.GameScreen
import cc.skysparkle.matewave.ui.screens.LicensesScreen
import cc.skysparkle.matewave.ui.screens.MainMenuScreen
import cc.skysparkle.matewave.ui.screens.AppearanceScreen
import cc.skysparkle.matewave.ui.screens.PermissionsScreen
import cc.skysparkle.matewave.ui.screens.PuzzleSolveScreen
import cc.skysparkle.matewave.ui.screens.SettingsScreen
import cc.skysparkle.matewave.ui.screens.ShareApkScreen
import cc.skysparkle.matewave.ui.screens.VsAiSetupScreen
import cc.skysparkle.matewave.ui.theme.MatewaveTheme
import cc.skysparkle.matewave.viewmodel.GameViewModel
import cc.skysparkle.matewave.presence.PresenceHub

class MainActivity : ComponentActivity() {
    /** Asks for the highest refresh rate at the current resolution, for smoother animations. */
    private fun enableHighRefreshRate() {
        runCatching {
            val screen: android.view.Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val current = screen.mode
            val best = screen.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app has one dark look: light system bar icons over the dark backdrop.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        enableHighRefreshRate()
        SoundManager.init(this)
        if (savedInstanceState == null) cc.skysparkle.matewave.RatePrompt.countLaunch(this)

        val appContext = applicationContext
        cc.skysparkle.matewave.settings.PieceSetState.load(this)
        kotlin.concurrent.thread(name = "warmup", isDaemon = true) {
            runCatching { cc.skysparkle.matewave.data.FriendsStore.preload() }
            // Decoded here, the pieces are ready before the first board is shown.
            runCatching { cc.skysparkle.matewave.ui.components.PieceImages.get(appContext) }
            runCatching { cc.skysparkle.matewave.puzzles.PuzzleRepository.load(appContext) }
        }

        cc.skysparkle.matewave.lichess.LichessAccount.init(this)
        kotlin.concurrent.thread(name = "history", isDaemon = true) {
            runCatching { cc.skysparkle.matewave.data.GameHistory.load(appContext) }
        }
        handleLichessRedirect(intent)

        cc.skysparkle.matewave.ui.theme.AppThemeState.load(this)
        setContent {
            MatewaveTheme {
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize()
                ) {
                    cc.skysparkle.matewave.ui.components.AppBackdrop()
                    AppNavHost()
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLichessRedirect(intent)
    }

    /** Lichess sent the browser back after "Log in with Lichess": finish signing in. */
    private fun handleLichessRedirect(intent: android.content.Intent?) {
        val uri = intent?.data ?: return
        if (!cc.skysparkle.matewave.lichess.LichessAuth.isRedirect(uri)) return
        // Handled once: a recreated activity gets the same intent again.
        intent?.data = null
        val app = applicationContext
        cc.skysparkle.matewave.lichess.LichessAccount.launch {
            val name = cc.skysparkle.matewave.lichess.LichessAuth.handleRedirect(app, uri)
            if (name != null) cc.skysparkle.matewave.lichess.LichessAccount.onSignedIn(app, name)
            NavRequests.go("lichess")
        }
    }

    override fun onResume() {
        super.onResume()
        cc.skysparkle.matewave.lichess.LichessAccount.onForeground(this)
        SoundManager.onAppResumed()
        cc.skysparkle.matewave.lichess.LichessLive.visible.value =
            cc.skysparkle.matewave.lichess.LichessSettings.enabled(this)
    }

    override fun onPause() {
        super.onPause()
        cc.skysparkle.matewave.lichess.LichessAccount.onBackground()
        SoundManager.onAppPaused()
        // Live streams from Lichess stop while the app is not on screen.
        cc.skysparkle.matewave.lichess.LichessLive.visible.value = false
    }
}

@Composable
private fun AppNavHost() {
    val navController = rememberNavController()
    val viewModel: GameViewModel = viewModel()
    val studyViewModel: cc.skysparkle.matewave.viewmodel.OpeningStudyViewModel = viewModel()
    val reviewViewModel: cc.skysparkle.matewave.viewmodel.ReviewViewModel = viewModel()
    val coachViewModel: cc.skysparkle.matewave.viewmodel.CoachViewModel = viewModel()
    val arenaViewModel: cc.skysparkle.matewave.viewmodel.ArenaViewModel = viewModel()
    val lichessGameViewModel: cc.skysparkle.matewave.viewmodel.LichessGameViewModel = viewModel()

    // Every app start asks GitHub for a newer release (throttled inside), so the update notice
    // is ready when the menu opens.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        cc.skysparkle.matewave.data.UpdateChecker.check(appContext)
    }

    // Screens opened from outside the navigation: the Lichess sign-in coming back, a game starting.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        NavRequests.pending.collect { route ->
            if (route != null) {
                NavRequests.pending.value = null
                navController.navigate(route) { launchSingleTop = true }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        cc.skysparkle.matewave.lichess.LichessAccount.gameStarts.collect { start ->
            if (lichessGameViewModel.state.value.gameId != start.gameId ||
                navController.currentDestination?.route?.startsWith("lichessGame") != true
            ) {
                navController.navigate("lichessGame/${start.gameId}") { launchSingleTop = true }
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.init(context) }

    // Presence is shared with the background service, so the lists stay the same in both.
    val presence = remember { PresenceHub.get(context) }

    var spectateTarget by androidx.compose.runtime.saveable.rememberSaveable(saver = SpectateTargetSaver) {
        androidx.compose.runtime.mutableStateOf<cc.skysparkle.matewave.spectate.SpectateTarget?>(null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        if (cc.skysparkle.matewave.presence.PresenceSettings(context).backgroundEnabled) {
            cc.skysparkle.matewave.presence.PresenceService.start(context)
        }
        PresenceHub.acquire(context)
        onDispose { PresenceHub.release(context) }
    }

    // New players start with the guide; everyone else goes straight to the menu
    val startRoute = remember { if (cc.skysparkle.matewave.ui.screens.Onboarding.needed(context)) "onboarding" else "menu" }

    NavHost(
        navController = navController,
        startDestination = startRoute,
        enterTransition = {
            if (isTabSwitch(initialState.destination.route, targetState.destination.route)) fadeThroughIn()
            else sharedAxisIn(forward = true)
        },
        exitTransition = {
            if (isTabSwitch(initialState.destination.route, targetState.destination.route)) fadeThroughOut()
            else sharedAxisOut(forward = true)
        },
        popEnterTransition = {
            if (isTabSwitch(initialState.destination.route, targetState.destination.route)) fadeThroughIn()
            else sharedAxisIn(forward = false)
        },
        popExitTransition = {
            if (isTabSwitch(initialState.destination.route, targetState.destination.route)) fadeThroughOut()
            else sharedAxisOut(forward = false)
        }
    ) {
        composable("onboarding") {
            cc.skysparkle.matewave.ui.screens.OnboardingScreen(
                replay = false,
                onDone = {
                    navController.navigate("menu") { popUpTo("onboarding") { inclusive = true } }
                }
            )
        }

        composable("guide") {
            cc.skysparkle.matewave.ui.screens.OnboardingScreen(
                replay = true,
                onDone = { navController.popBackStack() }
            )
        }

        composable("menu") {
            MainMenuScreen(
                viewModel = viewModel,
                studyViewModel = studyViewModel,
                onContinueGame = {
                    if (viewModel.resumeLatest()) navController.navigate("game")
                },
                onVsAiClick = { navController.navigate("vsAiSetup?coach=false") },
                onPuzzlesClick = { navController.navigate("puzzles") },
                onStudyClick = { navController.navigate("learn") },
                onVsPlayerClick = { navController.navigate("connectionNearby") },
                onSettingsClick = { navController.navigate("settings") },
                onAccountClick = { navController.navigate("account") },
                onFriendsClick = { navController.navigate("friends") },
                onWatchLive = { navController.navigate("watch") },
                onLichessClick = { navController.navigate("lichess") },
                onHistoryClick = { navController.navigate("history") },
                onCoachClick = { navController.navigate("coach") },
                onVsCoachClick = { navController.navigate("vsAiSetup?coach=true") },
                onArenaClick = {
                    arenaViewModel.load()
                    navController.navigate("arena")
                },
                onOpenBroadcast = { summary ->
                    cc.skysparkle.matewave.lichess.LiveSelection.broadcast = summary
                    navController.navigate("broadcast")
                }
            )
            cc.skysparkle.matewave.ui.components.RatePromptHost()
        }

        composable("lichessLogin") {
            cc.skysparkle.matewave.ui.screens.LichessLoginScreen(onDone = { navController.popBackStack() })
        }

        composable("lichess") {
            cc.skysparkle.matewave.ui.screens.LichessScreen(
                onBack = { navController.popBackStack() },
                onOpenGame = { id -> navController.navigate("lichessGame/$id") { launchSingleTop = true } }
            )
        }

        composable("lichessGame/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            PlayScreenMusic()
            cc.skysparkle.matewave.ui.screens.LichessGameScreen(
                viewModel = lichessGameViewModel,
                gameId = id,
                onBack = { navController.popBackStack() },
                onMenu = {
                    if (!navController.popBackStack("menu", inclusive = false)) navController.popBackStack()
                },
                onReview = {
                    lichessGameViewModel.reviewSource()?.let { source ->
                        reviewViewModel.open(source)
                        navController.navigate("review")
                    }
                }
            )
        }

        composable("eboard") {
            cc.skysparkle.matewave.ui.screens.EBoardScreen(onBack = { navController.popBackStack() })
        }

        composable("history") {
            cc.skysparkle.matewave.ui.screens.HistoryScreen(
                onBack = { navController.popBackStack() },
                onReview = { source ->
                    reviewViewModel.open(source)
                    navController.navigate("review")
                }
            )
        }

        composable("watch") {
            cc.skysparkle.matewave.ui.screens.WatchScreen(onBack = { navController.popBackStack() })
        }

        composable("broadcast") {
            cc.skysparkle.matewave.ui.screens.BroadcastScreen(onBack = { navController.popBackStack() })
        }

        composable("settings") {
            SettingsScreen(
                onHomeClick = { navController.popBackStack("menu", inclusive = false) },
                onFriendsClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("friends")
                },
                onAccountClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("account")
                },
                onOpenPermissions = { navController.navigate("permissions") },
                onOpenAppearance = { navController.navigate("appearance") },
                onOpenLicenses = { navController.navigate("licenses") },
                onOpenLichess = { navController.navigate("lichess") },
                onOpenEBoard = { navController.navigate("eboard") },
                onOpenCoach = { navController.navigate("coachSettings") },
                onOpenShare = { navController.navigate("shareApk") },
                onOpenFeatures = { navController.navigate("features") },
                onOpenGuide = { navController.navigate("guide") }
            )
        }

        composable("shareApk") {
            ShareApkScreen(onBack = { navController.popBackStack() })
        }

        composable("features") {
            cc.skysparkle.matewave.ui.screens.FeaturesScreen(onBack = { navController.popBackStack() })
        }

        composable("licenses") {
            LicensesScreen(onBack = { navController.popBackStack() })
        }

        composable("permissions") {
            PermissionsScreen(onBack = { navController.popBackStack() })
        }

        composable("appearance") {
            AppearanceScreen(onBack = { navController.popBackStack() })
        }

        composable("account") {
            AccountScreen(
                studyViewModel = studyViewModel,
                onStudyClick = { navController.navigate("openingStudy") },
                onHomeClick = { navController.popBackStack("menu", inclusive = false) },
                onFriendsClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("friends")
                },
                onSettingsClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("settings")
                }
            )
        }

        composable("friends") {
            FriendsScreen(
                presence = presence,
                onPlay = { navController.navigate("connectionNearby") },
                onLichessChallenge = { name ->
                    cc.skysparkle.matewave.lichess.LichessAccount.requestChallenge(name)
                    navController.navigate("lichess")
                },
                onWatch = { target ->
                    spectateTarget = target
                    navController.navigate("spectate")
                },
                onHomeClick = { navController.popBackStack("menu", inclusive = false) },
                onSettingsClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("settings")
                },
                onAccountClick = {
                    navController.popBackStack("menu", inclusive = false)
                    navController.navigate("account")
                }
            )
        }

        composable("spectate") {
            val target = spectateTarget
            val backToFriends: () -> Unit = {
                if (!navController.popBackStack("friends", inclusive = false)) navController.popBackStack()
            }
            if (target == null) {
                LaunchedEffect(Unit) { backToFriends() }
            } else {
                PlayScreenMusic()
                cc.skysparkle.matewave.ui.screens.SpectatorScreen(target = target, onBackToFriends = backToFriends)
            }
        }

        composable(
            "vsAiSetup?coach={coach}",
            arguments = listOf(
                androidx.navigation.navArgument("coach") {
                    type = androidx.navigation.NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            VsAiSetupScreen(
                initialCoach = entry.arguments?.getBoolean("coach") == true,
                onBack = { navController.popBackStack() },
                onStart = { difficulty, color, timeControl, maiaElo ->

                    viewModel.startVsAi(
                        difficulty,
                        color ?: listOf(PieceColor.WHITE, PieceColor.BLACK).random(),
                        timeControl,
                        randomColor = color == null,
                        maiaElo = maiaElo
                    )
                    navController.navigate("game")
                },
                onStartLocal = { timeControl ->
                    viewModel.startLocal(timeControl)
                    navController.navigate("game")
                },
                onStartCoach = { difficulty, color, timeControl ->
                    viewModel.startVsCoach(
                        difficulty,
                        color ?: listOf(PieceColor.WHITE, PieceColor.BLACK).random(),
                        timeControl,
                        randomColor = color == null
                    )
                    navController.navigate("game")
                }
            )
        }

        composable("game") {
            PlayScreenMusic()
            GameScreen(
                viewModel = viewModel,
                onExit = { navController.popBackStack("menu", inclusive = false) },
                onReview = {
                    viewModel.reviewSource()?.let { source ->
                        reviewViewModel.open(source)
                        navController.navigate("review")
                    }
                }
            )
        }

        composable("review") {
            cc.skysparkle.matewave.ui.screens.ReviewScreen(
                viewModel = reviewViewModel,
                coachViewModel = coachViewModel,
                onBack = { navController.popBackStack() },
                onCoach = { review ->
                    coachViewModel.openReview(review)
                    navController.navigate("coach")
                },
                onTrainMistakes = { review ->
                    arenaViewModel.addFromReview(review)
                    navController.navigate("arena")
                },
                onTrainLessons = { review ->
                    arenaViewModel.addLessonsFromReview(review)
                    navController.navigate("arena")
                }
            )
        }

        composable("coach") {
            cc.skysparkle.matewave.ui.screens.CoachScreen(
                viewModel = coachViewModel,
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate("coachSettings") },
                onTrainMistakes = { review ->
                    arenaViewModel.addFromReview(review)
                    navController.navigate("arena")
                },
                onTrainLessons = { review ->
                    arenaViewModel.addLessonsFromReview(review)
                    navController.navigate("arena")
                }
            )
        }

        composable("arena") {
            cc.skysparkle.matewave.ui.screens.ArenaScreen(
                viewModel = arenaViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable("coachSettings") {
            cc.skysparkle.matewave.ui.screens.CoachSettingsScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable("learn") {
            cc.skysparkle.matewave.ui.screens.LearnScreen(
                studyViewModel = studyViewModel,
                onBack = { navController.popBackStack() },
                onOpenLesson = { id -> navController.navigate("lesson/$id") },
                onOpenTrainer = { navController.navigate("openingTrainer") }
            )
        }

        composable(
            route = "lesson/{id}",
            arguments = listOf(androidx.navigation.navArgument("id") { type = androidx.navigation.NavType.StringType })
        ) { entry ->
            val lessonsViewModel: cc.skysparkle.matewave.viewmodel.LessonsViewModel = viewModel()
            cc.skysparkle.matewave.ui.screens.LessonScreen(
                viewModel = lessonsViewModel,
                lessonId = entry.arguments?.getString("id").orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }

        composable("openingStudy") {
            PlayScreenMusic()
            cc.skysparkle.matewave.ui.screens.OpeningStudyScreen(
                viewModel = studyViewModel,
                onBack = { navController.popBackStack() },
                onOpenTrainer = { navController.navigate("openingTrainer") }
            )
        }

        composable("openingTrainer") {
            PlayScreenMusic()
            cc.skysparkle.matewave.ui.screens.OpeningTrainerScreen(
                viewModel = studyViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable("puzzles") {
            cc.skysparkle.matewave.ui.screens.PuzzlePathsScreen(
                onBack = { navController.popBackStack() },
                onRatedPuzzle = {
                    val puzzle = cc.skysparkle.matewave.puzzles.PuzzleRepository.pickForRating(
                        context,
                        cc.skysparkle.matewave.lichess.LichessTraining.puzzleRating(),
                        cc.skysparkle.matewave.stats.Stats.solvedPuzzles()
                    )
                    if (puzzle != null) {
                        viewModel.startPuzzle(puzzle)
                        navController.navigate("puzzleSolve")
                    }
                },
                onOpenLevel = { path, level ->
                    val opened = viewModel.startPathLevel(path, level)
                    if (opened) navController.navigate("puzzleSolve")
                    opened
                }
            )
        }

        composable("puzzleSolve") {
            PlayScreenMusic()
            PuzzleSolveScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onNextPuzzle = { next -> viewModel.startPuzzle(next) }
            )
        }

        composable("connectionNearby") {
            val bleTransport = remember { cc.skysparkle.matewave.network.Transports.ble(context) }
            val lanTransport = remember { cc.skysparkle.matewave.network.Transports.lan(context) }

            ConnectionScreen(

                presence = presence,
                onStartHost = { timeControl ->
                    // Wait for the opponent on Wi-Fi and, if allowed, Bluetooth at once.
                    val transports = buildList<cc.skysparkle.matewave.network.ConnectionTransport> {
                        add(lanTransport)
                        if (cc.skysparkle.matewave.network.AppPermissions.allGranted(context, cc.skysparkle.matewave.network.AppPermissions.nearby)) {
                            add(bleTransport)
                        }
                    }
                    val transport = if (transports.size == 1) lanTransport
                        else cc.skysparkle.matewave.network.DualHostTransport(transports)
                    viewModel.startVsPlayerNetwork(transport, PieceColor.WHITE, timeControl, isHost = true)
                    navController.navigate("game")
                },
                onJoin = { type, timeControl, targetId, expectedUserId ->
                    val transport = if (type == TransportType.BLUETOOTH) bleTransport else lanTransport
                    viewModel.startVsPlayerNetwork(
                        transport, PieceColor.BLACK, timeControl, isHost = false,
                        targetId = targetId, expectedUserId = expectedUserId
                    )
                    navController.navigate("game")
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private val SpectateTargetSaver = androidx.compose.runtime.saveable.Saver<
    androidx.compose.runtime.MutableState<cc.skysparkle.matewave.spectate.SpectateTarget?>, List<Any>
>(
    save = { state -> state.value?.let { arrayListOf<Any>(it.host, it.port, it.gameTag) } },
    restore = { saved ->
        val target = if (saved.size == 3) {
            cc.skysparkle.matewave.spectate.SpectateTarget(saved[0] as String, saved[1] as Int, saved[2] as String)
        } else null
        androidx.compose.runtime.mutableStateOf(target)
    }
)

private val TAB_ROUTES = setOf("menu", "friends", "settings", "account")

private fun isTabSwitch(from: String?, to: String?): Boolean =
    from in TAB_ROUTES && to in TAB_ROUTES && from != to

private val MotionEasing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

private fun fadeThroughIn(): androidx.compose.animation.EnterTransition =
    androidx.compose.animation.fadeIn(
        androidx.compose.animation.core.tween(durationMillis = 260, delayMillis = 90, easing = MotionEasing)
    ) + androidx.compose.animation.scaleIn(
        initialScale = 0.97f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300, delayMillis = 90, easing = MotionEasing)
    )

private fun fadeThroughOut(): androidx.compose.animation.ExitTransition =
    androidx.compose.animation.fadeOut(
        androidx.compose.animation.core.tween(durationMillis = 110, easing = androidx.compose.animation.core.LinearEasing)
    )

private fun sharedAxisIn(forward: Boolean): androidx.compose.animation.EnterTransition =
    androidx.compose.animation.slideInHorizontally(
        androidx.compose.animation.core.tween(durationMillis = 340, easing = MotionEasing)
    ) { width -> if (forward) width / 14 else -width / 14 } +
        androidx.compose.animation.fadeIn(
            androidx.compose.animation.core.tween(durationMillis = 240, delayMillis = 80, easing = MotionEasing)
        )

private fun sharedAxisOut(forward: Boolean): androidx.compose.animation.ExitTransition =
    androidx.compose.animation.slideOutHorizontally(
        androidx.compose.animation.core.tween(durationMillis = 340, easing = MotionEasing)
    ) { width -> if (forward) -width / 14 else width / 14 } +
        androidx.compose.animation.fadeOut(
            androidx.compose.animation.core.tween(durationMillis = 120, easing = androidx.compose.animation.core.LinearEasing)
        )

// Offline music switches to the game track while a game, puzzle or opening study is open
@Composable
private fun PlayScreenMusic() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        SoundManager.enterPlayScreen()
        onDispose { SoundManager.leavePlayScreen() }
    }
}

/** Navigation asked for from outside the screens, e.g. when the Lichess sign-in comes back. */
object NavRequests {
    /** The route waiting to be opened; taken (set back to null) by the navigation host. */
    val pending = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    fun go(route: String) {
        pending.value = route
    }
}
