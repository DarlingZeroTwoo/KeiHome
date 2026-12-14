package os.kei.hyper.home.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as LucideR
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import os.kei.hyper.home.status.SingleIconRefresh
import top.yukonga.miuix.kmp.basic.TextButton
import os.kei.hyper.home.R
import os.kei.hyper.home.data.AppIconPreviews
import os.kei.hyper.home.ui.components.IconPreviewMode
import os.kei.hyper.home.ui.components.IconPreviewModeTabs
import os.kei.hyper.home.ui.components.LocalKeiHomeBackdrop
import os.kei.hyper.home.ui.components.Os4AnimatedVisibility
import os.kei.hyper.home.ui.components.Os4DetailsSheet
import os.kei.hyper.home.ui.components.os4ViewTabsShadowPadding
import os.kei.hyper.home.ui.theme.LocalKeiHomeDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import os.kei.hyper.home.ui.components.toCachedImageVector
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AppIconDetailSheet(
  row: IconBrowserRow,
  show: Boolean,
  onDismissRequest: () -> Unit,
  onDismissFinished: () -> Unit,
  previews: AppIconPreviews?,
  colors: IconPreviewColors?,
  source: IconBrowserSource?,
  provenance: AppIconProvenance,
  activePackTitle: String?,
  isPreservedPreference: Boolean,
  savedChoice: os.kei.hyper.home.iconpack.CustomIconSelection?,
  model: HomeViewModel,
  originals: os.kei.hyper.home.data.IconPreviewRepository,
  onTogglePreserveOriginal: () -> Unit,
) {
  val context = LocalContext.current
  val darkTheme = LocalKeiHomeDarkTheme.current
  var selectedModeIndex by rememberSaveable { mutableIntStateOf(IconPreviewMode.COMPARE.ordinal) }
  val mode = IconPreviewMode.entries.getOrElse(selectedModeIndex) { IconPreviewMode.COMPARE }
  val shadowPadding = os4ViewTabsShadowPadding(LocalDensity.current)
  val tabInset = (24.dp - shadowPadding).coerceAtLeast(0.dp)

  var copied by remember(row.key) { mutableStateOf(false) }
  var preserveToggled by remember(row.key) { mutableStateOf(false) }
  var observedPreserved by remember(row.key) { mutableStateOf(isPreservedPreference) }
  LaunchedEffect(row.key, isPreservedPreference) {
    if (isPreservedPreference != observedPreserved) {
      observedPreserved = isPreservedPreference
      preserveToggled = true
    }
  }
  LaunchedEffect(copied) {
    if (copied) {
      delay(2_000L)
      copied = false
    }
  }

  val warningAccent = colorResource(
    if (darkTheme) R.color.status_hero_warning_accent_dark else R.color.status_hero_warning_accent,
  )
  val backdrop = LocalKeiHomeBackdrop.current
  Os4DetailsSheet(
    show = show,
    onDismissRequest = onDismissRequest,
    onDismissFinished = onDismissFinished,
    title = row.app.label,
    summary = row.app.packageName,
    modifier = Modifier.testTag("apps.preview.details"),
    startAction = if (row.installed) {
      {
        GlassIconButton(
          onClick = onTogglePreserveOriginal,
          backdrop = backdrop,
          style = GlassDefaults.style(darkTheme),
          modifier = Modifier.testTag("apps.detail.preserve"),
        ) {
          Crossfade(
            targetState = isPreservedPreference,
            animationSpec = tween(180),
            label = "detail-preserve-icon",
          ) { preserved ->
            Icon(
              imageVector = ImageVector.vectorResource(
                if (preserved) LucideR.drawable.lucide_ic_shield_check else LucideR.drawable.lucide_ic_shield,
              ),
              contentDescription = stringResource(
                if (preserved) R.string.browser_action_unpreserve_original else R.string.browser_action_preserve_original,
              ),
              modifier = Modifier.size(21.dp),
              tint = if (preserved) warningAccent else MiuixTheme.colorScheme.onSurface,
            )
          }
        }
      }
    } else null,
    endAction = {
      GlassIconButton(
        onClick = {
          val clipboard = context.getSystemService(ClipboardManager::class.java)
          clipboard?.setPrimaryClip(ClipData.newPlainText(row.app.label, row.app.packageName))
          copied = true
        },
        backdrop = backdrop,
        style = GlassDefaults.style(darkTheme),
        modifier = Modifier.testTag("apps.detail.copy"),
      ) {
        Crossfade(
          targetState = copied,
          animationSpec = tween(180),
          label = "detail-copy-icon",
        ) { done ->
          Icon(
            imageVector = if (done) MiuixIcons.Symbol.Ok.toCachedImageVector() else MiuixIcons.Symbol.Copy.toCachedImageVector(),
            contentDescription = stringResource(
              if (done) R.string.browser_action_copied else R.string.browser_action_copy_package,
            ),
            modifier = Modifier.size(if (done) 20.dp else 22.dp),
            tint = if (done) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
          )
        }
      }
    },
    headerBottomContent = {
      IconPreviewModeTabs(
        mode = mode,
        onSelect = { selectedModeIndex = it.ordinal },
        modifier = Modifier.fillMaxWidth().padding(horizontal = tabInset),
      )
    },
  ) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val feedbackText = when {
        copied -> stringResource(R.string.browser_action_copied_package, row.app.packageName)
        preserveToggled -> stringResource(
          if (isPreservedPreference) R.string.browser_action_preserved_enabled_hint
          else R.string.browser_action_preserved_disabled_hint,
        )
        else -> null
      }
      Os4AnimatedVisibility(visible = feedbackText != null, label = "detail-action-feedback") {
        val accent = if (copied) MiuixTheme.colorScheme.primary else warningAccent
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = if (darkTheme) 0.16f else 0.11f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(rememberSymbolPainter(MiuixIcons.Symbol.Ok, defaultSize = 28.dp), null, Modifier.size(15.dp), tint = accent)
          Text(
            feedbackText.orEmpty(),
            style = MiuixTheme.textStyles.footnote1,
            color = accent,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(horizontal = 14.dp, vertical = 16.dp)) {
        AppIconDetailPreviewStage(previews = previews, colors = colors, mode = mode)
      }
      AppIconDetailSourceCard(row, source, provenance, activePackTitle, darkTheme)
      if (row.installed && row.app.hasLauncher && row.app.userId >= 0) {
        val receipt by model.editReceipt.collectAsStateWithLifecycle()
        val confirmed = savedChoice != null && source.confirmsEdit(savedChoice, row.apkApp.componentName)
        val savedTitle = if (os.kei.hyper.home.iconpack.AdaptiveEdit.from(savedChoice) != null) {
          stringResource(R.string.adaptive_origin)
        } else savedChoice?.sourceTitle
        SingleIconActions(row, provenance, savedTitle, isPreservedPreference,
          if (confirmed && savedChoice.token == provenance.customSelection?.token)
            receipt?.resultFor(row.apkApp.userId, savedChoice.token, source?.revision) else null,
          source.hasAppliedShapedEdit(row),
          confirmed)
      }
      AppIconDetailRulesCard(provenance, darkTheme)
      if (row.installed) {
        AppIconDetailApkDiagnosticsCard(
          comparison = { diag ->
            IconShapeInspection(row, originals, previews, mode)
            if (diag.hasBackgroundLayer && diag.hasForegroundLayer) {
              AdaptiveIconEditor(model, row, savedChoice, isPreservedPreference)
            }
          },
          row = row,
          darkTheme = darkTheme,
        )
      }
    }
  }
}

private fun refreshFeedback(code: Int): Int = when (code) {
  SingleIconRefresh.SENT -> R.string.browser_icon_sent
  SingleIconRefresh.UNAVAILABLE -> R.string.browser_icon_unavailable
  else -> R.string.browser_icon_timeout
}

@Composable
private fun SingleIconActions(
  row: IconBrowserRow,
  provenance: AppIconProvenance,
  savedCustomTitle: String?,
  preserve: Boolean,
  autoReceipt: Int?,
  shaped: Boolean,
  confirmed: Boolean,
) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current.applicationContext
  var feedback by remember(row.key, savedCustomTitle, preserve, provenance, autoReceipt) {
    mutableIntStateOf(if (autoReceipt == null) 0 else refreshFeedback(autoReceipt))
  }
  val busy = feedback == R.string.browser_icon_sending
  val note = when {
    preserve && provenance.origin != IconOriginKind.PRESERVED_ORIGINAL -> stringResource(R.string.browser_icon_saved_keep)
    !preserve && provenance.origin == IconOriginKind.PRESERVED_ORIGINAL -> stringResource(R.string.browser_icon_saved_restore)
    !preserve && savedCustomTitle != null && provenance.customSelection == null ->
      stringResource(R.string.browser_icon_saved_custom, savedCustomTitle)
    shaped && savedCustomTitle == null -> stringResource(R.string.browser_icon_removed_edit)
    confirmed -> stringResource(R.string.browser_icon_matching_edit)
    else -> stringResource(R.string.browser_icon_refresh_hint)
  }
  GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(note, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
      TextButton(
        text = stringResource(if (busy) feedback else R.string.browser_icon_refresh),
        modifier = Modifier.fillMaxWidth().testTag("apps.detail.refresh"),
        enabled = !busy,
        onClick = {
          if (!busy) {
            feedback = R.string.browser_icon_sending
            scope.launch {
              feedback = refreshFeedback(SingleIconRefresh.request(context, row.app.packageName, row.app.userId))
            }
          }
        },
      )
      if (!busy && feedback != 0) {
        Text(stringResource(feedback), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
      }
    }
  }
}
