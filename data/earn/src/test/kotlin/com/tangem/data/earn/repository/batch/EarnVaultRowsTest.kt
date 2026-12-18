package com.tangem.data.earn.repository.batch

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnType
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarn
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnVaultRowsTest {

    private val currency: CryptoCurrency = mockk()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN server rows and vault rows WHEN merged THEN vault rows go in by APY`(model: MergeModel) {
        // Act
        val actual = EarnVaultRows.merge(
            items = model.items.map(::serverRow),
            pending = model.pending.map { (name, apy) -> vaultRow(name, apy) },
            isLastPage = model.isLastPage,
        )

        // Assert
        assertThat(actual.items.map(::label)).containsExactlyElementsIn(model.expectedItems).inOrder()
        assertThat(actual.pending.map(::label)).containsExactlyElementsIn(model.expectedPending).inOrder()
    }

    private fun provideTestModels() = listOf(
        MergeModel(
            items = listOf("0.05", "0.02"),
            pending = listOf("A" to "0.03"),
            isLastPage = false,
            expectedItems = listOf("server 0.05", "vault A", "server 0.02"),
            expectedPending = emptyList(),
        ),
        MergeModel(
            items = listOf("0.03"),
            pending = listOf("A" to "0.03"),
            isLastPage = true,
            expectedItems = listOf("server 0.03", "vault A"),
            expectedPending = emptyList(),
        ),
        MergeModel(
            items = listOf("0.05", "0.04"),
            pending = listOf("A" to "0.01"),
            isLastPage = false,
            expectedItems = listOf("server 0.05", "server 0.04"),
            expectedPending = listOf("vault A"),
        ),
        MergeModel(
            items = listOf("0.05"),
            pending = listOf("B" to "0.01", "A" to "0.01", "C" to "0.06"),
            isLastPage = true,
            expectedItems = listOf("vault C", "server 0.05", "vault A", "vault B"),
            expectedPending = emptyList(),
        ),
        MergeModel(
            items = emptyList(),
            pending = listOf("A" to "0.03"),
            isLastPage = false,
            expectedItems = emptyList(),
            expectedPending = listOf("vault A"),
        ),
        MergeModel(
            items = listOf("0.01"),
            pending = listOf("A" to null),
            isLastPage = true,
            expectedItems = listOf("server 0.01", "vault A"),
            expectedPending = emptyList(),
        ),
    )

    private fun serverRow(apy: String) = EarnTokenWithCurrency(
        networkName = "Ethereum",
        earnToken = MockEarn.earnToken(type = EarnType.YIELD, apy = apy),
        cryptoCurrency = currency,
    )

    private fun vaultRow(name: String, apy: String?) = EarnTokenWithCurrency(
        networkName = "Ethereum",
        earnToken = MockEarn.earnToken(
            type = EarnType.VAULT,
            apy = apy,
            vault = MockEarn.earnTokenVault(vaultId = name, name = name),
        ),
        cryptoCurrency = currency,
    )

    private fun label(row: EarnTokenWithCurrency): String =
        row.earnToken.vault?.let { "vault ${it.name}" } ?: "server ${row.earnToken.apy}"

    data class MergeModel(
        val items: List<String>,
        val pending: List<Pair<String, String?>>,
        val isLastPage: Boolean,
        val expectedItems: List<String>,
        val expectedPending: List<String>,
    )
}