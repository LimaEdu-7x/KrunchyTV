package dev.krunchytv.tv

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconeAdaptativoTest {

    @Test
    fun iconeCarregaComoAdaptiveIconDrawable() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val icone = contexto.getDrawable(R.mipmap.ic_launcher)
        assertTrue(
            "esperado AdaptiveIconDrawable, veio ${icone?.javaClass?.name}",
            icone is AdaptiveIconDrawable,
        )
    }
}
