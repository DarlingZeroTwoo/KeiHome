package os.kei.hyper.home.ui.main

import android.content.Context
import android.os.Process
import android.os.UserManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import os.kei.hyper.home.iconpack.AdaptiveEdit
import os.kei.hyper.home.iconpack.CustomIconSelection
import os.kei.hyper.home.iconpack.CustomIconStore
import os.kei.hyper.home.status.IconPackImportProtocol
import os.kei.hyper.home.status.NativeIconImportReport
import os.kei.hyper.home.status.RuntimeStatusUiState
import os.kei.hyper.home.status.SingleIconRefresh

internal fun IconBrowserSource?.confirmsEdit(item: CustomIconSelection, component: String?): Boolean {
  val pkg = item.packageName
  val name = this?.launcherEntry(pkg, component)?.nativeName ?: return false
  return AdaptiveEdit.from(item) != null && verifiedCustomIdentity != null &&
    mappingProvenancePresent && customDigests[pkg] == item.digest && pkg in shapedNames &&
    pkg in customAppliedNames && pkg in entries && (nativeNames == null || pkg in nativeNames) &&
    name in shapedNames && name in customAppliedNames && (nativeNames == null || name in nativeNames) &&
    pkg !in generation?.preservedIconPackages.orEmpty()
}

/** Short lived and owned by the explicit publish action, never by the preview composable. */
internal data class AppliedEditRefresh(
  val selection: CustomIconSelection,
  val serial: Long,
  val previousRevision: String?,
  val component: String? = null,
) {
  fun matches(
    token: String, receipt: NativeIconImportReport?, user: Int, activeId: String?,
    previewKey: String?, source: IconBrowserSource?,
  ): Boolean {
    return serial >= 0 && token.isNotBlank() &&
      receipt?.imported == true && receipt.convertedReady != false && receipt.token == token && receipt.userId == user &&
      receipt.localId == activeId && previewKey != previousRevision &&
      source != null && source.revision == previewKey && source.confirmsEdit(selection, component)
  }

  suspend fun dispatchOnce(
    app: Context, token: String, runtime: StateFlow<RuntimeStatusUiState>,
    browser: StateFlow<IconBrowserSource?>,
  ): Pair<String, Int>? {
    val states = IconPackImportProtocol.states(app)
    val user = Process.myUid() / 100_000
    fun ready(): Boolean {
      val state = states.value ?: return false
      val theme = runtime.value.report?.iconTheme ?: return false
      return state.pendingToken == null && matches(token, state.result, user, theme.localId, theme.previewKey, browser.value)
    }
    // Import, active component and preview can arrive in any order. A late manual
    // apply or a subsequent edit must not wake a request from an older generation.
    val current = withTimeoutOrNull(60_000L) {
      combine(states, runtime, browser) { _, _, _ -> ready() }.first { it }
      val revision = CustomIconStore.revision.value
      val valid = withContext(Dispatchers.IO) {
        app.getSystemService(UserManager::class.java)?.getSerialNumberForUser(Process.myUserHandle()) == serial &&
          CustomIconStore.selections(app).singleOrNull { it.packageName == selection.packageName } == selection
      }
      valid && CustomIconStore.revision.value == revision
    }
    if (current != true || !ready()) return null
    val revision = browser.value?.revision ?: return null
    return revision to SingleIconRefresh.request(app, selection.packageName, serial).also {
      Log.i("KeiHomePackImport", "Verified adaptive edit refresh result=$it")
    }
  }
}
