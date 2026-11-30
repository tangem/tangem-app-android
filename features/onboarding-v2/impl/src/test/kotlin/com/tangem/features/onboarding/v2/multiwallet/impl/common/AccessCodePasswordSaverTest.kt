package com.tangem.features.onboarding.v2.multiwallet.impl.common

import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CreateCredentialRequest
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.utils.ForegroundActivityProvider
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
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows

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

    @Test
    fun `GIVEN a foreground activity WHEN offerToSave THEN the code is offered under the primary card`() = runTest {
        // Arrange
        val request = slot<CreateCredentialRequest>()
        coEvery { credentialManager.createCredential(activity, capture(request)) } returns mockk()

        // Act
        saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE)

        // Assert — the last four digits of the primary card name the entry
        val passwordRequest = request.captured as CreatePasswordRequest
        assertThat(passwordRequest.id).isEqualTo("Tangem ••0042")
        assertThat(passwordRequest.password).isEqualTo(ACCESS_CODE)
    }

    @Test
    fun `GIVEN no foreground activity WHEN offerToSave THEN no request is made`() = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns null

        // Act
        saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE)

        // Assert
        coVerify(exactly = 0) { credentialManager.createCredential(any(), any<CreateCredentialRequest>()) }
    }

    @Test
    fun `GIVEN the user declines WHEN offerToSave THEN it completes without an error`() = runTest {
        // Arrange
        coEvery {
            credentialManager.createCredential(any(), any<CreateCredentialRequest>())
        } throws CreateCredentialCancellationException()

        // Act & Assert
        assertDoesNotThrow { saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE) }
    }

    @Test
    fun `GIVEN no credential provider WHEN offerToSave THEN it completes without an error`() = runTest {
        // Arrange
        coEvery {
            credentialManager.createCredential(any(), any<CreateCredentialRequest>())
        } throws CreateCredentialNoCreateOptionException()

        // Act & Assert
        assertDoesNotThrow { saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE) }
    }

    @Test
    fun `GIVEN the provider fails outside the credentials contract WHEN offerToSave THEN it completes`() = runTest {
        // Arrange
        coEvery {
            credentialManager.createCredential(any(), any<CreateCredentialRequest>())
        } throws IllegalStateException("Google services are unavailable")

        // Act & Assert
        assertDoesNotThrow { saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE) }
    }

    @Test
    fun `GIVEN the coroutine is cancelled WHEN offerToSave THEN the cancellation is not swallowed`() = runTest {
        // Arrange
        coEvery {
            credentialManager.createCredential(any(), any<CreateCredentialRequest>())
        } throws CancellationException("screen closed")

        // Act & Assert
        assertThrows<CancellationException> {
            saver.offerToSave(primaryCardId = PRIMARY_CARD_ID, accessCode = ACCESS_CODE)
        }
    }

    private companion object {
        const val PRIMARY_CARD_ID = "AC01000000000042"
        const val ACCESS_CODE = "Str0ng code"
    }
}