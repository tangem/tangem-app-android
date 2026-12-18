package com.tangem.data.tangempay.util

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.model.bankofframp.OfframpSource
import com.tangem.domain.tangempay.model.bankofframp.OfframpToken
import com.tangem.spend.datasource.tangempay.models.response.AmountLimitsResponse
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpOptionsResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankOfframpOptionsConverterTest {

    @Test
    fun `GIVEN full options WHEN convert THEN sources and destinations mapped`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result())

        // Assert
        assertThat(actual.sources).containsExactly(
            OfframpSource(
                networkName = "polygon-pos",
                isTestnet = false,
                chainId = 137L,
                tokens = listOf(OfframpToken(symbol = "USDC", contractAddress = CONTRACT)),
            ),
        )
        assertThat(actual.destinations).containsExactly(
            OfframpDestination(
                rail = BankRail.ACH,
                currency = "USD",
                fee = OfframpFee(
                    name = "ACH",
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("1.50"),
                    currency = "USD",
                    description = "ACH offramp fee",
                ),
                eta = OfframpEta(minDays = 1, maxDays = 3),
                amountLimits = AmountLimits(min = BigDecimal("10"), max = null, currency = "USD"),
            ),
        )
    }

    @Test
    fun `GIVEN percentage fee with a fixed part WHEN convert THEN both parts mapped`() {
        // Arrange
        val destination = destination(
            rail = "SPEI",
            feeName = "SPEI",
            calculationType = "PERCENTAGE",
            feeDescription = "SPEI offramp fee",
            fixedAmount = BigDecimal("0.50"),
        )

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination)))

        // Assert
        assertThat(actual.destinations.single().fee).isEqualTo(
            OfframpFee(
                name = "SPEI",
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal("1.50"),
                currency = "USD",
                description = "SPEI offramp fee",
                fixedAmount = BigDecimal("0.50"),
            ),
        )
    }

    @Test
    fun `GIVEN destination without amount limits WHEN convert THEN destination kept without limits`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(amountLimits = null))))

        // Assert
        assertThat(actual.destinations.single().amountLimits).isNull()
    }

    @Test
    fun `GIVEN lowercase rail WHEN convert THEN rail recognised`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(rail = "wire"))))

        // Assert
        assertThat(actual.destinations.single().rail).isEqualTo(BankRail.WIRE)
    }

    @Test
    fun `GIVEN FEDWIRE rail WHEN convert THEN mapped to WIRE`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(rail = "FEDWIRE"))))

        // Assert
        assertThat(actual.destinations.single().rail).isEqualTo(BankRail.WIRE)
    }

    @Test
    fun `GIVEN WIRE and FEDWIRE destinations WHEN convert THEN a single wire destination kept`() {
        // Arrange
        val destinations = listOf(destination(rail = "WIRE", feeName = "Wire"), destination(rail = "FEDWIRE"))

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = destinations))

        // Assert
        assertThat(actual.destinations).containsExactly(
            OfframpDestination(
                rail = BankRail.WIRE,
                currency = "USD",
                fee = OfframpFee(
                    name = "Wire",
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("1.50"),
                    currency = "USD",
                    description = "ACH offramp fee",
                ),
                eta = OfframpEta(minDays = 1, maxDays = 3),
                amountLimits = AmountLimits(min = BigDecimal("10"), max = null, currency = "USD"),
            ),
        )
    }

    @Test
    fun `GIVEN SPEI destination in MXN with a percentage fee WHEN convert THEN SPEI destination kept`() {
        // Arrange
        val spei = destination(
            rail = "SPEI",
            currency = "MXN",
            feeName = "SPEI",
            calculationType = "PERCENTAGE",
            feeDescription = "SPEI offramp fee",
        )

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(), spei)))

        // Assert
        assertThat(actual.destinations).containsExactly(
            OfframpDestination(
                rail = BankRail.ACH,
                currency = "USD",
                fee = OfframpFee(
                    name = "ACH",
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("1.50"),
                    currency = "USD",
                    description = "ACH offramp fee",
                ),
                eta = OfframpEta(minDays = 1, maxDays = 3),
                amountLimits = AmountLimits(min = BigDecimal("10"), max = null, currency = "USD"),
            ),
            OfframpDestination(
                rail = BankRail.SPEI,
                currency = "MXN",
                fee = OfframpFee(
                    name = "SPEI",
                    calculationType = FeeCalculationType.PERCENTAGE,
                    amount = BigDecimal("1.50"),
                    currency = "USD",
                    description = "SPEI offramp fee",
                ),
                eta = OfframpEta(minDays = 1, maxDays = 3),
                amountLimits = AmountLimits(min = BigDecimal("10"), max = null, currency = "USD"),
            ),
        ).inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fee calculation type WHEN convert THEN known types mapped and unknown destination dropped`(
        model: CalculationTypeModel,
    ) {
        // Arrange
        val destinations = listOf(destination(calculationType = model.calculationType))

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = destinations))

        // Assert
        assertThat(actual.destinations.map { it.fee.calculationType }).isEqualTo(listOfNotNull(model.expected))
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", " "])
    fun `GIVEN destination without currency WHEN convert THEN destination kept without currency`(currency: String?) {
        // Act
        val actual = BankOfframpOptionsConverter.convert(
            result(destinations = listOf(destination(currency = currency))),
        )

        // Assert
        assertThat(actual.destinations.single().currency).isNull()
    }

    @Test
    fun `GIVEN blank fee name WHEN convert THEN fee name is null`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(feeName = " "))))

        // Assert
        assertThat(actual.destinations.single().fee.name).isNull()
    }

    @Test
    fun `GIVEN EUR account options WHEN convert THEN EURC on Base and the SEPA destination mapped`() {
        // Arrange
        val source = BankOfframpOptionsResponse.Source(
            name = "base",
            isTestnet = false,
            chainId = 8453L,
            tokens = listOf(BankOfframpOptionsResponse.Token(symbol = "EURC", contractAddress = EURC_CONTRACT)),
        )
        val sepa = destination(
            rail = "sepa",
            currency = "EUR",
            feeName = "SEPA",
            feeCurrency = "EUR",
            feeDescription = "SEPA offramp fee",
            amountLimits = AmountLimitsResponse(min = BigDecimal("10"), max = null, currency = "EUR"),
            isThirdPartyEnabled = false,
            isBusinessEnabled = false,
        )

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(sources = listOf(source), destinations = listOf(sepa)))

        // Assert
        assertThat(actual).isEqualTo(
            BankOfframpOptions(
                sources = listOf(
                    OfframpSource(
                        networkName = "base",
                        isTestnet = false,
                        chainId = 8453L,
                        tokens = listOf(OfframpToken(symbol = "EURC", contractAddress = EURC_CONTRACT)),
                    ),
                ),
                destinations = listOf(
                    OfframpDestination(
                        rail = BankRail.SEPA,
                        currency = "EUR",
                        fee = OfframpFee(
                            name = "SEPA",
                            calculationType = FeeCalculationType.FIXED,
                            amount = BigDecimal("1.50"),
                            currency = "EUR",
                            description = "SEPA offramp fee",
                        ),
                        eta = OfframpEta(minDays = 1, maxDays = 3),
                        amountLimits = AmountLimits(min = BigDecimal("10"), max = null, currency = "EUR"),
                        isThirdPartyEnabled = false,
                        isBusinessEnabled = false,
                    ),
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideRecipientFlagModels")
    fun `GIVEN recipient flags WHEN convert THEN a flag the rail does not set reads as not accepted`(
        model: RecipientFlagsModel,
    ) {
        // Arrange
        val destination = destination(
            isThirdPartyEnabled = model.isThirdPartyEnabled,
            isBusinessEnabled = model.isBusinessEnabled,
        )

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination)))

        // Assert
        val converted = actual.destinations.single()
        assertThat(converted.isThirdPartyEnabled to converted.isBusinessEnabled).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN unknown rail WHEN convert THEN destination dropped`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = listOf(destination(rail = "BACS"))))

        // Assert
        assertThat(actual.destinations).isEmpty()
    }

    @Test
    fun `GIVEN destination without fee or eta WHEN convert THEN destination dropped`() {
        // Arrange
        val destinations = listOf(destination(hasFee = false), destination(hasEta = false))

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(destinations = destinations))

        // Assert
        assertThat(actual.destinations).isEmpty()
    }

    @Test
    fun `GIVEN source whose tokens all lack a contract address WHEN convert THEN source dropped`() {
        // Arrange
        val source = source(tokens = listOf(BankOfframpOptionsResponse.Token(symbol = "USDC", contractAddress = null)))

        // Act
        val actual = BankOfframpOptionsConverter.convert(result(sources = listOf(source)))

        // Assert
        assertThat(actual.sources).isEmpty()
    }

    @Test
    fun `GIVEN source without chain id WHEN convert THEN source dropped`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(result(sources = listOf(source(chainId = null))))

        // Assert
        assertThat(actual.sources).isEmpty()
    }

    @Test
    fun `GIVEN empty result WHEN convert THEN empty options`() {
        // Act
        val actual = BankOfframpOptionsConverter.convert(BankOfframpOptionsResponse.Result(null, null))

        // Assert
        assertThat(actual.sources).isEmpty()
        assertThat(actual.destinations).isEmpty()
    }

    private fun result(
        sources: List<BankOfframpOptionsResponse.Source> = listOf(source()),
        destinations: List<BankOfframpOptionsResponse.Destination> = listOf(destination()),
    ) = BankOfframpOptionsResponse.Result(sources = sources, destinations = destinations)

    private fun source(
        chainId: Long? = 137L,
        tokens: List<BankOfframpOptionsResponse.Token> = listOf(
            BankOfframpOptionsResponse.Token(symbol = "USDC", contractAddress = CONTRACT),
        ),
    ) = BankOfframpOptionsResponse.Source(
        name = "polygon-pos",
        isTestnet = false,
        chainId = chainId,
        tokens = tokens,
    )

    private fun destination(
        rail: String? = "ACH",
        currency: String? = "USD",
        feeName: String? = "ACH",
        calculationType: String? = "FIXED",
        feeCurrency: String = "USD",
        feeDescription: String? = "ACH offramp fee",
        fixedAmount: BigDecimal? = null,
        amountLimits: AmountLimitsResponse? = AmountLimitsResponse(min = BigDecimal("10"), max = null, currency = "USD"),
        isThirdPartyEnabled: Boolean? = null,
        isBusinessEnabled: Boolean? = null,
        hasFee: Boolean = true,
        hasEta: Boolean = true,
    ) = BankOfframpOptionsResponse.Destination(
        rail = rail,
        currency = currency,
        fee = BankOfframpOptionsResponse.Fee(
            name = feeName,
            calculationType = calculationType,
            amount = BigDecimal("1.50"),
            fixedAmount = fixedAmount,
            currency = feeCurrency,
            description = feeDescription,
        ).takeIf { hasFee },
        eta = BankOfframpOptionsResponse.Eta(minDays = 1, maxDays = 3).takeIf { hasEta },
        amountLimits = amountLimits,
        isThirdPartyEnabled = isThirdPartyEnabled,
        isBusinessEnabled = isBusinessEnabled,
    )

    private fun provideTestModels() = listOf(
        CalculationTypeModel(calculationType = "FIXED", expected = FeeCalculationType.FIXED),
        CalculationTypeModel(calculationType = "percentage", expected = FeeCalculationType.PERCENTAGE),
        CalculationTypeModel(calculationType = null, expected = FeeCalculationType.FIXED),
        CalculationTypeModel(calculationType = "TIERED", expected = null),
    )

    internal data class CalculationTypeModel(
        val calculationType: String?,
        val expected: FeeCalculationType?,
    )

    private fun provideRecipientFlagModels() = listOf(
        RecipientFlagsModel(isThirdPartyEnabled = true, isBusinessEnabled = true, expected = true to true),
        RecipientFlagsModel(isThirdPartyEnabled = true, isBusinessEnabled = false, expected = true to false),
        RecipientFlagsModel(isThirdPartyEnabled = false, isBusinessEnabled = false, expected = false to false),
        RecipientFlagsModel(isThirdPartyEnabled = null, isBusinessEnabled = null, expected = false to false),
    )

    internal data class RecipientFlagsModel(
        val isThirdPartyEnabled: Boolean?,
        val isBusinessEnabled: Boolean?,
        val expected: Pair<Boolean, Boolean>,
    )

    private companion object {
        const val CONTRACT = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
        const val EURC_CONTRACT = "0x60a3E35Cc302bFA44Cb288Bc5a4F316Fdb1adb42"
    }
}