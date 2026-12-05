package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultDurationFormatTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN duration WHEN toLockDuration THEN at most two units with the smaller rounded up`(model: LockModel) {
        // Act
        val actual = model.duration.toLockDuration()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LockModel(duration = 30.seconds, expected = VaultLockDuration(days = 0, hours = 0, minutes = 1)),
        LockModel(duration = 55.minutes + 1.seconds, expected = VaultLockDuration(days = 0, hours = 0, minutes = 56)),
        LockModel(duration = 90.minutes, expected = VaultLockDuration(days = 0, hours = 1, minutes = 30)),
        LockModel(duration = 60.minutes, expected = VaultLockDuration(days = 0, hours = 1, minutes = 0)),
        LockModel(duration = 24.hours, expected = VaultLockDuration(days = 1, hours = 0, minutes = 0)),
        LockModel(duration = 168.hours, expected = VaultLockDuration(days = 7, hours = 0, minutes = 0)),
        LockModel(duration = 25.hours + 1.minutes, expected = VaultLockDuration(days = 1, hours = 2, minutes = 0)),
        LockModel(
            duration = 23.hours + 59.minutes + 30.seconds,
            expected = VaultLockDuration(days = 1, hours = 0, minutes = 0),
        ),
        LockModel(duration = 47.hours + 30.minutes, expected = VaultLockDuration(days = 2, hours = 0, minutes = 0)),
        LockModel(duration = Duration.ZERO, expected = VaultLockDuration(days = 0, hours = 0, minutes = 1)),
    )

    data class LockModel(val duration: Duration, val expected: VaultLockDuration)
}