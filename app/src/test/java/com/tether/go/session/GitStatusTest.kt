package com.tether.go.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitStatusTest {
  @Test
  fun aCleanBranchInSyncIsJustItsName() {
    val summary = parseGitStatus(
      """
      # branch.oid 3f2a9c1d0e4b5a6978c1d2e3f4a5b6c7d8e9f0a1
      # branch.head main
      # branch.upstream origin/main
      # branch.ab +0 -0
      """.trimIndent(),
    )!!
    assertEquals("main", summary.branch)
    assertFalse(summary.isDirty)
    assertEquals("main", summary.label)
  }

  @Test
  fun changesConflictsRenamesAndUntrackedFilesAllCount() {
    val summary = parseGitStatus(
      """
      # branch.oid 3f2a9c1d0e4b5a6978c1d2e3f4a5b6c7d8e9f0a1
      # branch.head feat/pagination
      # branch.upstream origin/feat/pagination
      # branch.ab +2 -1
      1 .M N... 100644 100644 100644 aaaa bbbb src/orders.ts
      2 R. N... 100644 100644 100644 aaaa bbbb R100 src/new.ts	src/old.ts
      u UU N... 100644 100644 100644 100644 aaaa bbbb cccc src/conflict.ts
      ? notes.txt
      ! ignored.log
      """.trimIndent(),
    )!!
    assertEquals("feat/pagination", summary.branch)
    assertEquals(4, summary.changed)
    assertEquals(2, summary.ahead)
    assertEquals(1, summary.behind)
    assertEquals("feat/pagination · 4 changed · ↑2 ↓1", summary.label)
  }

  @Test
  fun aDetachedHeadShowsItsCommit() {
    val summary = parseGitStatus(
      """
      # branch.oid 3f2a9c1d0e4b5a6978c1d2e3f4a5b6c7d8e9f0a1
      # branch.head (detached)
      """.trimIndent(),
    )!!
    assertNull(summary.branch)
    assertEquals("detached 3f2a9c1", summary.label)
  }

  @Test
  fun aNewRepositoryWithNoCommitsStillHasABranch() {
    val summary = parseGitStatus("# branch.oid (initial)\n# branch.head main\n? README.md\n")!!
    assertEquals("main · 1 changed", summary.label)
    assertNull(summary.shortCommit)
  }

  @Test
  fun outputWithoutABranchHeaderIsNotARepository() {
    assertNull(parseGitStatus(""))
    assertNull(parseGitStatus("fatal: not a git repository (or any of the parent directories): .git\n"))
  }

  @Test
  fun cutOffOutputMarksTheCountAsALowerBound() {
    val summary = parseGitStatus("# branch.head main\n? a\n? b\n", truncated = true)!!
    assertTrue(summary.changedIsLowerBound)
    assertEquals("main · 2+ changed", summary.label)
  }

  @Test
  fun theCommandIsReadOnlyAndQuotesTheDirectory() {
    val plain = gitStatusCommand(null)
    assertEquals("git --no-optional-locks status --porcelain=v2 --branch 2>/dev/null", plain)
    assertEquals(plain, gitStatusCommand("  "))

    val inDir = gitStatusCommand("/srv/my app; rm -rf x")
    assertEquals("cd '/srv/my app; rm -rf x' 2>/dev/null && $plain", inDir)
    assertTrue(gitStatusCommand("~/projects/api").startsWith("cd ~/'projects/api' "))
  }
}
