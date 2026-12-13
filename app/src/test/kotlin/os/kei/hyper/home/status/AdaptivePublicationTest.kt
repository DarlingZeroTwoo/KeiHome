package os.kei.hyper.home.status

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import os.kei.hyper.home.iconpack.*

class AdaptivePublicationTest {
  @get:Rule val temp = TemporaryFolder()
  private val pkg = "os.test.app"
  private val names = setOf(pkg, "$pkg.MainActivity")
  private val first = CustomIconSelection(pkg, "App", AdaptiveEdit.SOURCE, "Edit", "CIRCLE:79",
    "token", "a".repeat(64), 50)
  private val second = first.copy(sourceEntry = "SYSTEM:90", digest = "b".repeat(64))

  @Test fun boundsAndUnknownSelections() {
    assertEquals(AdaptiveEdit(AdaptiveShape.CIRCLE, 79), AdaptiveEdit.from(first))
    assertNull(AdaptiveEdit.from(first.copy(sourceId = "other")))
    for (bad in listOf("CIRCLE:64", "HYPER:121", "UNKNOWN:80", "CIRCLE:90:80")) {
      assertNull(AdaptiveEdit.from(first.copy(sourceEntry = bad)))
    }
    assertNotEquals(AdaptivePublication.fingerprint("abc", "d"), AdaptivePublication.fingerprint("ab", "cd"))
  }

  @Test fun exactPackageAndActivityPatchPreservesUnrelatedBytes() {
    val input = System.getenv("KEIHOME_EDIT_ARCHIVE")?.let(::File)
    val local = input?.let { CustomIconStore.readResources(it) } ?: mapOf(
      "res/drawable-xxhdpi/custom.icon.png" to byteArrayOf(5, 4, 3))
    val resources = CustomIconResources.retarget(local, names)
    val original = resources.mapValues { it.value + 1.toByte() }
    fun contents(item: CustomIconSelection, icons: Map<String, ByteArray>) = icons + mapOf(
      "res/drawable-xxhdpi/other.app.png" to byteArrayOf(1, 3, 7),
      IconGenerationManifest.PATH to IconGenerationManifest(
        customIconIdentity = CustomIconSnapshot(listOf(item), emptyMap()).identity,
        schemaVersion = IconGenerationManifest.CURRENT_SCHEMA,
      ).encode(),
      MappingProvenance.PATH to MappingProvenance.encode(MappingProvenance.Snapshot(
        customApplied = names, shapedNames = names, customDigests = mapOf(pkg to item.digest))),
    )
    val file = temp.newFile()
    ZipOutputStream(file.outputStream()).use { zip ->
      for ((name, data) in contents(first, original)) {
        zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
      }
    }
    val seed = AdaptivePublication(temp.root, "base", first, original, IconPackLimits())
    seed.remember(file, sha256(file)) {}
    fun patch(key: String, payload: Map<String, ByteArray>, out: File = temp.newFile()) =
      AdaptivePublication(temp.root, key, second, payload, IconPackLimits()).patch(out) {}
    assertFalse(patch("new-targets", resources))
    assertFalse(patch("base", resources - resources.keys.first()))
    val out = temp.newFile()
    assertTrue(patch("base", resources, out))
    ZipFile(out).use { zip ->
      val expected = contents(second, resources)
      assertEquals(expected.keys, zip.entries().asSequence().map { it.name }.toSet())
      expected.forEach { (name, data) ->
        assertArrayEquals(name, data, zip.getInputStream(zip.getEntry(name)).use { it.readBytes() })
      }
    }
    File(temp.root, "adaptive-base.zip").appendBytes(byteArrayOf(1))
    assertFalse(patch("base", resources))
  }
}
