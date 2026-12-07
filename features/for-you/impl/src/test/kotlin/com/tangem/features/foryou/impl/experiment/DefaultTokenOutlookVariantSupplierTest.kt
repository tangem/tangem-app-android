package com.tangem.features.foryou.impl.experiment

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultTokenOutlookVariantSupplierTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val abTestsManager: ABTestsManager = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val walletId = UserWalletId("01")
    private val userWallet: UserWallet = mockk { every { walletId } returns UserWalletId("01") }
    private val selectedWallet = MutableStateFlow<UserWallet?>(null)
    private val supplier = DefaultTokenOutlookVariantSupplier(
        featureTogglesManager,
        abTestsManager,
        userWalletsListRepository,
    )

    init {
        every { userWalletsListRepository.selectedUserWallet } returns selectedWallet
    }

    @BeforeEach
    fun setUp() {
        clearMocks(featureTogglesManager, abTestsManager)
        selectedWallet.value = userWallet
        every { abTestsManager.hasFetchedVariants(walletId.hashedStringValue) } returns true
        stubToggle(isEnabled = true)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle on and variants fetched WHEN isVariantB THEN true only for treatment`(model: VariantModel) {
        // Arrange
        every { abTestsManager.getCachedValue(AMPLITUDE_KEY) } returns model.cachedValue

        // Act
        val actual = supplier.isVariantB()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN toggle off WHEN isVariantB THEN false without reading the experiment`() {
        // Arrange
        stubToggle(isEnabled = false)

        // Act
        val actual = supplier.isVariantB()

        // Assert
        assertThat(actual).isFalse()
        verify(exactly = 0) { abTestsManager.getCachedValue(any()) }
    }

    @Test
    fun `GIVEN variants of the selected wallet not fetched yet WHEN isVariantB THEN control without exposure`() {
        // Arrange
        every { abTestsManager.hasFetchedVariants(walletId.hashedStringValue) } returns false

        // Act
        val actual = supplier.isVariantB()

        // Assert
        assertThat(actual).isFalse()
        verify(exactly = 0) { abTestsManager.getCachedValue(any()) }
    }

    @Test
    fun `GIVEN no selected wallet WHEN isVariantB THEN control without exposure`() {
        // Arrange
        selectedWallet.value = null

        // Act
        val actual = supplier.isVariantB()

        // Assert
        assertThat(actual).isFalse()
        verify(exactly = 0) { abTestsManager.getCachedValue(any()) }
    }

    private fun provideTestModels() = listOf(
        VariantModel(cachedValue = "treatment", expected = true),
        VariantModel(cachedValue = "control", expected = false),
        VariantModel(cachedValue = null, expected = false),
    )

    data class VariantModel(val cachedValue: String?, val expected: Boolean)

    private fun stubToggle(isEnabled: Boolean) {
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_OUTLOOK_AB_TEST_ENABLED)
        } returns isEnabled
    }

    private companion object {
        const val AMPLITUDE_KEY = "twi_1702_token_outlook_price_block"
    }
}