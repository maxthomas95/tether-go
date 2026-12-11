package com.tether.go.ssh

/**
 * Decides which window size the remote PTY should be told about.
 *
 * The terminal view is the only source of the grid size, and it reports it
 * whenever it lays out, which is often before the shell channel is open and
 * usually never again for a reconnect of the same view. So the last requested
 * size is remembered across connection attempts: a new PTY opens at that size,
 * and a size that arrives while the channel is still opening is sent as soon
 * as it is open.
 *
 * Sizes are (rows, columns). All methods may be called from any thread.
 */
internal class RemotePtySize {
  private var requested: Pair<Int, Int>? = null
  private var remote: Pair<Int, Int>? = null
  private var open = false

  /**
   * The terminal view wants [size]. Returns the size to send to the host now,
   * or null when there is no open channel yet or the host already has it.
   */
  @Synchronized
  fun request(size: Pair<Int, Int>): Pair<Int, Int>? {
    requested = size
    if (!open || size == remote) return null
    remote = size
    return size
  }

  /** The size to open a new PTY with: the last requested one, else [fallback]. */
  @Synchronized
  fun sizeForNewPty(fallback: Pair<Int, Int>): Pair<Int, Int> = requested ?: fallback

  /**
   * The shell channel opened with a PTY of [openedWith]. Returns a size to
   * send if the terminal view asked for a different one in the meantime.
   */
  @Synchronized
  fun channelOpened(openedWith: Pair<Int, Int>): Pair<Int, Int>? {
    open = true
    remote = openedWith
    val wanted = requested ?: return null
    if (wanted == openedWith) return null
    remote = wanted
    return wanted
  }

  /** The channel is gone. The requested size is kept for the next attempt. */
  @Synchronized
  fun channelClosed() {
    open = false
    remote = null
  }
}
