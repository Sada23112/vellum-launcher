package app.vellum.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import app.vellum.launcher.R

class AlphabetRailView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onLetterSelected: ((letter: Char, isDragging: Boolean) -> Unit)? = null

    private var letters: List<Char> = emptyList()
    private var activeIndex: Int = -1

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.vellum_text_muted)
        textSize = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f, resources.displayMetrics
        )
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("monospace", Typeface.NORMAL)
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.vellum_primary)
        textSize = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics
        )
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("monospace", Typeface.BOLD)
    }

    fun setLetters(available: List<Char>) {
        letters = available
        activeIndex = -1
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (letters.isEmpty()) return

        val usableHeight = (height - paddingTop - paddingBottom).toFloat()
        if (usableHeight <= 0f) return

        val step = usableHeight / letters.size
        val centerX = width / 2f

        for (i in letters.indices) {
            val paint = if (i == activeIndex) activePaint else textPaint
            val baseline = paddingTop + step * i + step / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(letters[i].toString(), centerX, baseline, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (letters.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val usableHeight = (height - paddingTop - paddingBottom).coerceAtLeast(1)
                val fraction = ((event.y - paddingTop) / usableHeight).coerceIn(0f, 0.999f)
                val index = (fraction * letters.size).toInt().coerceIn(0, letters.lastIndex)
                if (index != activeIndex || event.actionMasked == MotionEvent.ACTION_DOWN) {
                    activeIndex = index
                    invalidate()
                    onLetterSelected?.invoke(letters[index], true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeIndex = -1
                invalidate()
                onLetterSelected?.invoke(' ', false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
