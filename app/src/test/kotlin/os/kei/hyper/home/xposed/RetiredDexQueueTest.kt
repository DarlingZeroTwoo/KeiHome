package os.kei.hyper.home.xposed

import java.lang.ref.PhantomReference
import java.lang.ref.WeakReference
import org.junit.Assert.*
import org.junit.Test

class RetiredDexQueueTest {
  private val loader = object : ClassLoader(null) {}
  private val active = object : ClassLoader(null) {}
  private var epoch: Long? = 5
  private var closed = 0
  private var succeed = true
  private val access = object : RetiredDexQueue.Access {
    override fun ownedBy(loader: ClassLoader): Array<Any> = arrayOf(Any())
    override fun supports(file: Any) = file.javaClass === Any::class.java
    override fun completedCollections() = epoch
    override fun close(file: Any): Boolean { closed++; return succeed }
  }
  private fun queue() = RetiredDexQueue(access) {}
  private fun first(wire: Array<Any?>) = (wire[2] as Array<*>).first() as Array<*>

  @Test fun bothWitnessesAndALaterCollectionAreRequiredAcrossOwnerChanges() {
    val wire = queue().exportWith(loader)
    val owner = queue().apply { restore(wire, active) }
    val record = first(wire)
    (record[0] as WeakReference<*>).clear()
    owner.drain()
    epoch = 6
    owner.drain()
    assertEquals(0, closed)
    (record[1] as PhantomReference<*>).clear()
    owner.drain()
    assertEquals(0, closed)
    val next = queue().apply { restore(owner.exportWith(active), object : ClassLoader(null) {}) }
    next.drain()
    assertEquals(0, closed)
    epoch = 7
    next.drain()
    assertEquals(1, closed)
    assertEquals(1, next.pending)
    next.drain()
    assertEquals(1, closed)
  }

  @Test fun missingOrResetCounterAndFailedCloseDoNotReleaseEarly() {
    val wire = queue().exportWith(loader)
    val owner = queue().apply { restore(wire, active) }
    val record = first(wire)
    (record[0] as WeakReference<*>).clear()
    (record[1] as PhantomReference<*>).clear()
    for (value in listOf(null, -1L, 100L, 5L, 5L)) {
      epoch = value
      owner.drain()
      assertEquals(0, closed)
    }
    succeed = false
    epoch = 6
    repeat(2) { owner.drain() }
    assertEquals(1, closed)
    assertEquals(1, owner.pending)
    epoch = 7
    succeed = true
    owner.drain()
    assertEquals(0, owner.pending)
    assertEquals(2, closed)
  }

  @Test fun rejectsWrongOwnerAndDuplicateRecordsAndCarriesCooldown() {
    val initial = queue()
    assertTrue(initial.allowHint(10L))
    val wire = initial.exportWith(loader)
    assertThrows(IllegalArgumentException::class.java) { queue().restore(wire, loader) }
    val restored = queue().apply { restore(wire, active) }
    assertFalse(restored.allowHint(59_000_000_000L))
    assertTrue(restored.allowHint(60_000_000_010L))
    wire[2] = arrayOf(first(wire), first(wire))
    assertThrows(IllegalArgumentException::class.java) { queue().restore(wire, active) }
  }
}
