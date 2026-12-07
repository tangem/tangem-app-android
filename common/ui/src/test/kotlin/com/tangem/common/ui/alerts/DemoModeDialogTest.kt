package com.tangem.common.ui.alerts

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.R
import com.tangem.core.ui.extensions.resourceReference
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

internal class DemoModeDialogTest {

    @Test
    fun `GIVEN no arguments WHEN dialog built THEN it shows the demo feature disabled warning with OK`() {
        // Act
        val dialog = demoModeDialogMessage()

        // Assert
        assertThat(dialog.title).isEqualTo(resourceReference(id = R.string.common_warning))
        assertThat(dialog.message).isEqualTo(resourceReference(id = R.string.alert_demo_feature_disabled))
        assertThat(dialog.firstAction.title).isEqualTo(resourceReference(id = R.string.common_ok))
        assertThat(dialog.secondAction).isNull()
    }

    @Test
    fun `GIVEN a confirm callback WHEN OK clicked THEN the callback is invoked`() {
        // Arrange
        val onConfirmClick: () -> Unit = mockk(relaxed = true)
        val dialog = demoModeDialogMessage(onConfirmClick = onConfirmClick)

        // Act
        dialog.firstAction.onClick()

        // Assert
        verify(exactly = 1) { onConfirmClick() }
    }

    @Test
    fun `GIVEN a dismiss callback WHEN dialog dismissed THEN the callback is invoked`() {
        // Arrange
        val onDismissRequest: () -> Unit = mockk(relaxed = true)
        val dialog = demoModeDialogMessage(onDismissRequest = onDismissRequest)

        // Act
        dialog.onDismissRequest()

        // Assert
        verify(exactly = 1) { onDismissRequest() }
    }
}