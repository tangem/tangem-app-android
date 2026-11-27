package com.tangem.features.tokenreceive.helper.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.generated.assets.*
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.component.ChooseExchangeComponent
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import com.tangem.features.tokenreceive.impl.R
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import org.junit.jupiter.api.Test

internal class ChooseExchangeModelTest {

    @Test
    fun `GIVEN exchanges WHEN model created THEN rows follow the support order with titles and letter icons`() {
        // Arrange
        val expected = listOf(
            stringReference("Coinbase") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_coinbase),
            stringReference("Robinhood") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_robinhood),
            stringReference("Kraken") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_kraken),
            stringReference("Binance") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_binance),
            stringReference("Crypto.com") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_crypto),
            stringReference("Uphold") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_uphold),
            stringReference("OKX") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_okx),
            stringReference("MEXC") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_mexc),
            stringReference("CoinSpot") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_coinspot),
            stringReference("Bybit") to ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_bybit),
            resourceReference(R.string.common_other) to ReceiveHelperExchangeIconUM.More,
        )

        // Act
        val actual = createModel(callback = {}).state.items.map { it.title to it.icon }

        // Assert
        assertThat(actual).containsExactlyElementsIn(expected).inOrder()
    }

    @Test
    fun `GIVEN exchange rows WHEN a row clicked THEN its exchange is passed to the callback`() {
        // Arrange
        val clicked = mutableListOf<ReceiveHelperExchange>()
        val model = createModel(callback = { clicked += it })

        // Act
        model.state.items.forEach { it.onClick() }

        // Assert
        assertThat(clicked).containsExactlyElementsIn(ReceiveHelperExchange.entries).inOrder()
    }

    private fun createModel(callback: ChooseExchangeComponent.ModelCallback) = ChooseExchangeModel(
        paramsContainer = MutableParamsContainer(ChooseExchangeComponent.Params(callback = callback)),
        dispatchers = TestingCoroutineDispatcherProvider(),
    )
}