package com.tangem.feature.swap

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.models.UiActions
import com.tangem.feature.swap.models.states.ChooseProviderSheetSource
import com.tangem.feature.swap.models.states.PercentDifference
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.ui.StateBuilder
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.Provider
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

/**
 * Tests for [StateBuilder.buildProvidersSheetSource] — builds the provider picker when it opens and
 * rebuilds it on every quote tick while it is open.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StateBuilderProvidersBottomSheetTest {

    private val actions: UiActions = mockk(relaxed = true)
    private val isBalanceHiddenProvider: Provider<Boolean> = mockk()
    private val appCurrencyProvider: Provider<AppCurrency> = mockk()
    private val isAccountsModeProvider: Provider<Boolean> = mockk()
    private val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork = mockk()

    private val providerA = provider(id = "provider-a")
    private val providerB = provider(id = "provider-b")

    private lateinit var sut: StateBuilder

    @BeforeEach
    fun setup() {
        every { isBalanceHiddenProvider() } returns false
        every { appCurrencyProvider() } returns AppCurrency.Default
        every { isAccountsModeProvider() } returns false

        sut = StateBuilder(
            actions = actions,
            isBalanceHiddenProvider = isBalanceHiddenProvider,
            appCurrencyProvider = appCurrencyProvider,
            isAccountsModeProvider = isAccountsModeProvider,
            isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN quotes of selected and other provider WHEN build THEN best rate badge is on the best and it is first`(
        model: BestRateModel,
    ) {
        // Arrange
        val states = mapOf(
            providerA to quote(providerA, toFiat = model.toFiatA),
            providerB to quote(providerB, toFiat = model.toFiatB),
        )

        // Act
        val source = build(states = states, pricesLowerBest = model.pricesLowerBest)

        // Assert
        assertThat(source.rows()).containsExactlyElementsIn(model.expectedRows).inOrder()
    }

    @Test
    fun `GIVEN region restricted quote WHEN build THEN row is unavailable without percent difference`() {
        // Arrange
        val states = mapOf(
            providerA to quote(providerA, toFiat = "110"),
            providerB to quote(providerB, toFiat = "120", isRestricted = true),
        )

        // Act
        val source = build(states = states, pricesLowerBest = mapOf(providerB.providerId to 0.5f))

        // Assert
        val row = source.row(providerB.providerId)
        assertThat(row.additionalBadge).isEqualTo(ProviderState.AdditionalBadge.Unavailable)
        assertThat(row.percentLowerThenBest).isEqualTo(PercentDifference.Empty)
    }

    @Test
    fun `GIVEN ordinary quote WHEN build THEN percent difference is applied`() {
        // Arrange
        val states = mapOf(
            providerA to quote(providerA, toFiat = "110"),
            providerB to quote(providerB, toFiat = "120"),
        )

        // Act
        val source = build(states = states, pricesLowerBest = mapOf(providerB.providerId to 0.5f))

        // Assert
        assertThat(source.row(providerB.providerId).percentLowerThenBest).isEqualTo(PercentDifference.Value(0.5f))
    }

    private fun provideTestModels() = listOf(
        BestRateModel(
            toFiatA = "120",
            toFiatB = "110",
            pricesLowerBest = mapOf(providerB.providerId to -9.09f),
            expectedRows = listOf(
                providerA.providerId to ProviderState.AdditionalBadge.BestTrade,
                providerB.providerId to ProviderState.AdditionalBadge.Empty,
            ),
        ),
        BestRateModel(
            toFiatA = "100",
            toFiatB = "110",
            pricesLowerBest = mapOf(providerB.providerId to 9.09f),
            expectedRows = listOf(
                providerB.providerId to ProviderState.AdditionalBadge.BestTrade,
                providerA.providerId to ProviderState.AdditionalBadge.Empty,
            ),
        ),
    )

    private fun build(
        states: Map<SwapProvider, SwapState>,
        pricesLowerBest: Map<String, Float>,
    ): ChooseProviderSheetSource = sut.buildProvidersSheetSource(
        selectedProviderId = providerA.providerId,
        pricesLowerBest = pricesLowerBest,
        providersStates = states,
        needApplyFCARestrictions = false,
    )

    private fun ChooseProviderSheetSource.rows(): List<Pair<String, ProviderState.AdditionalBadge>> {
        return allProviders.map { row -> row.id to (row as ProviderState.Content).additionalBadge }
    }

    private fun ChooseProviderSheetSource.row(id: String): ProviderState.Content {
        return allProviders.single { row -> row.id == id } as ProviderState.Content
    }

    private fun provider(id: String): SwapProvider = SwapProvider(
        providerId = id,
        name = id,
        type = ExchangeProviderType.DEX,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = null,
    )

    private fun quote(
        provider: SwapProvider,
        toFiat: String,
        isRestricted: Boolean = false,
    ): SwapState.QuotesLoadedState {
        val state = createQuotesLoadedState(provider = provider)
        return state.copy(
            fromTokenInfo = state.fromTokenInfo.copy(amountFiat = BigDecimal("100")),
            toTokenInfo = state.toTokenInfo.copy(
                tokenAmount = SwapAmount(value = BigDecimal(toFiat), decimals = state.toTokenInfo.tokenAmount.decimals),
                amountFiat = BigDecimal(toFiat),
            ),
            isRestricted = isRestricted,
        )
    }

    data class BestRateModel(
        val toFiatA: String,
        val toFiatB: String,
        val pricesLowerBest: Map<String, Float>,
        val expectedRows: List<Pair<String, ProviderState.AdditionalBadge>>,
    )
}