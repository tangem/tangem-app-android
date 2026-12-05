package com.tangem.features.tokenreceive.helper.model

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.tokenreceive.createCoin
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperComponent
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class ReceiveHelperModelTest {

    private val callback: ReceiveHelperComponent.ModelCallback = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(callback)
    }

    @Test
    fun `GIVEN exchange list WHEN exchange clicked THEN its instruction is pushed over the list`() {
        // Arrange
        val model = createModel()
        val stacks = mutableListOf<List<ReceiveHelperRoute>>()
        model.stackNavigation.subscribe { event -> stacks += event.transformer(listOf(ReceiveHelperRoute.ChooseExchange)) }

        // Act
        model.onExchangeClick(ReceiveHelperExchange.Binance)

        // Assert
        assertThat(stacks).containsExactly(
            listOf(ReceiveHelperRoute.ChooseExchange, ReceiveHelperRoute.Instruction(ReceiveHelperExchange.Binance)),
        )
    }

    @Test
    fun `GIVEN instruction WHEN need help clicked THEN parent callback is notified`() {
        // Arrange
        val model = createModel()

        // Act
        model.onNeedHelpClick()

        // Assert
        verify(exactly = 1) { callback.onNeedHelpClick() }
    }

    @Test
    fun `GIVEN helper sheet WHEN dismissed THEN parent callback is notified`() {
        // Arrange
        val model = createModel()

        // Act
        model.dismiss()

        // Assert
        verify(exactly = 1) { callback.onReceiveHelperDismiss() }
    }

    private fun createModel() = ReceiveHelperModel(
        paramsContainer = MutableParamsContainer(
            ReceiveHelperComponent.Params(
                config = TokenReceiveConfig(
                    shouldShowWarning = false,
                    cryptoCurrency = createCoin(Blockchain.Bitcoin),
                    userWalletId = UserWalletId(stringValue = "011"),
                    shouldShowMemoDisclaimer = false,
                    receiveAddress = emptyList(),
                ),
                tokenName = "BTC",
                address = "bc1qreceive",
                callback = callback,
            ),
        ),
        dispatchers = TestingCoroutineDispatcherProvider(),
    )
}