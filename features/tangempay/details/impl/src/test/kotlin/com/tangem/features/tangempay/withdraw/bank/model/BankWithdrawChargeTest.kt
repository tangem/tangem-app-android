package com.tangem.features.tangempay.withdraw.bank.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.bankOfframpQuote
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankWithdrawChargeTest {

    @ParameterizedTest
    @MethodSource("provideScheduledModels")
    fun `GIVEN rail fee WHEN scheduled THEN the fee goes on top of the amount`(model: ScheduledModel) {
        // Arrange
        val fee = offrampDestination(
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        ).fee

        // Act
        val actual = BankWithdrawCharge.Scheduled(amount = model.amount, fee = fee)

        // Assert
        assertThat(actual.figures(NETWORK_FEE)).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideQuotedModels")
    fun `GIVEN quote WHEN quoted THEN only the requested source amount at the scheduled tariff prices it`(
        model: QuotedModel,
    ) {
        // Act
        val actual = BankWithdrawCharge.Quoted.of(requested = model.requested, quote = model.quote)

        // Assert
        assertThat(actual?.let { QuotedFigures(it.sourceAmount, it.railFee, it.isRailFeeQuoted) })
            .isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideDraftChargeModels")
    fun `GIVEN draft and quote WHEN charge THEN a matching quote prices it, otherwise the fee schedule`(
        model: DraftChargeModel,
    ) {
        // Arrange
        val draft = BankWithdrawDraft(
            entry = BankWithdrawEntry.SeeAll,
            amount = model.amount,
            destination = speiDestination(),
        )

        // Act
        val actual = draft.charge(quote = model.quote)

        // Assert
        assertThat(actual?.let { it::class to it.figures(NETWORK_FEE) }).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN draft without amount WHEN charge THEN no charge`() {
        // Arrange
        val draft = BankWithdrawDraft(entry = BankWithdrawEntry.SeeAll, destination = speiDestination())

        // Act
        val actual = draft.charge(quote = bankOfframpQuote())

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideMaxAmountModels")
    fun `GIVEN balance WHEN maxAmountFor THEN the largest amount whose fees the balance covers`(model: MaxAmountModel) {
        // Arrange
        val destination = offrampDestination(
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        )

        // Act
        val actual = destination.maxAmountFor(balance = model.balance, networkFee = model.networkFee)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideLimitModels")
    fun `GIVEN amount limit WHEN maxAmountWithin THEN the largest entered amount the rail keeps within it`(
        model: LimitModel,
    ) {
        // Arrange
        val destination = offrampDestination(
            rail = model.rail,
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        )

        // Act
        val actual = destination.maxAmountWithin(BigDecimal("10000.00"))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideSourceAccountModels")
    fun `GIVEN source account WHEN isNetworkFeeCharged THEN only a money account pays it`(
        model: SourceAccountModel,
    ) {
        // Act
        val actual = model.account.isNetworkFeeCharged

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideScheduledModels() = listOf(
        ScheduledModel(
            amount = BigDecimal("500.00"),
            expected = ChargeFigures(
                sourceAmount = BigDecimal("501.00"),
                railFee = BigDecimal("1.00"),
                totalFee = BigDecimal("1.03"),
                total = BigDecimal("501.03"),
            ),
        ),
        ScheduledModel(
            amount = BigDecimal("3.00"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = ChargeFigures(
                sourceAmount = BigDecimal("3.54"),
                railFee = BigDecimal("0.54"),
                totalFee = BigDecimal("0.57"),
                total = BigDecimal("3.57"),
            ),
        ),
        ScheduledModel(
            amount = BigDecimal("1000.00"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            expected = ChargeFigures(
                sourceAmount = BigDecimal("1010.10"),
                railFee = BigDecimal("10.10"),
                totalFee = BigDecimal("10.13"),
                total = BigDecimal("1010.13"),
            ),
        ),
    )

    private fun provideQuotedModels() = listOf(
        QuotedModel(
            quote = bankOfframpQuote(),
            expected = QuotedFigures(BigDecimal("505.56"), BigDecimal("5.56"), isRailFeeQuoted = true),
        ),
        QuotedModel(
            quote = bankOfframpQuote(feeAmount = BigDecimal("5.55")),
            expected = QuotedFigures(BigDecimal("505.56"), BigDecimal("5.55"), isRailFeeQuoted = true),
        ),
        QuotedModel(
            quote = bankOfframpQuote(feeAmount = BigDecimal("5.57")),
            expected = QuotedFigures(BigDecimal("505.56"), BigDecimal("5.57"), isRailFeeQuoted = true),
        ),
        QuotedModel(
            quote = bankOfframpQuote(feeAmount = BigDecimal("5.570")),
            expected = QuotedFigures(BigDecimal("505.56"), BigDecimal("5.570"), isRailFeeQuoted = true),
        ),
        QuotedModel(quote = bankOfframpQuote(feeAmount = BigDecimal("5.54")), expected = null),
        QuotedModel(quote = bankOfframpQuote(feeAmount = BigDecimal("5.58")), expected = null),
        QuotedModel(
            quote = bankOfframpQuote(feeAmount = BigDecimal("5.06"), fee = PERCENTAGE_ONLY_REQUEST.fee),
            expected = null,
        ),
        QuotedModel(
            requested = PERCENTAGE_ONLY_REQUEST,
            quote = percentageOnlyQuote(feeAmount = BigDecimal("0.03")),
            expected = QuotedFigures(BigDecimal("3.03"), BigDecimal("0.03"), isRailFeeQuoted = true),
        ),
        QuotedModel(
            requested = PERCENTAGE_ONLY_REQUEST,
            quote = percentageOnlyQuote(feeAmount = BigDecimal("2.00")),
            expected = null,
        ),
        QuotedModel(
            requested = FIXED_FEE_REQUEST,
            quote = fixedFeeQuote(feeAmount = BigDecimal("1.00")),
            expected = QuotedFigures(BigDecimal("501.00"), BigDecimal("1.00"), isRailFeeQuoted = true),
        ),
        QuotedModel(
            requested = FIXED_FEE_REQUEST,
            quote = fixedFeeQuote(feeAmount = BigDecimal("2.00")),
            expected = null,
        ),
        QuotedModel(
            quote = bankOfframpQuote(feeAmount = null),
            expected = QuotedFigures(BigDecimal("505.56"), BigDecimal("5.56"), isRailFeeQuoted = false),
        ),
        QuotedModel(
            quote = bankOfframpQuote(sourceAmount = BigDecimal("505.560")),
            expected = QuotedFigures(BigDecimal("505.560"), BigDecimal("5.56"), isRailFeeQuoted = true),
        ),
        QuotedModel(quote = bankOfframpQuote(sourceAmount = BigDecimal("506.00")), expected = null),
    )

    private fun provideDraftChargeModels() = listOf(
        DraftChargeModel(
            amount = BigDecimal("500.009"),
            quote = null,
            expected = BankWithdrawCharge.Scheduled::class to ChargeFigures(
                sourceAmount = BigDecimal("505.56"),
                railFee = BigDecimal("5.56"),
                totalFee = BigDecimal("5.59"),
                total = BigDecimal("505.59"),
            ),
        ),
        DraftChargeModel(
            amount = BigDecimal("500"),
            quote = bankOfframpQuote(feeAmount = BigDecimal("5.55")),
            expected = BankWithdrawCharge.Quoted::class to ChargeFigures(
                sourceAmount = BigDecimal("505.56"),
                railFee = BigDecimal("5.55"),
                totalFee = BigDecimal("5.58"),
                total = BigDecimal("505.59"),
            ),
        ),
        DraftChargeModel(
            amount = BigDecimal("500"),
            quote = bankOfframpQuote(feeAmount = BigDecimal("200.00")),
            expected = BankWithdrawCharge.Scheduled::class to ChargeFigures(
                sourceAmount = BigDecimal("505.56"),
                railFee = BigDecimal("5.56"),
                totalFee = BigDecimal("5.59"),
                total = BigDecimal("505.59"),
            ),
        ),
        DraftChargeModel(
            amount = BigDecimal("500"),
            quote = bankOfframpQuote(sourceAmount = BigDecimal("506.00")),
            expected = BankWithdrawCharge.Scheduled::class to ChargeFigures(
                sourceAmount = BigDecimal("505.56"),
                railFee = BigDecimal("5.56"),
                totalFee = BigDecimal("5.59"),
                total = BigDecimal("505.59"),
            ),
        ),
    )

    private fun provideMaxAmountModels() = listOf(
        MaxAmountModel(balance = BigDecimal("10.00"), expected = BigDecimal("8.99")),
        MaxAmountModel(
            balance = BigDecimal("10.00"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = BigDecimal("9.39"),
        ),
        MaxAmountModel(
            balance = BigDecimal("1010.11"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            expected = BigDecimal("1000.00"),
        ),
        MaxAmountModel(
            balance = BigDecimal("7179.033527"),
            networkFee = BigDecimal("0.46"),
            railFee = BigDecimal("0.35"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.10"),
            expected = BigDecimal("7153.35"),
        ),
        MaxAmountModel(balance = BigDecimal("0.30"), expected = BigDecimal("-0.71")),
    )

    private fun provideLimitModels() = listOf(
        LimitModel(rail = BankRail.ACH, expected = BigDecimal("10000.00")),
        LimitModel(rail = BankRail.WIRE, expected = BigDecimal("10000.00")),
        LimitModel(
            rail = BankRail.SPEI,
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = BigDecimal("9899.50"),
        ),
        LimitModel(rail = BankRail.SEPA, expected = BigDecimal("9999.00")),
        LimitModel(
            rail = BankRail.SEPA,
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = BigDecimal("9899.50"),
        ),
    )

    private fun provideSourceAccountModels() = listOf(
        SourceAccountModel(account = BankWithdrawSourceAccount.Payment(USER_WALLET_ID), expected = false),
        SourceAccountModel(
            account = BankWithdrawSourceAccount.Money(
                USER_WALLET_ID,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            expected = true,
        ),
    )

    private fun BankWithdrawCharge.figures(networkFee: BigDecimal) = ChargeFigures(
        sourceAmount = sourceAmount,
        railFee = railFee,
        totalFee = totalFee(networkFee),
        total = total(networkFee),
    )

    internal data class ChargeFigures(
        val sourceAmount: BigDecimal,
        val railFee: BigDecimal,
        val totalFee: BigDecimal,
        val total: BigDecimal,
    )

    internal data class QuotedFigures(
        val sourceAmount: BigDecimal,
        val railFee: BigDecimal,
        val isRailFeeQuoted: Boolean,
    )

    internal data class ScheduledModel(
        val amount: BigDecimal,
        val expected: ChargeFigures,
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
    )

    internal data class QuotedModel(
        val quote: BankOfframpQuote,
        val expected: QuotedFigures?,
        val requested: BankWithdrawCharge.Scheduled = PERCENTAGE_WITH_FIXED_REQUEST,
    )

    internal data class DraftChargeModel(
        val amount: BigDecimal,
        val quote: BankOfframpQuote?,
        val expected: Pair<Any, ChargeFigures>,
    )

    internal data class LimitModel(
        val rail: BankRail,
        val expected: BigDecimal,
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
    )

    internal data class MaxAmountModel(
        val balance: BigDecimal,
        val expected: BigDecimal,
        val networkFee: BigDecimal = BigDecimal("0.01"),
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
    )

    internal data class SourceAccountModel(val account: BankWithdrawSourceAccount, val expected: Boolean)

    private fun percentageOnlyQuote(feeAmount: BigDecimal) = bankOfframpQuote(
        sourceAmount = BigDecimal("3.03"),
        feeAmount = feeAmount,
        fee = PERCENTAGE_ONLY_REQUEST.fee,
    )

    private fun fixedFeeQuote(feeAmount: BigDecimal) = bankOfframpQuote(
        sourceAmount = BigDecimal("501.00"),
        feeAmount = feeAmount,
        fee = FIXED_FEE_REQUEST.fee,
    )

    private companion object {
        val NETWORK_FEE = BigDecimal("0.03")
        val USER_WALLET_ID = UserWalletId("011")
        val PERCENTAGE_WITH_FIXED_REQUEST = BankWithdrawCharge.Scheduled(
            amount = BigDecimal("500.00"),
            fee = speiDestination().fee,
        )
        val PERCENTAGE_ONLY_REQUEST = BankWithdrawCharge.Scheduled(
            amount = BigDecimal("3.00"),
            fee = offrampDestination(
                rail = BankRail.SPEI,
                fee = BigDecimal("1"),
                calculationType = FeeCalculationType.PERCENTAGE,
            ).fee,
        )
        val FIXED_FEE_REQUEST = BankWithdrawCharge.Scheduled(
            amount = BigDecimal("500.00"),
            fee = offrampDestination(fee = BigDecimal("1.00")).fee,
        )
    }
}