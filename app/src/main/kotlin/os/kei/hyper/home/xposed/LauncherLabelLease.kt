package os.kei.hyper.home.xposed

/** Only an authenticated, current native ACK can advance this lease. */
internal class LauncherLabelLease {
  private val lease = LauncherPolicyLease<Int>(
    isActiveValue = { it != 0 },
    notifyOnFirstAck = false,
  )

  fun acknowledgedMode(process: NativeMonetProcessIdentity?, now: Long, user: Int? = null): Int? =
    lease.acknowledged(process, user, now)?.and(3)

  fun acknowledgedOptions(process: NativeMonetProcessIdentity?, now: Long, user: Int): Int? =
    lease.acknowledged(process, user, now)?.ushr(2)

  fun synchronize(
    mode: Int,
    user: Int,
    now: () -> Long,
    isCurrent: () -> Boolean,
    exchange: (onWriteAttempted: () -> Unit) -> NativeMonetProcessIdentity?,
  ): Boolean {
    if (mode !in 0..63 || mode and 3 == 3 || (mode ushr 2) and 3 == 3) return false
    return lease.synchronize(mode, user, now, isCurrent, exchange)
  }
}
