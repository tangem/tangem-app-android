package com.tangem.data.txhistory.list

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressAsset.ID as ExpressAssetId
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.express.models.ExpressTransactionAsset
import com.tangem.domain.express.models.OnrampTransaction
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.tokens.model.Amount
import com.tangem.domain.tokens.model.AmountType
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.txhistory.model.explorerHash
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TxHistoryInfoMergerTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeterministicHashMatch {

        @Test
        fun `GIVEN express op matched to on-chain by hash WHEN merge THEN enriched single row and on-chain not duplicated`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 100))
            val express = listOf(createSwap(matchHash = "h1", status = ExpressExchangeStatus.Waiting))

            // Act
            val result = merge(onChain, express)

            // Assert
            assertThat(result).hasSize(1)
            val row = result.single()
            assertThat(row).isInstanceOf(ExpressTx.Swap::class.java)
            assertThat((row as ExpressTx).txInfo).isInstanceOf(OnChainTx.BSDK::class.java)
        }

        @Test
        fun `GIVEN unmatched active express op WHEN merge THEN standalone live row kept`() {
            // Arrange
            val express = listOf(createSwap(matchHash = "missing", status = ExpressExchangeStatus.Waiting))

            // Act
            val result = merge(onChain = emptyList(), express = express)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isNull()
        }

        @Test
        fun `GIVEN unmatched terminal outgoing swap WHEN merge THEN standalone row kept`() {
            // Arrange: the outgoing (pay-in) side is always kept — see UnmatchedTerminalHiding for the hidden case.
            val express = listOf(
                createSwap(matchHash = "missing", status = ExpressExchangeStatus.Finished, isOutgoing = true),
            )

            // Act
            val result = merge(onChain = emptyList(), express = express)

            // Assert
            assertThat(result).hasSize(1)
            val row = result.single()
            assertThat(row).isInstanceOf(ExpressTx.Swap::class.java)
            assertThat((row as ExpressTx).txInfo).isNull()
        }

        @Test
        fun `GIVEN on-chain tx unclaimed by express WHEN merge THEN passed through as OnChain`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 100))

            // Act
            val result = merge(onChain, express = emptyList())

            // Assert
            assertThat(result).hasSize(1)
            assertThat(result.single()).isInstanceOf(OnChainTx.BSDK::class.java)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN hashes differing only in case WHEN merge THEN matched into one enriched row`(model: HashCaseModel) {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = model.onChainHash, timestamp = 100))
            val express = listOf(createSwap(matchHash = model.expressHash, status = ExpressExchangeStatus.Waiting))

            // Act
            val result = merge(onChain, express)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isEqualTo(OnChainTx.BSDK(onChain.single()))
        }

        private fun provideTestModels() = listOf(
            HashCaseModel(onChainHash = HASH_LOWERCASE, expressHash = HASH_UPPERCASE),
            HashCaseModel(onChainHash = HASH_UPPERCASE, expressHash = HASH_LOWERCASE),
            HashCaseModel(onChainHash = HASH_LOWERCASE, expressHash = HASH_LOWERCASE),
        )

        @Test
        fun `GIVEN rows of different timestamps WHEN merge THEN sorted by timestamp descending`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 100))
            val express = listOf(
                createSwap(matchHash = "missing", createdAtMillis = 200, status = ExpressExchangeStatus.Waiting),
            )

            // Act
            val result = merge(onChain, express)

            // Assert
            assertThat(result.map { it.timestampMillis }).containsExactly(200L, 100L).inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HeuristicFallbackMatch {

        @Test
        fun `GIVEN incoming swap without payout hash WHEN on-chain credit matches address amount time THEN one enriched row`() {
            // Arrange: the provider never returned the payout hash, so only the heuristic can join the pair.
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Finished,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    fromAddress = "mySource",
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            val row = result.single()
            assertThat(row).isInstanceOf(ExpressTx.Swap::class.java)
            assertThat((row as ExpressTx).txInfo?.explorerHash).isEqualTo("credit")
        }

        @Test
        fun `GIVEN incoming swap WHEN on-chain sender is the user THEN self-transfer not matched and both rows kept`() {
            // Arrange: active deal so the unmatched express row stays visible (terminal hiding is covered elsewhere).
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "mySource",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Waiting,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    fromAddress = "mySource",
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }

        @Test
        fun `GIVEN incoming swap WHEN on-chain tx is outside the 24h window THEN not matched`() {
            // Arrange: active deal so the unmatched express row stays visible (terminal hiding is covered elsewhere).
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 100 + DAY_MILLIS + 1,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Waiting,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }

        @Test
        fun `GIVEN incoming swap with expected amount only WHEN on-chain amount is beyond slippage THEN not matched`() {
            // Arrange: active deal so the unmatched express row stays visible (terminal hiding is covered elsewhere).
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.01"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Waiting,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }

        @Test
        fun `GIVEN outgoing swap without payin hash WHEN on-chain pay-in matches deposit address and amount THEN matched`() {
            // Arrange
            val onChain = listOf(
                createTxInfo(
                    txHash = "payin",
                    timestamp = 120,
                    isOutgoing = true,
                    sourceAddress = "mySource",
                    destinationAddress = "providerDeposit",
                    amount = BigDecimal("1.5"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Confirming,
                    isOutgoing = true,
                    createdAtMillis = 100,
                    fromAddress = "mySource",
                    payinAddress = "providerDeposit",
                    fromAmount = BigDecimal("1.5"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = FROM_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo?.explorerHash).isEqualTo("payin")
        }

        @Test
        fun `GIVEN refunded swap WHEN incoming refund is within window and amount tolerance THEN matched`() {
            // Arrange: refund returns the from-asset to the user on the from-token screen.
            val onChain = listOf(
                createTxInfo(
                    txHash = "refund",
                    timestamp = 2000,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "mySource",
                    amount = BigDecimal("1.4"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Refunded,
                    isOutgoing = true,
                    createdAtMillis = 100,
                    updatedAtMillis = 1000,
                    fromAddress = "mySource",
                    fromAmount = BigDecimal("1.5"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = FROM_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo?.explorerHash).isEqualTo("refund")
        }

        @Test
        fun `GIVEN onramp without payout hash WHEN on-chain credit matches address amount time THEN matched`() {
            // Arrange
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createOnramp(
                    matchHash = null,
                    status = ExpressOnrampStatus.Finished,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo?.explorerHash).isEqualTo("credit")
        }

        @Test
        fun `GIVEN two on-chain candidates WHEN incoming swap matches both THEN the closest in time is claimed and the other passes through`() {
            // Arrange
            val near = createTxInfo(
                txHash = "near",
                timestamp = 150,
                isOutgoing = false,
                sourceAddress = "provider",
                destinationAddress = "myPayout",
                amount = BigDecimal("0.001"),
            )
            val far = createTxInfo(
                txHash = "far",
                timestamp = 500,
                isOutgoing = false,
                sourceAddress = "provider",
                destinationAddress = "myPayout",
                amount = BigDecimal("0.001"),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Finished,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain = listOf(near, far), express = express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
            val enriched = result.filterIsInstance<ExpressTx>().single()
            assertThat(enriched.txInfo?.explorerHash).isEqualTo("near")
            val passthrough = result.filterIsInstance<OnChainTx.BSDK>().single()
            assertThat(passthrough.txInfo.txHash).isEqualTo("far")
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CurrencyAndAmountScoping {

        @Test
        fun `GIVEN incoming swap WHEN open currency is not the to-asset THEN not matched`() {
            // Arrange: address/amount/time all line up, but the open currency is the swap's from-asset, not the to-asset.
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Waiting,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = FROM_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }

        @Test
        fun `GIVEN incoming swap with actual amount WHEN on-chain equals actual THEN matched`() {
            // Arrange: the settled amount differs from the expected one; the actual value carries the match.
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.00095"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Finished,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                    toActualAmount = BigDecimal("0.00095"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo?.explorerHash).isEqualTo("credit")
        }

        @Test
        fun `GIVEN incoming swap with actual amount WHEN on-chain differs from actual THEN not matched despite expected slippage`() {
            // Arrange: on-chain 0.001 is within 5% of the expected 0.001, but the actual is 0.0009 and matched exactly.
            val onChain = listOf(
                createTxInfo(
                    txHash = "credit",
                    timestamp = 200,
                    isOutgoing = false,
                    sourceAddress = "provider",
                    destinationAddress = "myPayout",
                    amount = BigDecimal("0.001"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Waiting,
                    isOutgoing = false,
                    createdAtMillis = 100,
                    payoutAddress = "myPayout",
                    toAmount = BigDecimal("0.001"),
                    toActualAmount = BigDecimal("0.0009"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }

        @Test
        fun `GIVEN outgoing pay-in on UTXO chain WHEN amount is within dust tolerance THEN matched`() {
            // Arrange: 1.5008 vs 1.5 is ~0.05% off — within the 0.1% UTXO fee/dust tolerance.
            val onChain = listOf(
                createTxInfo(
                    txHash = "payin",
                    timestamp = 120,
                    isOutgoing = true,
                    sourceAddress = "mySource",
                    destinationAddress = "providerDeposit",
                    amount = BigDecimal("1.5008"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Confirming,
                    isOutgoing = true,
                    createdAtMillis = 100,
                    fromAddress = "mySource",
                    payinAddress = "providerDeposit",
                    fromAmount = BigDecimal("1.5"),
                    fromCurrency = UTXO_CURRENCY,
                ),
            )

            // Act
            val result = merge(onChain, express, currency = UTXO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo?.explorerHash).isEqualTo("payin")
        }

        @Test
        fun `GIVEN outgoing pay-in on non-UTXO chain WHEN amount is not exact THEN not matched`() {
            // Arrange: same ~0.05% offset, but off UTXO the pay-in amount must match exactly.
            val onChain = listOf(
                createTxInfo(
                    txHash = "payin",
                    timestamp = 120,
                    isOutgoing = true,
                    sourceAddress = "mySource",
                    destinationAddress = "providerDeposit",
                    amount = BigDecimal("1.5008"),
                ),
            )
            val express = listOf(
                createSwap(
                    matchHash = null,
                    status = ExpressExchangeStatus.Confirming,
                    isOutgoing = true,
                    createdAtMillis = 100,
                    fromAddress = "mySource",
                    payinAddress = "providerDeposit",
                    fromAmount = BigDecimal("1.5"),
                ),
            )

            // Act
            val result = merge(onChain, express, currency = FROM_CURRENCY)

            // Assert
            assertThat(result).hasSize(2)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class UnmatchedTerminalHiding {

        @Test
        fun `GIVEN unmatched terminal unsuccessful incoming swap WHEN merge THEN hidden`() {
            // Arrange: to-token screen (isOutgoing = false), deal ended (expired) without ever landing on-chain.
            val express = listOf(
                createSwap(matchHash = "missing", status = ExpressExchangeStatus.Expired, isOutgoing = false),
            )

            // Act
            val result = merge(onChain = emptyList(), express = express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).isEmpty()
        }

        @Test
        fun `GIVEN unmatched finished incoming swap WHEN merge THEN standalone row kept`() {
            // Arrange: a successful incoming swap is always shown, even when its on-chain credit could not be matched
            // (e.g. the index-table backbone has no on-chain row to fall back to).
            val express = listOf(
                createSwap(matchHash = "missing", status = ExpressExchangeStatus.Finished, isOutgoing = false),
            )

            // Act
            val result = merge(onChain = emptyList(), express = express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isNull()
        }

        @Test
        fun `GIVEN unmatched active incoming swap WHEN merge THEN standalone row kept`() {
            // Arrange: not terminal yet, so the live row must still be shown.
            val express = listOf(
                createSwap(matchHash = "missing", status = ExpressExchangeStatus.Waiting, isOutgoing = false),
            )

            // Act
            val result = merge(onChain = emptyList(), express = express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isNull()
        }

        @Test
        fun `GIVEN unmatched terminal refunded swap on from-token WHEN merge THEN standalone row kept`() {
            // Arrange: refund lands on the open from-token (isOutgoing = true), so it is never hidden.
            val express = listOf(
                createSwap(matchHash = "missing", status = ExpressExchangeStatus.Refunded, isOutgoing = true),
            )

            // Act
            val result = merge(onChain = emptyList(), express = express, currency = FROM_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isNull()
        }

        @Test
        fun `GIVEN unmatched terminal onramp WHEN merge THEN standalone row kept`() {
            // Arrange: an onramp purchase is always kept, even terminal without an on-chain leg.
            val express = listOf(createOnramp(matchHash = "missing", status = ExpressOnrampStatus.Finished))

            // Act
            val result = merge(onChain = emptyList(), express = express, currency = TO_CURRENCY)

            // Assert
            assertThat(result).hasSize(1)
            assertThat((result.single() as ExpressTx).txInfo).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SharedHashEvents {

        @Test
        fun `GIVEN swap and gasless fee under one hash WHEN merge THEN fee is a separate row below the merged one`() {
            // Arrange: a gasless swap surfaces two events of the same hash — the swap leg and the fee charged for it.
            val onChain = listOf(
                createTxInfo(txHash = "h1", timestamp = 100, type = TxInfo.TransactionType.GaslessFee),
                createTxInfo(txHash = "h1", timestamp = 100, type = TxInfo.TransactionType.Swap),
            )
            val express = listOf(createSwap(matchHash = "h1", status = ExpressExchangeStatus.Finished))

            // Act
            val result = merge(onChain, express)

            // Assert
            assertThat(result).hasSize(2)
            val merged = result.first()
            assertThat(merged).isInstanceOf(ExpressTx.Swap::class.java)
            assertThat(((merged as ExpressTx).txInfo as OnChainTx.BSDK).txInfo.type)
                .isEqualTo(TxInfo.TransactionType.Swap)
            val fee = result.last()
            assertThat(fee).isInstanceOf(OnChainTx.BSDK::class.java)
            assertThat((fee as OnChainTx.BSDK).txInfo.type).isEqualTo(TxInfo.TransactionType.GaslessFee)
        }

        @Test
        fun `GIVEN only gasless fee under the hash WHEN merge THEN it is claimed as the on-chain leg`() {
            // Arrange: the payload tx is not part of the loaded page, so the fee event is all the deal can join to.
            val onChain = listOf(
                createTxInfo(txHash = "h1", timestamp = 100, type = TxInfo.TransactionType.GaslessFee),
            )
            val express = listOf(createSwap(matchHash = "h1", status = ExpressExchangeStatus.Finished))

            // Act
            val result = merge(onChain, express)

            // Assert
            assertThat(result).hasSize(1)
            val row = result.single()
            assertThat(row).isInstanceOf(ExpressTx.Swap::class.java)
            assertThat((row as ExpressTx).txInfo?.explorerHash).isEqualTo("h1")
        }

        @Test
        fun `GIVEN onramp payout that activated the account WHEN merge THEN the activation is not claimed as the leg`() {
            // Arrange
            val activation = createTxInfo(
                txHash = "h1",
                timestamp = 100,
                type = TxInfo.TransactionType.AccountActivation,
            )
            val payout = createTxInfo(txHash = "h1", timestamp = 100, isOutgoing = false)
            val express = listOf(createOnramp(matchHash = "h1", status = ExpressOnrampStatus.Finished))

            // Act
            val result = merge(onChain = listOf(activation, payout), express = express)

            // Assert
            assertThat(result).containsExactly(
                express.single().copy(txInfo = OnChainTx.BSDK(payout)),
                OnChainTx.BSDK(activation),
            ).inOrder()
        }

        @Test
        fun `GIVEN two events of one hash unclaimed by express WHEN merge THEN both pass through`() {
            // Arrange
            val onChain = listOf(
                createTxInfo(txHash = "h1", timestamp = 100, type = TxInfo.TransactionType.GaslessFee),
                createTxInfo(txHash = "h1", timestamp = 100, type = TxInfo.TransactionType.Transfer),
            )

            // Act
            val result = merge(onChain, express = emptyList())

            // Assert
            assertThat(result.filterIsInstance<OnChainTx.BSDK>().map { it.txInfo.type })
                .containsExactly(TxInfo.TransactionType.GaslessFee, TxInfo.TransactionType.Transfer)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SameTransactionDexPayout {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN incoming swap WHEN merge THEN its pay-in tx is claimed only for a same-network DEX without payout hash`(
            model: SameTxPayoutModel,
        ) {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 100, amount = BigDecimal.ZERO))
            val swap = createIncomingSwap(
                providerType = model.providerType,
                fromCurrency = model.fromCurrency,
                payoutHash = model.payoutHash,
                externalTxId = model.externalTxId,
            )

            // Act
            val result = merge(onChain, listOf(swap), currency = POLYGON_COIN)

            // Assert
            val expected = if (model.isClaimed) {
                listOf(swap.copy(txInfo = OnChainTx.BSDK(onChain.single())))
            } else {
                listOf(swap, OnChainTx.BSDK(onChain.single()))
            }
            assertThat(result).containsExactlyElementsIn(expected)
        }

        private fun provideTestModels() = listOf(
            SameTxPayoutModel(providerType = ExpressProviderType.DEX, isClaimed = true),
            SameTxPayoutModel(providerType = ExpressProviderType.DEX_BRIDGE, isClaimed = true),
            SameTxPayoutModel(providerType = ExpressProviderType.CEX, isClaimed = false),
            SameTxPayoutModel(providerType = null, isClaimed = false),
            SameTxPayoutModel(
                providerType = ExpressProviderType.DEX_BRIDGE,
                fromCurrency = FROM_CURRENCY,
                isClaimed = false,
            ),
            SameTxPayoutModel(providerType = ExpressProviderType.DEX, externalTxId = "provider-id", isClaimed = false),
            SameTxPayoutModel(providerType = ExpressProviderType.DEX, payoutHash = "not-loaded", isClaimed = false),
        )

        @Test
        fun `GIVEN failed incoming same-network DEX swap WHEN merge THEN it stays hidden and its pay-in tx passes through`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 100, amount = BigDecimal.ZERO))
            val swap = createIncomingSwap(
                providerType = ExpressProviderType.DEX,
                status = ExpressExchangeStatus.TxFailed,
            )

            // Act
            val result = merge(onChain, listOf(swap), currency = POLYGON_COIN)

            // Assert
            assertThat(result).containsExactly(OnChainTx.BSDK(onChain.single()))
        }

        @Test
        fun `GIVEN DEX swap paid out in a tx of its own WHEN merge THEN the payout is claimed and the pay-in passes through`() {
            // Arrange
            val payIn = createTxInfo(txHash = "h1", timestamp = 100, amount = BigDecimal.ZERO)
            val payout = createTxInfo(
                txHash = "h2",
                timestamp = 200,
                isOutgoing = false,
                sourceAddress = "provider",
                destinationAddress = "payoutAddr",
                amount = BigDecimal("10.7"),
            )
            val swap = createIncomingSwap(providerType = ExpressProviderType.DEX)

            // Act
            val result = merge(onChain = listOf(payIn, payout), express = listOf(swap), currency = POLYGON_COIN)

            // Assert
            assertThat(result).containsExactly(
                swap.copy(txInfo = OnChainTx.BSDK(payout)),
                OnChainTx.BSDK(payIn),
            ).inOrder()
        }

        @Test
        fun `GIVEN pay-in hash holding the call and the credit WHEN merge THEN the incoming credit is claimed`() {
            // Arrange
            val call = createTxInfo(txHash = "h1", timestamp = 100, amount = BigDecimal.ZERO)
            val credit = createTxInfo(
                txHash = "h1",
                timestamp = 100,
                isOutgoing = false,
                type = TxInfo.TransactionType.Swap,
            )
            val swap = createIncomingSwap(providerType = ExpressProviderType.DEX)

            // Act
            val result = merge(onChain = listOf(call, credit), express = listOf(swap), currency = POLYGON_COIN)

            // Assert
            assertThat(result).containsExactly(
                swap.copy(txInfo = OnChainTx.BSDK(credit)),
                OnChainTx.BSDK(call),
            ).inOrder()
        }

        @Test
        fun `GIVEN incoming same-network DEX swap with payout hash WHEN merge THEN the payout tx is claimed`() {
            // Arrange
            val payIn = createTxInfo(txHash = "h1", timestamp = 100, amount = BigDecimal.ZERO)
            val payout = createTxInfo(txHash = "h2", timestamp = 200, isOutgoing = false)
            val swap = createIncomingSwap(providerType = ExpressProviderType.DEX, payoutHash = "h2")

            // Act
            val result = merge(onChain = listOf(payIn, payout), express = listOf(swap), currency = POLYGON_COIN)

            // Assert
            assertThat(result).containsExactly(
                swap.copy(txInfo = OnChainTx.BSDK(payout)),
                OnChainTx.BSDK(payIn),
            ).inOrder()
        }

        private fun createIncomingSwap(
            providerType: ExpressProviderType?,
            fromCurrency: CryptoCurrency = POLYGON_TOKEN,
            status: ExpressExchangeStatus = ExpressExchangeStatus.Finished,
            payoutHash: String? = null,
            externalTxId: String? = null,
        ) = createSwap(
            matchHash = null,
            status = status,
            isOutgoing = false,
            fromCurrency = fromCurrency,
            toCurrency = POLYGON_COIN,
            toAmount = BigDecimal("10.7"),
            payinHash = "h1",
            payoutHash = payoutHash,
            provider = providerType?.let(::createProvider),
            externalTxId = externalTxId,
        )

        private fun createProvider(type: ExpressProviderType) = ExpressProvider(
            providerId = "provider",
            name = "Provider",
            type = type,
            imageLarge = "",
            termsOfUse = null,
            privacyPolicy = null,
            slippage = null,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class JointOperations {

        @Test
        fun `GIVEN executed operation with its relayer tx loaded WHEN merge THEN one row carrying the on-chain leg`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "0xabc", timestamp = 100))
            val joint = listOf(createJointOperation(txHash = "0xABC", finishedAtMillis = 150))

            // Act
            val result = merge(onChain, express = emptyList(), joint = joint)

            // Assert
            assertThat(result).containsExactly(joint.single().copy(txInfo = OnChainTx.BSDK(onChain.single())))
        }

        @Test
        fun `GIVEN cancelled operation WHEN merge THEN standalone row ordered by finish time`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "h1", timestamp = 300), createTxInfo(txHash = "h2", timestamp = 100))
            val cancelled = createJointOperation(txHash = null, finishedAtMillis = 200)

            // Act
            val result = merge(onChain, express = emptyList(), joint = listOf(cancelled))

            // Assert
            assertThat(result).containsExactly(
                OnChainTx.BSDK(onChain[0]),
                cancelled,
                OnChainTx.BSDK(onChain[1]),
            ).inOrder()
        }

        @Test
        fun `GIVEN failed operation with its relayer tx loaded WHEN merge THEN one row carrying the on-chain leg`() {
            // Arrange
            val onChain = listOf(createTxInfo(txHash = "0xabc", timestamp = 100))
            val failed = createJointOperation(
                txHash = "0xABC",
                finishedAtMillis = 150,
                status = FinishedJointOperation.Status.FAILED,
            )

            // Act
            val result = merge(onChain, express = emptyList(), joint = listOf(failed))

            // Assert
            assertThat(result).containsExactly(failed.copy(txInfo = OnChainTx.BSDK(onChain.single())))
        }

        @Test
        fun `GIVEN only the Safe refund under the operation hash WHEN merge THEN operation standalone and refund passes through`() {
            // Arrange
            val refund = createTxInfo(txHash = "0xabc", timestamp = 100, type = TxInfo.TransactionType.GaslessFee)
            val operation = createJointOperation(
                txHash = "0xabc",
                finishedAtMillis = 150,
                status = FinishedJointOperation.Status.FAILED,
            )

            // Act
            val result = merge(onChain = listOf(refund), express = emptyList(), joint = listOf(operation))

            // Assert
            assertThat(result).containsExactly(operation, OnChainTx.BSDK(refund)).inOrder()
        }

        @Test
        fun `GIVEN a Yield operation whose relayer tx did several steps WHEN merge THEN one row and the refund apart`() {
            // Arrange
            val deployment = createTxInfo(
                txHash = "0xabc",
                timestamp = 100,
                type = TxInfo.TransactionType.YieldSupply.DeployContract("0xmodule"),
            )
            val entry = createTxInfo(
                txHash = "0xabc",
                timestamp = 100,
                type = TxInfo.TransactionType.YieldSupply.Enter("0xmodule"),
            )
            val refund = createTxInfo(txHash = "0xabc", timestamp = 100, type = TxInfo.TransactionType.GaslessFee)
            val yield = JointOperationTx.Yield(
                operation = createJointOperation(txHash = "0xabc", finishedAtMillis = 150).operation,
                yield = JointOperationYield(
                    currency = POLYGON_TOKEN as CryptoCurrency.Token,
                    intent = JointYieldIntent.Disable(tokenContract = "0xtoken", moduleAddress = "0xmodule"),
                ),
                txInfo = null,
            )

            // Act
            val result = merge(onChain = listOf(deployment, entry, refund), express = emptyList(), joint = listOf(yield))

            // Assert
            assertThat(result)
                .containsExactly(yield.copy(txInfo = OnChainTx.BSDK(deployment)), OnChainTx.BSDK(refund))
                .inOrder()
        }

        @Test
        fun `GIVEN executed operation whose relayer tx is not loaded WHEN merge THEN standalone row`() {
            // Arrange
            val executed = createJointOperation(txHash = "0xmissing", finishedAtMillis = 200)

            // Act
            val result = merge(onChain = emptyList(), express = emptyList(), joint = listOf(executed))

            // Assert
            assertThat(result).containsExactly(executed)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EarnVaultOperations {

        @Test
        fun `GIVEN deposit with wrap and approve steps WHEN merge THEN one row carrying all three legs`() {
            // Arrange
            val wrap = createTxInfo(txHash = "0xwrap", timestamp = 100)
            val approve = createTxInfo(txHash = "0xapprove", timestamp = 110)
            val deposit = createTxInfo(txHash = "0xdeposit", timestamp = 120)
            val row = createVaultTx(txHash = "0xdeposit", stepTxHashes = listOf("0xwrap", "0xapprove"))

            // Act
            val result = merge(
                onChain = listOf(wrap, approve, deposit),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = listOf(row), claimOnly = emptyList()),
            )

            // Assert
            assertThat(result).containsExactly(
                row.copy(legs = listOf(OnChainTx.BSDK(deposit), OnChainTx.BSDK(wrap), OnChainTx.BSDK(approve))),
            )
        }

        @Test
        fun `GIVEN upper-case backend hash WHEN merge THEN joined with the lower-case on-chain tx`() {
            // Arrange
            val deposit = createTxInfo(txHash = "0xabcdef", timestamp = 120)
            val row = createVaultTx(txHash = "0xABCDEF")

            // Act
            val result = merge(
                onChain = listOf(deposit),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = listOf(row), claimOnly = emptyList()),
            )

            // Assert
            assertThat(result).containsExactly(row.copy(legs = listOf(OnChainTx.BSDK(deposit))))
        }

        @Test
        fun `GIVEN claim-only operation WHEN merge THEN its leg is absorbed and the operation is not shown`() {
            // Arrange
            val claimed = createTxInfo(txHash = "0xdeposit", timestamp = 120)
            val unrelated = createTxInfo(txHash = "0xother", timestamp = 100)
            val operation = createVaultTx(txHash = "0xdeposit").operation

            // Act
            val result = merge(
                onChain = listOf(claimed, unrelated),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = emptyList(), claimOnly = listOf(operation)),
            )

            // Assert
            assertThat(result).containsExactly(OnChainTx.BSDK(unrelated))
        }

        @Test
        fun `GIVEN leg already claimed by a joint operation WHEN merge THEN vault row does not take it`() {
            // Arrange
            val shared = createTxInfo(txHash = "0xshared", timestamp = 120)
            val joint = createJointOperation(txHash = "0xshared", finishedAtMillis = 150)
            val row = createVaultTx(txHash = "0xshared", submittedAtMillis = 90)

            // Act
            val result = merge(
                onChain = listOf(shared),
                express = emptyList(),
                joint = listOf(joint),
                vault = EarnVaultOverlay(shown = listOf(row), claimOnly = emptyList()),
            )

            // Assert
            assertThat(result).containsExactly(joint.copy(txInfo = OnChainTx.BSDK(shared)), row).inOrder()
        }

        @Test
        fun `GIVEN leg claimed by a vault operation WHEN express op matches its hash THEN express does not re-claim it`() {
            // Arrange
            val shared = createTxInfo(txHash = "0xshared", timestamp = 120)
            val row = createVaultTx(txHash = "0xshared")
            val swap = createSwap(matchHash = "0xshared", status = ExpressExchangeStatus.Waiting, createdAtMillis = 100)

            // Act
            val result = merge(
                onChain = listOf(shared),
                express = listOf(swap),
                vault = EarnVaultOverlay(shown = listOf(row), claimOnly = emptyList()),
            )

            // Assert
            assertThat(result).containsExactly(row.copy(legs = listOf(OnChainTx.BSDK(shared))), swap).inOrder()
        }

        @Test
        fun `GIVEN row without loaded legs WHEN merge THEN standalone row ordered by submit time`() {
            // Arrange
            val newer = createTxInfo(txHash = "h1", timestamp = 300)
            val older = createTxInfo(txHash = "h2", timestamp = 100)
            val row = createVaultTx(txHash = "0xmissing", submittedAtMillis = 200)

            // Act
            val result = merge(
                onChain = listOf(newer, older),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = listOf(row), claimOnly = emptyList()),
            )

            // Assert
            assertThat(result).containsExactly(OnChainTx.BSDK(newer), row, OnChainTx.BSDK(older)).inOrder()
        }

        @Test
        fun `GIVEN late settlement with its settlement loaded WHEN merge THEN row dated at the settlement`() {
            // Arrange
            val newer = createTxInfo(txHash = "h1", timestamp = 300)
            val settlement = createTxInfo(txHash = "0xsettle", timestamp = 200)
            val older = createTxInfo(txHash = "h2", timestamp = 100)
            val row = createVaultTx(txHash = "0xrequest", settlementTxHash = "0xsettle", submittedAtMillis = 10)

            // Act
            val result = merge(
                onChain = listOf(newer, settlement, older),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = emptyList(), claimOnly = emptyList(), lateSettlements = listOf(row)),
            )

            // Assert
            assertThat(result).containsExactly(
                OnChainTx.BSDK(newer),
                row.copy(legs = listOf(OnChainTx.BSDK(settlement))),
                OnChainTx.BSDK(older),
            ).inOrder()
        }

        @Test
        fun `GIVEN late settlement without loaded legs WHEN merge THEN no row`() {
            // Arrange
            val loaded = createTxInfo(txHash = "h1", timestamp = 300)
            val row = createVaultTx(txHash = "0xrequest", settlementTxHash = "0xsettle", submittedAtMillis = 10)

            // Act
            val result = merge(
                onChain = listOf(loaded),
                express = emptyList(),
                vault = EarnVaultOverlay(shown = emptyList(), claimOnly = emptyList(), lateSettlements = listOf(row)),
            )

            // Assert
            assertThat(result).containsExactly(OnChainTx.BSDK(loaded))
        }

        private fun createVaultTx(
            txHash: String?,
            stepTxHashes: List<String> = emptyList(),
            settlementTxHash: String? = null,
            submittedAtMillis: Long = 50,
        ) = EarnVaultTx(
            operation = MockEarnVault.createEarnVaultOperation(
                id = "vault-$txHash",
                txHash = txHash,
                stepTxHashes = stepTxHashes,
                settlementTxHash = settlementTxHash,
                submittedAtMillis = submittedAtMillis,
            ),
            isIncoming = false,
            legs = emptyList(),
        )
    }

    internal data class HashCaseModel(val onChainHash: String, val expressHash: String)

    internal data class SameTxPayoutModel(
        val providerType: ExpressProviderType?,
        val isClaimed: Boolean,
        val fromCurrency: CryptoCurrency = POLYGON_TOKEN,
        val externalTxId: String? = null,
        val payoutHash: String? = null,
    )

    private fun merge(
        onChain: List<TxInfo>,
        express: List<ExpressTx>,
        currency: CryptoCurrency = FROM_CURRENCY,
        joint: List<JointOperationTx> = emptyList(),
        vault: EarnVaultOverlay = EarnVaultOverlay.EMPTY,
    ): List<TxHistoryInfo> = mergeTxHistoryInfos(
        onChain = onChain,
        express = express,
        currency = currency,
        joint = joint,
        vault = vault,
    )

    private fun createJointOperation(
        txHash: String?,
        finishedAtMillis: Long,
        status: FinishedJointOperation.Status = if (txHash == null) {
            FinishedJointOperation.Status.CANCELLED
        } else {
            FinishedJointOperation.Status.EXECUTED
        },
    ) = JointOperationTx.Transfer(
        operation = FinishedJointOperation(
            operationId = "operation-$finishedAtMillis",
            chainId = 1,
            safeAddress = "0xsafe",
            safeTx = SafeTx(
                to = "0xrecipient",
                value = BigInteger.ONE,
                data = "0x",
                operation = SafeTx.OPERATION_CALL,
                safeTxGas = BigInteger.ONE,
                baseGas = BigInteger.ONE,
                gasPrice = BigInteger.ONE,
                gasToken = "0x0",
                refundReceiver = "0xrelayer",
                nonce = BigInteger.ONE,
            ),
            status = status,
            initiator = "0xalice",
            signatures = emptyList(),
            createdAt = "2026-09-08T09:20:37.000Z",
            finishedAtMillis = finishedAtMillis,
            txHash = txHash,
        ),
        transfer = JointOperationTransfer(
            currency = FROM_CURRENCY,
            intent = JointTransferIntent.Native(recipient = "0xrecipient", amountWei = BigInteger.ONE),
        ),
        txInfo = null,
    )

    private fun createTxInfo(
        txHash: String,
        timestamp: Long,
        isOutgoing: Boolean = true,
        sourceAddress: String = "addr",
        destinationAddress: String = "addr",
        amount: BigDecimal = BigDecimal.ONE,
        type: TxInfo.TransactionType = TxInfo.TransactionType.Transfer,
    ) = TxInfo.Single(
        txHash = txHash,
        timestampInMillis = timestamp,
        isOutgoing = isOutgoing,
        destinationType = TxInfo.DestinationType.Single(TxInfo.AddressType.User(destinationAddress)),
        sourceType = TxInfo.SourceType.Single(sourceAddress),
        interactionAddressType = null,
        status = TxInfo.TransactionStatus.Confirmed,
        type = type,
        amount = amount,
    )

    @Suppress("LongParameterList")
    private fun createSwap(
        matchHash: String?,
        status: ExpressExchangeStatus,
        createdAtMillis: Long = 100,
        isOutgoing: Boolean = true,
        updatedAtMillis: Long = createdAtMillis,
        fromAddress: String = "fromAddr",
        payoutAddress: String = "payoutAddr",
        payinAddress: String = "payinAddr",
        fromAmount: BigDecimal? = BigDecimal("1.5"),
        toAmount: BigDecimal? = BigDecimal("0.001"),
        toActualAmount: BigDecimal? = null,
        fromCurrency: CryptoCurrency = FROM_CURRENCY,
        toCurrency: CryptoCurrency = TO_CURRENCY,
        payinHash: String? = matchHash.takeIf { isOutgoing },
        payoutHash: String? = matchHash.takeUnless { isOutgoing },
        provider: ExpressProvider? = null,
        externalTxId: String? = null,
    ) = ExpressTx.Swap(
        tx = ExchangeTransaction(
            txId = "tx-1",
            status = status,
            createdAtMillis = createdAtMillis,
            provider = provider,
            providerId = "provider-id",
            payinHash = payinHash,
            payoutHash = payoutHash,
            fromAddress = fromAddress,
            payoutAddress = payoutAddress,
            refundAddress = null,
            fromAsset = ExpressTransactionAsset(
                id = ExpressAssetId(fromCurrency),
                amount = fromAmount,
                decimals = 18,
            ),
            toAsset = ExpressTransactionAsset(
                id = ExpressAssetId(toCurrency),
                amount = toAmount,
                decimals = 8,
            ),
            externalTxUrl = null,
            externalTxId = externalTxId,
            payinAddress = payinAddress,
            updatedAtMillis = updatedAtMillis,
            refundAssetId = null,
            refundCurrency = null,
            fromAmount = fromAmount ?: BigDecimal.ZERO,
            toAmount = toAmount ?: BigDecimal.ZERO,
            toActualAmount = toActualAmount,
        ),
        isOutgoing = isOutgoing,
        txInfo = null,
    )

    private fun createOnramp(
        matchHash: String?,
        status: ExpressOnrampStatus,
        createdAtMillis: Long = 100,
        payoutAddress: String = "payoutAddr",
        toAmount: BigDecimal? = BigDecimal("0.001"),
        toActualAmount: BigDecimal? = null,
        toCurrency: CryptoCurrency = TO_CURRENCY,
    ) = ExpressTx.Onramp(
        tx = OnrampTransaction(
            txId = "onramp-1",
            status = status,
            createdAtMillis = createdAtMillis,
            provider = null,
            payoutHash = matchHash,
            payoutAddress = payoutAddress,
            fromFiat = Amount(
                currencySymbol = "USD",
                value = BigDecimal.TEN,
                decimals = 2,
                type = AmountType.FiatType(code = "USD"),
            ),
            toAsset = ExpressTransactionAsset(
                id = ExpressAssetId(toCurrency),
                amount = toAmount,
                decimals = 8,
            ),
            externalTxUrl = null,
            externalTxId = null,
            fiatCurrency = null,
            toAmount = toAmount,
            toActualAmount = toActualAmount,
        ),
        txInfo = null,
    )

    private companion object {
        const val DAY_MILLIS = 86_400_000L

        const val HASH_LOWERCASE = "d859cc866dbb94f0f21d1fcd181112f7ba31cdde0f565d55ca74e3b0e5ca3d94"
        val HASH_UPPERCASE = HASH_LOWERCASE.uppercase()

        private val currencyFactory = MockCryptoCurrencyFactory()

        /** Open currency = the swap's `from` / pay-in asset (non-UTXO chain). */
        val FROM_CURRENCY: CryptoCurrency = currencyFactory.ethereum

        /** Open currency = the swap's `to` / payout (and onramp) asset. */
        val TO_CURRENCY: CryptoCurrency = currencyFactory.stellar

        /** UTXO chain, used to exercise the pay-in dust tolerance. */
        val UTXO_CURRENCY: CryptoCurrency = currencyFactory.bitcoin

        val POLYGON_TOKEN: CryptoCurrency = currencyFactory.createToken(Blockchain.Polygon)

        val POLYGON_COIN: CryptoCurrency = currencyFactory.createCoin(Blockchain.Polygon)
    }
}