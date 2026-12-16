package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.store.datasource.txhistory.SentTokenTransfer
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SentTokenContractsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN transfers that name the account as the sender WHEN toSentContracts THEN only the ones it made count`(
        model: SentModel,
    ) = runTest {
        // Arrange
        var requests = 0
        val gaslessFees = GaslessFees(
            collectors = setOf(FEE_COLLECTOR),
            userTokens = model.userTokens,
            loadServiceTokens = {
                requests++
                model.serviceTokens
            },
        )

        // Act
        val actual = model.transfers.toSentContracts(gaslessFees)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(requests).isEqualTo(if (model.isServiceAsked) 1 else 0)
    }

    private fun provideTestModels() = listOf(
        SentModel(
            name = "nothing sent",
            transfers = emptyList(),
            expected = emptySet(),
        ),
        SentModel(
            name = "signed by the account",
            transfers = listOf(transfer(contract = PEPE, isSigned = true)),
            expected = setOf(PEPE),
        ),
        SentModel(
            name = "signed by the account, two spellings of one contract",
            transfers = listOf(
                transfer(contract = PEPE, isSigned = true),
                transfer(contract = PEPE.uppercase().replace("0X", "0x"), hash = "0xother", isSigned = true),
            ),
            expected = setOf(PEPE),
        ),
        SentModel(
            name = "a made-up token that puts the account as the sender",
            transfers = listOf(transfer(contract = FAKE, methodId = "0x12514bba")),
            expected = emptySet(),
        ),
        SentModel(
            name = "a made-up token next to a token the account sent in another transaction",
            transfers = listOf(
                transfer(contract = FAKE, hash = "0xspoof"),
                transfer(contract = PEPE, hash = "0xsigned", isSigned = true),
            ),
            expected = setOf(PEPE),
        ),
        SentModel(
            name = "gasless: the fee is in a token of the user",
            transfers = listOf(
                transfer(contract = PEPE, methodId = GASLESS),
                transfer(contract = USDC, methodId = GASLESS, to = FEE_COLLECTOR),
            ),
            userTokens = setOf(USDC),
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "gasless: the fee is in a token the account sent in a transaction it signed",
            transfers = listOf(
                transfer(contract = PEPE, methodId = GASLESS),
                transfer(contract = USDC, methodId = GASLESS, to = FEE_COLLECTOR),
                transfer(contract = USDC, hash = "0xsigned", isSigned = true),
            ),
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "gasless: only the service knows the token of the fee",
            transfers = listOf(
                transfer(contract = PEPE, methodId = GASLESS),
                transfer(contract = USDC, methodId = GASLESS, to = FEE_COLLECTOR),
            ),
            serviceTokens = setOf(USDC),
            isServiceAsked = true,
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "gasless: the service is asked once for all the fees",
            transfers = listOf(
                transfer(contract = USDC, hash = "0xfirst", methodId = GASLESS, to = FEE_COLLECTOR),
                transfer(contract = PEPE, hash = "0xsecond", methodId = GASLESS, to = FEE_COLLECTOR),
            ),
            serviceTokens = setOf(USDC, PEPE),
            isServiceAsked = true,
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "a made-up token that plays a gasless fee",
            transfers = listOf(
                transfer(contract = FAKE, methodId = GASLESS),
                transfer(contract = FAKE, methodId = GASLESS, to = FEE_COLLECTOR),
            ),
            userTokens = setOf(PEPE),
            serviceTokens = setOf(USDC),
            isServiceAsked = true,
            expected = emptySet(),
        ),
        SentModel(
            name = "a made-up token that plays a gasless fee next to a real one",
            transfers = listOf(
                transfer(contract = PEPE, hash = "0xgasless", methodId = GASLESS),
                transfer(contract = USDC, hash = "0xgasless", methodId = GASLESS, to = FEE_COLLECTOR),
                transfer(contract = FAKE, hash = "0xspoof", methodId = GASLESS, to = FEE_COLLECTOR),
            ),
            userTokens = setOf(USDC),
            isServiceAsked = true,
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "gasless: the provider writes the collector, the selector and the hash in its own case",
            transfers = listOf(
                transfer(contract = PEPE, hash = "0xABC", methodId = "0X4B072692"),
                transfer(contract = USDC, hash = "0xabc", methodId = "4b072692", to = FEE_COLLECTOR.uppercase()),
            ),
            userTokens = setOf(USDC),
            expected = setOf(PEPE, USDC),
        ),
        SentModel(
            name = "the gasless selector with no fee paid",
            transfers = listOf(transfer(contract = FAKE, methodId = GASLESS)),
            expected = emptySet(),
        ),
        SentModel(
            name = "a transfer to the collector that is not of a gasless transaction",
            transfers = listOf(transfer(contract = FAKE, methodId = "0xa9059cbb", to = FEE_COLLECTOR)),
            expected = emptySet(),
        ),
        SentModel(
            name = "a transfer to the collector in a transaction with no selector",
            transfers = listOf(transfer(contract = FAKE, methodId = null, to = FEE_COLLECTOR)),
            expected = emptySet(),
        ),
        SentModel(
            name = "a gasless fee does not vouch for another transaction",
            transfers = listOf(
                transfer(contract = USDC, hash = "0xgasless", methodId = GASLESS, to = FEE_COLLECTOR),
                transfer(contract = FAKE, hash = "0xspoof", methodId = GASLESS),
            ),
            userTokens = setOf(USDC),
            expected = setOf(USDC),
        ),
    )

    private fun transfer(
        contract: String,
        hash: String = "0xhash",
        to: String? = "0x949f86a1b0f9d27b2b1a3b8e2ec1ba5f31c1a2b3",
        methodId: String? = null,
        isSigned: Boolean = false,
    ) = SentTokenTransfer(
        hash = hash,
        contractAddress = contract,
        toAddress = to,
        methodId = methodId,
        isSigned = isSigned,
    )

    data class SentModel(
        val name: String,
        val transfers: List<SentTokenTransfer>,
        val expected: Set<String>,
        val userTokens: Set<String> = emptySet(),
        val serviceTokens: Set<String> = emptySet(),
        val isServiceAsked: Boolean = false,
    ) {

        override fun toString(): String = name
    }

    private companion object {
        const val GASLESS = "0x4b072692"
        const val FEE_COLLECTOR = "0xaf722f46145fbb106379d506ed3a5b96f110c8e5"
        const val PEPE = "0x6982508145454ce325ddbe47a25d4ec3d2311933"
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val FAKE = "0x31c17ac30eca01ecf61cbfdffc7e65b8069f5a48"
    }
}