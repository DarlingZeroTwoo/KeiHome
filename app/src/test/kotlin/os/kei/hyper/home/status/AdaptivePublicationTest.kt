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

  @Test fun onlyUnrelatedProvenanceCanSurviveAnEdit() {
    val other = MappingProvenance.Snapshot(shieldedOriginal = setOf("another.app"),
      shieldedAuthored = setOf("other.app#foreign.Class"), extraApplied = setOf("extra.app"))
    fun safe(proof: MappingProvenance.Snapshot) = AdaptivePublication.independentOwners(pkg, names, proof)
    assertTrue(safe(other))
    for (owner in names + setOf("$pkg#foreign.Class", "other.app#$pkg.MainActivity")) {
      assertFalse(safe(other.copy(shieldedOriginal = setOf(owner))))
      assertFalse(safe(other.copy(shieldedAuthored = setOf(owner))))
      assertFalse(safe(other.copy(extraApplied = setOf(owner))))
    }
  }

  @Test fun compareWithFullArchiveOnTwoSavedEdits() {
    val source = System.getenv("KEIHOME_LOCAL_ICON_ARCHIVE")?.let(::File)
    val from = System.getenv("KEIHOME_EDIT_ARCHIVE")?.let(::File)
    val to = System.getenv("KEIHOME_EDIT_SECOND")?.let(::File)
    org.junit.Assume.assumeTrue(source != null && from != null && to != null)
    val before = CustomIconResources.retarget(CustomIconStore.readResources(requireNotNull(from)), names)
    val after = CustomIconResources.retarget(CustomIconStore.readResources(requireNotNull(to)), names)
    assertNotEquals(sha256(from), sha256(to))
    val limits = IconPackLimits()
    val previous = first.copy(digest = sha256(from))
    val next = second.copy(digest = sha256(to), sourceEntry = "CIRCLE:108")
    fun full(item: CustomIconSelection, files: Map<String, ByteArray>): File {
      val output = temp.newFile()
      val manifest = IconGenerationManifest(
        customIconIdentity = CustomIconSnapshot(listOf(item), emptyMap()).identity,
        schemaVersion = IconGenerationManifest.CURRENT_SCHEMA,
      )
      val mapping = MappingProvenance.Snapshot(customApplied = names, shapedNames = names,
        customDigests = mapOf(pkg to item.digest))
      RawIconArchive.write(requireNotNull(source), output,
        replacements = files + mapOf(IconGenerationManifest.PATH to manifest.encode(),
          MappingProvenance.PATH to MappingProvenance.encode(mapping)), maxOutputBytes = limits.maxInputBytes)
      return output
    }
    val base = full(previous, before)
    val expected = full(next, after)
    val output = temp.newFile()
    AdaptivePublication(temp.root, "fixture", previous, before, limits).remember(base, sha256(base)) {}
    assertTrue(AdaptivePublication(temp.root, "fixture", next, after, limits).patch(output) {})
    ZipFile(output).use { actual ->
      ZipFile(expected).use { reference ->
        assertEquals(reference.size(), actual.size())
        for (entry in reference.entries()) {
          val a = reference.getInputStream(entry).use { it.readBytes() }
          val b = actual.getInputStream(actual.getEntry(entry.name)).use { it.readBytes() }
          assertArrayEquals(entry.name, a, b)
        }
      }
    }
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
        shieldedOriginal = setOf("other.app"), extraApplied = setOf("extra.app"),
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
