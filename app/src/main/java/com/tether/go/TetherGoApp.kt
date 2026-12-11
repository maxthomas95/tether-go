package com.tether.go

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.tether.go.session.SessionListQuery
import com.tether.go.session.SessionUiModel
import com.tether.go.session.TerminalAppearance
import com.tether.go.ui.nav.Screen
import com.tether.go.ui.screens.EmptyDetailPane
import com.tether.go.ui.screens.ExpandedLayout
import com.tether.go.ui.screens.HostChatsScreen
import com.tether.go.ui.screens.HostEditorScreen
import com.tether.go.ui.screens.HostsScreen
import com.tether.go.ui.screens.NewSessionScreen
import com.tether.go.ui.screens.SessionListScreen
import com.tether.go.ui.screens.SettingsScreen
import com.tether.go.ui.screens.TerminalScreen
import com.tether.go.ui.theme.TetherGoTheme
import com.tether.go.ui.security.rememberCredentialAction
import com.tether.go.ui.theme.TetherTheme
import com.tether.go.ui.theme.TetherThemes
import org.connectbot.terminal.TerminalDimensions

private const val APP_VERSION = "v0.1.0"
private val DEFAULT_TERMINAL_SIZE = TerminalDimensions(rows = 32, columns = 96)

/**
 * Window width (post-inset) at or above which we switch to the two-pane desktop
 * layout. 840dp is the Material "Expanded" width breakpoint — it matches the
 * unfolded inner screen of book-style foldables and tablets, while the cover
 * screen and all phones stay below it and keep the single-column UI.
 */
private val EXPANDED_WIDTH = 840.dp

private fun appearanceFor(theme: TetherTheme) = TerminalAppearance(
  foreground = theme.terminalFg,
  background = theme.terminalBg,
  ansiPalette = theme.ansiPalette(),
)

/**
 * Navigation actions bound differently by each layout (back stack vs detail
 * pane). [open] pushes a screen; [replace] swaps out the current one (e.g. New
 * session → its terminal), so back skips the finished form.
 */
private class TetherNav(
  val open: (Screen) -> Unit,
  val replace: (Screen) -> Unit,
  val back: () -> Unit,
) {
  val openSession: (String) -> Unit = { open(Screen.Terminal(it)) }
  val newSession: () -> Unit = { open(Screen.NewSession()) }
  val openHosts: () -> Unit = { open(Screen.Hosts) }
  val openSettings: () -> Unit = { open(Screen.Settings) }
  val onSessionCreated: (String) -> Unit = { replace(Screen.Terminal(it)) }
}

/**
 * Application root. Reads the stores and [com.tether.go.session.SessionManager]
 * from the bound [SessionService] (the process-scoped owner), tracks the
 * selected theme/font, and renders one of two layouts off the current window
 * width:
 *  - **compact** (< [EXPANDED_WIDTH]) — the single-column in-memory back stack,
 *    unchanged from the phone build;
 *  - **expanded** (>= [EXPANDED_WIDTH]) — a persistent session-list sidebar plus
 *    a detail pane (the selected terminal, or New session / Hosts / Settings).
 *
 * Both layouts render screens through the shared [ScreenContent], so there is a
 * single definition per screen. The back stack and the detail selection are
 * hoisted above the width branch and synced on a fold/unfold flip, so switching
 * screens keeps the session you were looking at (the activity is not recreated —
 * `MainActivity` declares the relevant `configChanges`). Connect actions promote
 * the service to the foreground so sessions survive backgrounding.
 */
@Composable
fun TetherGoApp(
  service: SessionService,
  pendingSessionId: String?,
  onPendingConsumed: () -> Unit,
) {
  val context = LocalContext.current
  val settings = service.settings
  val manager = service.sessionManager

  var themeName by remember { mutableStateOf(settings.themeName()) }
  var fontSize by remember { mutableIntStateOf(settings.fontSize()) }
  var notificationsEnabled by remember { mutableStateOf(service.notificationsEnabled()) }
  val theme = TetherThemes.byName(themeName)

  // Under forced edge-to-edge (targetSdk 35+) the system bars are transparent and
  // sit over the app background, so the battery/clock/nav icons must contrast the
  // active theme: light icons on dark themes, dark icons on light ones. Re-runs
  // when the theme changes in Settings.
  val view = LocalView.current
  SideEffect {
    view.context.findActivity()?.window?.let { window ->
      WindowCompat.getInsetsController(window, view).apply {
        isAppearanceLightStatusBars = !theme.isDark
        isAppearanceLightNavigationBars = !theme.isDark
      }
    }
  }

  val sessions by manager.sessions.collectAsState()
  // Discovery is presentation-only and survives navigation and fold/unfold.
  // It never changes which terminal is selected or marked active by the manager.
  var sessionListQuery by remember { mutableStateOf(SessionListQuery()) }

  fun ensureForeground() {
    ContextCompat.startForegroundService(context, SessionService.intent(context))
  }

  TetherGoTheme(theme) {
    // Hoisted above the width branch so it survives a fold/unfold (which only
    // reconfigures, never recreates, the activity). `backStack` drives compact;
    // `detail` drives the expanded detail pane (null = empty placeholder).
    val backStack = remember { mutableStateListOf<Screen>(Screen.SessionList) }
    var detail by remember { mutableStateOf<Screen?>(null) }

    fun pop() {
      if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = theme.bgPrimary) {
      // Keep the Surface full-bleed so the themed background paints behind the
      // transparent system bars, but inset the actual screen content with
      // safeDrawingPadding so nothing draws under the status bar or the gesture/
      // nav bar. BoxWithConstraints then gives us the post-inset content width —
      // exactly the space we're deciding whether to split into two panes.
      BoxWithConstraints(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        val expanded = maxWidth >= EXPANDED_WIDTH

        // Carry the current screen across a layout flip so unfolding while
        // viewing terminal X keeps X open (and vice-versa).
        LaunchedEffect(expanded) {
          if (expanded) {
            detail = backStack.lastOrNull()?.takeUnless { it is Screen.SessionList }
          } else {
            val current = detail
            backStack.clear()
            backStack.add(Screen.SessionList)
            if (current != null && current !is Screen.SessionList) backStack.add(current)
          }
        }

        // A notification tap routes straight to that session's terminal, in
        // whichever layout is active.
        LaunchedEffect(pendingSessionId) {
          val target = pendingSessionId ?: return@LaunchedEffect
          if (manager.sessionMetadata(target) != null) {
            val terminal = Screen.Terminal(target)
            if (expanded) {
              detail = terminal
            } else if (backStack.lastOrNull() != terminal) {
              backStack.add(terminal)
            }
          }
          onPendingConsumed()
        }

        if (expanded) {
          // Hardware back closes a secondary screen (New session / Hosts /
          // Settings) back to the empty pane; terminals don't trap back.
          BackHandler(enabled = detail != null && detail !is Screen.Terminal) { detail = null }

          val sidebarNav = TetherNav(
            open = { detail = it },
            replace = { detail = it },
            back = { detail = null },
          )

          ExpandedLayout(
            sidebar = {
              ScreenContent(
                screen = Screen.SessionList,
                nav = sidebarNav,
                service = service,
                sessions = sessions,
                theme = theme,
                selectedSessionId = (detail as? Screen.Terminal)?.sessionId,
                sessionListQuery = sessionListQuery,
                onSessionListQueryChange = { sessionListQuery = it },
                fontSize = fontSize,
                themeName = themeName,
                onThemeChange = { themeName = it; settings.setThemeName(it) },
                onFontSizeChange = { fontSize = it; settings.setFontSize(it) },
                notificationsEnabled = notificationsEnabled,
                onNotificationsChange = { notificationsEnabled = it; service.setNotificationsEnabled(it) },
                ensureForeground = ::ensureForeground,
              )
            },
            detail = {
              val current = detail
              if (current == null || current is Screen.SessionList) {
                EmptyDetailPane()
              } else {
                ScreenContent(
                  screen = current,
                  nav = sidebarNav,
                  service = service,
                  sessions = sessions,
                  theme = theme,
                  selectedSessionId = null,
                  sessionListQuery = sessionListQuery,
                  onSessionListQueryChange = { sessionListQuery = it },
                  fontSize = fontSize,
                  themeName = themeName,
                  onThemeChange = { themeName = it; settings.setThemeName(it) },
                  onFontSizeChange = { fontSize = it; settings.setFontSize(it) },
                  notificationsEnabled = notificationsEnabled,
                  onNotificationsChange = { notificationsEnabled = it; service.setNotificationsEnabled(it) },
                  ensureForeground = ::ensureForeground,
                )
              }
            },
          )
        } else {
          BackHandler(enabled = backStack.size > 1) { pop() }

          val stackNav = TetherNav(
            open = { backStack.add(it) },
            replace = { screen ->
              backStack.removeAt(backStack.lastIndex)
              backStack.add(screen)
            },
            back = { pop() },
          )

          ScreenContent(
            screen = backStack.last(),
            nav = stackNav,
            service = service,
            sessions = sessions,
            theme = theme,
            selectedSessionId = null,
            sessionListQuery = sessionListQuery,
            onSessionListQueryChange = { sessionListQuery = it },
            fontSize = fontSize,
            themeName = themeName,
            onThemeChange = { themeName = it; settings.setThemeName(it) },
            onFontSizeChange = { fontSize = it; settings.setFontSize(it) },
            notificationsEnabled = notificationsEnabled,
            onNotificationsChange = { notificationsEnabled = it; service.setNotificationsEnabled(it) },
            ensureForeground = ::ensureForeground,
          )
        }
      }
    }
  }
}

/**
 * Renders a single [Screen]. The one definition per destination is shared by
 * both layouts; navigation differs only through [nav] (push/pop vs detail-pane
 * selection). Per-session actions (rename/disconnect/reconnect/remove) talk to
 * the [com.tether.go.session.SessionManager] directly and are identical in
 * either layout.
 */
@Composable
private fun ScreenContent(
  screen: Screen,
  nav: TetherNav,
  service: SessionService,
  sessions: List<SessionUiModel>,
  theme: TetherTheme,
  selectedSessionId: String?,
  sessionListQuery: SessionListQuery,
  onSessionListQueryChange: (SessionListQuery) -> Unit,
  fontSize: Int,
  themeName: String,
  onThemeChange: (String) -> Unit,
  onFontSizeChange: (Int) -> Unit,
  notificationsEnabled: Boolean,
  onNotificationsChange: (Boolean) -> Unit,
  ensureForeground: () -> Unit,
) {
  val manager = service.sessionManager
  val withCredentials = rememberCredentialAction()
  when (screen) {
    Screen.SessionList -> SessionListScreen(
      sessions = sessions,
      onOpenSession = nav.openSession,
      onNewSession = nav.newSession,
      onOpenHosts = nav.openHosts,
      onOpenSettings = nav.openSettings,
      onRename = { id, label -> manager.rename(id, label) },
      onDisconnect = { manager.disconnect(it) },
      onReconnect = { id ->
        withCredentials {
          ensureForeground()
          manager.reconnect(id, appearanceFor(theme), DEFAULT_TERMINAL_SIZE)
        }
      },
      onRemove = { manager.removeSession(it) },
      onSetMuted = { id, muted -> manager.setMuted(id, muted) },
      canReconnect = { manager.canReconnectSilently(it) },
      query = sessionListQuery,
      onQueryChange = onSessionListQueryChange,
      hosts = service.hostStore.loadHosts(),
      onOpenHostChats = { nav.open(Screen.HostChats(it)) },
      onAddHost = { nav.open(Screen.HostEditor(hostId = null)) },
      selectedSessionId = selectedSessionId,
    )

    is Screen.NewSession -> NewSessionScreen(
      launchDefaultsStore = service.settings.launchDefaults,
      hostStore = service.hostStore,
      privateKeyStore = service.privateKeyStore,
      passwordStore = service.passwordStore,
      onCancel = nav.back,
      onStart = { draft, auth ->
        ensureForeground()
        manager.createSession(draft, auth, appearanceFor(theme), DEFAULT_TERMINAL_SIZE).fold(
          onSuccess = { id -> nav.onSessionCreated(id); null },
          onFailure = { error -> error.message ?: "Session could not be launched" },
        )
      },
      initialHostId = screen.hostId,
      initialWorkingDir = screen.workingDir,
    )

    is Screen.Terminal -> TerminalScreen(
      sessionId = screen.sessionId,
      manager = manager,
      fontSize = fontSize,
      onBack = nav.back,
      onEnsureForeground = ensureForeground,
    )

    Screen.Hosts -> HostsScreen(
      hostStore = service.hostStore,
      privateKeyStore = service.privateKeyStore,
      passwordStore = service.passwordStore,
      onBack = nav.back,
      onAddHost = { nav.open(Screen.HostEditor(hostId = null)) },
      onEditHost = { nav.open(Screen.HostEditor(it)) },
      onOpenHost = { nav.open(Screen.HostChats(it)) },
    )

    is Screen.HostEditor -> HostEditorScreen(
      hostId = screen.hostId,
      hostStore = service.hostStore,
      privateKeyStore = service.privateKeyStore,
      passwordStore = service.passwordStore,
      onCancel = nav.back,
      // A new host goes straight to its chats; an edit returns where it came from.
      onSaved = { id -> if (screen.hostId == null) nav.replace(Screen.HostChats(id)) else nav.back() },
    )

    is Screen.HostChats -> {
      var launchFlags by remember { mutableStateOf(service.settings.chatLaunchFlags()) }
      // Keyed by host so an edited host (new endpoint/credentials) reloads.
      key(screen.hostId, service.hostStore.loadHosts().firstOrNull { it.id == screen.hostId }) {
        HostChatsScreen(
          hostId = screen.hostId,
          hostStore = service.hostStore,
          passwordStore = service.passwordStore,
          authResolver = service.authResolver,
          commandRunner = service.commandRunner,
          sessions = sessions,
          launchFlags = launchFlags,
          onLaunchFlagsChange = { launchFlags = it; service.settings.setChatLaunchFlags(it) },
          onBack = nav.back,
          onEditHost = { nav.open(Screen.HostEditor(screen.hostId)) },
          onNewSession = { nav.open(Screen.NewSession(hostId = screen.hostId)) },
          onOpenSession = nav.openSession,
          onStart = { draft, auth ->
            ensureForeground()
            // Chat launches carry only fixed flag chips, so launch validation
            // cannot reject them in practice; a failure leaves the list open.
            // Push (not replace) so back from the terminal returns to the chat list.
            manager.createSession(draft, auth, appearanceFor(theme), DEFAULT_TERMINAL_SIZE)
              .onSuccess(nav.openSession)
          },
        )
      }
    }

    Screen.Settings -> SettingsScreen(
      launchDefaultsStore = service.settings.launchDefaults,
      currentThemeName = themeName,
      onThemeChange = onThemeChange,
      fontSize = fontSize,
      onFontSizeChange = onFontSizeChange,
      notificationsEnabled = notificationsEnabled,
      onNotificationsChange = onNotificationsChange,
      appVersion = APP_VERSION,
      onBack = nav.back,
    )
  }
}

/** Unwrap the (possibly themed/wrapped) Compose context to its host [Activity]. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
