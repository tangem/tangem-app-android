package com.tangem.features.tokenreceive.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.domain.models.TokenReceiveType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenReceiveStateFactoryTest {

    @BeforeAll
    fun setUp() {
        mockkStatic("com.tangem.common.ui.extensions.NetworkIconExtKt")
    }

    @AfterAll
    fun tearDown() {
        unmockkAll()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN token and badge flag WHEN initial state THEN custom badge shown only for allowed custom token`(
        model: BadgeModel,
    ) {
        // Arrange
        val factory = TokenReceiveStateFactory(
            cryptoCurrency = token(isCustom = model.isCustom, iconUrl = model.iconUrl),
            addresses = emptyList(),
            tokenReceiveNotification = emptyList(),
            tokenReceiveType = TokenReceiveType.Default,
            shouldShowCustomBadge = model.shouldShowCustomBadge,
        )

        // Act
        val state = factory.getInitialState(tokenName = "USDC")

        // Assert
        assertThat(state.iconState.shouldShowCustomBadge).isEqualTo(model.expectedBadge)
    }

    private fun provideTestModels() = listOf(
        BadgeModel(isCustom = true, iconUrl = null, shouldShowCustomBadge = true, expectedBadge = true),
        BadgeModel(isCustom = true, iconUrl = ICON_URL, shouldShowCustomBadge = true, expectedBadge = true),
        BadgeModel(isCustom = true, iconUrl = null, shouldShowCustomBadge = false, expectedBadge = false),
        BadgeModel(isCustom = true, iconUrl = ICON_URL, shouldShowCustomBadge = false, expectedBadge = false),
        BadgeModel(isCustom = false, iconUrl = ICON_URL, shouldShowCustomBadge = true, expectedBadge = false),
        BadgeModel(isCustom = false, iconUrl = ICON_URL, shouldShowCustomBadge = false, expectedBadge = false),
    )

    data class BadgeModel(
        val isCustom: Boolean,
        val iconUrl: String?,
        val shouldShowCustomBadge: Boolean,
        val expectedBadge: Boolean,
    )

    private fun token(isCustom: Boolean, iconUrl: String?): CryptoCurrency.Token {
        val network: Network = mockk()
        every { network.isTestnet } returns false
        every { network.name } returns "Polygon"
        every { network.nameResolvingType } returns Network.NameResolvingType.NONE
        val currency: CryptoCurrency.Token = mockk()
        every { currency.symbol } returns "USDC"
        every { currency.name } returns "USD Coin"
        every { currency.network } returns network
        every { currency.iconUrl } returns iconUrl
        every { currency.isCustom } returns isCustom
        every { currency.contractAddress } returns "0xCONTRACT"
        every { currency.networkIconResId } returns ICON_RES_ID
        return currency
    }

    private companion object {
        const val ICON_RES_ID = 1
        const val ICON_URL = "https://icon.url/usdc.png"
    }
}