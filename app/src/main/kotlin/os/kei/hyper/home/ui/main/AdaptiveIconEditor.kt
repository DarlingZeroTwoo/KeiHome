package os.kei.hyper.home.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import os.kei.hyper.home.R
import os.kei.hyper.home.data.AppIconPreviews
import os.kei.hyper.home.iconpack.AdaptiveEdit
import os.kei.hyper.home.iconpack.AdaptiveShape
import os.kei.hyper.home.iconpack.CustomIconSelection
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AdaptiveIconEditor(
  model: HomeViewModel, row: IconBrowserRow, selection: CustomIconSelection?, preserve: Boolean,
) {
  if (!row.apkApp.personalProfile || !row.apkApp.hasLauncher) return
  val saved = AdaptiveEdit.from(selection)
  if (preserve || selection != null && saved == null || row.dynamic && saved == null) {
    Text(stringResource(R.string.adaptive_edit_protected), style = MiuixTheme.textStyles.footnote1,
      color = MiuixTheme.colorScheme.onSurfaceSecondary)
    return
  }
  val state by model.customIcons.state.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var expanded by rememberSaveable(row.key) { mutableStateOf(false) }
  var feedback by rememberSaveable(row.key) { mutableIntStateOf(0) }
  val current by model.browserSource.collectAsStateWithLifecycle()
  val confirmed = selection != null && current.confirmsEdit(selection, row.apkApp.componentName)
  val removed = selection == null && current?.shapedNames?.contains(row.app.packageName) == true
  if (feedback != 0 && (!confirmed || feedback == R.string.adaptive_edit_failed)) Text(stringResource(feedback), style = MiuixTheme.textStyles.footnote1,
    color = if (feedback == R.string.adaptive_edit_failed) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary)
  val packs by model.iconPacks.collectAsStateWithLifecycle()
  val enabled = state.ready && !state.busy && !packs.preparing && !packs.importing && packs.nativeImporting == null
  if (!expanded) {
    TextButton(stringResource(R.string.adaptive_edit_open), modifier = Modifier.fillMaxWidth(),
      onClick = { expanded = true; feedback = 0 })
    if (!confirmed && (saved != null || removed || feedback == R.string.adaptive_edit_pending)) {
      val runtime by model.runtime.collectAsStateWithLifecycle()
      val active = model.currentFallbackSource(runtime.report?.iconTheme, packs)
      if (active != null) {
        TextButton(stringResource(R.string.adaptive_edit_publish), modifier = Modifier.fillMaxWidth(),
          enabled = enabled, onClick = {
            if (model.currentFallbackSource()?.id == active.id) {
              if (selection != null && saved != null) {
                model.publishEditedIcon(AppliedEditRefresh(selection, row.apkApp.userId, current?.revision, row.apkApp.componentName))
              } else model.updateCurrentSystemFallback()
            }
          })
      }
    }
    return
  }
  var shape by rememberSaveable(selection?.token) { mutableStateOf(saved?.shape ?: AdaptiveShape.SYSTEM) }
  var scale by rememberSaveable(selection?.token) { mutableIntStateOf(saved?.percent ?: 100) }
  val edit = AdaptiveEdit(shape, scale)
  val rendered by produceState<Pair<AdaptiveEdit, AppIconPreviews?>?>(null, row.apkApp, edit) {
    delay(65)
    value = edit to model.previews.edited(row.apkApp, edit)
  }
  val result = rendered?.takeIf { it.first == edit }
  val preview = result?.second
  val title = stringResource(R.string.adaptive_edit_open)
  Text(stringResource(R.string.adaptive_edit_notice), style = MiuixTheme.textStyles.footnote1,
    color = MiuixTheme.colorScheme.onSurfaceSecondary)
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    AdaptiveShape.entries.forEach { item ->
      val label = stringResource(item.labelRes())
      TextButton(if (shape == item) "✓ $label" else label,
        modifier = Modifier.weight(1f).testTag("icon.edit.$item"), enabled = !state.busy,
        onClick = { shape = item })
    }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
    for (image in listOf(rendered?.second?.light, rendered?.second?.dark)) {
      if (image == null) androidx.compose.foundation.layout.Spacer(Modifier.size(74.dp))
      else Image(image.asImageBitmap(), null, Modifier.size(74.dp))
    }
  }
  if (result != null && preview == null) Text(stringResource(R.string.adaptive_edit_failed))
  Text(stringResource(R.string.adaptive_edit_scale, scale), style = MiuixTheme.textStyles.body2)
  Slider(value = scale.toFloat(), onValueChange = { if (!state.busy) scale = it.roundToInt().coerceIn(65, 120) },
    valueRange = 65f..120f, keyPoints = listOf(100f), showKeyPoints = true, magnetThreshold = .02f,
    modifier = Modifier.fillMaxWidth().testTag("icon.edit.scale"))
  fun commit(remove: Boolean) {
    scope.launch {
      val ok = model.customIcons.editAdaptive(row.apkApp, selection, title,
        if (remove) null else edit, preview)
      feedback = if (ok) R.string.adaptive_edit_pending else R.string.adaptive_edit_failed
      if (ok) expanded = false
    }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    TextButton(stringResource(R.string.adaptive_edit_cancel), modifier = Modifier.weight(1f),
      enabled = !state.busy, onClick = { expanded = false })
    TextButton(stringResource(R.string.adaptive_edit_save), modifier = Modifier.weight(1f).testTag("icon.edit.save"),
      enabled = enabled && preview != null && saved != edit, onClick = { commit(false) })
  }
  if (saved != null) TextButton(stringResource(R.string.adaptive_edit_remove),
    modifier = Modifier.fillMaxWidth(), enabled = enabled, onClick = { commit(true) })
}

internal fun AdaptiveShape.labelRes(): Int = when (this) {
  AdaptiveShape.SYSTEM -> R.string.adaptive_edit_system
  AdaptiveShape.HYPER -> R.string.adaptive_edit_hyper
  AdaptiveShape.CIRCLE -> R.string.adaptive_edit_circle
}
