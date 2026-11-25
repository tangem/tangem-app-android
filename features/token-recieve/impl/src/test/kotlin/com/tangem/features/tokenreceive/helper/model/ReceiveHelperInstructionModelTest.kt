package com.tangem.features.tokenreceive.helper.model

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.model.analytics.TokenReceiveCopyActionSource
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.features.tokenreceive.createCoin
import com.tangem.features.tokenreceive.helper.GetReceiveHelperReserveUseCase
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.ReceiveHelperInstructionFactory
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperInstructionComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class ReceiveHelperInstructionModelTest {

    private val getReceiveHelperReserveUseCase: GetReceiveHelperReserveUseCase = mockk()
    private val clipboardManager: ClipboardManager = mockk(relaxUnitFun = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val callback: ReceiveHelperInstructionComponent.ModelCallback = mockk(relaxUnitFun = true)

    private val xrp = createCoin(Blockchain.XRP, extrasType = Network.TransactionExtrasType.DESTINATION_TAG)
    private val userWalletId = UserWalletId(stringValue = "011")

    @BeforeEach
    fun resetMocks() {
        clearMocks(getReceiveHelperReserveUseCase, clipboardManager, messageSender, analyticsEventHandler, callback)
    }

    @Test
    fun `GIVEN XRP coin with reserve WHEN model created THEN instruction built and opened event sent`() = runTest {
        // Arrange
        coEvery { getReceiveHelperReserveUseCase(userWalletId, xrp) } returns BigDecimal.ONE
        val expected = ReceiveHelperInstructionFactory(currency = xrp, reserveAmount = BigDecimal.ONE)
            .create(ReceiveHelperExchange.Binance)

        // Act
        val model = createModel(exchange = ReceiveHelperExchange.Binance)
        advanceUntilIdle()

        // Assert
        val actual = requireNotNull(model.state.value)
        assertThat(listOf(actual.intro, actual.steps, actual.tip, actual.address))
            .containsExactly(expected.intro, expected.steps, expected.tip, ADDRESS)
            .inOrder()
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TokenReceiveNewAnalyticsEvent.InstructionOpened(
                    token = "XRP",
                    blockchainName = "XRP Ledger",
                    exchange = "Binance",
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN opened instruction WHEN copy address clicked THEN address copied and copy event sent`() = runTest {
        // Arrange
        coEvery { getReceiveHelperReserveUseCase(userWalletId, xrp) } returns null
        val model = createModel(exchange = ReceiveHelperExchange.Other)
        advanceUntilIdle()

        // Act
        requireNotNull(model.state.value).onCopyAddressClick()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = ADDRESS, isSensitive = true) }
        verify(exactly = 1) { messageSender.send(any()) }
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                    token = "XRP",
                    blockchainName = "XRP Ledger",
                    tokenReceiveSource = TokenReceiveCopyActionSource.Instruction,
                    exchange = "Other",
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN opened instruction WHEN need help clicked THEN need help event sent and parent notified`() = runTest {
        // Arrange
        coEvery { getReceiveHelperReserveUseCase(userWalletId, xrp) } returns null
        val model = createModel(exchange = ReceiveHelperExchange.Kraken)
        advanceUntilIdle()

        // Act
        requireNotNull(model.state.value).onNeedHelpClick()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TokenReceiveNewAnalyticsEvent.ButtonNeedHelp(
                    token = "XRP",
                    blockchainName = "XRP Ledger",
                    exchange = "Kraken",
                ),
            )
        }
        verify(exactly = 1) { callback.onNeedHelpClick() }
        model.onDestroy()
    }

    private fun TestScope.createModel(exchange: ReceiveHelperExchange) = ReceiveHelperInstructionModel(
        paramsContainer = MutableParamsContainer(
            ReceiveHelperInstructionComponent.Params(
                config = TokenReceiveConfig(
                    shouldShowWarning = false,
                    cryptoCurrency = xrp,
                    userWalletId = userWalletId,
                    shouldShowMemoDisclaimer = true,
                    receiveAddress = emptyList(),
                ),
                tokenName = "XRP",
                address = ADDRESS,
                exchange = exchange,
                callback = callback,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getReceiveHelperReserveUseCase = getReceiveHelperReserveUseCase,
        clipboardManager = clipboardManager,
        messageSender = messageSender,
        analyticsEventHandler = analyticsEventHandler,
    )

    private companion object {
        const val ADDRESS = "rHb9CJAWyB4rj91VRWn96DkukG4bwdtyTh"
    }
}