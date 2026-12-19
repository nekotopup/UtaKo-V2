package com.utako.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TanyaEngineTest {
    @Test fun loadsModelAndClassifiesCommonQuestions() {
        val engine = TanyaEngine.load(ApplicationProvider.getApplicationContext<Context>())
        assertNotNull(engine)
        val e = engine!!
        val hello = e.predict("halo")!!
        assertEquals("GREETING", hello.intent)
        assertTrue(hello.confidence > 0.9f)
        assertEquals("TROUBLESHOOT", e.predict("lirik tidak muncul")!!.intent)
        assertEquals("FIND_FEATURE", e.predict("gimana cara ganti tema?")!!.intent)
        assertEquals("THANKS", e.predict("makasih ya")!!.intent)
    }
}
