package com.tangem.features.polymarket.impl.common.analytics

import arrow.core.left
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsUserIdHandler
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class PredictionsAnalyticsWalletContextTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val trackingContextProxy: TrackingContextProxy = mockk(relaxed = true)
    private val analyticsUserIdHandler: AnalyticsUserIdHandler = mockk(relaxed = true)

    private val selectedWalletId = UserWalletId("011")
    private val polymarketWalletId = UserWalletId("022")
    private val anotherWalletId = UserWalletId("033")

    private val selectedWallet: UserWallet = mockk { every { walletId } returns selectedWalletId }
    private val polymarketWallet: UserWallet = mockk { every { walletId } returns polymarketWalletId }
    private val anotherWallet: UserWallet = mockk { every { walletId } returns anotherWalletId }

    private fun createContext() = PredictionsAnalyticsWalletContext(
        getUserWalletUseCase = getUserWalletUseCase,
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        trackingContextProxy = trackingContextProxy,
        analyticsUserIdHandler = analyticsUserIdHandler,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(getUserWalletUseCase, getSelectedWalletSyncUseCase, trackingContextProxy, analyticsUserIdHandler)
        every { getSelectedWalletSyncUseCase() } returns selectedWallet.right()
        every { getUserWalletUseCase(selectedWalletId) } returns selectedWallet.right()
        every { getUserWalletUseCase(polymarketWalletId) } returns polymarketWallet.right()
        every { getUserWalletUseCase(anotherWalletId) } returns anotherWallet.right()
    }

    @Test
    fun `GIVEN Polymarket wallet matches selected wallet WHEN activate and restore THEN context is untouched`() {
        // Arrange
        val context = createContext()

        // Act
        context.activate(selectedWalletId)
        context.restore()

        // Assert
        verify(exactly = 0) { trackingContextProxy.addContext(any<UserWallet>()) }
        verify(exactly = 0) { trackingContextProxy.removeContext() }
        verify(exactly = 0) { analyticsUserIdHandler.setUserId(any()) }
    }

    @Test
    fun `GIVEN different Polymarket wallet WHEN activate and restore THEN adds context and restores parent and userId`() {
        // Arrange
        val context = createContext()

        // Act
        context.activate(polymarketWalletId)
        context.restore()

        // Assert
        verifyOrder {
            trackingContextProxy.addContext(polymarketWallet)
            trackingContextProxy.removeContext()
            analyticsUserIdHandler.setUserId(selectedWalletId.stringValue)
        }
    }

    @Test
    fun `GIVEN already active Polymarket wallet WHEN activate called twice THEN adds context once`() {
        // Arrange
        val context = createContext()

        // Act
        context.activate(polymarketWalletId)
        context.activate(polymarketWalletId)

        // Assert
        verify(exactly = 1) { trackingContextProxy.addContext(polymarketWallet) }
    }

    @Test
    fun `GIVEN unknown Polymarket wallet WHEN activate THEN context is untouched`() {
        // Arrange
        val context = createContext()
        every { getUserWalletUseCase(polymarketWalletId) } returns GetUserWalletError.UserWalletNotFound.left()

        // Act
        context.activate(polymarketWalletId)
        context.restore()

        // Assert
        verify(exactly = 0) { trackingContextProxy.addContext(any<UserWallet>()) }
        verify(exactly = 0) { trackingContextProxy.removeContext() }
    }

    @Test
    fun `GIVEN no selected wallet WHEN activate and restore THEN removes context and clears userId`() {
        // Arrange
        val context = createContext()
        every { getSelectedWalletSyncUseCase() } returns GetUserWalletError.UserWalletNotFound.left()

        // Act
        context.activate(polymarketWalletId)
        context.restore()

        // Assert
        verifyOrder {
            trackingContextProxy.addContext(polymarketWallet)
            trackingContextProxy.removeContext()
            analyticsUserIdHandler.clearUserId()
        }
        verify(exactly = 0) { analyticsUserIdHandler.setUserId(any()) }
    }

    @Test
    fun `GIVEN active override WHEN switched to another wallet THEN restores previous before adding new`() {
        // Arrange
        val context = createContext()

        // Act
        context.activate(polymarketWalletId)
        context.activate(anotherWalletId)

        // Assert
        verifyOrder {
            trackingContextProxy.addContext(polymarketWallet)
            trackingContextProxy.removeContext()
            analyticsUserIdHandler.setUserId(selectedWalletId.stringValue)
            trackingContextProxy.addContext(anotherWallet)
        }
    }
}