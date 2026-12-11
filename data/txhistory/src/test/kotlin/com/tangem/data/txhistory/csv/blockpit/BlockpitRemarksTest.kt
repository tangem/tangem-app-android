package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BlockpitRemarksTest {

    private val remarks = BlockpitRemarks()
    private val coin = DumpFixtures.coin(Blockchain.Ethereum)

    @Test
    fun `GIVEN a transaction that no rule classifies WHEN of THEN it is marked as not understood`() {
        // Arrange
        val tx = EtherscanTransaction(
            hash = "0xhash",
            blockNumber = 100L,
            timestampMillis = 1_622_622_632_000L,
            call = null,
            internalTransfers = emptyList(),
            tokenTransfers = listOf(
                EtherscanTransaction.TokenTransfer(
                    from = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74",
                    to = "0x1111111111111111111111111111111111111111",
                    token = SdkToken(name = "USD Coin", symbol = "USDC", contractAddress = "0xusdc", decimals = 6),
                    amount = BigDecimal.ZERO,
                    isOutgoing = true,
                    reputation = EtherscanTransaction.Reputation.Neutral,
                    methodId = null,
                    functionName = null,
                    callData = null,
                ),
            ),
        )

        // Act
        val actual = remarks.of(
            BlockpitFacts(
                info = BlockpitInfo.of(tx, coin),
                type = TxType.ContractCall(methodId = null, methodName = null),
                feeType = TxFeeType.None,
            ),
            provider = BlockpitSource.ETHERSCAN,
        )

        // Assert
        assertThat(actual).containsExactly(
            BlockpitRemark(BlockpitCertainty.Understood, BlockpitRemarkTexts.NOT_SIGNED_BY_US),
            BlockpitRemark(BlockpitCertainty.Unclear, BlockpitRemarkTexts.UNMATCHED),
        ).inOrder()
    }
}