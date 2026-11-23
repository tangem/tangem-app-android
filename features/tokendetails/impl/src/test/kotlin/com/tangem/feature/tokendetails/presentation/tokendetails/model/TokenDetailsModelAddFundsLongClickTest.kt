package com.tangem.feature.tokendetails.presentation.tokendetails.model

import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.models.StatusSource
import com.tangem.features.tokendetails.impl.R
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class TokenDetailsModelAddFundsLongClickTest : TokenDetailsModelTestBase() {

    @BeforeEach
    fun resetMessageMocks() {
        clearMocks(uiMessageSender, clipboardManager, answers = false)
    }

    @Test
    fun `GIVEN add funds receive enabled WHEN add funds long clicked THEN address copied and success toast sent`() =
        runTest {
            // Arrange
            every { tokenReceiveFeatureToggles.isAddFundsReceiveEnabled } returns true
            val model = createModel(testScope = this)
            emitStatus(createLoadedStatus(networkSource = StatusSource.ACTUAL))
            advanceUntilIdle()

            // Act
            model.redesignUiState.value.balanceBlockUM.addFundsButton.onLongClick!!()

            // Assert
            verify(exactly = 1) { clipboardManager.setText(text = "0x1", isSensitive = true) }
            verify(exactly = 1) {
                uiMessageSender.send(
                    match {
                        it is TangemToastMessage &&
                            it.label == resourceReference(R.string.wallet_notification_address_copied) &&
                            it.appearance == TangemToast.Appearance.Success &&
                            !it.isClosable
                    },
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN add funds receive disabled WHEN add funds long clicked THEN address copied without toast`() = runTest {
        // Arrange
        every { tokenReceiveFeatureToggles.isAddFundsReceiveEnabled } returns false
        val model = createModel(testScope = this)
        emitStatus(createLoadedStatus(networkSource = StatusSource.ACTUAL))
        advanceUntilIdle()

        // Act
        model.redesignUiState.value.balanceBlockUM.addFundsButton.onLongClick!!()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = "0x1", isSensitive = true) }
        verify(exactly = 0) { uiMessageSender.send(match { it is TangemToastMessage }) }
        model.onDestroy()
    }
}