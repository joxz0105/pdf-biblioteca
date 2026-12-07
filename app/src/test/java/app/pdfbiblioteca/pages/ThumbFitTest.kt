package app.pdfbiblioteca.pages

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbFitTest {
    @Test fun vertical_giradaOcupaElAncho() {
        assertEquals(FitSize(50f, 100f), ThumbFit.unrotatedSize(100f, 200f, 0, 120f, 100f))
        assertEquals(FitSize(60f, 120f), ThumbFit.unrotatedSize(100f, 200f, 90, 120f, 100f))
        assertEquals(FitSize(60f, 120f), ThumbFit.unrotatedSize(100f, 200f, 270, 120f, 100f))
    }
}
