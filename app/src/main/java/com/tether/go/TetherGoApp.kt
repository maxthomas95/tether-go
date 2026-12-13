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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.tether.go.session.AttentionQueue
import com.tether.go.session.SessionListQuery
import com.tether.go.session.SessionUiModel
import com.tether.go.session.TerminalAppearance
import com.tether.go.ui.components.SessionSwitcherSheet
import com.tether.go.ui.fold.EXPANDED_WIDTH_DP
import com.tether.go.ui.fold.SplitView
import com.tether.go.ui.fold.WindowPosture
import com.tether.go.ui.fold.WorkspaceShortcut
import com.tether.go.ui.fold.reconcile
import com.tether.go.ui.fold.rememberHinge
import com.tether.go.ui.fold.resolvePosture
import com.tether.go.ui.fold.splitAtHinge
import com.tether.go.ui.fold.workspaceShortcutFor
import com.tether.go.ui.nav.Screen
import com.tether.go.ui.screens.EmptyDetailPane
import com.tether.go.ui.screens.ExpandedLayout
import com.tether.go.ui.screens.HostChatsScreen
import com.tether.go.ui.screens.HostEditorScreen
import com.tether.go.ui.screens.HostsScreen
import com.tether.go.ui.screens.NewSessionScreen
import com.tether.go.ui.screens.SESSION_RAIL_WIDTH
import com.tether.go.ui.screens.SessionListScreen
import com.tether.go.ui.screens.SessionRail
import com.tether.go.ui.screens.SessionSwitching
import com.tether.go.ui.screens.SettingsScreen
import com.tether.go.ui.screens.SplitActions
import com.tether.go.ui.screens.TabletopTerminal
import com.tether.go.ui.screens.TerminalScreen
import com.tether.go.ui.screens.TerminalWorkspace
import com.tether.go.ui.security.rememberCredentialAction
import com.tether.go.ui.theme.TetherGoTheme
import com.tether.go.ui.theme.TetherTheme
import com.tether.go.ui.theme.TetherThemes
import org.connectbot.terminal.TerminalDimensions

private const val APP_VERSION = "v0.1.0"
private val DEFAULT_TERMINAL_SIZE = TerminalDimensions(rows = 32, columns = 96)
private val SIDEBAR_WIDTH = 320.dp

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

/** What the session switcher was opened to do. */
private sealed interface SessionPick {
  /** Show the picked session where [fromSessionId] is now. */
  data class Replace(val fromSessionId: String) : SessionPick

  /** Open the picked session in a second pane beside [focusedSessionId]. */
  data class OpenBeside(val focusedSessionId: String) : SessionPick
}

/**
 * Application root. Reads the stores and [com.tether.go.session.SessionManager]
 * from the bound [SessionService] (the process-scoped owner), tracks the
 * selected theme/font, and lays the app out for the window's posture
 * ([resolvePosture]):
 *  - **compact** (cover screen, slab phones): the single-column back stack;
 *  - **expanded** (unfolded flat, tablets): the session sidebar, which can
 *    collapse to a rail, beside a detail pane that holds one terminal or two;
 *  - **book** (half open, fold vertical): the same two panes meeting at the fold;
 *  - **tabletop** (half open, fold horizontal): a terminal above the fold and a
 *    control deck below it.
 *
 * Navigation always points at one focused session. One back stack records
 * what is open for every layout, and a split only remembers the focused
 * session's companion, so folding and unfolding keep what you were looking
 * at with no hand-off between layouts. The
 * activity is not recreated: `MainActivity` declares the relevant
 * `configChanges`. Connect actions promote the service to the foreground so
 * sessions survive backgrounding.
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
  var sidebarCollapsed by remember { mutableStateOf(settings.sidebarCollapsed()) }
  var terminalClipboard by remember { mutableStateOf(service.terminalClipboardEnabled()) }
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
    // Hoisted above the layout choice so it survives a fold/unfold (which only
    // reconfigures, never recreates, the activity). `backStack` is the one
    // record of what is open: compact shows its top, and a wide window shows
    // its top in the detail pane (the empty placeholder when that is the
    // list). `split` is the focused session's companion on a wide window.
    // A reopened activity starts from the arrangement the process remembers.
    val workspace = service.workspace
    val restored: Screen? = remember {
      workspace.focusedSessionId
        ?.takeIf { manager.sessionMetadata(it) != null }
        ?.let { Screen.Terminal(it) }
    }
    val backStack = remember {
      mutableStateListOf<Screen>(Screen.SessionList).apply { restored?.let { add(it) } }
    }
    var split by remember { mutableStateOf(workspace.split.takeIf { restored != null }) }
    var picker by remember { mutableStateOf<SessionPick?>(null) }
    var lastFocusedId by remember { mutableStateOf<String?>(null) }
    val hinge = rememberHinge()
    val density = LocalDensity.current
    var contentOrigin by remember { mutableStateOf(IntOffset.Zero) }
    // Set by the layout below; the key handler sits above it in the tree.
    val shortcutHandler = remember { mutableStateOf<(WorkspaceShortcut) -> Boolean>({ false }) }

    fun pop() {
      if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** Put [screen] in the wide detail pane; null empties it. */
    fun setDetail(screen: Screen?) {
      backStack.clear()
      backStack.add(Screen.SessionList)
      if (screen != null && screen !is Screen.SessionList) backStack.add(screen)
    }

    Surface(
      modifier = Modifier
        .fillMaxSize()
        .onPreviewKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          val shortcut = workspaceShortcutFor(
            keyCode = event.key.nativeKeyCode,
            ctrl = event.isCtrlPressed,
            shift = event.isShiftPressed,
            alt = event.isAltPressed,
          )
          shortcut != null && shortcutHandler.value(shortcut)
        },
      color = theme.bgPrimary,
    ) {
      // Keep the Surface full-bleed so the themed background paints behind the
      // transparent system bars, but inset the actual screen content with
      // safeDrawingPadding so nothing draws under the status bar or the gesture/
      // nav bar. BoxWithConstraints then gives us the post-inset content size,
      // and its position in the window locates the fold inside it.
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxSize()
          .safeDrawingPadding()
          .onGloballyPositioned { contentOrigin = it.positionInWindow().round() },
      ) {
        val posture = resolvePosture(maxWidth.value, hinge)
        val twoPane = maxWidth >= EXPANDED_WIDTH_DP.dp || posture == WindowPosture.Book
        val sessionIds = sessions.mapTo(HashSet()) { it.session.id }
        val current: Screen = backStack.last()
        val detail: Screen? = current.takeUnless { it is Screen.SessionList }
        val focusedId = (current as? Screen.Terminal)?.sessionId
        val activeSplit = if (twoPane && focusedId != null) split.reconcile(focusedId, sessionIds) else null
        val onScreen = setOfNotNull(focusedId, activeSplit?.companionId)
        SideEffect {
          workspace.focusedSessionId = focusedId
          workspace.split = split
        }

        // Forget a split that stopped making sense (its companion was removed,
        // or became the focused session).
        LaunchedEffect(activeSplit, twoPane, focusedId) {
          if (twoPane && focusedId != null && split != activeSplit) split = activeSplit
        }

        // On the cover screen only one half of a split fits. Moving to the
        // other half there swaps which one is remembered, so unfolding brings
        // back both.
        LaunchedEffect(focusedId) {
          val previous = lastFocusedId
          val remembered = split
          if (!twoPane && remembered != null && focusedId == remembered.companionId &&
            previous != null && previous != focusedId && previous in sessionIds
          ) {
            split = remembered.focusCompanion(previous)
          }
          if (focusedId != null) lastFocusedId = focusedId
        }

        // A removed session must not stay on screen as an empty shell.
        LaunchedEffect(sessionIds, focusedId, twoPane) {
          if (focusedId == null || focusedId in sessionIds) return@LaunchedEffect
          if (twoPane) {
            val companion = split?.companionId?.takeIf { it in sessionIds }
            split = null
            setDetail(companion?.let { Screen.Terminal(it) })
          } else {
            pop()
          }
        }

        /**
         * Show [toId] where [fromId] is (the focused pane when null). A session
         * is never shown twice: asking for the one in the other pane moves
         * focus there instead.
         */
        fun showSession(fromId: String?, toId: String) {
          if (!twoPane) {
            // Replace rather than stack terminals, so back returns to the list.
            if (backStack.lastOrNull() is Screen.Terminal) backStack.removeAt(backStack.lastIndex)
            backStack.add(Screen.Terminal(toId))
            return
          }
          val shownSplit = activeSplit
          val fromCompanion = shownSplit != null && fromId == shownSplit.companionId
          when {
            shownSplit == null || focusedId == null -> setDetail(Screen.Terminal(toId))
            toId == focusedId -> Unit
            toId == shownSplit.companionId -> if (!fromCompanion) {
              split = shownSplit.focusCompanion(focusedId)
              setDetail(Screen.Terminal(toId))
            }
            fromCompanion -> split = shownSplit.copy(companionId = toId)
            else -> setDetail(Screen.Terminal(toId))
          }
        }

        fun focusCompanion() {
          val shownSplit = activeSplit ?: return
          val focused = focusedId ?: return
          split = shownSplit.focusCompanion(focused)
          setDetail(Screen.Terminal(shownSplit.companionId))
        }

        fun openBeside(focused: String, sessionId: String) {
          if (sessionId == focused) return
          // The new session takes the second pane and the focus.
          split = SplitView(companionId = focused, companionFirst = true)
          setDetail(Screen.Terminal(sessionId))
        }

        fun toggleSidebar() {
          sidebarCollapsed = !sidebarCollapsed
          settings.setSidebarCollapsed(sidebarCollapsed)
        }

        val switching = SessionSwitching(
          sessions = sessions,
          onScreen = onScreen,
          onSwitch = ::showSession,
          onPick = { picker = SessionPick.Replace(it) },
        )

        SideEffect {
          shortcutHandler.value = { shortcut ->
            when (shortcut) {
              WorkspaceShortcut.SwitchSession -> focusedId?.let { picker = SessionPick.Replace(it) }
              WorkspaceShortcut.NextWaiting ->
                AttentionQueue.next(
                  sessions.filterNot { it.session.id in onScreen && it.session.id != focusedId },
                  currentId = focusedId,
                )?.let { showSession(focusedId, it.session.id) }
              WorkspaceShortcut.OtherPane -> focusCompanion()
              WorkspaceShortcut.ToggleSplit -> when {
                activeSplit != null -> split = null
                twoPane && focusedId != null -> picker = SessionPick.OpenBeside(focusedId)
              }
              WorkspaceShortcut.ToggleSidebar -> if (twoPane) toggleSidebar()
            }
            true
          }
        }

        // A notification tap routes straight to that session's terminal, in
        // whichever layout is active.
        LaunchedEffect(pendingSessionId) {
          val target = pendingSessionId ?: return@LaunchedEffect
          if (manager.sessionMetadata(target) != null && target != focusedId) showSession(focusedId, target)
          onPendingConsumed()
        }

        // One definition of how a screen is rendered, shared by every layout.
        val render: @Composable (Screen, TetherNav, (() -> Unit)?) -> Unit = { screen, nav, onCollapseSidebar ->
          ScreenContent(
            screen = screen,
            nav = nav,
            service = service,
            sessions = sessions,
            theme = theme,
            selectedSessionIds = if (screen is Screen.SessionList && twoPane) onScreen else emptySet(),
            onCollapseSidebar = onCollapseSidebar,
            switching = switching,
            sessionListQuery = sessionListQuery,
            onSessionListQueryChange = { sessionListQuery = it },
            fontSize = fontSize,
            themeName = themeName,
            onThemeChange = { themeName = it; settings.setThemeName(it) },
            onFontSizeChange = { fontSize = it; settings.setFontSize(it) },
            notificationsEnabled = notificationsEnabled,
            onNotificationsChange = { notificationsEnabled = it; service.setNotificationsEnabled(it) },
            terminalClipboard = terminalClipboard,
            onTerminalClipboardChange = { terminalClipboard = it; service.setTerminalClipboardEnabled(it) },
            ensureForeground = ::ensureForeground,
          )
        }

        val tabletopFold = hinge
          ?.takeIf { posture == WindowPosture.Tabletop && focusedId != null }
          ?.let { splitAtHinge(it, contentStartPx = contentOrigin.y, contentExtentPx = constraints.maxHeight) }

        if (tabletopFold != null && focusedId != null) {
          val leave = { if (twoPane) setDetail(null) else pop() }
          BackHandler(onBack = leave)
          TabletopTerminal(
            sessionId = focusedId,
            upperHeight = with(density) { tabletopFold.firstPx.toDp() },
            foldGap = with(density) { tabletopFold.gapPx.toDp() },
            manager = manager,
            fontSize = fontSize,
            switching = switching,
            onBack = leave,
            onEnsureForeground = ::ensureForeground,
          )
        } else if (twoPane) {
          // Hardware back closes a secondary screen (New session / Hosts /
          // Settings) back to the empty pane; terminals don't trap back.
          BackHandler(enabled = detail != null && detail !is Screen.Terminal) { setDetail(null) }

          val sidebarNav = TetherNav(
            open = { screen ->
              if (screen is Screen.Terminal) showSession(focusedId, screen.sessionId) else setDetail(screen)
            },
            replace = { setDetail(it) },
            back = { setDetail(null) },
          )
          // In the book posture the two panes meet at the fold; flat, the
          // sidebar keeps its width or collapses to a rail.
          val bookFold = hinge
            ?.takeIf { posture == WindowPosture.Book }
            ?.let { splitAtHinge(it, contentStartPx = contentOrigin.x, contentExtentPx = constraints.maxWidth) }
          val railShown = sidebarCollapsed && bookFold == null

          ExpandedLayout(
            sidebarWidth = when {
              bookFold != null -> with(density) { bookFold.firstPx.toDp() }
              railShown -> SESSION_RAIL_WIDTH
              else -> SIDEBAR_WIDTH
            },
            dividerWidth = bookFold?.let { with(density) { it.gapPx.toDp() } }?.coerceAtLeast(1.dp) ?: 1.dp,
            sidebar = {
              if (railShown) {
                SessionRail(
                  sessions = sessions,
                  onScreen = onScreen,
                  onOpenSession = { showSession(focusedId, it) },
                  onExpand = ::toggleSidebar,
                  onNewSession = sidebarNav.newSession,
                )
              } else {
                render(Screen.SessionList, sidebarNav, (::toggleSidebar).takeIf { bookFold == null })
              }
            },
            detail = {
              val shown = detail
              when {
                shown == null || shown is Screen.SessionList -> EmptyDetailPane()
                shown is Screen.Terminal -> TerminalWorkspace(
                  focusedId = shown.sessionId,
                  split = activeSplit,
                  forceStacked = bookFold != null,
                  manager = manager,
                  fontSize = fontSize,
                  switching = switching,
                  splitActions = SplitActions(
                    onOpenSplit = { picker = SessionPick.OpenBeside(shown.sessionId) },
                    onCloseSplit = { keep ->
                      split = null
                      setDetail(Screen.Terminal(keep))
                    },
                    onFocusCompanion = ::focusCompanion,
                    onToggleOrientation = { split = activeSplit?.toggleOrientation() },
                  ),
                  onBack = { setDetail(null) },
                  onEnsureForeground = ::ensureForeground,
                )
                else -> render(shown, sidebarNav, null)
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

          render(backStack.last(), stackNav, null)
        }

        picker?.let { request ->
          val fromId = when (request) {
            is SessionPick.Replace -> request.fromSessionId
            is SessionPick.OpenBeside -> request.focusedSessionId
          }
          SessionSwitcherSheet(
            title = if (request is SessionPick.OpenBeside) "OPEN BESIDE THIS SESSION" else "SWITCH SESSION",
            sessions = sessions,
            currentId = fromId,
            disabledIds = if (request is SessionPick.OpenBeside) setOf(fromId) else emptySet(),
            onPick = { picked ->
              picker = null
              when (request) {
                is SessionPick.Replace -> if (picked != fromId) showSession(fromId, picked)
                is SessionPick.OpenBeside -> openBeside(fromId, picked)
              }
            },
            onDismiss = { picker = null },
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
  selectedSessionIds: Set<String>,
  onCollapseSidebar: (() -> Unit)?,
  switching: SessionSwitching,
  sessionListQuery: SessionListQuery,
  onSessionListQueryChange: (SessionListQuery) -> Unit,
  fontSize: Int,
  themeName: String,
  onThemeChange: (String) -> Unit,
  onFontSizeChange: (Int) -> Unit,
  notificationsEnabled: Boolean,
  onNotificationsChange: (Boolean) -> Unit,
  terminalClipboard: Boolean,
  onTerminalClipboardChange: (Boolean) -> Unit,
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
      onDuplicate = { id ->
        manager.duplicate(id)?.let { copyId ->
          nav.openSession(copyId)
          // Connect straight away when a saved credential allows it; a
          // password session shows its password prompt instead.
          if (manager.canReconnectSilently(copyId)) {
            withCredentials {
              ensureForeground()
              manager.reconnect(copyId, appearanceFor(theme), DEFAULT_TERMINAL_SIZE)
            }
          }
        }
      },
      runtimeInfo = { manager.runtimeInfo(it) },
      onDisconnectHost = { manager.disconnectHost(it) },
      onRemoveEnded = { manager.removeEnded(it) },
      query = sessionListQuery,
      onQueryChange = onSessionListQueryChange,
      hosts = service.hostStore.loadHosts(),
      onOpenHostChats = { nav.open(Screen.HostChats(it)) },
      onAddHost = { nav.open(Screen.HostEditor(hostId = null)) },
      selectedSessionIds = selectedSessionIds,
      onCollapseSidebar = onCollapseSidebar,
    )

    is Screen.NewSession -> NewSessionScreen(
      launchDefaultsStore = service.settings.launchDefaults,
      hostStore = service.hostStore,
      passwordStore = service.passwordStore,
      authResolver = service.authResolver,
      onCancel = nav.back,
      // Replace the form: the editor comes back to a fresh one with the host selected.
      onAddHost = { nav.replace(Screen.HostEditor(hostId = null, thenNewSession = true)) },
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
      switching = switching,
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
      thenNewSession = screen.thenNewSession,
      // A new host goes straight to its chats (or back to New Session when it
      // was added from there); an edit returns where it came from.
      onSaved = { id ->
        when {
          screen.thenNewSession -> nav.replace(Screen.NewSession(hostId = id))
          screen.hostId == null -> nav.replace(Screen.HostChats(id))
          else -> nav.back()
        }
      },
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
      terminalClipboard = terminalClipboard,
      onTerminalClipboardChange = onTerminalClipboardChange,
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
