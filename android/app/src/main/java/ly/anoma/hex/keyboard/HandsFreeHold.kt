package ly.anoma.hex.keyboard

import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.PopupWindow
import ly.anoma.hex.R
import kotlin.math.roundToInt

/** Screen coordinates are shared by the popup and the original pointer's hit test. */
internal data class HandsFreeTarget(val left: Int, val top: Int, val width: Int, val height: Int) {
    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < left + width && y >= top && y < top + height
}

internal fun handsFreeTarget(anchorCenter: Int, anchorTop: Int, leftEdge: Int, topEdge: Int, rightEdge: Int,
                             width: Int, height: Int, gap: Int): HandsFreeTarget? {
    val top = anchorTop - height - gap
    if (width <= 0 || height <= 0 || width > rightEdge - leftEdge || top < topEdge) return null
    val left = (anchorCenter - width / 2).coerceIn(leftEdge, rightEdge - width)
    return HandsFreeTarget(left, top, width, height)
}

/** The launching key keeps the pointer. Releasing outside the target still finishes push-to-talk. */
internal class HandsFreeHold(private val anchor: View, private val paints: KeyPaints) {
    private val context get() = anchor.context
    private fun dp(n: Int) = (context.resources.displayMetrics.density * n).roundToInt()

    private var target: HandsFreeTarget? = null
    private var icon: ImageView? = null
    private var window: PopupWindow? = null
    private val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) = clear()
    }

    fun show() {
        clear()
        if (!anchor.isAttachedToWindow || !anchor.isShown || anchor.width == 0) return
        val frame = Rect().also(anchor::getWindowVisibleDisplayFrame)
        val edge = dp(4)
        val width = frame.width() - 2 * edge
        if (width <= 0) return
        val position = IntArray(2).also(anchor::getLocationOnScreen)
        val height = dp(40)
        val bounds = handsFreeTarget(position[0] + anchor.width / 2, position[1],
            frame.left + edge, frame.top, frame.right - edge, minOf(width, dp(100)), height, dp(6)) ?: return
        val chip = ImageView(context).apply {
            setImageResource(R.drawable.ic_mic_audio_lines)
            imageTintList = ColorStateList.valueOf(paints.ink)
            scaleType = ImageView.ScaleType.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        chip.background = background(false)
        val popup = PopupWindow(chip, bounds.width, bounds.height, false).apply {
            isTouchable = false
            isClippingEnabled = false
            setIsLaidOutInScreen(true)
        }
        try {
            popup.showAtLocation(anchor, Gravity.TOP or Gravity.LEFT, bounds.left, bounds.top)
        } catch (_: WindowManager.BadTokenException) {
            return
        }
        window = popup; target = bounds; icon = chip
        anchor.addOnAttachStateChangeListener(detach)
    }

    fun move(rawX: Float, rawY: Float) {
        val chip = icon ?: return
        val selected = target?.contains(rawX, rawY) == true
        if (chip.isSelected == selected) return
        chip.isSelected = selected
        chip.imageTintList = ColorStateList.valueOf(if (selected) paints.choiceInk else paints.ink)
        chip.background = background(selected)
    }

    fun release(rawX: Float, rawY: Float): Boolean {
        val selected = target?.contains(rawX, rawY) == true
        clear()
        return selected
    }

    fun clear() {
        anchor.removeOnAttachStateChangeListener(detach)
        window?.dismiss()
        window = null; target = null; icon = null
    }

    private fun background(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(10).toFloat()
        setColor(if (selected) paints.choice else paints.popup)
        setStroke(dp(1), paints.popupRim)
    }
}
