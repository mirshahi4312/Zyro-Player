package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read ZyroPlayer identity and creator strings from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ZyroPlayer", context.getString(R.string.app_name))
        assertEquals("EXE.ZYRON", context.getString(R.string.creator_credit_brand))
        assertEquals("EXE.SHAHID", context.getString(R.string.creator_credit_dev))
        assertEquals("@xtshahid", context.getString(R.string.creator_instagram_handle))
        assertEquals("com.zyroplayer.app", context.packageName)
    }
}
