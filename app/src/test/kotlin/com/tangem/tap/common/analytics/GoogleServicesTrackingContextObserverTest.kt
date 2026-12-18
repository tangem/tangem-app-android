package com.tangem.tap.common.analytics

import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

internal class GoogleServicesTrackingContextObserverTest {

    private val userPropertySetter: GoogleServicesUserPropertySetter = mockk(relaxed = true)
    private val observer = GoogleServicesTrackingContextObserver(userPropertySetter)

    private val coldWallet = MockUserWalletFactory.create()
    private val hotWallet = UserWallet.Hot(
        name = "Hot",
        walletId = UserWalletId("00aa"),
        hotWalletId = mockk(relaxed = true),
        wallets = null,
        isBackedUp = false,
    )

    @Test
    fun `GIVEN wallet WHEN setContext THEN property is set`() {
        // Act
        observer.setContext(coldWallet)

        // Assert
        verify(exactly = 1) { userPropertySetter.set() }
    }

    @Test
    fun `GIVEN property set for wallet WHEN its context is set or added again THEN property is not set again`() {
        // Act
        observer.setContext(coldWallet)
        observer.addContext(coldWallet)
        observer.setContext(coldWallet)

        // Assert
        verify(exactly = 1) { userPropertySetter.set() }
    }

    @Test
    fun `GIVEN property set for wallet WHEN addContext with another wallet THEN property is set for it`() {
        // Act
        observer.setContext(coldWallet)
        observer.addContext(hotWallet)

        // Assert
        verify(exactly = 2) { userPropertySetter.set() }
    }

    @Test
    fun `GIVEN scan response WHEN addContext THEN property is set`() {
        // Act
        observer.addContext(coldWallet.scanResponse)

        // Assert
        verify(exactly = 1) { userPropertySetter.set() }
    }

    @Test
    fun `GIVEN property set for wallet WHEN addContext with its scan response THEN property is not set again`() {
        // Act
        observer.setContext(coldWallet)
        observer.addContext(coldWallet.scanResponse)

        // Assert
        verify(exactly = 1) { userPropertySetter.set() }
    }

    @Test
    fun `GIVEN context WHEN eraseContext or removeContext THEN property is not set`() {
        // Act
        observer.eraseContext()
        observer.removeContext()

        // Assert
        verify(exactly = 0) { userPropertySetter.set() }
    }
}