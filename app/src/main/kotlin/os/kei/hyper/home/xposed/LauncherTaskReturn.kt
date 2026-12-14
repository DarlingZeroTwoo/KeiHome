package os.kei.hyper.home.xposed

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.view.Display

/** Rebuilding Home can remove its root task and uncover the app behind it while asleep. */
internal data class LauncherTask(val id: Int, val user: Int, val home: Boolean)

internal fun replacementHome(before: List<LauncherTask>, after: List<LauncherTask>, user: Int): Int? {
  val original = before.firstOrNull() ?: return null
  val underlying = before.getOrNull(1) ?: return null
  if (!original.home || original.user != user || underlying.home || underlying.user != user ||
      after.firstOrNull() != underlying || after.any { it.id == original.id }) return null
  val replacement = after.singleOrNull { it.home } ?: return null
  return replacement.id.takeIf { replacement.user == user && it >= 0 && before.none { old -> old.id == it } }
}

@Suppress("DEPRECATION")
internal class LauncherTaskReturn private constructor(
  private val context: Context,
  private val manager: ActivityManager,
  private val user: Int,
  private val before: List<LauncherTask>,
) {
  @SuppressLint("MissingPermission") // Lint checks the APK manifest, not the system_server identity checked below.
  fun restoreIfUncovered(stillAsleep: () -> Boolean): Boolean {
    val id = replacementHome(before, snapshot(manager), user) ?: return false
    // Only the system_server monitor may restore tasks. The app requests no task permission.
    if (context.checkSelfPermission(Manifest.permission.REORDER_TASKS) != PackageManager.PERMISSION_GRANTED) return false
    if (!stillAsleep()) return false
    manager.moveTaskToFront(id, ActivityManager.MOVE_TASK_NO_USER_ACTION)
    return true
  }

  companion object {
    fun capture(context: Context, user: Int): LauncherTaskReturn? {
      val manager = context.getSystemService(ActivityManager::class.java) ?: return null
      val before = snapshot(manager)
      if (before.firstOrNull()?.home != true || before.size < 2) return null
      return LauncherTaskReturn(context, manager, user, before)
    }

    // Read only on a pending screen-off rebuild. Unsupported framework fields skip restoration.
    private fun snapshot(manager: ActivityManager): List<LauncherTask> {
      val type = ActivityManager.RunningTaskInfo::class.java
      val display = type.getField("displayId")
      val user = type.getField("userId")
      return manager.getRunningTasks(32).filter {
        display.getInt(it) == Display.DEFAULT_DISPLAY
      }.map {
        val top = it.topActivity
        LauncherTask(it.taskId, user.getInt(it), top?.packageName == SYSTEM_LAUNCHER_PACKAGE &&
          top.className == SYSTEM_LAUNCHER_HOME_ACTIVITY && it.baseActivity == top)
      }
    }
  }
}
