package org.sourceforgery.template

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun tapUpdatesCount() {
        compose.onNodeWithText("Count: 0").performClick()
        compose.onNodeWithText("Count: 1").assertIsDisplayed()
    }
}\n