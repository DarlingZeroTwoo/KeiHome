package os.kei.hyper.home.status

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import os.kei.hyper.home.iconpack.*

/**
 * Reuse only a previously validated local handoff, never an archive read from the live theme.
 * The same single edit must own exactly the same aliases. A miss runs the full publisher.
 */
internal class AdaptivePublication(
  private val directory: File,
  private val fingerprint: String,
  private val selection: CustomIconSelection,
  private val replacements: Map<String, ByteArray>,
  private val limits: IconPackLimits,
) {
  private val base = File(directory, "adaptive-base.zip")
  private val receipt = File(directory, "adaptive-base.sha256")
  private val names = replacements.keys.mapNotNullTo(linkedSetOf(), NativeArchivePaths::owner)
  private val identity = CustomIconSnapshot(listOf(selection), emptyMap()).identity

  private fun ZipFile.read(path: String, limit: Int): ByteArray {
    val entry = requireNotNull(getEntry(path))
    require(entry.size in 1..limit.toLong())
    return getInputStream(entry).use { it.readNBytes(limit + 1) }.also { require(it.size.toLong() == entry.size) }
  }

  fun patch(output: File, check: () -> Unit): Boolean = synchronized(lock) {
    if (output.absoluteFile == base.absoluteFile || output.exists() && output.length() != 0L) return false
    if (!base.isFile || !receipt.isFile || receipt.length() !in 1..256 ||
      base.length() !in 1..limits.maxInputBytes) return false
    try {
      val fields = receipt.readText().lines()
      if (fields.size != 2 || fields.first() != fingerprint || sha256(base, check) != fields.last()) return false
      val changed = ZipFile(base).use { archive ->
        val generation = IconGenerationManifest.decode(archive.read(IconGenerationManifest.PATH, IconGenerationManifest.MAX_BYTES))
        val provenance = requireNotNull(MappingProvenance.decode(archive.read(MappingProvenance.PATH, MappingProvenance.MAX_BYTES)))
        val pkg = selection.packageName
        if (generation.schemaVersion != IconGenerationManifest.CURRENT_SCHEMA || generation.colorOsPackages.isNotEmpty() || generation.customIconIdentity == null ||
          provenance.shapedNames != names || provenance.customApplied != names || provenance.customDigests.keys != setOf(pkg) ||
          provenance.dynamicPorted.isNotEmpty() || !independentOwners(pkg, names, provenance)) return false
        val old = archive.entries().asSequence().map { it.name }.filter { NativeArchivePaths.owner(it) in names }.toSet()
        if (old != replacements.keys) return false
        replacements + mapOf(
          IconGenerationManifest.PATH to generation.copy(customIconIdentity = identity).encode(),
          MappingProvenance.PATH to MappingProvenance.encode(provenance.copy(customDigests = mapOf(pkg to selection.digest))),
        )
      }
      RawIconArchive.write(base, output, replacements = changed, check = check,
        maxOutputBytes = limits.maxInputBytes, limits = limits)
      true
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      if (output.isFile) output.delete()
      false
    }
  }

  /** Retain at most one cache entry. Any interruption leaves a miss, never an unchecked base. */
  fun remember(file: File, digest: String, check: () -> Unit): Unit = synchronized(lock) {
    if (file.length() !in 1..MAX_CACHE_BYTES || !digest.matches(Regex("[a-f0-9]{64}"))) return
    try {
      ZipFile(file).use { zip ->
        if (replacements.any { (path, bytes) ->
            check()
            !zip.read(path, bytes.size).contentEquals(bytes)
          }) return
      }
      if (receipt.exists() && !receipt.delete()) return
      if (!file.renameTo(base)) return
      receipt.writeText("$fingerprint\n$digest")
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // The staged MTZ is already valid. Cache storage is optional.
    }
  }

  companion object {
    private val lock = Any()
    private const val MAX_CACHE_BYTES = 128L * 1024 * 1024

    // Shielding copies a package root to qualified aliases (and vice versa). Reject
    // any such dependency on our edit, but keep other packages' provenance intact.
    internal fun independentOwners(pkg: String, names: Set<String>, snapshot: MappingProvenance.Snapshot): Boolean {
      fun overlaps(owner: String) = owner in names || owner.substringBefore('#') == pkg ||
        owner.substringAfter('#') in names
      return pkg in names && snapshot.shieldedOriginal.none(::overlaps) &&
        snapshot.shieldedAuthored.none(::overlaps) && snapshot.extraApplied.none(::overlaps) &&
        snapshot.mappedRules.keys.none(::overlaps)
    }

    fun fingerprint(vararg values: String): String {
      val hash = MessageDigest.getInstance("SHA-256")
      for (s in values) {
        val bytes = s.toByteArray()
        hash.update(bytes.size.toString().toByteArray())
        hash.update(':'.code.toByte())
        hash.update(bytes)
      }
      return hash.digest().joinToString("") { "%02x".format(it) }
    }
  }
}

// Configuration.toString() includes the OEM theme-change counter, the global
// sequence and window state. Applying the previous icons changes those values.
// Bind to resource qualifiers instead. The APK inventory and source bytes are
// verified separately, and this path never uses active-theme icon overlays.
internal fun adaptiveResourceKey(config: android.content.res.Configuration): String = with(config) {
  listOf(
    locales.toLanguageTags(), layoutDirection, mcc, mnc, densityDpi, fontScale.toRawBits(),
    fontWeightAdjustment, screenLayout, uiMode, colorMode, orientation, smallestScreenWidthDp,
    screenWidthDp, screenHeightDp, touchscreen, keyboard, keyboardHidden, hardKeyboardHidden,
    navigation, navigationHidden, grammaticalGender,
  ).joinToString("|")
}
