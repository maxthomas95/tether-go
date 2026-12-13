package com.tether.go.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.go.cli.CliToolId
import com.tether.go.cli.CliToolRegistry
import com.tether.go.cli.GuidedLaunchFlags
import com.tether.go.cli.NativeResume
import com.tether.go.cli.SessionLaunchState
import com.tether.go.session.SessionDraft
import com.tether.go.settings.LaunchDefaultsStore
import com.tether.go.ssh.SshAuthMaterial
import com.tether.go.ssh.SshHostRecord
import com.tether.go.ssh.SshHostStore
import com.tether.go.ssh.SshPasswordStore
import com.tether.go.ssh.SshStoredAuthResolver
import com.tether.go.ui.components.CheckboxRow
import com.tether.go.ui.components.GuidedLaunchFields
import com.tether.go.ui.components.SectionHeader
import com.tether.go.ui.components.SelectableChip
import com.tether.go.ui.components.SshPasswordDialog
import com.tether.go.ui.components.TetherTextField
import com.tether.go.ui.components.TetherTopBar
import com.tether.go.ui.security.LocalCredentialUnlock
import com.tether.go.ui.theme.LocalTetherTheme
import com.tether.go.ui.theme.MonoLabel

/**
 * New Session flow: pick a saved host, then the CLI tool, a working directory,
 * common launch flags, environment variables, and a label. Builds a
 * [SessionDraft] and hands it to [onStart] with the host's stored credentials,
 * asking for its password only when none is saved.
 *
 * Sessions only run on saved hosts, as they only run in saved environments in
 * desktop Tether: a host keeps the address, sign-in and trusted host key in
 * one place, so this form never asks for connection details. With no host
 * saved it offers [onAddHost] instead. [initialHostId] / [initialWorkingDir]
 * prefill the form (e.g. "New session" from a host's chat list).
 */
@Composable
fun NewSessionScreen(
  launchDefaultsStore: LaunchDefaultsStore,
  hostStore: SshHostStore,
  passwordStore: SshPasswordStore,
  authResolver: SshStoredAuthResolver,
  onCancel: () -> Unit,
  onAddHost: () -> Unit,
  /** Returns an error message when the session could not be started, else null. */
  onStart: (SessionDraft, SshAuthMaterial) -> String?,
  initialHostId: String? = null,
  initialWorkingDir: String? = null,
) {
  val theme = LocalTetherTheme.current
  val credentialUnlock = LocalCredentialUnlock.current

  val savedHosts = remember { hostStore.loadHosts() }
  var selectedHostId by remember {
    mutableStateOf((savedHosts.firstOrNull { it.id == initialHostId } ?: savedHosts.firstOrNull())?.id)
  }
  val selectedHost = savedHosts.firstOrNull { it.id == selectedHostId }

  var launchState by remember(launchDefaultsStore) {
    mutableStateOf(SessionLaunchState(CliToolId.CLAUDE).restoreDefaults(
      runCatching { launchDefaultsStore.load(CliToolId.CLAUDE) },
    ))
  }
  val cliTool = launchState.tool
  val guidedResume = launchState.guidedResume
  val resumeId = launchState.resumeId
  val guidedSelection = launchState.selection
  var customBinary by remember { mutableStateOf("") }
  var workingDir by remember { mutableStateOf(initialWorkingDir.orEmpty()) }
  var selectedFlags by remember { mutableStateOf(setOf<String>()) }
  var extraArgs by remember { mutableStateOf("") }
  var envRows by remember { mutableStateOf(listOf<Pair<String, String>>()) }
  var label by remember { mutableStateOf("") }

  var authError by remember(selectedHostId) { mutableStateOf<String?>(null) }
  var showPasswordDialog by remember { mutableStateOf(false) }
  var starting by remember { mutableStateOf(false) }

  // Keep manual input separate: clearing controls restores it without rewriting.
  val rawFlags = selectedFlags.toList() + listOf(extraArgs).filter { it.isNotBlank() }
  val env = envRows.filter { it.first.isNotBlank() }.associate { it.first.trim() to it.second }
  fun resolveCurrentLaunch() = launchState.resolveLaunch(
    rawFlags = selectedFlags.toList() + listOf(extraArgs).filter { it.isNotBlank() },
    customBinary = customBinary,
    workingDir = workingDir,
    env = envRows.filter { it.first.isNotBlank() }.associate { it.first.trim() to it.second },
  )
  val preview = runCatching { resolveCurrentLaunch().command }
  val validationError = preview.exceptionOrNull()?.message
  val resumeIdInvalid = guidedResume && runCatching { NativeResume.validateSessionId(resumeId) }.isFailure
  var startError by remember(launchState, rawFlags, customBinary, workingDir, env) {
    mutableStateOf<String?>(null)
  }
  val canStart = selectedHost != null &&
    (cliTool != CliToolId.CUSTOM || customBinary.isNotBlank()) && preview.isSuccess && !starting

  fun launch(host: SshHostRecord, auth: SshAuthMaterial) {
    // Event callbacks can run before recomposition. Never launch a cached preview.
    if (starting) return
    starting = true
    var launched = false
    try {
      val launchProfile = runCatching { resolveCurrentLaunch().profile }.getOrElse {
        startError = it.message ?: "Session could not be launched"
        return
      }
      startError = onStart(
        SessionDraft(
          // Unnamed, a session takes its folder's name, else its host's name.
          label = label.trim().ifEmpty {
            launchProfile.workingDir.orEmpty().trim().trimEnd('/').substringAfterLast('/').ifEmpty { host.title }
          },
          hostId = host.id,
          host = host.host,
          port = host.port,
          username = host.username,
          cliTool = launchProfile.cliTool,
          customBinary = launchProfile.customBinary,
          workingDir = launchProfile.workingDir,
          flags = launchProfile.flags,
          env = launchProfile.env,
          privateKeyId = host.privateKeyId,
          resumeToolSessionId = launchProfile.resumeToolSessionId,
        ),
        auth,
      )
      launched = startError == null
    } finally {
      if (!launched) starting = false
    }
  }

  fun start() {
    val host = selectedHost ?: return
    // Validate the launch before unlocking credentials or asking for a password.
    runCatching { resolveCurrentLaunch() }.onFailure {
      startError = it.message ?: "Session could not be launched"
      return
    }
    authError = null
    fun withStoredAuth() {
      val auth = authResolver.resolve(host.id, host.privateKeyId)
      when {
        auth != null -> launch(host, auth)
        // A key-only host has nothing to fall back to.
        host.privateKeyId != null -> authError = "The private key for this host could not be read. Check it under Hosts."
        else -> showPasswordDialog = true
      }
    }
    if (authResolver.hasStoredAuth(host.id, host.privateKeyId)) {
      credentialUnlock.withCredentials(
        onUnavailable = { message ->
          if (host.privateKeyId != null) authError = message else showPasswordDialog = true
        },
      ) { withStoredAuth() }
    } else {
      showPasswordDialog = true
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(theme.bgPrimary)
      .imePadding(),
  ) {
    TetherTopBar(title = "New session", onBack = onCancel)

    if (savedHosts.isEmpty()) {
      NoHostsYet(onAddHost = onAddHost, modifier = Modifier.weight(1f))
      return@Column
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // ── Host ─────────────────────────────────────────────────────
      SectionHeader("Host")
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        savedHosts.forEach { record ->
          SelectableChip(
            label = record.title,
            selected = record.id == selectedHostId,
            onClick = { selectedHostId = record.id },
          )
        }
        SelectableChip(label = "+ Add host", selected = false, onClick = onAddHost)
      }
      selectedHost?.let { host ->
        Text(
          "${host.displayName} · ${host.signInSummary(passwordStore)}",
          color = theme.textMuted,
          style = MonoLabel,
        )
      }
      authError?.let { Text(it, color = theme.statusDead, style = MaterialTheme.typography.bodySmall) }

      // ── Launch ───────────────────────────────────────────────────
      SectionHeader("CLI tool")
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CliToolRegistry.all.forEach { def ->
          SelectableChip(def.displayName, def.id == cliTool, {
            if (launchState.tool != def.id) {
              launchState = launchState.changeTool(def.id, runCatching { launchDefaultsStore.load(def.id) })
              selectedFlags = emptySet()
            }
          })
        }
      }
      if (cliTool == CliToolId.CUSTOM) {
        TetherTextField(customBinary, { customBinary = it }, "Custom binary", modifier = Modifier.fillMaxWidth(), placeholder = "e.g. my-agent")
      }
      SectionHeader("Session launch")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectableChip("Default / manual", !guidedResume, { if (launchState.tool == cliTool) launchState = launchState.copy(guidedResume = false) })
        SelectableChip(
          "Resume by ID", guidedResume, { if (launchState.tool == cliTool) launchState = launchState.copy(guidedResume = true) },
          enabled = CliToolRegistry.byId(cliTool).supportsSessionResume,
        )
      }
      if (guidedResume) {
        TetherTextField(
          resumeId, { if (launchState.tool == cliTool) launchState = launchState.copy(resumeId = it) }, "Full native session ID",
          modifier = Modifier.fillMaxWidth(), isError = resumeIdInvalid,
        )
        Text(
          "Uses this CLI's native resume command on the selected host. Tether Go does not look up history or verify that the ID exists.",
          color = theme.textMuted, style = MaterialTheme.typography.bodySmall,
        )
      }
      if (cliTool in GuidedLaunchFlags.supportedTools) {
        SectionHeader("Guided launch settings")
        Text(
          "Starts with this CLI's saved phone-local defaults. Edits here affect only this session.",
          color = theme.textMuted, style = MaterialTheme.typography.bodySmall,
        )
        GuidedLaunchFields(cliTool, guidedSelection) {
          if (launchState.tool == cliTool) launchState = launchState.copy(selection = it)
        }
        validationError?.let {
          Text(it, color = theme.statusDead, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = {
          if (launchState.tool == cliTool) launchState = launchState.withoutDefaults()
        }) {
          Text("Use no defaults for this session")
        }
        TextButton(onClick = {
          if (launchState.tool == cliTool) {
            launchState = launchState.restoreDefaults(runCatching { launchDefaultsStore.load(cliTool) })
          }
        }) { Text("Restore saved defaults") }
        Text(
          "These actions change guided fields only. Extra arguments and the explicit resume ID stay unchanged.",
          color = theme.textMuted, style = MaterialTheme.typography.bodySmall,
        )
      }
      TetherTextField(workingDir, { workingDir = it }, "Working directory", modifier = Modifier.fillMaxWidth(), placeholder = "~ or /repo/project")

      val toolFlags = CliToolRegistry.byId(cliTool).commonFlags
      if (toolFlags.isNotEmpty()) {
        SectionHeader("Flags")
        toolFlags.forEach { flag ->
          CheckboxRow(
            checked = selectedFlags.contains(flag.flag),
            onCheckedChange = { checked ->
              if (launchState.tool == cliTool) {
                selectedFlags = if (checked) selectedFlags + flag.flag else selectedFlags - flag.flag
              }
            },
            label = flag.label,
            detail = flag.flag,
            detailMonospace = true,
          )
        }
      }
      TetherTextField(extraArgs, { extraArgs = it }, "Extra arguments", modifier = Modifier.fillMaxWidth(), placeholder = "--model opus")

      // ── Environment ──────────────────────────────────────────────
      SectionHeader("Environment variables")
      envRows.forEachIndexed { index, (k, v) ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          TetherTextField(k, { nv -> envRows = envRows.toMutableList().also { it[index] = nv to v } }, "KEY", modifier = Modifier.weight(1f))
          TetherTextField(v, { nv -> envRows = envRows.toMutableList().also { it[index] = k to nv } }, "value", modifier = Modifier.weight(1f))
          Text("✕", color = theme.textMuted, fontSize = 18.sp, modifier = Modifier
            .padding(4.dp)
            .clickable { envRows = envRows.toMutableList().also { it.removeAt(index) } })
        }
      }
      Text(
        "+ Add variable",
        color = theme.accent,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
          .padding(vertical = 4.dp)
          .clickable { envRows = envRows + ("" to "") },
      )

      // ── Label + preview ──────────────────────────────────────────
      SectionHeader("Label")
      TetherTextField(label, { label = it }, "Session label", modifier = Modifier.fillMaxWidth(), placeholder = "Optional")

      SectionHeader("Launch command")
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(theme.terminalBg, RoundedCornerShape(8.dp))
          .padding(12.dp),
      ) {
        Text(
          preview.getOrNull() ?: "Fix the launch configuration to see a preview.",
          color = theme.terminalFg, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
        )
      }
      (validationError ?: startError)?.let { error ->
        Text(error, color = theme.statusDead, style = MaterialTheme.typography.bodySmall)
      }
      Spacer(Modifier.height(12.dp))
    }

    Button(
      onClick = { start() },
      enabled = canStart,
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      shape = RoundedCornerShape(10.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = theme.accent,
        contentColor = theme.btnPrimaryText,
        disabledContainerColor = theme.bgHeader,
        disabledContentColor = theme.textMuted,
      ),
    ) {
      Text("Start session", fontWeight = FontWeight.SemiBold)
    }
  }

  val passwordHost = selectedHost
  if (showPasswordDialog && passwordHost != null) {
    SshPasswordDialog(
      host = passwordHost,
      error = null,
      onDismiss = { showPasswordDialog = false },
      onSubmit = { password, remember ->
        showPasswordDialog = false
        if (remember) {
          // Best effort: the session starts with the typed password either way.
          credentialUnlock.withCredentials { runCatching { passwordStore.savePassword(passwordHost.id, password) } }
        }
        launch(passwordHost, SshAuthMaterial.Password(password))
      },
    )
  }
}

/** How a saved host signs in, as the New Session form summarizes it. */
private fun SshHostRecord.signInSummary(passwordStore: SshPasswordStore): String = when {
  privateKeyId != null -> "private key"
  passwordStore.hasPassword(id) -> "saved password"
  else -> "asks for password"
}

/** New Session with no saved host: sessions need one, so offer to add it. */
@Composable
private fun NoHostsYet(onAddHost: () -> Unit, modifier: Modifier = Modifier) {
  val theme = LocalTetherTheme.current
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text("Add a host first", color = theme.textPrimary, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    Text(
      "Sessions run on a saved host. It keeps the address, sign-in and trusted host key " +
        "in one place, so starting a session is just picking one.",
      color = theme.textMuted,
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))
    Button(
      onClick = onAddHost,
      colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.btnPrimaryText),
    ) {
      Text("+  Add host", fontWeight = FontWeight.SemiBold)
    }
  }
}
