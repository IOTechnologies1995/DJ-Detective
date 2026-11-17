package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.SongDetectiveRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    assertEquals("DJ Detective", appName)
  }

  @Test
  fun `retry exclusion ignores exact, remaster, featuring, and short-title guesses`() {
    val excluded = SongDetectiveRepository.buildExcludedKeySet(
      listOf(
        "Blinding Lights by The Weeknd",
        "One by U2"
      )
    )

    assertTrue(SongDetectiveRepository.isExcluded("Blinding Lights", "The Weeknd", excluded))
    assertTrue(SongDetectiveRepository.isExcluded("Blinding Lights (Radio Edit)", "The Weeknd feat. Rosalia", excluded))
    assertTrue(SongDetectiveRepository.isExcluded("One - Remastered 2011", "U2", excluded))
    assertFalse(SongDetectiveRepository.isExcluded("Someone", "U2", excluded))
    assertFalse(SongDetectiveRepository.isExcluded("Save Your Tears", "The Weeknd", excluded))
  }
}
