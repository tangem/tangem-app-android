package com.tangem.features.earn.vault.impl.supplier

import com.google.common.truth.Truth.assertThat
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal class VaultDepositLocksTest {

    private val market = VaultBatchTestFactory.createMarket()
    private val key = VaultDepositLockKey(market.id, OWNER)

    @Test
    fun `GIVEN market with unit lock WHEN deposit sent THEN units locked from the send`() {
        // Arrange
        val locks = VaultDepositLocks()

        // Act
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = "0xdeposit")

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(key to VaultDepositLock(until = NOW + 1.hours, txHash = "0xdeposit")),
        )
    }

    @Test
    fun `GIVEN market without unit lock WHEN deposit sent THEN nothing locked`() {
        // Arrange
        val locks = VaultDepositLocks()

        // Act
        locks.lockDeposit(deposit(unitLock = Duration.ZERO), sentAt = NOW, txHash = "0xdeposit")

        // Assert
        assertThat(locks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN a later lock WHEN an earlier deposit locks THEN the later lock stays`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 2.hours), sentAt = NOW, txHash = "0xsecond")

        // Act
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = "0xfirst")

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(key to VaultDepositLock(until = NOW + 2.hours, txHash = "0xsecond")),
        )
    }

    @Test
    fun `GIVEN an earlier lock WHEN a later deposit locks THEN the later lock replaces it`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = "0xfirst")

        // Act
        locks.lockDeposit(deposit(unitLock = 2.hours), sentAt = NOW, txHash = "0xsecond")

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(key to VaultDepositLock(until = NOW + 2.hours, txHash = "0xsecond")),
        )
    }

    @Test
    fun `GIVEN a lock WHEN its deposit fails THEN the lock is released`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = "0xdeposit")

        // Act
        locks.release("0xdeposit")

        // Assert
        assertThat(locks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN a lock WHEN another transaction fails THEN the lock stays`() {
        // Arrange
        val locks = VaultDepositLocks()
        locks.lockDeposit(deposit(unitLock = 1.hours), sentAt = NOW, txHash = "0xdeposit")

        // Act
        locks.release("0xother")

        // Assert
        assertThat(locks.locks.value).isEqualTo(
            mapOf(key to VaultDepositLock(until = NOW + 1.hours, txHash = "0xdeposit")),
        )
    }

    private fun deposit(unitLock: Duration) =
        VaultBatchTestFactory.createVerifiedDeposit(owner = OWNER, market = market.copy(unitLock = unitLock))

    private companion object {
        const val OWNER = "0xaddress"
        val NOW: Instant = Instant.parse("2026-12-11T10:00:00Z")
    }
}