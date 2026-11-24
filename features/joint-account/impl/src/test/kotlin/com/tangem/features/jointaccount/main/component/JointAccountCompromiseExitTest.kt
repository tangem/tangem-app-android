package com.tangem.features.jointaccount.main.component

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class JointAccountCompromiseExitTest {

    private val alert: JointAccountCompromisedAlert = mockk(relaxed = true)
    private val closeFlow: () -> Unit = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(alert, closeFlow)
    }

    @Test
    fun `GIVEN compromised account WHEN exit THEN the flow closes with the alert shown`() {
        // Arrange
        val exit = createExit()

        // Act
        exit.exit()

        // Assert
        verify(exactly = 1) { closeFlow() }
        verify(exactly = 1) { alert.show(userWalletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN compromise reported by both screens WHEN exit twice THEN left once with one alert`() {
        // Arrange
        val exit = createExit()

        // Act
        exit.exit()
        exit.exit()

        // Assert
        verify(exactly = 1) { closeFlow() }
        verify(exactly = 1) { alert.show(userWalletId = any()) }
    }

    private fun createExit() = JointAccountCompromiseExit(
        userWalletId = USER_WALLET_ID,
        alert = alert,
        closeFlow = closeFlow,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}