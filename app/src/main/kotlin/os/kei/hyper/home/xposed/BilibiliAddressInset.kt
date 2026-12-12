package os.kei.hyper.home.xposed

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets

/** The transparent address host ends its opaque Compose surface above the gesture area. */
internal class BilibiliAddressInset(
  private val activity: Activity,
  private val onClosed: () -> Unit,
) : View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalLayoutListener {
  private val decor = activity.window.decorView
  private val fill = ColorDrawable()
  private val location = IntArray(2)
  private var showing = false
  private var closed = false
  private var selected = false

  @SuppressLint("DiscouragedApi")
  private fun resource(name: String, type: String) =
    activity.resources.getIdentifier(name, type, activity.packageName)

  private val contentId = resource("mall_fragment_root_view", "id")
  private val backgroundId = resource("Bg1", "color")

  fun attach(enabled: Boolean) {
    decor.addOnAttachStateChangeListener(this)
    decor.viewTreeObserver.addOnGlobalLayoutListener(this)
    select(enabled)
  }

  fun select(enabled: Boolean) {
    if (closed) return
    selected = enabled
    onGlobalLayout()
  }

  override fun onViewAttachedToWindow(v: View) = onGlobalLayout()
  override fun onViewDetachedFromWindow(v: View) = close()

  override fun onGlobalLayout() {
    if (closed) return
    if (!selected || contentId == 0 || backgroundId == 0 || !decor.isAttachedToWindow) return hide()
    val insets = decor.rootWindowInsets ?: return hide()
    val content = decor.findViewById<View>(contentId)?.takeIf { it.isShown } ?: return hide()
    val bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
    content.getLocationInWindow(location)
    if (!addressGestureGap(decor.width, decor.height, location[0], location[1], content.width,
        content.height, bottom, insets.getInsets(WindowInsets.Type.tappableElement()).bottom,
        insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom,
        insets.isVisible(WindowInsets.Type.ime()))) return hide()
    val color = runCatching { activity.getColor(backgroundId) }.getOrNull() ?: return hide()
    if (Color.alpha(color) != 255) return hide()
    if (fill.color != color) fill.color = color
    fill.setBounds(0, location[1] + content.height, decor.width, decor.height)
    if (!showing) {
      decor.overlay.add(fill)
      showing = true
    }
  }

  private fun hide() {
    if (showing) decor.overlay.remove(fill)
    showing = false
  }

  fun close() {
    if (closed) return
    closed = true
    decor.removeOnAttachStateChangeListener(this)
    decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
    hide()
    onClosed()
  }

  companion object {
    const val HOST = "com.mall.ui.page.address.MallAddressTransparentActivity"
  }
}

internal fun addressGestureGap(
  width: Int, height: Int, left: Int, top: Int, contentWidth: Int, contentHeight: Int,
  bottom: Int, tappable: Int, mandatory: Int, ime: Boolean,
): Boolean = !ime && tappable == 0 && mandatory > 0 && bottom in 1 until height &&
  width > 0 && left == 0 && contentWidth == width && top >= 0 && contentHeight > 0 &&
  height - top - contentHeight == bottom
