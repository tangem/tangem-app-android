package com.tangem.features.onboarding.v2.addresssync

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.card.CardTypesResolver
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultAddressSyncAvailabilityTest {

    private val onboardingV2FeatureToggles: OnboardingV2FeatureToggles = mockk()
    private val scanResponse: ScanResponse = mockk()
    private val cardTypesResolver: CardTypesResolver = mockk()

    private val availability = DefaultAddressSyncAvailability(onboardingV2FeatureToggles)

    @BeforeAll
    fun mockScanResponseExtensions() {
        mockkStatic(SCAN_RESPONSE_EXT)
    }

    @AfterAll
    fun unmockScanResponseExtensions() {
        unmockkStatic(SCAN_RESPONSE_EXT)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(onboardingV2FeatureToggles, scanResponse, cardTypesResolver)
        every { scanResponse.cardTypesResolver } returns cardTypesResolver
        every { cardTypesResolver.isMultiwalletAllowed() } returns true
    }

    @ParameterizedTest
    @EnumSource(value = ProductType::class, names = ["Wallet", "Wallet2", "Ring"])
    fun `GIVEN toggle enabled AND a multi-wallet card WHEN isAvailable THEN true`(productType: ProductType) {
        // Arrange
        every { onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled } returns true
        every { scanResponse.productType } returns productType

        // Act
        val actual = availability.isAvailable(scanResponse)

        // Assert
        assertThat(actual).isTrue()
    }

    @ParameterizedTest
    @EnumSource(value = ProductType::class, names = ["Wallet", "Wallet2", "Ring"], mode = EnumSource.Mode.EXCLUDE)
    fun `GIVEN toggle enabled AND a card without address sync WHEN isAvailable THEN false`(productType: ProductType) {
        // Arrange
        every { onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled } returns true
        every { scanResponse.productType } returns productType

        // Act
        val actual = availability.isAvailable(scanResponse)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN toggle enabled AND a single-currency Wallet card WHEN isAvailable THEN false`() {
        // Arrange
        every { onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled } returns true
        every { scanResponse.productType } returns ProductType.Wallet
        every { cardTypesResolver.isMultiwalletAllowed() } returns false

        // Act
        val actual = availability.isAvailable(scanResponse)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN toggle disabled AND a multi-wallet card WHEN isAvailable THEN false`() {
        // Arrange
        every { onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled } returns false
        every { scanResponse.productType } returns ProductType.Wallet2

        // Act
        val actual = availability.isAvailable(scanResponse)

        // Assert
        assertThat(actual).isFalse()
    }

    private companion object {
        const val SCAN_RESPONSE_EXT = "com.tangem.domain.card.common.util.ScanResponseExtKt"
    }
}