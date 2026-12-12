package os.kei.hyper.home.ui.main

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherBuildVersionsTest {
  private fun read(lock: String?, flutter: String = "3.38.3-mi-1.17.31-beta1", info: String? = null): LauncherBuildVersions {
    val apk = File.createTempFile("launcher", ".apk")
    try {
      ZipOutputStream(apk.outputStream()).use { zip ->
        fun asset(name: String, value: String) {
          zip.putNextEntry(ZipEntry("assets/flutter_assets/assets/debug/$name"))
          zip.write(value.toByteArray())
          zip.closeEntry()
        }
        asset("flutter-version.txt", flutter)
        if (info != null) asset("build_info.txt", info)
        if (lock != null) asset("pubspec.lock.txt", lock)
      }
      return LauncherBuildVersions.read(apk.path)
    } finally {
      apk.delete()
    }
  }

  @Test fun revisionsRequireIndependentUniqueFullHashes() {
    val main = "HyperLauncher current commit hash: " + "1ef34ec0".repeat(5)
    val ui = "HyperLauncherUI current commit hash: " + "6d3ede98".repeat(5)
    val result = read(null, info = "$ui\r\n$main")
    assertEquals("1ef34ec0", result.launcherRevision)
    assertEquals("6d3ede98", result.uiRevision)
    assertEquals(read(null), read(null, info = "$main\n$main\n$ui/extra"))
    assertEquals(read(null), read(null, info = "$main\n" + "x".repeat(4096)))
  }

  @Test fun onlyDirectVersionsOfNamedPackagesAreExposed() {
    val lock = """
      packages:
        hyperos:
          description:
            version: "9.9.9"
          version: "4.1.38"
        hyper_theme:
          version: '1.42.0'
        rust_maml_sdk:
          version: 0.2.42
        other:
          version: 999
      sdks:
        hyper_theme:
          version: 123
    """.trimIndent()
    assertEquals(LauncherBuildVersions("3.38.3-mi-1.17.31-beta1", "1.42.0", "4.1.38", "0.2.42"),
      read(lock.replace("\n", "\r\n")))
  }

  @Test fun unavailableAssetsAndAmbiguousOrUnsafeFieldsAreIndependent() {
    assertEquals(read(null), read("x".repeat(256 * 1024 + 1)))
    assertEquals(LauncherBuildVersions(hyperTheme = "1.38.5"), read(
      "packages:\n  hyperos:\n    version: 1\n  hyperos:\n    version: 2\n" +
        "  hyper_theme:\n    version: 1.38.5\n  rust_maml_sdk:\n    version: 0.2/path", "x".repeat(129)))
    assertEquals(LauncherBuildVersions(), LauncherBuildVersions.read("/missing/launcher.apk"))
  }
}
