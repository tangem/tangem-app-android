package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.ISSUER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.accountModified
import com.tangem.data.txhistory.xrp.XrpModelFixtures.issuedAmount
import com.tangem.data.txhistory.xrp.XrpModelFixtures.line
import com.tangem.data.txhistory.xrp.XrpModelFixtures.offer
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrpAmount
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.XrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class XrpRulesTest {

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP)
    private val context = TxTypeContext(
        address = WALLET,
        coin = coin,
        userWalletId = UserWalletId("0123456789abcdef"),
        scope = CoroutineScope(Dispatchers.Unconfined),
    )
    private val rules = XrpRules(context, currencyResolver(coin, isCaseSensitive = true), reserve = null)

    @Nested
    inner class Payments {

        @Test
        fun `GIVEN a payment the wallet received WHEN detect THEN a transfer the wallet paid nothing for`() {
            // Act
            val actual = rules.detect(XrpModelFixtures.xrpReceived()).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(xrpSdk("1"), isOutgoing = false, counterparty = OTHER) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN a payment the wallet sent WHEN detect THEN a transfer paid for with the fee of the network`() {
            // Act
            val actual = rules.detect(XrpModelFixtures.xrpSent(fee = "0.005061")).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(xrpSdk("1"), isOutgoing = true, counterparty = OTHER) to
                    TxFeeType.Network(xrpSdk("0.005061")),
            )
        }

        @Test
        fun `GIVEN a payment that created the account WHEN detect THEN an account activation the wallet paid nothing for`() {
            // Arrange
            val tx = transaction(
                amount = xrpAmount("30.687088"),
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                accountActivationType(received = xrpSdk("30.687088"), sender = OTHER) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN a payment that created the account WHEN the reserve is known THEN the activation carries it`() {
            // Arrange
            val reserveRules = rulesWithReserve(BigDecimal.ONE)
            val tx = transaction(
                amount = xrpAmount("30.687088"),
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
            )

            // Act
            val actual = reserveRules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                accountActivationType(
                    received = xrpSdk("30.687088"),
                    sender = OTHER,
                    reserve = coinAmount(coin, BigDecimal.ONE),
                ) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN a payment that created the account WHEN the reserve is unknown THEN the activation has none`() {
            // Arrange
            val unknownReserveRules = rulesWithReserve(reserve = null)
            val tx = transaction(
                account = OTHER,
                amount = xrpAmount("12.5"),
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "12.5")),
            )

            // Act
            val actual = unknownReserveRules.detect(tx).type

            // Assert
            assertThat(actual).isEqualTo(
                accountActivationType(received = xrpSdk("12.5"), sender = OTHER, reserve = null),
            )
        }

        @Test
        fun `GIVEN a payment that failed to create the account WHEN the reserve is known THEN it is no activation`() {
            // Arrange
            val reserveRules = rulesWithReserve(BigDecimal.ONE)
            val tx = transaction(
                amount = xrpAmount("30.687088"),
                result = "tecNO_DST_INSUF_XRP",
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
            )

            // Act
            val actual = reserveRules.detect(tx).type

            // Assert
            assertThat(actual).isEqualTo(
                transferType(xrpSdk("30.687088"), isOutgoing = false, counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN a payment that created the account of someone else WHEN detect THEN the wallet paid a transfer`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                amount = xrpAmount("1.044314"),
                nodes = listOf(accountModified(WALLET, "100", "98.95568")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(
                transferType(xrpSdk("1.04431"), isOutgoing = true, counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN a payment to the account that failed WHEN detect THEN it is not an activation`() {
            // Arrange
            val tx = transaction(
                amount = xrpAmount("30.687088"),
                result = "tecNO_DST_INSUF_XRP",
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(
                transferType(xrpSdk("30.687088"), isOutgoing = false, counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN a payment in one currency that the recipient got converted WHEN detect THEN it is still a transfer`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                amount = issuedAmount("USD", "5"),
                sendMax = xrpAmount("12"),
                nodes = listOf(accountModified(WALLET, "100", "87.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(transferType(xrpSdk("12"), isOutgoing = true, counterparty = OTHER))
        }

        @Test
        fun `GIVEN a payment that failed WHEN detect THEN a transfer of the payment as it was sent`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                result = "tecPATH_DRY",
                amount = xrpAmount("1"),
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(xrpSdk("1"), isOutgoing = true, counterparty = OTHER) to
                    TxFeeType.Network(xrpSdk("0.00001")),
            )
        }

        @Test
        fun `GIVEN a payment that failed and names no amount WHEN detect THEN a contract call named Payment`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                result = "tecPATH_DRY",
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "Payment", transfer = null) to
                    TxFeeType.Network(xrpSdk("0.00001")),
            )
        }

        @Test
        fun `GIVEN an issued currency the wallet received WHEN detect THEN a transfer of that token from the sender`() {
            // Arrange
            val tx = transaction(
                amount = issuedAmount("USD", "5"),
                nodes = listOf(line("USD", before = "0", after = "5")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdSdk("5"), isOutgoing = false, counterparty = OTHER) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN an issued currency with a long code sent WHEN detect THEN a transfer of the token by letters`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                amount = issuedAmount(LONG_CODE, "5"),
                nodes = listOf(accountModified(WALLET, "100", "99.99999"), line(LONG_CODE, before = "10", after = "5")),
            )
            val rlusd = issuedTokenAmount(LONG_CODE, symbol = "RLUSD", value = "5")

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(rlusd, isOutgoing = true, counterparty = OTHER) to TxFeeType.Network(xrpSdk("0.00001")),
            )
        }

        @Test
        fun `GIVEN a payment that gave the wallet XRP and a token WHEN detect THEN a contract call and no transfer`() {
            // Arrange
            val tx = transaction(
                amount = xrpAmount("1"),
                nodes = listOf(accountModified(WALLET, "100", "101"), line("USD", before = "0", after = "5")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "Payment", transfer = null) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN a payment between others that moved nothing of the wallet WHEN detect THEN a contract call`() {
            // Arrange
            val tx = transaction(account = OTHER, destination = ISSUER, amount = xrpAmount("1"))

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "Payment", transfer = null) to TxFeeType.None,
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FailedPayments {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a payment that failed WHEN detect THEN the transfer is the payment as it was sent`(
            model: FailedPaymentModel,
        ) {
            // Arrange
            val tx = transaction(
                account = model.account,
                destination = model.destination,
                amount = model.amount,
                result = "tecPATH_DRY",
            )

            // Act
            val actual = rules.detect(tx).type

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FailedPaymentModel(
                account = WALLET,
                destination = OTHER,
                amount = xrpAmount("1"),
                expected = transferType(xrpSdk("1"), isOutgoing = true, counterparty = OTHER),
            ),
            FailedPaymentModel(
                account = OTHER,
                destination = WALLET,
                amount = xrpAmount("1"),
                expected = transferType(xrpSdk("1"), isOutgoing = false, counterparty = OTHER),
            ),
            FailedPaymentModel(
                account = WALLET,
                destination = OTHER,
                amount = issuedAmount("USD", "5"),
                expected = transferType(usdSdk("5"), isOutgoing = true, counterparty = OTHER),
            ),
            FailedPaymentModel(
                account = OTHER,
                destination = WALLET,
                amount = issuedAmount(LONG_CODE, "5"),
                expected = transferType(
                    issuedTokenAmount(LONG_CODE, symbol = "RLUSD", value = "5"),
                    isOutgoing = false,
                    counterparty = OTHER,
                ),
            ),
        )
    }

    @Nested
    inner class Swaps {

        @Test
        fun `GIVEN an offer of the wallet that took XRP for a token WHEN detect THEN a swap of the two assets`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "98.99999"), line("USD", before = "0", after = "1.2")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(from = xrpSdk("1"), to = usdSdk("1.2")) to TxFeeType.Network(xrpSdk("0.00001")),
            )
        }

        @Test
        fun `GIVEN a payment of the wallet to itself that gave one asset and got another WHEN detect THEN a swap`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = WALLET,
                amount = issuedAmount("USD", "1.2"),
                sendMax = xrpAmount("2"),
                nodes = listOf(accountModified(WALLET, "100", "97.99999"), line("USD", before = "0", after = "1.2")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.Swap(from = xrpSdk("2"), to = usdSdk("1.2")))
        }

        @Test
        fun `GIVEN a payment of the wallet to itself that moved nothing WHEN detect THEN a contract call`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = WALLET,
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "Payment"))
        }

        @Test
        fun `GIVEN an offer placed that was not filled WHEN detect THEN a contract call named after the type`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "99.99999"), offer(Kind.Created)),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "OfferCreate"))
        }

        @Test
        fun `GIVEN an offer of the wallet that someone else filled WHEN detect THEN a guessed swap and no fee`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = OTHER,
                destination = null,
                nodes = listOf(
                    accountModified(WALLET, "100", "98.5"),
                    line("USD", before = "0", after = "1.2"),
                    offer(Kind.Deleted),
                ),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = xrpSdk("1.5"),
                    to = usdSdk("1.2"),
                    heuristic = TxType.Swap.Heuristic(methodId = null, methodName = "OfferCreate"),
                ) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN an offer of someone else that changed two assets of the wallet without its offer WHEN detect THEN no swap`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = OTHER,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "98.5"), line("USD", before = "0", after = "1.2")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "OfferCreate"))
        }

        @Test
        fun `GIVEN a swap whose token has a long code WHEN detect THEN the token is named by its letters`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                nodes = listOf(
                    accountModified(WALLET, "100", "98.99999"),
                    line(LONG_CODE, before = "0", after = "1.2"),
                ),
            )

            // Act
            val actual = (rules.detect(tx).type as TxType.Swap).to

            // Assert
            assertThat(actual).isEqualTo(issuedTokenAmount(currency = LONG_CODE, symbol = "RLUSD", value = "1.2"))
        }

        @Test
        fun `GIVEN a swap whose token the app has cached WHEN detect THEN the side carries the cached currency`() {
            // Arrange
            val cachedUsd = cachedToken(
                network = coin.network,
                id = "usd",
                contractAddress = "USD.$ISSUER",
                symbol = "USD",
                decimals = 6,
            )
            val cachedRules = XrpRules(
                context = context,
                currencies = currencyResolver(coin, setOf(cachedUsd), isCaseSensitive = true),
                reserve = null,
            )
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "98.99999"), line("USD", before = "0", after = "1.2")),
            )

            // Act
            val actual = (cachedRules.detect(tx).type as TxType.Swap).to

            // Assert
            assertThat(actual).isEqualTo(tokenAmount(cachedUsd, XrpModelFixtures.xrp("1.2")))
        }

        @Test
        fun `GIVEN an offer that failed WHEN detect THEN a contract call and not a swap`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                result = "tecKILLED",
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "OfferCreate"))
        }
    }

    @Nested
    inner class OtherTypes {

        @Test
        fun `GIVEN a trust line set WHEN detect THEN a contract call named TrustSet that paid the fee`() {
            // Arrange
            val tx = transaction(
                type = "TrustSet",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "99.99999"), line("USD", "0", "0", kind = Kind.Created)),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "TrustSet") to TxFeeType.Network(xrpSdk("0.00001")),
            )
        }

        @Test
        fun `GIVEN the deletion of the account WHEN detect THEN a transfer of what was left`() {
            // Arrange
            val tx = transaction(
                type = "AccountDelete",
                account = WALLET,
                destination = OTHER,
                fee = "0.2",
                nodes = listOf(XrpModelFixtures.account(Kind.Deleted, WALLET, "1.15001", "0")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                transferType(xrpSdk("0.95001"), isOutgoing = true, counterparty = OTHER) to
                    TxFeeType.Network(xrpSdk("0.2")),
            )
        }

        @Test
        fun `GIVEN a check cashed that gave the wallet a token WHEN detect THEN a transfer`() {
            // Arrange
            val tx = transaction(
                type = "CheckCash",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "99.99999"), line("USD", before = "0", after = "5")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(transferType(usdSdk("5"), isOutgoing = false, counterparty = null))
        }

        @Test
        fun `GIVEN a check cashed that moved nothing for the wallet WHEN detect THEN a contract call`() {
            // Arrange
            val tx = transaction(
                type = "CheckCash",
                account = WALLET,
                destination = null,
                result = "tecPATH_PARTIAL",
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "CheckCash"))
        }

        @Test
        fun `GIVEN liquidity added to a pool WHEN detect THEN a contract call named after the type with its fee`() {
            // Arrange
            val tx = transaction(
                type = "AMMDeposit",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "86.83719"), line("03ABD16B34F83DF0744EADF354B6FFBA8264711E", "0", "5606627")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "AMMDeposit"))
        }

        @Test
        fun `GIVEN a batch of the wallet WHEN detect THEN a contract call named Batch that paid the fee`() {
            // Arrange
            val tx = transaction(
                type = "Batch",
                account = WALLET,
                destination = null,
                fee = "0.00005",
                nodes = listOf(accountModified(WALLET, "100", "99.99995")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "Batch") to TxFeeType.Network(xrpSdk("0.00005")),
            )
        }

        @Test
        fun `GIVEN a transaction of an unknown type WHEN detect THEN a contract call without a name`() {
            // Arrange
            val tx = transaction(
                type = null,
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = rules.detect(tx).typeAndFee

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = null))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Statuses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a transaction WHEN detect THEN it is failed when the ledger says it failed`(model: StatusModel) {
            // Act
            val actual = rules.detect(model.transaction).status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(transaction = XrpModelFixtures.xrpSent(), expected = TxStatus.Confirmed),
            StatusModel(transaction = XrpModelFixtures.xrpReceived(), expected = TxStatus.Confirmed),
            StatusModel(transaction = failedPayment(amount = xrpAmount("1")), expected = TxStatus.Failed),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FailedTransactions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed transaction WHEN detect THEN the type it names and the failed status`(
            model: FailedModel,
        ) {
            // Act
            val actual = rules.detect(model.transaction)

            // Assert
            assertThat(actual).isEqualTo(
                result(model.expected, TxFeeType.Network(xrpSdk("0.00001")), TxStatus.Failed),
            )
        }

        private fun provideTestModels() = listOf(
            FailedModel(
                transaction = failedPayment(amount = xrpAmount("1")),
                expected = transferType(xrpSdk("1"), isOutgoing = true, counterparty = OTHER),
            ),
            FailedModel(
                transaction = failedPayment(amount = null),
                expected = TxType.ContractCall(methodId = null, methodName = "Payment", transfer = null),
            ),
            FailedModel(
                transaction = failedOwn(type = "OfferCreate", result = "tecKILLED"),
                expected = TxType.ContractCall(methodId = null, methodName = "OfferCreate", transfer = null),
            ),
            FailedModel(
                transaction = failedOwn(type = "TrustSet", result = "tecNO_LINE_INSUF_RESERVE"),
                expected = TxType.ContractCall(methodId = null, methodName = "TrustSet", transfer = null),
            ),
        )
    }

    data class StatusModel(val transaction: XrpTransaction, val expected: TxStatus)

    data class FailedModel(val transaction: XrpTransaction, val expected: TxType)

    data class FailedPaymentModel(
        val account: String,
        val destination: String,
        val amount: XrpAmount,
        val expected: TxType,
    )

    private fun failedPayment(amount: XrpAmount?) = transaction(
        account = WALLET,
        destination = OTHER,
        result = "tecPATH_DRY",
        amount = amount,
        nodes = listOf(accountModified(WALLET, "100", "99.99999")),
    )

    private fun failedOwn(type: String, result: String) = transaction(
        type = type,
        account = WALLET,
        destination = null,
        result = result,
        nodes = listOf(accountModified(WALLET, "100", "99.99999")),
    )

    private fun rulesWithReserve(reserve: BigDecimal?) =
        XrpRules(context, currencyResolver(coin, isCaseSensitive = true), reserve)

    private fun xrpSdk(value: String) = coinAmount(coin, XrpModelFixtures.xrp(value))

    private fun usdSdk(value: String) = issuedTokenAmount(currency = "USD", value = value)

    private fun issuedTokenAmount(currency: String, symbol: String = currency, value: String) = tokenAmount(
        network = coin.network,
        contractAddress = "$currency.$ISSUER",
        symbol = symbol,
        decimals = 15,
        value = XrpModelFixtures.xrp(value),
    )

    private companion object {
        const val LONG_CODE = "524C555344000000000000000000000000000000"
    }
}