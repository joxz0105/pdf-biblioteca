package app.pdfbiblioteca.pages

data class FitSize(val width: Float, val height: Float)

object ThumbFit {
    /** Tamaño sin girar al que se dibuja una página de [w]×[h] para que, girada [rotation] grados, quepa en [boxW]×[boxH]. */
    fun unrotatedSize(w: Float, h: Float, rotation: Int, boxW: Float, boxH: Float): FitSize {
        val swap = rotation % 180 != 0
        val rw = if (swap) h else w
        val rh = if (swap) w else h
        // Se multiplica y luego se divide (en vez de usar una escala intermedia) para evitar errores de redondeo en Float.
        val widthLimited = boxW * rh <= boxH * rw
        val num = if (widthLimited) boxW else boxH
        val den = if (widthLimited) rw else rh
        return FitSize(w * num / den, h * num / den)
    }
}
