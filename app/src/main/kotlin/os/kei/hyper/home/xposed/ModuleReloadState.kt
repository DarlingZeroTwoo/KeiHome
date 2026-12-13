package os.kei.hyper.home.xposed

import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import os.kei.hyper.home.status.RetirementSnapshot
import os.kei.hyper.home.status.RetirementSnapshot.Maintenance

/** Only bootstrap containers, weak references and the live host loader cross generations. */
internal class ModuleReloadState(
  private val moduleLoader: ClassLoader,
  private val label: String,
  private val cleanup: (ClassLoader) -> String,
  private val report: (String) -> Unit,
  private val collectRetired: (() -> Unit)? = null,
  private val nanoTime: () -> Long = System::nanoTime,
) {
  private var ledger = RetiredGenerationLedger.restore(null)
  @Volatile private var acceptedState: Array<Any?>? = null
  private val transferring = AtomicBoolean(false)
  @Volatile private var maintenance = ModuleRetirementMaintenance()
  @Volatile private var lastMaintenance = Maintenance.NONE

  fun snapshot(): RetirementSnapshot =
    ledger.snapshot(if (maintenance.isRunning()) Maintenance.RUNNING else lastMaintenance)

  private var lastRecoveryNanos: Long? = null
  private var maintenanceStarted = false

  fun restore(saved: Any?): Any? {
    if (saved !is Array<*> || saved.firstOrNull() != MAGIC) return saved
    require(saved.javaClass === arrayOfNulls<Any>(0).javaClass && saved.size == 3) {
      "Invalid module retirement state"
    }
    requireHostLoader(saved[1])
    ledger = RetiredGenerationLedger.restoreRequired(saved[2])
    report("adopted ${ledger.describe()}")
    return saved[1]
  }

  fun startMaintenance() {
    if (!transferring.compareAndSet(false, true)) return
    try {
      if (acceptedState == null) scheduleMaintenance()
    } finally {
      transferring.set(false)
    }
  }

  private fun scheduleMaintenance() {
    if (maintenanceStarted) return
    maintenanceStarted = true
    startSweep()
  }

  // Called with transfer admission held. Only replace a worker after its thread has exited.
  // A refused reload has no successor to run adoption maintenance.
  private fun recoverAtCapacity() {
    if (collectRetired == null || ledger.pendingCount != RetiredGenerationLedger.MAX_PENDING) return
    if (maintenance.isRunning()) return
    val now = nanoTime()
    lastRecoveryNanos?.let { if (now - it < RECOVERY_COOLDOWN_NANOS) return }
    lastRecoveryNanos = now
    maintenanceStarted = true
    maintenance = ModuleRetirementMaintenance()
    startSweep()
  }

  private fun startSweep() {
    val references = ledger.pendingReferences()
    if (references.isEmpty()) return
    if (references.size == RetiredGenerationLedger.MAX_PENDING) lastRecoveryNanos = nanoTime()
    maintenance.startWithSettle { awaitSettle ->
      for (reference in references) cleanRetiredLoader(reference)
      lastMaintenance = Maintenance.CHECKED
      if (collectRetired == null || !ledger.needsCollection()) return@startWithSettle
      // Never hold a retired loader on the caller's stack while asking ART to collect.
      if (!awaitSettle(COLLECTION_SETTLE_MILLIS) || !ledger.needsCollection()) return@startWithSettle
      requestCollection()
      // Late unregister/binder callbacks can outlive the first collection. Only try again
      // under pressure, and only if natural collection hasn't already made room.
      if (ledger.pendingCount >= HIGH_WATER && awaitSettle(TAIL_DELAY_MILLIS) &&
        ledger.pendingCount >= HIGH_WATER) {
        for (reference in ledger.pendingReferences()) cleanRetiredLoader(reference)
        if (ledger.pendingCount >= HIGH_WATER) requestCollection()
      }
    }
  }

  private fun requestCollection() {
    val before = ledger.pendingCount
    try {
      collectRetired?.invoke()
      lastMaintenance = Maintenance.REQUESTED
    } catch (failure: Exception) {
      lastMaintenance = Maintenance.UNAVAILABLE
      report("collection unavailable (${failure.javaClass.simpleName})")
      return
    }
    report("collection before=$before ${ledger.describe()}")
  }

  private fun cleanRetiredLoader(reference: WeakReference<*>) {
    val loader = reference.get() as? ClassLoader ?: return
    val result = try {
      cleanup(loader)
    } catch (failure: Exception) {
      "cleanup unavailable (${failure.javaClass.simpleName})"
    }
    report("maintenance $result")
  }

  internal fun awaitMaintenance(timeoutMillis: Long): Boolean = maintenance.awaitStopped(timeoutMillis)

  fun retire(
    publish: (Any?) -> Unit,
    stopOwner: ((Any?) -> Unit) -> Boolean,
  ): Boolean {
    if (!transferring.compareAndSet(false, true)) return false
    return try {
      performRetirement(publish, stopOwner)
    } finally {
      transferring.set(false)
    }
  }

  private fun performRetirement(
    publish: (Any?) -> Unit,
    stopOwner: ((Any?) -> Unit) -> Boolean,
  ): Boolean {
    acceptedState?.let { publish(it); return true }
    if (!ledger.canRetire()) {
      // A rapid retry must not cancel the only remaining chance to free a slot.
      recoverAtCapacity()
      if (!ledger.canRetire()) {
        report("deferred ${ledger.describe()}")
        return false
      }
    }
    if (!maintenance.awaitStopped()) {
      report("deferred: previous-generation maintenance still active")
      return false
    }
    val envelope = arrayOf<Any?>(MAGIC, null, ledger.snapshotWith(moduleLoader, label))
    var published = false
    val accepted = stopOwner { host ->
      requireHostLoader(host)
      envelope[1] = host
      publish(envelope)
      published = true
    }
    // A failed export/owner drain must leave all platform caches and history untouched.
    if (!accepted) return false
    check(published) { "Retiring owner did not publish its handoff" }
    acceptedState = envelope
    // Cache hygiene runs in the successor, never on this framework/Binder control callback.
    report("retired ${RetiredGenerationLedger.restore(envelope[2]).describe()}")
    return true
  }

  private fun requireHostLoader(value: Any?) {
    require(value == null || value is ClassLoader) { "Only a host loader may be exported" }
    if (value is ClassLoader) {
      var current: ClassLoader? = value
      repeat(64) {
        require(current !== moduleLoader) { "Cannot export a module loader or its child" }
        current = current?.parent ?: return
      }
      error("Host loader hierarchy exceeds retirement bound")
    }
  }

  companion object {
    private const val MAGIC = "keihome.module-retirement.v1"
    private const val HIGH_WATER = 12
    private const val TAIL_DELAY_MILLIS = 2_000L
    private const val RECOVERY_COOLDOWN_NANOS = 60_000_000_000L
    private const val COLLECTION_SETTLE_MILLIS = 250L
  }
}
