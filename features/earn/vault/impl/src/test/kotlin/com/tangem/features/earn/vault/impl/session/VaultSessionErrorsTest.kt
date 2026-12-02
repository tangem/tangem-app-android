package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.datetime.Instant
import org.joda.time.format.DateTimeFormat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultSessionErrorsTest {

    @BeforeAll
    fun mockFormatter() {
        mockkObject(DateTimeFormatters)
        every { DateTimeFormatters.dateTimeFormatter } returns
            DateTimeFormat.forPattern("dd.MM.yyyy HH:mm").withZoneUTC()
    }

    @AfterAll
    fun unmockFormatter() {
        unmockkObject(DateTimeFormatters)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun toSessionError(model: ToSessionErrorModel) {
        // Act
        val actual = model.error.toSessionError()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<ToSessionErrorModel> {
        val unavailable = EarnSessionError.Rejected(
            stringReference("This vault is unavailable right now. Try again later."),
        )
        return listOf(
            ToSessionErrorModel(
                error = VaultTxError.Backend(EarnVaultError.InsufficientBalance),
                expected = EarnSessionError.InsufficientBalance,
            ),
            ToSessionErrorModel(
                error = VaultTxError.Backend(
                    EarnVaultError.UnitsLocked(Instant.fromEpochMilliseconds(LOCKED_UNTIL_MILLIS)),
                ),
                expected = EarnSessionError.Rejected(
                    stringReference(
                        "Funds from your recent deposit can't be withdrawn until 28.11.2025 11:00. Try again later.",
                    ),
                ),
            ),
            ToSessionErrorModel(
                error = VaultTxError.Backend(EarnVaultError.UnitsLocked(lockedUntil = null)),
                expected = EarnSessionError.Rejected(
                    stringReference("Funds from your recent deposit can't be withdrawn yet. Try again later."),
                ),
            ),
            ToSessionErrorModel(error = VaultTxError.Backend(EarnVaultError.VaultUnavailable), expected = unavailable),
            ToSessionErrorModel(error = VaultTxError.Backend(EarnVaultError.ModeUnsupported), expected = unavailable),
            ToSessionErrorModel(error = VaultTxError.Backend(EarnVaultError.MarketNotFound), expected = unavailable),
            ToSessionErrorModel(
                error = VaultTxError.Backend(EarnVaultError.Unknown(httpCode = 500, message = null)),
                expected = EarnSessionError.Failed(),
            ),
            ToSessionErrorModel(error = VaultTxError.Unverified("stranger"), expected = EarnSessionError.Failed()),
            ToSessionErrorModel(error = VaultTxError.ProvisionerUnavailable, expected = EarnSessionError.Failed()),
            ToSessionErrorModel(error = VaultTxError.MissingAddress, expected = EarnSessionError.Failed()),
        )
    }

    data class ToSessionErrorModel(val error: VaultTxError, val expected: EarnSessionError)

    private companion object {
        const val LOCKED_UNTIL_MILLIS = 1_764_327_600_000L
    }
}