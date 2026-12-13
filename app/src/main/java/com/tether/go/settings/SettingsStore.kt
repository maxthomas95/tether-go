package com.tether.go.settings

import android.content.Context

/**
 * Phone-local app preferences: theme, terminal font size, notifications, and
 * chat launch flags. Launch defaults are saved only on explicit user intent.
 */
class SettingsStore(context: Context) {
  private val prefs = context.applicationContext
    .getSharedPreferences("tether_go_settings", Context.MODE_PRIVATE)

  val launchDefaults: LaunchDefaultsStore = SharedPreferencesLaunchDefaultsStore(context)

  fun themeName(): String = prefs.getString(KEY_THEME, null) ?: DEFAULT_THEME

  fun setThemeName(name: String) {
    prefs.edit().putString(KEY_THEME, name).apply()
  }

  fun fontSize(): Int = prefs.getInt(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)

  fun setFontSize(size: Int) {
    prefs.edit().putInt(KEY_FONT_SIZE, size.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)).apply()
  }

  fun notificationsEnabled(): Boolean = prefs.getBoolean(KEY_NOTIFICATIONS, true)

  fun setNotificationsEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply()
  }

  /** Whether remote programs may put text on the clipboard (OSC 52). */
  fun terminalClipboardEnabled(): Boolean = prefs.getBoolean(KEY_TERMINAL_CLIPBOARD, true)

  fun setTerminalClipboardEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_TERMINAL_CLIPBOARD, enabled).apply()
  }

  /** Whether the quick bar's "more keys" panel is open. */
  fun quickBarMoreKeys(): Boolean = prefs.getBoolean(KEY_QUICK_BAR_MORE_KEYS, false)

  fun setQuickBarMoreKeys(shown: Boolean) {
    prefs.edit().putBoolean(KEY_QUICK_BAR_MORE_KEYS, shown).apply()
  }

  /** Whether the session sidebar is collapsed to a rail on wide windows. */
  fun sidebarCollapsed(): Boolean = prefs.getBoolean(KEY_SIDEBAR_COLLAPSED, false)

  fun setSidebarCollapsed(collapsed: Boolean) {
    prefs.edit().putBoolean(KEY_SIDEBAR_COLLAPSED, collapsed).apply()
  }

  /** Host groups the user folded away in the session list. */
  fun collapsedHosts(): Set<String> = prefs.getStringSet(KEY_COLLAPSED_HOSTS, emptySet()).orEmpty().toSet()

  fun setCollapsedHosts(hosts: Set<String>) {
    prefs.edit().putStringSet(KEY_COLLAPSED_HOSTS, hosts.toSet()).apply()
  }

  /** Claude flags applied when resuming or starting chats from a host's chat list. */
  fun chatLaunchFlags(): Set<String> =
    prefs.getStringSet(KEY_CHAT_LAUNCH_FLAGS, null)?.toSet() ?: emptySet()

  fun setChatLaunchFlags(flags: Set<String>) {
    prefs.edit().putStringSet(KEY_CHAT_LAUNCH_FLAGS, flags).apply()
  }

  companion object {
    const val DEFAULT_THEME = "mocha"
    const val DEFAULT_FONT_SIZE = 13
    const val MIN_FONT_SIZE = 8
    const val MAX_FONT_SIZE = 22
    private const val KEY_THEME = "theme"
    private const val KEY_FONT_SIZE = "font_size"
    private const val KEY_NOTIFICATIONS = "notifications_enabled"
    private const val KEY_CHAT_LAUNCH_FLAGS = "chat_launch_flags"
    private const val KEY_SIDEBAR_COLLAPSED = "sidebar_collapsed"
    // A new key for the redesigned bar: it starts collapsed whatever the old
    // second-row choice was.
    private const val KEY_QUICK_BAR_MORE_KEYS = "quick_bar_more_keys"
    private const val KEY_TERMINAL_CLIPBOARD = "terminal_clipboard"
    private const val KEY_COLLAPSED_HOSTS = "collapsed_hosts"
  }
}
