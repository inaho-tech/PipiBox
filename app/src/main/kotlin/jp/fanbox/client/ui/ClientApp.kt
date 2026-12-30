package jp.fanbox.client.ui

import androidx.compose.ui.res.stringResource
import jp.fanbox.client.R
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import jp.fanbox.client.AccountStatus
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import com.mrl.pixiv.MainPageContent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retainRetainedValuesStoreRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.mrl.pixiv.FloatingGlassNavigationBar
import jp.fanbox.api.FanboxTarget
import jp.fanbox.client.AccountState
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

internal enum class MainPage(val label: String, val icon: ImageVector) {
    Home("ホーム", Icons.Rounded.Home),
    Discover("探す", Icons.Rounded.Search),
    Creators("クリエイター", Icons.Rounded.People),
    Library("ライブラリ", Icons.Rounded.CollectionsBookmark),
    Profile("マイページ", Icons.Rounded.Person),
}

@Serializable private data class Root(val tab: String) : NavKey
@Serializable private data class CreatorRoute(val id: String, val showPlans: Boolean = false) : NavKey
@Serializable private data class PostRoute(val id: String, val creatorId: String? = null) : NavKey
@Serializable private data object SettingsRoute : NavKey
@Serializable private data object LoginRoute : NavKey
@Serializable private data class OfficialPageRoute(val url: String, val title: String) : NavKey
@Serializable private data object AccountsRoute : NavKey
@Serializable private data object AccountFeedRoute : NavKey
@Serializable private data object SupportedCreatorsRoute : NavKey
@Serializable private data object FollowingCreatorsRoute : NavKey
@Serializable private data class LibraryRoute(val tab: String) : NavKey
@Serializable private data object LicensesRoute : NavKey
@Serializable private data object AboutRoute : NavKey
@Serializable private data class ImageRoute(val images: List<String>, val initial: Int) : NavKey

internal val LocalOnline = staticCompositionLocalOf { true }

@Composable
internal fun ClientApp(store: ClientStore, pendingTarget: FanboxTarget?, onConsumed: () -> Unit) {
    val preferences by store.local.collectAsStateWithLifecycle()
    val locked by store.appLock.locked.collectAsStateWithLifecycle()
    val connected by store.connection.online.collectAsStateWithLifecycle()
    val online = store.mockMode || connected
    val holder = rememberSaveableStateHolder()
    var starting by rememberSaveable { mutableStateOf(true) }
    val splash = remember { MutableTransitionState(starting) }
    LaunchedEffect(Unit) {
        if (starting) {
            kotlinx.coroutines.delay(860)
            starting = false
            splash.targetState = false
        }
    }
    LaunchedEffect(online) {
        if (online) {
            store.accounts.recheck(force = true)
            store.updates.check()
        }
    }
    CompositionLocalProvider(LocalOnline provides online, LocalMockMode provides store.mockMode) {
        Box(Modifier.fillMaxSize()) {
            // Mount the destination before fading the splash so no blank frame is exposed.
            if (!starting) {
                if (locked) ClientTheme(preferences.preferences) { LockScreen(store.appLock) }
                else holder.SaveableStateProvider("client-content") {
                    UnlockedClientApp(store, pendingTarget, onConsumed, showUpdates = !splash.currentState)
                }
            }
            AnimatedVisibility(
                visibleState = splash,
                enter = EnterTransition.None,
                exit = fadeOut(tween(durationMillis = 270, delayMillis = 70)),
            ) {
                ClientTheme(preferences.preferences) { BrandSplash() }
            }
        }
    }
}

@Composable
private fun UnlockedClientApp(store: ClientStore, pendingTarget: FanboxTarget?, onConsumed: () -> Unit, showUpdates: Boolean) {
    val local by store.local.collectAsStateWithLifecycle()
    val verified by store.accounts.ui.collectAsStateWithLifecycle()
    val maySeeAdult = local.preferences.adultContent && verified.status == AccountStatus.SignedIn &&
        verified.current?.id == local.accountId && verified.current?.showAdultContent == true
    val account = verified.copy(current = verified.current?.copy(showAdultContent = maySeeAdult))
    val data = if (maySeeAdult) local else local.copy(
        posts = local.posts.filterValues { !it.post.adult },
        creators = local.creators.filterValues { !it.creator.adult },
    )
    var page by rememberSaveable { mutableStateOf(MainPage.Home) }
    if (!account.initialized) {
        ClientTheme(data.preferences) { Screen(stringResource(R.string.app_name)) { modifier -> Box(modifier) { Loading() } } }
        return
    }
    var welcomeLogin by rememberSaveable { mutableStateOf(false) }
    var showWelcome by rememberSaveable {
        mutableStateOf(!data.preferences.welcomeComplete || data.preferences.alwaysWelcome)
    }
    if (showWelcome) {
        val finishWelcome = {
            store.preferences { it.copy(welcomeComplete = true) }
            welcomeLogin = false
            showWelcome = false
        }
        BackHandler(welcomeLogin) { welcomeLogin = false }
        ClientTheme(data.preferences) {
            if (welcomeLogin) LoginScreen(store.accounts, back = { welcomeLogin = false }, onSignedIn = finishWelcome)
            else WelcomeScreen(
                login = { welcomeLogin = true },
                busy = account.busy,
                continueSignedIn = finishWelcome.takeIf { account.status == AccountStatus.SignedIn },
                guest = {
                    if (data.accountId == null) finishWelcome()
                    else store.accounts.enterGuest(finishWelcome)
                },
            )
        }
        return
    }
    if (showUpdates) ClientTheme(data.preferences) { StartupUpdatePrompt(store.updates) }
    key(data.accountId) {
        AccountNavigation(store, data, account, page, { page = it }, pendingTarget, onConsumed)
    }
}

@Composable
private fun AccountNavigation(
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    page: MainPage,
    selectPage: (MainPage) -> Unit,
    pendingTarget: FanboxTarget?,
    onConsumed: () -> Unit,
) {
    val home = rememberNavBackStack(Root(MainPage.Home.name))
    val discover = rememberNavBackStack(Root(MainPage.Discover.name))
    val creators = rememberNavBackStack(Root(MainPage.Creators.name))
    val library = rememberNavBackStack(Root(MainPage.Library.name))
    val profile = rememberNavBackStack(Root(MainPage.Profile.name))
    val stacks = mapOf(
        MainPage.Home to home,
        MainPage.Discover to discover,
        MainPage.Creators to creators,
        MainPage.Library to library,
        MainPage.Profile to profile,
    )
    val selectedStack = stacks.getValue(page)
    val retainedEntries = MainPage.entries.associateWith { tab ->
        key(tab) { retainRetainedValuesStoreRegistry() }
    }
    var hideOnScroll by remember(page, selectedStack.lastOrNull()) { mutableStateOf(false) }
    LaunchedEffect(pendingTarget) {
        when (val target = pendingTarget) {
            is FanboxTarget.Creator -> discover.add(CreatorRoute(target.id))
            is FanboxTarget.Post -> discover.add(PostRoute(target.id))
            null -> return@LaunchedEffect
        }
        selectPage(MainPage.Discover)
        onConsumed()
    }
    val root = selectedStack.size == 1
    ClientTheme(data.preferences) {
        val glass = root && data.preferences.glass && Build.VERSION.SDK_INT >= 33
        val backdrop = if (glass) rememberLayerBackdrop() else null
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Box(modifier = Modifier.fillMaxSize().then(if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop))) {
                MainPageContent(
                    selectedPage = page,
                    usePager = LocalConfiguration.current.screenWidthDp < 600,
                ) { renderedPage, active ->
                    val stack = stacks.getValue(renderedPage)
                    val registry = retainedEntries.getValue(renderedPage)
                    val retainEntry = remember(registry) {
                        NavEntryDecorator<NavKey>(
                            onPop = { registry.clearChild(it) },
                            decorate = { entry ->
                                registry.LocalRetainedValuesStoreProvider(entry.contentKey) { entry.Content() }
                            },
                        )
                    }
                    val back: () -> Unit = { if (renderedPage == page && stack.size > 1) stack.removeAt(stack.lastIndex) }
                    val openCreator: (String) -> Unit = { if (renderedPage == page) stack.add(CreatorRoute(it)) }
                    val openCreatorPlans: (String) -> Unit = { id ->
                        if (renderedPage == page) stack.add(CreatorRoute(id, showPlans = true))
                    }
                    val openPost: (String, String?) -> Unit = { id, creator ->
                        if (renderedPage == page) stack.add(PostRoute(id, creator))
                    }
                    val openSupport: () -> Unit = { if (renderedPage == page) stack.add(SupportedCreatorsRoute) }
                    val openDiscover: () -> Unit = {
                        if (renderedPage == page) {
                            while (discover.size > 1) discover.removeAt(discover.lastIndex)
                            selectPage(MainPage.Discover)
                        }
                    }
                    val openHome: () -> Unit = {
                        if (renderedPage == page) {
                            while (home.size > 1) home.removeAt(home.lastIndex)
                            selectPage(MainPage.Home)
                        }
                    }
                    val login: () -> Unit = { if (renderedPage == page) stack.add(LoginRoute) }
                    val openOfficial: (String, String) -> Unit = { url, title ->
                        if (renderedPage == page) stack.add(OfficialPageRoute(url, title))
                    }
                    val scrollChanged: (Boolean) -> Unit = { if (active) hideOnScroll = it }
                    CompositionLocalProvider(LocalOpenFanboxTarget provides { target ->
                        if (renderedPage != page) false else {
                            when (target) {
                                is FanboxTarget.Creator -> if (stack.lastOrNull() != CreatorRoute(target.id)) openCreator(target.id)
                                is FanboxTarget.Post -> if ((stack.lastOrNull() as? PostRoute)?.id != target.id) openPost(target.id, null)
                            }
                            true
                        }
                    }) {
                        NavDisplay(
                            backStack = stack,
                            onBack = back,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInHorizontally(tween(320)) { it / 7 }) togetherWith
                                    (fadeOut(tween(140)) + slideOutHorizontally(tween(280)) { -it / 14 })
                            },
                            popTransitionSpec = {
                                (fadeIn(tween(220)) + slideInHorizontally(tween(300)) { -it / 14 }) togetherWith
                                    (fadeOut(tween(170)) + slideOutHorizontally(tween(290)) { it / 7 })
                            },
                            predictivePopTransitionSpec = {
                                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { -it / 14 }) togetherWith
                                    (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 7 })
                            },
                            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), retainEntry),
                            entryProvider = entryProvider {
                                entry<Root> {
                                    when (MainPage.valueOf(it.tab)) {
                                        MainPage.Home -> HomeScreen(
                                            store, data, account, openPost, openDiscover,
                                            openSupport, login, scrollChanged,
                                        )
                                        MainPage.Discover -> DiscoverScreen(store, data, account, openCreator, openPost, scrollChanged)
                                        MainPage.Creators -> CreatorsScreen(store, data, account, openCreator, login, scrollChanged)
                                        MainPage.Library -> LibraryScreen(store, data, openPost, scrollChanged, openHome)
                                        MainPage.Profile -> ProfileScreen(
                                            data = data, account = account, accounts = store.accounts,
                                            login = login,
                                            manage = { stack.add(AccountsRoute) },
                                            recheck = { store.accounts.recheck(force = true) },
                                            openSupport = openSupport,
                                            openFollowing = { stack.add(FollowingCreatorsRoute) },
                                            openLibrary = { stack.add(LibraryRoute(it)) },
                                            setTheme = { theme -> store.preferences { it.copy(theme = theme) } },
                                            settings = { stack.add(SettingsRoute) },
                                            update = store.updates.state.collectAsStateWithLifecycle().value,
                                            openOfficial = openOfficial,
                                            licenses = { stack.add(LicensesRoute) },
                                            about = { stack.add(AboutRoute) },
                                        )
                                    }
                                }
                                entry<CreatorRoute> { CreatorScreen(it.id, store, data, account, back, openPost, openOfficial, showPlans = it.showPlans) }
                                entry<PostRoute> {
                                    PostScreen(it.id, it.creatorId, store, data, account, back, openCreator, openPost, login, openOfficial, openCreatorPlans) { images, index ->
                                        stack.add(ImageRoute(images, index))
                                    }
                                }
                                entry<ImageRoute> { ImageViewer(it.images, it.initial, back) }
                                entry<SettingsRoute> { SettingsScreen(store, data, back) }
                                entry<LicensesRoute> { LicensesScreen(back) }
                                entry<AboutRoute> {
                                    Screen("PipiBoxについて", back) { modifier ->
                                        ScreenList(modifier, scrollbar = data.preferences.scrollbar) {
                                            item { AboutPanel(store.updates.installedVersion) }
                                        }
                                    }
                                }
                                entry<LoginRoute> { LoginScreen(store.accounts, back) }
                                entry<OfficialPageRoute> {
                                    if (store.mockMode) MockOfficialScreen(store, it.title, it.url, back)
                                    else FanboxBrowser(it.title, it.url, data.accountId, store.accounts.officialBrowserSession(data.accountId),
                                        store.accounts::browserSessionChanged, back)
                                }
                                entry<AccountsRoute> { AccountsScreen(account, store, { stack.add(LoginRoute) }, back) }
                                entry<AccountFeedRoute> { AccountFeedScreen(account, store, data, openPost, openSupport, login, openDiscover, back) }
                                entry<FollowingCreatorsRoute> {
                                    CreatorsScreen(store, data, account, openCreator, login, scrollChanged, initialFilter = "フォロー中", back = back)
                                }
                                entry<LibraryRoute> {
                                    LibraryScreen(store, data, openPost, scrollChanged, openHome, initialTab = it.tab, back = back)
                                }
                                entry<SupportedCreatorsRoute> {
                                    SupportedCreatorsScreen(account, store, data, back, openCreator) { stack.add(LoginRoute) }
                                }
                            },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = root && !WindowInsets.isImeVisible && (!data.preferences.hideNavigation || !hideOnScroll),
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                if (backdrop != null) {
                    FloatingGlassNavigationBar(
                        selectedPage = page,
                        backdrop = backdrop,
                        onSelectPage = selectPage,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .widthIn(max = 520.dp).fillMaxWidth(),
                    )
                } else {
                    NavigationBar {
                        MainPage.entries.forEach { target ->
                            val selected = target == page
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectPage(target) },
                                icon = {
                                    IconHint(target.label) {
                                        Icon(target.icon, contentDescription = target.label)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

