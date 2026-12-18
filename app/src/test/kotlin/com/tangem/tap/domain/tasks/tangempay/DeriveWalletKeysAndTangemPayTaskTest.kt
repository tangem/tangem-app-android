package com.tangem.tap.domain.tasks.tangempay

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.CompletionResult
import com.tangem.common.core.CardSession
import com.tangem.common.core.CardSessionRunnable
import com.tangem.common.core.CompletionCallback
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.operations.derivation.DerivationTaskResponse
import com.tangem.operations.derivation.DeriveMultipleWalletPublicKeysTask
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.tap.domain.tasks.product.InSessionColdWalletRegistration
import io.mockk.clearConstructorMockk
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DeriveWalletKeysAndTangemPayTaskTest {

    private val session: CardSession = mockk()
    private val tangemPayTask: CardSessionRunnable<TangemPayInitialData> = mockk()
    private val registration: InSessionColdWalletRegistration = mockk()
    private val tangemPayInitialData: TangemPayInitialData = mockk()
    private val scanResponse: ScanResponse = mockk()

    @BeforeAll
    fun mockDerivationTask() {
        mockkConstructor(DeriveMultipleWalletPublicKeysTask::class)
    }

    @AfterAll
    fun unmockDerivationTask() {
        unmockkConstructor(DeriveMultipleWalletPublicKeysTask::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(session, tangemPayTask, registration)
        clearConstructorMockk(DeriveMultipleWalletPublicKeysTask::class)
        every { registration.register(any(), any(), any()) } answers { thirdArg<() -> Unit>().invoke() }
    }

    @Test
    fun `GIVEN keys derived and Pay produced WHEN run THEN returns both`() = runTest {
        // Arrange
        every { session.scope } returns unconfinedScope()
        stubDerivation(CompletionResult.Success(DerivationTaskResponse(DERIVED_KEYS)))
        stubTangemPay(CompletionResult.Success(tangemPayInitialData))

        // Act
        val result = runAndCapture(createTask(DERIVATIONS))

        // Assert
        val expected = DeriveWalletKeysAndTangemPayTask.Result(
            walletDerivedKeys = DERIVED_KEYS,
            tangemPay = tangemPayInitialData.right(),
        )
        assertThat((result as CompletionResult.Success).data).isEqualTo(expected)
    }

    @Test
    fun `GIVEN Pay fails WHEN run THEN succeeds with derived keys and Pay error`() = runTest {
        // Arrange
        val payError = TangemSdkError.ExceptionError(IllegalStateException("backend"))
        every { session.scope } returns unconfinedScope()
        stubDerivation(CompletionResult.Success(DerivationTaskResponse(DERIVED_KEYS)))
        stubTangemPay(CompletionResult.Failure(payError))

        // Act
        val result = runAndCapture(createTask(DERIVATIONS))

        // Assert
        val expected = DeriveWalletKeysAndTangemPayTask.Result(walletDerivedKeys = DERIVED_KEYS, tangemPay = payError.left())
        assertThat((result as CompletionResult.Success).data).isEqualTo(expected)
        verify(exactly = 1) { registration.register(session, scanResponse, any()) }
    }

    @Test
    fun `GIVEN derivation fails WHEN run THEN fails without registration and Pay`() = runTest {
        // Arrange
        every { session.scope } returns unconfinedScope()
        stubDerivation(CompletionResult.Failure(TangemSdkError.UserCancelled()))

        // Act
        val result = runAndCapture(createTask(DERIVATIONS))

        // Assert
        assertThat(result).isInstanceOf(CompletionResult.Failure::class.java)
        verify(exactly = 0) { registration.register(any(), any(), any()) }
        verify(exactly = 0) { tangemPayTask.run(any(), any()) }
    }

    @Test
    fun `GIVEN no paths to derive WHEN run THEN skips derivation and produces Pay`() = runTest {
        // Arrange
        every { session.scope } returns unconfinedScope()
        stubTangemPay(CompletionResult.Success(tangemPayInitialData))

        // Act
        val result = runAndCapture(createTask(mapOf(SEED_KEY to emptyList())))

        // Assert
        val expected = DeriveWalletKeysAndTangemPayTask.Result(
            walletDerivedKeys = emptyMap(),
            tangemPay = tangemPayInitialData.right(),
        )
        assertThat((result as CompletionResult.Success).data).isEqualTo(expected)
        verify(exactly = 0) { anyConstructed<DeriveMultipleWalletPublicKeysTask>().run(any(), any()) }
    }

    @Test
    fun `GIVEN keys derived WHEN run THEN registers wallet before producing Pay`() = runTest {
        // Arrange
        every { session.scope } returns unconfinedScope()
        stubDerivation(CompletionResult.Success(DerivationTaskResponse(DERIVED_KEYS)))
        stubTangemPay(CompletionResult.Success(tangemPayInitialData))

        // Act
        runAndCapture(createTask(DERIVATIONS))

        // Assert
        verifyOrder {
            anyConstructed<DeriveMultipleWalletPublicKeysTask>().run(session, any())
            registration.register(session, scanResponse, any())
            tangemPayTask.run(session, any())
        }
    }

    @Test
    fun `GIVEN Tangem Pay not required WHEN run THEN registers the wallet AND produces no Pay data`() = runTest {
        // Arrange
        every { session.scope } returns unconfinedScope()
        stubDerivation(CompletionResult.Success(DerivationTaskResponse(DERIVED_KEYS)))

        // Act
        val result = runAndCapture(createTask(DERIVATIONS, isTangemPayRequired = false))

        // Assert
        val expected = DeriveWalletKeysAndTangemPayTask.Result(walletDerivedKeys = DERIVED_KEYS, tangemPay = null)
        assertThat((result as CompletionResult.Success).data).isEqualTo(expected)
        verify(exactly = 1) { registration.register(session, scanResponse, any()) }
        verify(exactly = 0) { tangemPayTask.run(any(), any()) }
    }

    private fun createTask(
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        isTangemPayRequired: Boolean = true,
    ): DeriveWalletKeysAndTangemPayTask {
        return DeriveWalletKeysAndTangemPayTask(
            scanResponse = scanResponse,
            derivations = derivations,
            tangemPayTask = tangemPayTask.takeIf { isTangemPayRequired },
        ).apply {
            coldWalletRegistration = registration
        }
    }

    private fun stubDerivation(result: CompletionResult<DerivationTaskResponse>) {
        every { anyConstructed<DeriveMultipleWalletPublicKeysTask>().run(any(), any()) } answers {
            secondArg<CompletionCallback<DerivationTaskResponse>>().invoke(result)
        }
    }

    private fun stubTangemPay(result: CompletionResult<TangemPayInitialData>) {
        every { tangemPayTask.run(any(), any()) } answers {
            secondArg<CompletionCallback<TangemPayInitialData>>().invoke(result)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.unconfinedScope() = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

    private fun runAndCapture(task: DeriveWalletKeysAndTangemPayTask): CompletionResult<DeriveWalletKeysAndTangemPayTask.Result>? {
        var captured: CompletionResult<DeriveWalletKeysAndTangemPayTask.Result>? = null
        task.run(session) { captured = it }
        return captured
    }

    private companion object {
        val SEED_KEY = ByteArrayKey(byteArrayOf(1, 2, 3))
        val DERIVATIONS = mapOf(SEED_KEY to listOf(DerivationPath("m/44'/0'/0'/0/0")))
        val DERIVED_KEYS = mapOf(
            SEED_KEY to ExtendedPublicKeysMap(mapOf(DerivationPath("m/44'/0'/0'/0/0") to mockk<ExtendedPublicKey>())),
        )
    }
}