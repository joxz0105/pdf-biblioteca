package app.pdfbiblioteca.viewer

import kotlin.math.sqrt

data class RenderSize(val width: Int, val height: Int)

object RenderMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val MAX_BITMAP_PIXELS = 12_000_000L

    /** Resolución de render según el zoom: 1x, 2x o 3x del ancho de pantalla. */
    fun zoomBucket(scale: Float): Int = when {
        scale <= 1.25f -> 1
        scale <= 2.25f -> 2
        else -> 3
    }

    /** Páginas visibles más [margin] a cada lado, dentro de [0, pageCount). */
    fun prefetchRange(firstVisible: Int, lastVisible: Int, pageCount: Int, margin: Int = 2): IntRange {
        if (pageCount <= 0 || lastVisible < firstVisible) return IntRange.EMPTY
        val start = (firstVisible - margin).coerceAtLeast(0)
        val end = (lastVisible + margin).coerceAtMost(pageCount - 1)
        return if (start > end) IntRange.EMPTY else start..end
    }

    /** Tamaño en píxeles para una página (en puntos PDF) con ancho objetivo, con tope de píxeles y misma proporción. */
    fun renderSize(pageWidth: Int, pageHeight: Int, targetWidthPx: Int): RenderSize {
        require(pageWidth > 0 && pageHeight > 0 && targetWidthPx > 0)
        var w = targetWidthPx.toLong()
        var h = (w * pageHeight + pageWidth / 2) / pageWidth
        if (w * h > MAX_BITMAP_PIXELS) {
            val factor = sqrt(MAX_BITMAP_PIXELS.toDouble() / (w * h))
            w = (w * factor).toLong()
            h = (h * factor).toLong()
        }
        return RenderSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    }

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /** Contenido escalado desde el borde izquierdo: el desplazamiento X válido es [ancho*(1-scale), 0]. */
    fun clampOffsetX(offsetX: Float, scale: Float, viewportWidth: Float): Float {
        val min = viewportWidth * (1f - scale)
        return offsetX.coerceIn(min, 0f)
    }
}
