package com.tangem.features.onboarding.v2.multiwallet.impl.common

import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CreateCredentialRequest
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccessCodePasswordSaverTest {

    private val credentialManager: CredentialManager = mockk()
    private val activity: AppCompatActivity = mockk()
    private val foregroundActivityProvider: ForegroundActivityProvider = mockk()

    private val saver = AccessCodePasswordSaver(
        credentialManager = credentialManager,
        foregroundActivityProvider = foregroundActivityProvider,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(credentialManager, foregroundActivityProvider)
        every { foregroundActivityProvider.foregroundActivity } returns activity
    }

    @ParameterizedTest
    @MethodSource("provideUsernameModels")
    fun `GIVEN a foreground activity WHEN offerToSave THEN the code is offered under the primary card`(
        model: UsernameModel,
    ) = runTest {
        // Arrange
        val request = slot<CreateCredentialRequest>()
        coEvery { credentialManager.createCredential(activity, capture(request)) } returns mockk()

        // Act
        saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, isRing = model.isRing, accessCode = ACCESS_CODE)

        // Assert
        val passwordRequest = request.captured as CreatePasswordRequest
        assertThat(passwordRequest.id).isEqualTo(model.expectedUsername)
        assertThat(passwordRequest.password).isEqualTo(ACCESS_CODE)
    }

    @Test
    fun `GIVEN no foreground activity WHEN offerToSave THEN no request is made`() = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns null

        // Act
        saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, isRing = false, accessCode = ACCESS_CODE)

        // Assert
        coVerify(exactly = 0) { credentialManager.createCredential(any(), any<CreateCredentialRequest>()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN the provider fails WHEN offerToSave THEN it completes without an error`(error: Exception) = runTest {
        // Arrange
        coEvery { credentialManager.createCredential(any(), any<CreateCredentialRequest>()) } throws error

        // Act & Assert
        assertDoesNotThrow {
            saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, isRing = false, accessCode = ACCESS_CODE)
        }
    }

    @Test
    fun `GIVEN the coroutine is cancelled WHEN offerToSave THEN the cancellation is not swallowed`() = runTest {
        // Arrange
        coEvery {
            credentialManager.createCredential(any(), any<CreateCredentialRequest>())
        } throws CancellationException("screen closed")

        // Act & Assert
        assertThrows<CancellationException> {
            saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, isRing = false, accessCode = ACCESS_CODE)
        }
    }

    private fun provideTestModels(): List<Exception> = listOf(
        CreateCredentialCancellationException(),
        CreateCredentialNoCreateOptionException(),
        IllegalStateException("Google services are unavailable"),
    )

    private fun provideUsernameModels() = listOf(
        UsernameModel(isRing = false, expectedUsername = "Tangem ••0042"),
        UsernameModel(isRing = true, expectedUsername = "Tangem Ring ••0042"),
    )

    data class UsernameModel(val isRing: Boolean, val expectedUsername: String)

    private companion object {
        const val PRIMARY_CARD_ID = "AC01000000000042"
        const val ACCESS_CODE = "Str0ng code"
    }
}