package com.tangem.features.earn.vault.impl.supplier

import com.google.common.truth.Truth.assertThat
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

internal class VaultDepositLocksTest {

    private val market = VaultBatchTestFactory.createMarket()
    private val key = VaultDepositLockKey(market.id, OWNER)

    @Test
    fun `GIVEN market with unit lock WHEN deposit sent THEN units locked from the send`() {
        // Arrange
        val locks = VaultDepositLocks()

        // Act
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)

        // Assert
        assertThat(locks.locks.value).isEqualTo(mapOf(key to setOf(VaultDepositLock(NOW + 1.hours, FIRST))))
    }

    @Test
    fun `GIVEN market without unit lock WHEN deposit sent THEN nothing locked`() {
        // Arrange
        val locks = VaultDepositLocks()

        // Act
        locks.lockDeposit(deposit(unitLock = Duration.ZERO), sentAt = NOW, txHash = FIRST)

        // Assert
        assertThat(locks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN a locked deposit WHEN another deposit is sent THEN both locks are kept`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)

        // Act
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW + 10.minutes, txHash = SECOND)

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(
                key to setOf(
                    VaultDepositLock(NOW + 1.hours, FIRST),
                    VaultDepositLock(NOW + 10.minutes + 1.hours, SECOND),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN two locked deposits WHEN the later one fails THEN the earlier lock stays`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW + 10.minutes, txHash = SECOND)

        // Act
        locks.release(SECOND)

        // Assert
        assertThat(locks.locks.value).isEqualTo(mapOf(key to setOf(VaultDepositLock(NOW + 1.hours, FIRST))))
    }

    @Test
    fun `GIVEN two locked deposits WHEN the earlier one fails THEN the later lock stays`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW + 10.minutes, txHash = SECOND)

        // Act
        locks.release(FIRST)

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(key to setOf(VaultDepositLock(NOW + 10.minutes + 1.hours, SECOND))),
        )
    }

    @Test
    fun `GIVEN the only lock WHEN its deposit fails THEN nothing stays locked`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)

        // Act
        locks.release(FIRST)

        // Assert
        assertThat(locks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN a lock WHEN another transaction fails THEN the lock stays`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = FIRST)

        // Act
        locks.release("0xother")

        // Assert
        assertThat(locks.locks.value).isEqualTo(mapOf(key to setOf(VaultDepositLock(NOW + 1.hours, FIRST))))
    }

    private fun deposit(unitLock: Duration) =
        VaultBatchTestFactory.createVerifiedDeposit(owner = OWNER, market = market.copy(unitLock = unitLock))

    private companion object {
        const val OWNER = "0xaddress"
        const val FIRST = "0xfirst"
        const val SECOND = "0xsecond"
        val NOW: Instant = Instant.parse("2026-12-11T10:00:00Z")
    }
}