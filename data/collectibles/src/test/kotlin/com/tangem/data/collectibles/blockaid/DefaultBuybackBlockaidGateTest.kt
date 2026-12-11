package com.tangem.data.collectibles.blockaid

import android.util.Base64
import arrow.core.left
import arrow.core.right
import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.SimulationResult
import com.domain.blockaid.models.transaction.TransactionData
import com.domain.blockaid.models.transaction.TransactionParams
import com.domain.blockaid.models.transaction.ValidationResult
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.blockaid.BlockAidVerifier
import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultBuybackBlockaidGateTest {

    private val blockAidVerifier: BlockAidVerifier = mockk()
    private val featureToggles: CollectiblesFeatureToggles = mockk()

    private fun TestScope.createGate() = DefaultBuybackBlockaidGate(
        blockAidVerifier = blockAidVerifier,
        featureToggles = featureToggles,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    // blockchain-sdk's encodeBase64NoWrap() delegates to android.util.Base64, which throws on the JVM
    @BeforeAll
    fun mockBase64() {
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg<ByteArray>())
        }
    }

    @AfterAll
    fun unmockBase64() {
        unmockkStatic(Base64::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(blockAidVerifier, featureToggles)
        every { featureToggles.isBuybackBlockaidValidationEnabled } returns true
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns result(ValidationResult.SAFE).right()
    }

    @Test
    fun `GIVEN a buyback transaction WHEN verify THEN Blockaid scans it as a Solana signTransaction`() = runTest {
        // Act
        createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

        // Assert
        val expected = TransactionData(
            chain = "mainnet",
            accountAddress = "+Z8m6HMd9sLxOFLjs6D5ECIVAG533RKv8t0NWyTPOrM=",
            method = "signTransaction",
            domainUrl = null,
            params = TransactionParams.Solana(transactions = listOf(TRANSACTION)),
        )
        coVerify(exactly = 1) { blockAidVerifier.verifyTransaction(data = expected) }
    }

    @Test
    fun `GIVEN an owner address that is not base58 WHEN verify THEN it is sent as is`() = runTest {
        // Act
        createGate().verify(ownerAddress = "not-base58-0OIl", transaction = TRANSACTION)

        // Assert
        val expected = TransactionData(
            chain = "mainnet",
            accountAddress = "not-base58-0OIl",
            method = "signTransaction",
            domainUrl = null,
            params = TransactionParams.Solana(transactions = listOf(TRANSACTION)),
        )
        coVerify(exactly = 1) { blockAidVerifier.verifyTransaction(data = expected) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a Blockaid validation WHEN verify THEN it maps to the verdict`(model: VerdictModel) = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns result(model.validation).right()

        // Act
        val actual = createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN the check is turned off WHEN verify THEN Blockaid is not called and the sale goes on unchecked`() =
        runTest {
            // Arrange
            every { featureToggles.isBuybackBlockaidValidationEnabled } returns false

            // Act
            val actual = createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

            // Assert
            assertThat(actual).isEqualTo(BuybackBlockaidVerdict.Unchecked)
            coVerify(exactly = 0) { blockAidVerifier.verifyTransaction(data = any()) }
        }

    @Test
    fun `GIVEN Blockaid fails WHEN verify THEN unchecked`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } returns IllegalStateException().left()

        // Act
        val actual = createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

        // Assert
        assertThat(actual).isEqualTo(BuybackBlockaidVerdict.Unchecked)
    }

    @Test
    fun `GIVEN Blockaid answers after ten seconds WHEN verify THEN unchecked`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } coAnswers {
            delay(10_001)
            result(ValidationResult.UNSAFE).right()
        }

        // Act
        val actual = createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

        // Assert
        assertThat(actual).isEqualTo(BuybackBlockaidVerdict.Unchecked)
    }

    @Test
    fun `GIVEN Blockaid answers just within ten seconds WHEN verify THEN its verdict counts`() = runTest {
        // Arrange
        coEvery { blockAidVerifier.verifyTransaction(data = any()) } coAnswers {
            delay(9_999)
            result(ValidationResult.UNSAFE).right()
        }

        // Act
        val actual = createGate().verify(ownerAddress = OWNER, transaction = TRANSACTION)

        // Assert
        assertThat(actual).isEqualTo(BuybackBlockaidVerdict.Malicious(CLASSIFICATION))
    }

    internal data class VerdictModel(val validation: ValidationResult, val expected: BuybackBlockaidVerdict)

    private fun provideTestModels() = listOf(
        VerdictModel(ValidationResult.SAFE, BuybackBlockaidVerdict.Safe),
        VerdictModel(ValidationResult.WARNING, BuybackBlockaidVerdict.Warning(CLASSIFICATION)),
        VerdictModel(ValidationResult.UNSAFE, BuybackBlockaidVerdict.Malicious(CLASSIFICATION)),
        VerdictModel(ValidationResult.FAILED_TO_VALIDATE, BuybackBlockaidVerdict.Unchecked),
    )

    private fun result(validation: ValidationResult) = CheckTransactionResult(
        validation = validation,
        simulation = SimulationResult.FailedToSimulate,
        classification = CLASSIFICATION,
    )

    private companion object {
        const val OWNER = "HoRGkYTxNBbufFhzGzaP8Bek6kJHcTdbYMSMPGN9Mk66"
        const val TRANSACTION = "AQID"
        const val CLASSIFICATION = "untrusted_contract"
    }
}