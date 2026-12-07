package app.pdfbiblioteca.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingTempsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun cleanUp_borraSoloLosTemporalesPropiosYVaciaElRegistro() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val pending = PendingTemps(ctx)
        val mine = tmp.newFile(".pdfb-123.part")
        val other = tmp.newFile("libro.pdf")
        pending.add(mine)
        pending.add(other)
        pending.cleanUp()
        assertFalse(mine.exists())
        assertTrue(other.exists())
        assertEquals(
            emptySet<String>(),
            ctx.getSharedPreferences("pending_temps", Context.MODE_PRIVATE).getStringSet("paths", emptySet())
        )
    }
}
