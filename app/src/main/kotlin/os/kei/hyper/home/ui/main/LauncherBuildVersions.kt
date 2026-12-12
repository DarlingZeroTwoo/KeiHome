package os.kei.hyper.home.ui.main

import java.util.zip.ZipFile

internal data class LauncherBuildVersions(
  val flutter: String? = null,
  val hyperTheme: String? = null,
  val hyperOs: String? = null,
  val rustMamlSdk: String? = null,
  val launcherRevision: String? = null,
  val uiRevision: String? = null,
) {
  companion object {
    private val version = Regex("[0-9][A-Za-z0-9.+_-]{0,79}")
    private val packages = setOf("hyper_theme", "hyperos", "rust_maml_sdk")

    fun read(path: String): LauncherBuildVersions = runCatching {
      ZipFile(path).use { zip ->
        val flutter = zip.asset("flutter-version.txt", 128)?.trim()?.takeIf(version::matches)
        val locked = zip.asset("pubspec.lock.txt", 256 * 1024)?.let(::parseLock).orEmpty()
        val info = zip.asset("build_info.txt", 4096)?.lines().orEmpty()
        fun revision(component: String): String? {
          val prefix = "$component current commit hash: "
          return info.singleOrNull { it.startsWith(prefix) }?.removePrefix(prefix)?.trim()
            ?.takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) }?.take(8)
        }
        LauncherBuildVersions(flutter, locked["hyper_theme"], locked["hyperos"], locked["rust_maml_sdk"],
          revision("HyperLauncher"), revision("HyperLauncherUI"))
      }
    }.getOrDefault(LauncherBuildVersions())

    private fun ZipFile.asset(name: String, limit: Int): String? = runCatching {
      val entry = getEntry("assets/flutter_assets/assets/debug/$name") ?: return null
      if (entry.size !in 1..limit.toLong()) return null
      val bytes = getInputStream(entry).use { it.readNBytes(limit + 1) }
      if (bytes.size.toLong() == entry.size) bytes.decodeToString(throwOnInvalidSequence = true) else null
    }.getOrNull()

    // Only the package-level version in pub's generated lock format is public metadata.
    private fun parseLock(text: String): Map<String, String> {
      val seen = mutableSetOf<String>()
      val ambiguous = mutableSetOf<String>()
      val result = mutableMapOf<String, String>()
      var inPackages = false
      var current: String? = null
      for (line in text.lineSequence()) {
        if (line.isBlank() || line.trimStart().startsWith('#')) continue
        if (!line.startsWith(' ')) {
          inPackages = line.trimEnd() == "packages:"
          current = null
        } else if (inPackages && !line.startsWith("    ")) {
          current = packages.firstOrNull { line.trimEnd() == "  $it:" }
          current?.let { if (!seen.add(it)) ambiguous.add(it) }
        } else if (line.startsWith("    version: ")) {
          val name = current ?: continue
          val value = line.substringAfter(": ").trim().removeSurrounding("\"").removeSurrounding("'")
          if (!version.matches(value) || result.put(name, value) != null) ambiguous.add(name)
        }
      }
      return result - ambiguous
    }
  }
}
