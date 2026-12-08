package com.tangem.features.tangempay.withdraw.bank.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.features.tangempay.withdraw.bank.BASE_CHAIN_ID
import com.tangem.features.tangempay.withdraw.bank.BSC_CHAIN_ID
import com.tangem.features.tangempay.withdraw.bank.USDC_BASE
import com.tangem.features.tangempay.withdraw.bank.USDC_BSC
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawSource
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.paymentToken
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.Currency

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankWithdrawOptionsFactoryTest {

    private val usdcPolygon = paymentToken()
    private val usdcBase = paymentToken(networkId = "base", networkName = "Base", contractAddress = USDC_BASE)
    private val usdcBsc = paymentToken(networkId = "bsc", networkName = "BNB Smart Chain", contractAddress = USDC_BSC)
    private val usdtPolygon = paymentToken(contractAddress = "0xc2132D05D31c914a87C6611C10748AEb04B58e8F", symbol = "USDT")
    private val usdtBase = paymentToken(
        networkId = "base",
        networkName = "Base",
        contractAddress = "0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2",
        symbol = "USDT",
    )
    private val daiPolygon = paymentToken(
        contractAddress = "0x8f3Cf7ad23Cd3CaDbD9735AFf958023239c6A063",
        symbol = "DAI",
    )
    private val eurcBase = paymentToken(
        networkId = "base",
        networkName = "Base",
        contractAddress = "0x60a3E35Cc302bFA44Cb288Bc5a4F316Fdb1adb42",
        symbol = "EURC",
    )

    private val destinations = bankWithdrawOptions().destinations

    @Test
    fun `GIVEN available sources WHEN create THEN they come with the rails, the bounds and the account currency`() {
        // Arrange
        val sources = listOf(
            bankWithdrawSource(token = usdcPolygon, fiatBalance = BigDecimal("2325.55")),
            bankWithdrawSource(token = usdcBase, chainId = BASE_CHAIN_ID, fiatBalance = BigDecimal("12325.55")),
        )

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = destinations,
            sources = sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources)))
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN source account limits rule WHEN create THEN options carry it with the default range`(
        isLimitedPerRail: Boolean,
    ) {
        // Arrange
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = destinations,
            sources = sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = isLimitedPerRail,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources, isLimitedPerRail = isLimitedPerRail)),
        )
    }

    @Test
    fun `GIVEN SPEI not offered WHEN create THEN only fixed-fee ACH and wire rails offered`() {
        // Arrange
        val ach = offrampDestination(rail = BankRail.ACH)
        val wire = offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00"))
        val rails = listOf(
            offrampDestination(rail = BankRail.SPEI),
            ach,
            offrampDestination(rail = BankRail.WIRE, calculationType = FeeCalculationType.PERCENTAGE),
            wire,
        )
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources, destinations = listOf(ach, wire))),
        )
    }

    @Test
    fun `GIVEN SPEI offered WHEN create THEN SPEI kept with its percentage fee and percentage routes still dropped`() {
        // Arrange
        val ach = offrampDestination(rail = BankRail.ACH)
        val spei = offrampDestination(
            rail = BankRail.SPEI,
            fee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
        )
        val rails = listOf(
            ach,
            offrampDestination(rail = BankRail.WIRE, calculationType = FeeCalculationType.PERCENTAGE),
            spei,
        )
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = true,
            isSpeiOffered = true,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(
                bankWithdrawOptions(sources = sources, destinations = listOf(ach, spei), isLimitedPerRail = true),
            ),
        )
    }

    @Test
    fun `GIVEN SEPA rail beside ACH and SPEI WHEN create with SPEI offered THEN SEPA dropped`() {
        // Arrange
        val ach = offrampDestination(rail = BankRail.ACH)
        val spei = offrampDestination(rail = BankRail.SPEI)
        val rails = listOf(ach, offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR"), spei)
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = false,
            isSpeiOffered = true,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources, destinations = listOf(ach, spei))),
        )
    }

    @Test
    fun `GIVEN EUR account and SEPA beside US rails and SPEI WHEN create THEN only SEPA offered in EUR`() {
        // Arrange
        val sepa = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR")
        val rails = listOf(
            offrampDestination(rail = BankRail.ACH),
            sepa,
            offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00")),
            offrampDestination(rail = BankRail.SPEI),
        )
        val sources = listOf(bankWithdrawSource(token = eurcBase, chainId = BASE_CHAIN_ID))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = "EUR",
            isLimitedPerRail = true,
            isSpeiOffered = true,
            isEurAccount = true,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(
                bankWithdrawOptions(
                    sources = sources,
                    destinations = listOf(sepa),
                    currency = Currency.getInstance("EUR"),
                    defaultAmountLimits = EUR_ACCOUNT_DEFAULT_LIMITS,
                    isLimitedPerRail = true,
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideEurLimitModels")
    fun `GIVEN EUR account WHEN SEPA limits resolved THEN EUR rail limits apply or the ten euro minimum without a cap`(
        model: EurLimitModel,
    ) {
        // Arrange
        val sepa = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR", amountLimits = model.railLimits)
        val ready = BankWithdrawOptionsFactory.create(
            destinations = listOf(sepa),
            sources = listOf(bankWithdrawSource(token = eurcBase, chainId = BASE_CHAIN_ID)),
            balanceCurrencyCode = "EUR",
            isLimitedPerRail = true,
            isSpeiOffered = false,
            isEurAccount = true,
        ) as BankWithdrawAvailability.Ready

        // Act
        val actual = ready.options.amountLimitsFor(sepa)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN EUR account and no SEPA rail WHEN create THEN unavailable`() {
        // Arrange
        val rails = listOf(offrampDestination(rail = BankRail.ACH), offrampDestination(rail = BankRail.SPEI))
        val sources = listOf(bankWithdrawSource(token = eurcBase, chainId = BASE_CHAIN_ID))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = "EUR",
            isLimitedPerRail = true,
            isSpeiOffered = true,
            isEurAccount = true,
        )

        // Assert
        assertThat(actual).isEqualTo(BankWithdrawAvailability.Unavailable)
    }

    @Test
    fun `GIVEN a SPEI rail priced in MXN first and no account currency WHEN create THEN the ACH rail currency used`() {
        // Arrange
        val ach = offrampDestination(rail = BankRail.ACH)
        val rails = listOf(offrampDestination(rail = BankRail.SPEI, feeCurrency = "MXN"), ach)
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = null,
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources, destinations = listOf(ach))),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSortModels")
    fun `GIVEN sources WHEN create THEN available ones lead and each part is grouped by symbol with USDC first`(
        model: SortModel,
    ) {
        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = destinations,
            sources = model.sources,
            balanceCurrencyCode = "USD",
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = model.expected)))
    }

    @ParameterizedTest
    @MethodSource("provideNoOptionsModels")
    fun `GIVEN no rail or known currency or accepted source WHEN create THEN unavailable`(model: NoOptionsModel) {
        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = model.destinations,
            sources = model.sources,
            balanceCurrencyCode = model.balanceCurrencyCode,
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(BankWithdrawAvailability.Unavailable)
    }

    @ParameterizedTest
    @MethodSource("provideNothingToWithdrawModels")
    fun `GIVEN a rail the account can take and no token with balance WHEN create THEN nothing to withdraw`(
        model: NothingToWithdrawModel,
    ) {
        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = model.destinations,
            sources = emptyList(),
            balanceCurrencyCode = model.balanceCurrencyCode,
            isLimitedPerRail = model.isEurAccount,
            isSpeiOffered = model.isEurAccount,
            isEurAccount = model.isEurAccount,
        )

        // Assert
        assertThat(actual).isEqualTo(BankWithdrawAvailability.NothingToWithdraw)
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["XXXX"])
    fun `GIVEN account currency the platform does not know WHEN create THEN the rail fee currency is used`(
        balanceCurrencyCode: String?,
    ) {
        // Arrange
        val sources = listOf(bankWithdrawSource(token = usdcPolygon))
        val rails = listOf(offrampDestination())

        // Act
        val actual = BankWithdrawOptionsFactory.create(
            destinations = rails,
            sources = sources,
            balanceCurrencyCode = balanceCurrencyCode,
            isLimitedPerRail = false,
            isSpeiOffered = false,
        )

        // Assert
        assertThat(actual).isEqualTo(
            BankWithdrawAvailability.Ready(bankWithdrawOptions(sources = sources, destinations = rails)),
        )
    }

    private fun provideSortModels(): List<SortModel> {
        val usdcPolygonAvailable = bankWithdrawSource(token = usdcPolygon, fiatBalance = BigDecimal("100"))
        val usdtPolygonUnavailable = bankWithdrawSource(
            token = usdtPolygon,
            fiatBalance = BigDecimal("5"),
            isAvailable = false,
        )
        val usdcBaseUnavailable = bankWithdrawSource(
            token = usdcBase,
            chainId = BASE_CHAIN_ID,
            fiatBalance = BigDecimal("40"),
            isAvailable = false,
        )
        val usdcBaseAvailable = bankWithdrawSource(token = usdcBase, chainId = BASE_CHAIN_ID)
        val usdcBscUnavailable = bankWithdrawSource(token = usdcBsc, chainId = BSC_CHAIN_ID, isAvailable = false)
        val usdtPolygonAvailable = bankWithdrawSource(token = usdtPolygon)
        val usdtBaseAvailable = bankWithdrawSource(token = usdtBase, chainId = BASE_CHAIN_ID)
        val daiPolygonAvailable = bankWithdrawSource(token = daiPolygon)
        val usdcPolygonDefault = bankWithdrawSource(token = usdcPolygon)
        return listOf(
            SortModel(
                description = "unavailable sources follow the available one, USDC first among them",
                sources = listOf(usdtPolygonUnavailable, usdcPolygonAvailable, usdcBaseUnavailable),
                expected = listOf(usdcPolygonAvailable, usdcBaseUnavailable, usdtPolygonUnavailable),
            ),
            SortModel(
                description = "an unavailable source between available ones moves after them",
                sources = listOf(usdcPolygonDefault, usdcBscUnavailable, usdcBaseAvailable),
                expected = listOf(usdcPolygonDefault, usdcBaseAvailable, usdcBscUnavailable),
            ),
            SortModel(
                description = "an available USDT comes before an unavailable USDC",
                sources = listOf(usdcBaseUnavailable, usdtPolygonAvailable),
                expected = listOf(usdtPolygonAvailable, usdcBaseUnavailable),
            ),
            SortModel(
                description = "USDC comes first",
                sources = listOf(usdtPolygonAvailable, usdcPolygonDefault),
                expected = listOf(usdcPolygonDefault, usdtPolygonAvailable),
            ),
            SortModel(
                description = "other symbols keep the order they first appear in",
                sources = listOf(usdtPolygonAvailable, daiPolygonAvailable, usdtBaseAvailable),
                expected = listOf(usdtPolygonAvailable, usdtBaseAvailable, daiPolygonAvailable),
            ),
            SortModel(
                description = "one symbol on several networks keeps the given order",
                sources = listOf(usdcBaseAvailable, usdcPolygonDefault),
                expected = listOf(usdcBaseAvailable, usdcPolygonDefault),
            ),
        )
    }

    private fun provideEurLimitModels() = listOf(
        EurLimitModel(description = "no rail limits", railLimits = null, expected = EUR_ACCOUNT_DEFAULT_LIMITS),
        EurLimitModel(
            description = "rail limits in another currency",
            railLimits = AmountLimits(min = BigDecimal("2.00"), max = BigDecimal("500.00"), currency = "USD"),
            expected = EUR_ACCOUNT_DEFAULT_LIMITS,
        ),
        EurLimitModel(
            description = "rail limits in euros",
            railLimits = AmountLimits(min = BigDecimal("20.00"), max = BigDecimal("5000.00"), currency = "EUR"),
            expected = AmountLimits(min = BigDecimal("20.00"), max = BigDecimal("5000.00"), currency = "EUR"),
        ),
    )

    private fun provideNoOptionsModels(): List<NoOptionsModel> = listOf(
        NoOptionsModel(
            description = "no rail",
            destinations = emptyList(),
            sources = listOf(bankWithdrawSource(token = usdcPolygon)),
        ),
        NoOptionsModel(
            description = "only a SPEI rail and a percentage-fee rail",
            destinations = listOf(
                offrampDestination(rail = BankRail.SPEI),
                offrampDestination(calculationType = FeeCalculationType.PERCENTAGE),
            ),
            sources = listOf(bankWithdrawSource(token = usdcPolygon)),
        ),
        NoOptionsModel(
            description = "only a SEPA rail",
            destinations = listOf(offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR")),
            sources = listOf(bankWithdrawSource(token = usdcPolygon)),
        ),
        NoOptionsModel(
            description = "no rail and no source",
            destinations = emptyList(),
            sources = emptyList(),
        ),
        NoOptionsModel(
            description = "no currency the platform knows and no source",
            destinations = listOf(offrampDestination(feeCurrency = "XXXX")),
            sources = emptyList(),
            balanceCurrencyCode = null,
        ),
        NoOptionsModel(
            description = "only sources the off-ramp does not accept",
            destinations = destinations,
            sources = listOf(bankWithdrawSource(token = usdtPolygon, isAvailable = false)),
        ),
    )

    private fun provideNothingToWithdrawModels(): List<NothingToWithdrawModel> = listOf(
        NothingToWithdrawModel(description = "US rails", destinations = destinations),
        NothingToWithdrawModel(
            description = "account currency unknown, rail fee in dollars",
            destinations = destinations,
            balanceCurrencyCode = null,
        ),
        NothingToWithdrawModel(
            description = "EUR account with SEPA",
            destinations = listOf(
                offrampDestination(rail = BankRail.ACH),
                offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR"),
            ),
            balanceCurrencyCode = "EUR",
            isEurAccount = true,
        ),
    )

    internal data class SortModel(
        val description: String,
        val sources: List<BankWithdrawSource>,
        val expected: List<BankWithdrawSource>,
    )

    internal data class EurLimitModel(
        val description: String,
        val railLimits: AmountLimits?,
        val expected: AmountLimits,
    )

    internal data class NoOptionsModel(
        val description: String,
        val destinations: List<OfframpDestination>,
        val sources: List<BankWithdrawSource>,
        val balanceCurrencyCode: String? = "USD",
    )

    internal data class NothingToWithdrawModel(
        val description: String,
        val destinations: List<OfframpDestination>,
        val balanceCurrencyCode: String? = "USD",
        val isEurAccount: Boolean = false,
    )

    private companion object {
        val EUR_ACCOUNT_DEFAULT_LIMITS = AmountLimits(min = BigDecimal("10.00"), max = null, currency = "EUR")
    }
}