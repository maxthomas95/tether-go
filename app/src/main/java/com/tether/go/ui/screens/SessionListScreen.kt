package com.tether.go.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.go.session.AttentionQueue
import com.tether.go.settings.SettingsStore
import com.tether.go.session.SessionListFilter
import com.tether.go.session.SessionListQuery
import com.tether.go.session.SessionRuntimeInfo
import com.tether.go.session.SessionStatus
import com.tether.go.session.SessionUiModel
import com.tether.go.ssh.SshHostRecord
import com.tether.go.ui.branding.TetherLogo
import com.tether.go.ui.components.CliToolChip
import com.tether.go.ui.components.SessionDetailsSheet
import com.tether.go.ui.components.StatusDot
import com.tether.go.ui.components.TetherTopBar
import com.tether.go.ui.components.TopBarTextAction
import com.tether.go.ui.theme.LocalTetherTheme
import com.tether.go.ui.theme.MonoLabel

/**
 * Home screen: the phone-owned session list. Mirrors the desktop sidebar as a
 * mobile-first list — sessions grouped by host, each with a status dot, label,
 * CLI-tool chip, working directory, and per-session actions.
 *
 * Doubles as the persistent sidebar in the expanded (two-pane) layout: pass
 * [selectedSessionId] to highlight the row whose terminal is open in the detail
 * pane. When `null` (the phone default) no row is highlighted, so the single-
 * column look is unchanged.
 */
@Composable
fun SessionListScreen(
  sessions: List<SessionUiModel>,
  onOpenSession: (String) -> Unit,
  onNewSession: () -> Unit,
  onOpenHosts: () -> Unit,
  onOpenSettings: () -> Unit,
  onRename: (String, String) -> Unit,
  onDisconnect: (String) -> Unit,
  onReconnect: (String) -> Unit,
  onRemove: (String) -> Unit,
  onSetMuted: (String, Boolean) -> Unit,
  canReconnect: (String) -> Boolean,
  query: SessionListQuery,
  onQueryChange: (SessionListQuery) -> Unit,
  hosts: List<SshHostRecord> = emptyList(),
  onOpenHostChats: (String) -> Unit = {},
  onAddHost: () -> Unit = {},
  selectedSessionIds: Set<String> = emptySet(),
  onCollapseSidebar: (() -> Unit)? = null,
  onDuplicate: (String) -> Unit = {},
  runtimeInfo: (String) -> SessionRuntimeInfo? = { null },
  onDisconnectHost: (String) -> Unit = {},
  onRemoveEnded: (String) -> Unit = {},
) {
  val theme = LocalTetherTheme.current
  val context = LocalContext.current
  val settings = remember(context) { SettingsStore(context) }
  var collapsedHosts by remember { mutableStateOf(settings.collapsedHosts()) }
  var renameTarget by remember { mutableStateOf<SessionUiModel?>(null) }
  var detailsId by remember { mutableStateOf<String?>(null) }
  var removeEndedHost by remember { mutableStateOf<String?>(null) }
  val visibleSessions = remember(sessions, query) {
    query.search(sessions, session = { it.session }, status = { it.status })
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(theme.bgPrimary),
  ) {
    TetherTopBar(
      title = "Tether Go",
      showLogo = true,
      actions = {
        TopBarTextAction(label = "Hosts", onClick = onOpenHosts)
        TopBarTextAction(label = "Settings", onClick = onOpenSettings)
        if (onCollapseSidebar != null) {
          TopBarTextAction(label = "«", onClick = onCollapseSidebar)
        }
      },
    )

    Button(
      onClick = onNewSession,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      shape = RoundedCornerShape(10.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = theme.accent,
        contentColor = theme.btnPrimaryText,
      ),
    ) {
      Text(text = "+  New session", fontWeight = FontWeight.SemiBold)
    }

    HostsStrip(hosts = hosts, onOpenHostChats = onOpenHostChats, onAddHost = onAddHost)

    if (sessions.isEmpty()) {
      EmptySessions(onNewSession = onNewSession)
    } else {
      SessionSearchControls(query = query, onQueryChange = onQueryChange)
      if (visibleSessions.isEmpty()) {
        NoMatchingSessions(onClearFilters = { onQueryChange(SessionListQuery()) })
      } else {
        // Keep fuzzy search results flat and ranked; regrouping by host would
        // hide the best match. An empty search retains the familiar host groups.
        // Sessions waiting on the user lead the list, longest wait first, so
        // the cover screen opens on what needs a reply. Search results and the
        // Waiting filter already rank or select them, so they stay as they
        // are; so do sessions already open beside the list, which would
        // otherwise jump around as the user answers them.
        val needsYou = if (query.isSearching || query.filter != SessionListFilter.All) {
          emptyList()
        } else {
          AttentionQueue.waitingElsewhere(visibleSessions, selectedSessionIds)
        }
        val needsYouIds = needsYou.mapTo(HashSet()) { it.session.id }
        val groups = if (query.isSearching) {
          mapOf(null to visibleSessions)
        } else {
          visibleSessions.filterNot { it.session.id in needsYouIds }.groupBy { it.session.host }
        }
        val sessionCard: @Composable (SessionUiModel) -> Unit = { model ->
          SessionCard(
            model = model,
            canReconnect = canReconnect(model.session.id),
            selected = model.session.id in selectedSessionIds,
            onOpen = { onOpenSession(model.session.id) },
            onRename = { renameTarget = model },
            onDisconnect = { onDisconnect(model.session.id) },
            onReconnect = { onReconnect(model.session.id) },
            onRemove = { onRemove(model.session.id) },
            onToggleMuted = { onSetMuted(model.session.id, !model.session.notificationsMuted) },
            onShowDetails = { detailsId = model.session.id },
            onDuplicate = { onDuplicate(model.session.id) },
          )
        }
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (needsYou.isNotEmpty()) {
            item(key = "header-needs-you") { NeedsYouHeader(count = needsYou.size) }
            items(needsYou, key = { it.session.id }) { model -> sessionCard(model) }
          }
          groups.forEach { (host, hostSessions) ->
            val collapsed = host != null && host in collapsedHosts
            if (host != null) {
              item(key = "header-$host") {
                SessionGroupHeader(
                  host = host,
                  activeCount = hostSessions.count { it.status.isLive },
                  total = hostSessions.size,
                  collapsed = collapsed,
                  onToggleCollapsed = {
                    collapsedHosts = if (collapsed) collapsedHosts - host else collapsedHosts + host
                    settings.setCollapsedHosts(collapsedHosts)
                  },
                  onDisconnectAll = { onDisconnectHost(host) },
                  onRemoveEnded = { removeEndedHost = host },
                )
              }
            }
            if (!collapsed) {
              items(hostSessions, key = { it.session.id }) { model -> sessionCard(model) }
            }
          }
        }
      }
    }
  }

  // Looked up live so the sheet follows status changes and closes if the
  // session is removed.
  detailsId?.let { id ->
    val model = sessions.firstOrNull { it.session.id == id }
    if (model == null) {
      detailsId = null
    } else {
      SessionDetailsSheet(model = model, runtimeInfo = { runtimeInfo(id) }, onDismiss = { detailsId = null })
    }
  }

  removeEndedHost?.let { host ->
    val ended = sessions.count { it.session.host == host && !it.status.isLive }
    AlertDialog(
      onDismissRequest = { removeEndedHost = null },
      title = { Text("Remove ended sessions?") },
      text = {
        Text(
          "This removes $ended saved ${if (ended == 1) "session" else "sessions"} on $host that " +
            "${if (ended == 1) "is" else "are"} not connected. Nothing on the host is touched, " +
            "and conversations can still be resumed from the host's chat list.",
        )
      },
      confirmButton = {
        TextButton(onClick = { onRemoveEnded(host); removeEndedHost = null }) {
          Text("Remove", color = theme.statusDead)
        }
      },
      dismissButton = { TextButton(onClick = { removeEndedHost = null }) { Text("Cancel") } },
    )
  }

  renameTarget?.let { target ->
    RenameDialog(
      currentLabel = target.session.label,
      onDismiss = { renameTarget = null },
      onConfirm = { newLabel ->
        onRename(target.session.id, newLabel)
        renameTarget = null
      },
    )
  }
}

/**
 * Saved hosts as quick entry points to their Claude chats. With no hosts yet
 * it shows a single "add the machine you run Claude on" card.
 */
@Composable
private fun HostsStrip(
  hosts: List<SshHostRecord>,
  onOpenHostChats: (String) -> Unit,
  onAddHost: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  Text(
    text = "HOSTS · RESUME CLAUDE CHATS",
    color = theme.textSecondary,
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.SemiBold,
    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
  )
  LazyRow(
    contentPadding = PaddingValues(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.padding(bottom = 4.dp),
  ) {
    items(hosts, key = { it.id }) { host ->
      HostTile(
        title = host.title,
        detail = host.displayName,
        action = "Chats ›",
        onClick = { onOpenHostChats(host.id) },
      )
    }
    item(key = "add-host") {
      HostTile(
        title = if (hosts.isEmpty()) "Add your VM" else "Add host",
        detail = if (hosts.isEmpty()) "Browse & resume its chats" else "SSH host",
        action = "+ Add",
        onClick = onAddHost,
        dashed = true,
      )
    }
  }
}

@Composable
private fun HostTile(
  title: String,
  detail: String,
  action: String,
  onClick: () -> Unit,
  dashed: Boolean = false,
) {
  val theme = LocalTetherTheme.current
  val shape = RoundedCornerShape(12.dp)
  Column(
    modifier = Modifier
      .width(176.dp)
      .clip(shape)
      .clickable(onClick = onClick)
      .background(if (dashed) theme.bgPrimary else theme.bgSidebar, shape)
      .border(1.dp, if (dashed) theme.border else theme.bgSidebar, shape)
      .padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    Text(
      title,
      color = theme.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      detail,
      color = theme.textMuted,
      style = MonoLabel.copy(fontSize = 11.sp),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      action,
      color = theme.accent,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(top = 6.dp),
    )
  }
}

@Composable
private fun SessionSearchControls(
  query: SessionListQuery,
  onQueryChange: (SessionListQuery) -> Unit,
) {
  val theme = LocalTetherTheme.current
  Column(modifier = Modifier.padding(horizontal = 12.dp)) {
    OutlinedTextField(
      value = query.text,
      onValueChange = { onQueryChange(query.copy(text = it)) },
      label = { Text("Search sessions") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
      trailingIcon = if (query.text.isNotEmpty()) {
        { TextButton(onClick = { onQueryChange(query.copy(text = "")) }) { Text("Clear") } }
      } else {
        null
      },
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = theme.accent,
        cursorColor = theme.accent,
        focusedLabelColor = theme.accent,
      ),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = query.filter == SessionListFilter.All,
        onClick = { onQueryChange(query.copy(filter = SessionListFilter.All)) },
        label = { Text("All") },
      )
      FilterChip(
        selected = query.filter == SessionListFilter.Waiting,
        onClick = { onQueryChange(query.copy(filter = SessionListFilter.Waiting)) },
        label = { Text("Waiting") },
      )
    }
  }
}

@Composable
private fun NeedsYouHeader(count: Int) {
  val theme = LocalTetherTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 8.dp, bottom = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = "NEEDS YOU",
      color = theme.statusWaiting,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = "$count waiting",
      color = theme.statusWaiting,
      style = MaterialTheme.typography.labelSmall,
    )
  }
}

/** What a host group's header says about its sessions. */
internal fun groupSummary(activeCount: Int, total: Int, collapsed: Boolean): String = when {
  // A folded group hides its cards, so the header carries both numbers.
  collapsed && activeCount > 0 -> "$total ${if (total == 1) "session" else "sessions"} · $activeCount active"
  collapsed -> "$total saved"
  activeCount > 0 -> "$activeCount active"
  else -> "$total saved"
}

@Composable
private fun SessionGroupHeader(
  host: String,
  activeCount: Int,
  total: Int,
  collapsed: Boolean,
  onToggleCollapsed: () -> Unit,
  onDisconnectAll: () -> Unit,
  onRemoveEnded: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  var menuOpen by remember { mutableStateOf(false) }
  val endedCount = total - activeCount
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(8.dp))
        .clickable(
          onClickLabel = if (collapsed) "Show sessions on $host" else "Hide sessions on $host",
          onClick = onToggleCollapsed,
        )
        .padding(vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (collapsed) "▸" else "▾",
        color = theme.textMuted,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.width(18.dp),
      )
      Text(
        text = host.uppercase(),
        color = theme.textSecondary,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = groupSummary(activeCount, total, collapsed),
        color = theme.textMuted,
        style = MaterialTheme.typography.labelSmall,
      )
    }
    Box {
      Text(
        text = "⋮",
        color = theme.textMuted,
        fontSize = 18.sp,
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClickLabel = "Actions for sessions on $host") { menuOpen = true }
          .padding(horizontal = 10.dp, vertical = 4.dp),
      )
      DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
        DropdownMenuItem(
          text = { Text(if (collapsed) "Show sessions" else "Hide sessions") },
          onClick = { menuOpen = false; onToggleCollapsed() },
        )
        DropdownMenuItem(
          text = { Text("Disconnect all") },
          enabled = activeCount > 0,
          onClick = { menuOpen = false; onDisconnectAll() },
        )
        DropdownMenuItem(
          text = { Text("Remove ended…", color = if (endedCount > 0) theme.statusDead else theme.textMuted) },
          enabled = endedCount > 0,
          onClick = { menuOpen = false; onRemoveEnded() },
        )
      }
    }
  }
}

@Composable
private fun SessionCard(
  model: SessionUiModel,
  canReconnect: Boolean,
  onOpen: () -> Unit,
  onRename: () -> Unit,
  onDisconnect: () -> Unit,
  onReconnect: () -> Unit,
  onRemove: () -> Unit,
  onToggleMuted: () -> Unit,
  onShowDetails: () -> Unit,
  onDuplicate: () -> Unit,
  selected: Boolean = false,
) {
  val theme = LocalTetherTheme.current
  val session = model.session
  val shape = RoundedCornerShape(12.dp)

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(shape)
      .clickable(onClick = onOpen)
      .background(if (selected) theme.bgActive else theme.bgSidebar, shape)
      .then(if (selected) Modifier.border(1.dp, theme.accent, shape) else Modifier)
      .padding(horizontal = 12.dp, vertical = 12.dp),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    StatusDot(status = model.status, modifier = Modifier.padding(top = 5.dp))

    Column(modifier = Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = session.label,
          color = theme.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        CliToolChip(cliTool = session.cliTool, customBinary = session.customBinary)
      }
      Spacer(Modifier.height(3.dp))
      Text(
        text = session.workingDir?.takeIf { it.isNotBlank() } ?: "~",
        color = theme.textSecondary,
        style = MonoLabel,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = session.endpointLabel,
        color = theme.textMuted,
        style = MonoLabel.copy(fontSize = 11.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      model.git?.let { git ->
        Text(
          text = git.label,
          color = if (git.isDirty) theme.statusWaiting else theme.textSecondary,
          style = MonoLabel.copy(fontSize = 11.sp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semantics { contentDescription = "Git: ${git.label}" },
        )
      }
      if (session.resumeToolSessionId != null) {
        Text("Resume by ID configured", color = theme.textMuted, style = MaterialTheme.typography.bodySmall)
      }
      if (session.notificationsMuted) {
        Text(
          text = "Notifications muted",
          color = theme.textMuted,
          style = MaterialTheme.typography.labelSmall,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
      if (model.status != SessionStatus.Running) {
        Text(
          text = model.statusLine,
          color = if (model.status == SessionStatus.Error) theme.statusDead else theme.textMuted,
          style = MaterialTheme.typography.labelSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
    }

    SessionCardMenu(
      status = model.status,
      canReconnect = canReconnect,
      notificationsMuted = session.notificationsMuted,
      onRename = onRename,
      onDisconnect = onDisconnect,
      onReconnect = onReconnect,
      onRemove = onRemove,
      onToggleMuted = onToggleMuted,
      onShowDetails = onShowDetails,
      onDuplicate = onDuplicate,
    )
  }
}

@Composable
private fun SessionCardMenu(
  status: SessionStatus,
  canReconnect: Boolean,
  notificationsMuted: Boolean,
  onRename: () -> Unit,
  onDisconnect: () -> Unit,
  onReconnect: () -> Unit,
  onRemove: () -> Unit,
  onToggleMuted: () -> Unit,
  onShowDetails: () -> Unit,
  onDuplicate: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  var expanded by remember { mutableStateOf(false) }

  Box {
    Text(
      text = "⋮",
      color = theme.textMuted,
      fontSize = 20.sp,
      modifier = Modifier
        .clip(RoundedCornerShape(8.dp))
        .clickable { expanded = true }
        .padding(horizontal = 8.dp, vertical = 2.dp),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      DropdownMenuItem(
        text = { Text("Details") },
        onClick = { expanded = false; onShowDetails() },
      )
      DropdownMenuItem(
        text = { Text("Rename") },
        onClick = { expanded = false; onRename() },
      )
      DropdownMenuItem(
        text = { Text("Duplicate") },
        onClick = { expanded = false; onDuplicate() },
      )
      DropdownMenuItem(
        text = { Text(if (notificationsMuted) "Unmute notifications" else "Mute notifications") },
        onClick = { expanded = false; onToggleMuted() },
      )
      if (status.isLive) {
        DropdownMenuItem(
          text = { Text("Disconnect") },
          onClick = { expanded = false; onDisconnect() },
        )
      } else if (canReconnect) {
        DropdownMenuItem(
          text = { Text("Reconnect") },
          onClick = { expanded = false; onReconnect() },
        )
      }
      DropdownMenuItem(
        text = { Text("Remove", color = theme.statusDead) },
        onClick = { expanded = false; onRemove() },
      )
    }
  }
}

@Composable
private fun NoMatchingSessions(onClearFilters: () -> Unit) {
  val theme = LocalTetherTheme.current
  Column(
    modifier = Modifier.fillMaxSize().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(
      text = "No matching sessions",
      color = theme.textPrimary,
      style = MaterialTheme.typography.titleMedium,
    )
    Spacer(Modifier.height(8.dp))
    Text(
      text = "Try another search or switch to All.",
      color = theme.textMuted,
      style = MaterialTheme.typography.bodyMedium,
    )
    TextButton(onClick = onClearFilters) { Text("Clear search and filters") }
  }
}

@Composable
private fun RenameDialog(
  currentLabel: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  val theme = LocalTetherTheme.current
  var label by remember { mutableStateOf(currentLabel) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename session") },
    text = {
      OutlinedTextField(
        value = label,
        onValueChange = { label = it },
        singleLine = true,
        label = { Text("Label") },
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = theme.accent,
          cursorColor = theme.accent,
          focusedLabelColor = theme.accent,
        ),
      )
    },
    confirmButton = {
      TextButton(enabled = label.isNotBlank(), onClick = { onConfirm(label) }) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun EmptySessions(onNewSession: () -> Unit) {
  val theme = LocalTetherTheme.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    TetherLogo(size = 72.dp)
    Spacer(Modifier.height(20.dp))
    Text(
      text = "No sessions yet",
      color = theme.textPrimary,
      style = MaterialTheme.typography.titleMedium,
    )
    Spacer(Modifier.height(8.dp))
    Text(
      text = "Start an agent CLI on a reachable SSH host and Tether Go will keep it on your phone.",
      color = theme.textMuted,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(20.dp))
    Button(
      onClick = onNewSession,
      colors = ButtonDefaults.buttonColors(
        containerColor = theme.accent,
        contentColor = theme.btnPrimaryText,
      ),
    ) {
      Text("+  New session", fontWeight = FontWeight.SemiBold)
    }
  }
}
