package com.tangem.data.txhistory.repository.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EarnVaultOperationConverterTest {

    private val converter = EarnVaultOperationConverter()

    @Test
    fun `GIVEN completed queued withdrawal row WHEN convert THEN operation with scaled amounts and split hashes`() {
        // Arrange
        val entity = createEntity(
            type = "WITHDRAW",
            status = "COMPLETED",
            receivedAmount = "990000000000000000",
            stepTxHashes = "0xstep1,0xstep2",
            settlementTxHash = "0xsettle",
            withdrawMode = "QUEUED",
            expectedByMillis = 2_000L,
        )

        // Act
        val actual = converter.convert(entity)

        // Assert
        val expected = MockEarnVault.createEarnVaultOperation(
            id = "op-1",
            vaultId = "gteth",
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            amount = BigDecimal("1.000000000000000000"),
            receivedAmount = BigDecimal("0.990000000000000000"),
            txHash = "0xmain",
            stepTxHashes = listOf("0xstep1", "0xstep2"),
            settlementTxHash = "0xsettle",
            isQueued = true,
            submittedAtMillis = 1_000L,
            expectedByMillis = 2_000L,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Mapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN stored type and status WHEN convert THEN mapped explicitly or dropped`(model: MappingModel) {
            // Arrange
            val entity = createEntity(type = model.type, status = model.status)

            // Act
            val actual = converter.convert(entity)?.let { it.type to it.status }

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            MappingModel("DEPOSIT", "SUBMITTED", EarnVaultOperation.Type.DEPOSIT to EarnVaultOperation.Status.SUBMITTED),
            MappingModel(
                type = "WITHDRAW",
                status = "WITHDRAWAL_IN_PROGRESS",
                expected = EarnVaultOperation.Type.WITHDRAW to EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS,
            ),
            MappingModel("UNWRAP", "COMPLETED", EarnVaultOperation.Type.UNWRAP to EarnVaultOperation.Status.COMPLETED),
            MappingModel("WITHDRAW", "RETURNED", EarnVaultOperation.Type.WITHDRAW to EarnVaultOperation.Status.RETURNED),
            MappingModel("DEPOSIT", "FAILED", EarnVaultOperation.Type.DEPOSIT to EarnVaultOperation.Status.FAILED),
            MappingModel("DEPOSIT", "REPLACED", expected = null),
            MappingModel("DEPOSIT", "UNKNOWN", expected = null),
            MappingModel("UNKNOWN", "COMPLETED", expected = null),
            MappingModel("teleport", "COMPLETED", expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Queued {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdraw mode and expectedBy WHEN convert THEN isQueued`(model: QueuedModel) {
            // Arrange
            val entity = createEntity(withdrawMode = model.withdrawMode, expectedByMillis = model.expectedByMillis)

            // Act
            val actual = converter.convert(entity)?.isQueued

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            QueuedModel(withdrawMode = "QUEUED", expectedByMillis = null, expected = true),
            QueuedModel(withdrawMode = "INSTANT", expectedByMillis = 2_000L, expected = false),
            QueuedModel(withdrawMode = null, expectedByMillis = 2_000L, expected = true),
            QueuedModel(withdrawMode = null, expectedByMillis = null, expected = false),
            QueuedModel(withdrawMode = "UNKNOWN", expectedByMillis = 2_000L, expected = true),
        )
    }

    data class MappingModel(
        val type: String,
        val status: String,
        val expected: Pair<EarnVaultOperation.Type, EarnVaultOperation.Status>?,
    )

    data class QueuedModel(val withdrawMode: String?, val expectedByMillis: Long?, val expected: Boolean)

    @Suppress("LongParameterList")
    private fun createEntity(
        type: String = "WITHDRAW",
        status: String = "COMPLETED",
        receivedAmount: String? = null,
        stepTxHashes: String = "",
        settlementTxHash: String? = null,
        withdrawMode: String? = null,
        expectedByMillis: Long? = null,
    ) = EarnVaultTransactionEntity(
        id = "op-1",
        userWalletId = "wallet",
        networkId = "ethereum",
        address = "0xabc",
        vaultId = "gteth",
        type = type,
        status = status,
        errorCode = null,
        amount = "1000000000000000000",
        receivedAmount = receivedAmount,
        txHash = "0xmain",
        stepTxHashes = stepTxHashes,
        settlementTxHash = settlementTxHash,
        withdrawMode = withdrawMode,
        submittedAtMillis = 1_000L,
        expectedByMillis = expectedByMillis,
        tokenContractAddress = null,
        wrappedTokenAddress = null,
        tokenDecimals = 18,
    )
}