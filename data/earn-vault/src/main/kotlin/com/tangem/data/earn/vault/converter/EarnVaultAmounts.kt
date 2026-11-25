package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.earn.vault.models.EarnVaultError
import java.math.BigDecimal
import java.math.BigInteger

/** The backend carries amounts as whole numbers of the token's minimal units, without decimals */
internal object EarnVaultAmounts {

    fun fromMinUnits(minUnits: String, decimals: Int): Either<EarnVaultError.InvalidPreparation, BigDecimal> =
        if (minUnits.isUnsignedInteger()) {
            BigDecimal(BigInteger(minUnits)).movePointLeft(decimals).right()
        } else {
            EarnVaultError.InvalidPreparation("Amount $minUnits is not an unsigned integer").left()
        }

    /** Rejects instead of rounding: an amount finer than [decimals] would reach the vault changed */
    fun toMinUnits(amount: BigDecimal, decimals: Int): Either<EarnVaultError.InvalidPreparation, String> {
        val units = try {
            amount.movePointRight(decimals).toBigIntegerExact()
        } catch (e: ArithmeticException) {
            null
        }
        return if (units != null && units.signum() > 0) {
            units.toString().right()
        } else {
            EarnVaultError.InvalidPreparation("Amount $amount is not a positive whole number of minimal units").left()
        }
    }

    fun String.isUnsignedInteger(): Boolean = isNotEmpty() && all { it in '0'..'9' }
}