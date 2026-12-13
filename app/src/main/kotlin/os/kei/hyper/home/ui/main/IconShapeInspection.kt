package os.kei.hyper.home.ui.main

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import os.kei.hyper.home.R
import os.kei.hyper.home.data.AppIconPreviews
import os.kei.hyper.home.data.IconPreviewRepository
import os.kei.hyper.home.iconpack.NativeAdaptiveIconMask
import os.kei.hyper.home.ui.components.IconPreviewMode
import os.kei.hyper.home.ui.theme.LocalKeiHomeDarkTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Compare independent renders. Never apply a second mask to published artwork. */
@Composable
internal fun IconShapeInspection(
  row: IconBrowserRow,
  originals: IconPreviewRepository,
  current: AppIconPreviews?,
  mode: IconPreviewMode,
) {
  val samples by produceState<Pair<AppIconPreviews, AppIconPreviews>?>(null, row.apkApp, current) {
    if (current == null) return@produceState
    val mask = withContext(Dispatchers.Default) {
      NativeAdaptiveIconMask.fromPathData("inspection-circle", "M50,0 A50,50 0 1,1 50,100 A50,50 0 1,1 50,0 Z")
    }
    value = originals.load(row.apkApp) to originals.load(row.apkApp, colorMask = mask)
  }
  val (stock, forced) = samples ?: return
  val dark = mode == IconPreviewMode.DARK || mode == IconPreviewMode.COMPARE && LocalKeiHomeDarkTheme.current
  fun sample(icons: AppIconPreviews?): Bitmap? = if (dark) icons?.dark else icons?.light
  val a = sample(current) ?: return
  val b = sample(stock) ?: return
  val c = sample(forced) ?: return
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    listOf(a to R.string.browser_icon_current, b to R.string.browser_icon_stock,
      c to R.string.browser_icon_circle).forEach { (bitmap, title) ->
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(bitmap.asImageBitmap(), null, Modifier.size(56.dp))
        Text(stringResource(title), style = MiuixTheme.textStyles.footnote2,
          textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceSecondary)
      }
    }
  }
  Text(stringResource(R.string.browser_icon_compare_hint),
    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceSecondary)
}
