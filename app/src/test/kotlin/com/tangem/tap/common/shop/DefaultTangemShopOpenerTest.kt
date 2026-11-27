package com.tangem.tap.common.shop

import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase.Source
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultTangemShopOpenerTest {

    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase = mockk()
    private val urlOpener: UrlOpener = mockk(relaxUnitFun = true)

    private val opener = DefaultTangemShopOpener(
        generateBuyTangemCardLinkUseCase = generateBuyTangemCardLinkUseCase,
        urlOpener = urlOpener,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(generateBuyTangemCardLinkUseCase, urlOpener)
    }

    @Test
    fun `GIVEN a source WHEN open THEN the shop opens with the link of that source`() = runTest {
        // Arrange
        coEvery { generateBuyTangemCardLinkUseCase(Source.Welcome) } returns WELCOME_URL

        // Act
        val isOpened = opener.open(Source.Welcome)

        // Assert
        assertThat(isOpened).isTrue()
        verify(exactly = 1) { urlOpener.openUrl(WELCOME_URL) }
    }

    @Test
    fun `GIVEN the link can't be built WHEN open THEN nothing opens and false returned`() = runTest {
        // Arrange
        coEvery { generateBuyTangemCardLinkUseCase(Source.Settings) } throws IllegalStateException("broken")

        // Act
        val isOpened = opener.open(Source.Settings)

        // Assert
        assertThat(isOpened).isFalse()
        verify(exactly = 0) { urlOpener.openUrl(any()) }
    }

    private companion object {
        const val WELCOME_URL = "https://buy.tangem.com/en?utm_source=tangem-app&utm_campaign=welcome-en&promocode=GG10"
    }
}