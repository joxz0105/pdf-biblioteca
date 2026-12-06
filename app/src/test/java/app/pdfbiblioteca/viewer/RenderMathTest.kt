package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RenderMathTest {

    @Test fun zoomBucket_limites() {
        assertEquals(1, RenderMath.zoomBucket(1f))
        assertEquals(1, RenderMath.zoomBucket(1.25f))
        assertEquals(2, RenderMath.zoomBucket(1.3f))
        assertEquals(2, RenderMath.zoomBucket(2.25f))
        assertEquals(3, RenderMath.zoomBucket(2.3f))
        assertEquals(3, RenderMath.zoomBucket(5f))
    }

    @Test fun prefetchRange_casos() {
        assertEquals(0..3, RenderMath.prefetchRange(0, 1, 10))
        assertEquals(3..8, RenderMath.prefetchRange(5, 6, 10))
        assertEquals(6..9, RenderMath.prefetchRange(8, 9, 10))
        assertTrue(RenderMath.prefetchRange(0, 0, 0).isEmpty())
        assertTrue(RenderMath.prefetchRange(3, 2, 10).isEmpty())
    }

    @Test fun renderSize_cartaAncho1080() {
        assertEquals(RenderSize(1080, 1398), RenderMath.renderSize(612, 792, 1080))
    }

    @Test fun renderSize_respetaLimiteDePixeles() {
        val s = RenderMath.renderSize(612, 792, 10_000)
        assertTrue(s.width.toLong() * s.height <= RenderMath.MAX_BITMAP_PIXELS)
        val aspect = s.width.toDouble() / s.height
        assertTrue(abs(aspect - 612.0 / 792.0) < 0.01)
    }

    @Test fun clampScale_rango() {
        assertEquals(1f, RenderMath.clampScale(0.5f), 0f)
        assertEquals(5f, RenderMath.clampScale(10f), 0f)
        assertEquals(2f, RenderMath.clampScale(2f), 0f)
    }

    @Test fun clampOffsetX_rango() {
        assertEquals(-500f, RenderMath.clampOffsetX(-500f, 2f, 1000f), 0f)
        assertEquals(-1000f, RenderMath.clampOffsetX(-1500f, 2f, 1000f), 0f)
        assertEquals(0f, RenderMath.clampOffsetX(100f, 2f, 1000f), 0f)
        assertEquals(0f, RenderMath.clampOffsetX(-300f, 1f, 1000f), 0f)
    }
}
