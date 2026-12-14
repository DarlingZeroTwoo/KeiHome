package os.kei.hyper.home.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherTaskReturnTest {
  private val home = LauncherTask(10, 0, true)
  private val app = LauncherTask(20, 0, false)
  private val other = LauncherTask(30, 0, false)
  private val replacement = LauncherTask(40, 0, true)
  private val desktop = listOf(home, app, other)
  private val uncovered = listOf(app, other, replacement)

  @Test fun restoresOnlyTheReplacementThatUncoveredThePreviousApp() {
    assertEquals(40, replacementHome(desktop, uncovered, 0))
    assertNull(replacementHome(desktop, listOf(replacement, app), 0))
    assertNull(replacementHome(desktop, listOf(app, home), 0))
    assertNull(replacementHome(desktop + replacement, uncovered, 0))
    assertNull(replacementHome(desktop, listOf(app, replacement.copy(id = -1)), 0))
  }

  @Test fun neverStealsFocusFromAnAppOrNewTask() {
    assertNull(replacementHome(listOf(app, home), uncovered, 0))
    assertNull(replacementHome(desktop, listOf(other, app, replacement), 0))
    assertNull(replacementHome(desktop, listOf(app.copy(id = 99), replacement), 0))
  }

  @Test fun noGuessingAcrossUsersOrMissingAndAmbiguousTasks() {
    assertNull(replacementHome(desktop, uncovered, 10))
    assertNull(replacementHome(desktop, listOf(app, replacement.copy(user = 10)), 0))
    assertNull(replacementHome(desktop, uncovered + replacement.copy(id = 45), 0))
    assertNull(replacementHome(desktop, listOf(app), 0))
    assertNull(replacementHome(listOf(home), uncovered, 0))
    assertNull(replacementHome(emptyList(), uncovered, 0))
  }
}
