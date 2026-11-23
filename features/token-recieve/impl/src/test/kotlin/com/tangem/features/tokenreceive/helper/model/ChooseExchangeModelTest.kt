package com.tangem.features.tokenreceive.helper.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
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
            stringReference("Coinbase") to ReceiveHelperExchangeIconUM.Letter("C"),
            stringReference("Robinhood") to ReceiveHelperExchangeIconUM.Letter("R"),
            stringReference("Kraken") to ReceiveHelperExchangeIconUM.Letter("K"),
            stringReference("Binance") to ReceiveHelperExchangeIconUM.Letter("B"),
            stringReference("Crypto.com") to ReceiveHelperExchangeIconUM.Letter("C"),
            stringReference("Uphold") to ReceiveHelperExchangeIconUM.Letter("U"),
            stringReference("OKX") to ReceiveHelperExchangeIconUM.Letter("O"),
            stringReference("MEXC") to ReceiveHelperExchangeIconUM.Letter("M"),
            stringReference("CoinSpot") to ReceiveHelperExchangeIconUM.Letter("C"),
            stringReference("Bybit") to ReceiveHelperExchangeIconUM.Letter("B"),
            resourceReference(R.string.common_other) to ReceiveHelperExchangeIconUM.More,
        )

        // Act
        val actual = createModel(onExchangeClick = {}).state.items.map { it.title to it.icon }

        // Assert
        assertThat(actual).containsExactlyElementsIn(expected).inOrder()
    }

    @Test
    fun `GIVEN exchange rows WHEN a row clicked THEN its exchange is passed to the callback`() {
        // Arrange
        val clicked = mutableListOf<ReceiveHelperExchange>()
        val model = createModel(onExchangeClick = { clicked += it })

        // Act
        model.state.items.forEach { it.onClick() }

        // Assert
        assertThat(clicked).containsExactlyElementsIn(ReceiveHelperExchange.entries).inOrder()
    }

    private fun createModel(onExchangeClick: (ReceiveHelperExchange) -> Unit) = ChooseExchangeModel(
        paramsContainer = MutableParamsContainer(ChooseExchangeComponent.Params(onExchangeClick = onExchangeClick)),
        dispatchers = TestingCoroutineDispatcherProvider(),
    )
}