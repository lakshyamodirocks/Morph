package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.BlankAiHostKernel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Blank AI Host", appName)
  }

  @Test
  fun `initialize BlankAiHostKernel with application context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val kernel = BlankAiHostKernel(context)
    assertNotNull(kernel.capabilityRegistry)
    assertNotNull(kernel.workspaceManager)
    assertNotNull(kernel.orchestrator)
  }
}
