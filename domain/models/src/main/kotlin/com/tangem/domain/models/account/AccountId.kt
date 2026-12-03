package com.tangem.domain.models.account

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.squareup.moshi.JsonClass
import com.tangem.common.extensions.toByteArray
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.extensions.toHexString
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Represents a unique identifier for an account
 *
 * @property value        a unique string value that distinguishes this account
 * @property userWalletId the identifier of the user wallet associated with the account
 */
@JsonClass(generateAdapter = true)
@Serializable
data class AccountId internal constructor(
    val value: String,
    val userWalletId: UserWalletId,
) {

    sealed interface Error {

        val tag: String
            get() = this::class.simpleName ?: "AccountId.Error"

        data object Empty : Error {
            override fun toString(): String = "$tag: Account ID cannot be blank"
        }

        data object InvalidFormat : Error {
            override fun toString(): String = "$tag: Account ID must be a 64-character hexadecimal string"
        }
    }

    companion object {

        const val PaymentAccountIdPrefix = "payment_"
        const val MoneyAccountIdPrefix = "money_"
        const val MoneyEurAccountIdPrefix = "money_eur_"
        const val PredictionAccountIdPrefix = "prediction_"

        private val hexRegex = Regex("^[a-fA-F0-9]{64}$")

        fun forMainCryptoPortfolio(userWalletId: UserWalletId): AccountId {
            return forCryptoPortfolio(userWalletId = userWalletId, derivationIndex = DerivationIndex.Main)
        }

        /**
         * Creates a unique account identifier for a crypto portfolio
         *
         * @param userWalletId the identifier of the user wallet
         * @param value        the unique string value representing the account
         *
         * @return an [Either] containing the [AccountId] on success, or an [Error] on failure
         */
        fun forCryptoPortfolio(userWalletId: UserWalletId, value: String): Either<Error, AccountId> {
            return forValidatedHex(userWalletId = userWalletId, value = value)
        }

        /**
         * Creates a unique account identifier for a crypto portfolio
         *
         * @param userWalletId    the identifier of the user wallet
         * @param derivationIndex the derivation index used to generate the identifier
         */
        fun forCryptoPortfolio(userWalletId: UserWalletId, derivationIndex: DerivationIndex): AccountId {
            val input = userWalletId.value + derivationIndex.value.toByteArray()
            val value = MessageDigest.getInstance("SHA-256").digest(input).toHexString()

            return AccountId(value = value, userWalletId = userWalletId)
        }

        /**
         * Creates a unique account identifier for a joint account
         *
         * @param userWalletId the identifier of the user wallet
         * @param value        the identifier computed and returned by the backend (64 hex chars)
         *
         * @return an [Either] containing the [AccountId] on success, or an [Error] on failure
         */
        fun forJointAccount(userWalletId: UserWalletId, value: String): Either<Error, AccountId> {
            return forValidatedHex(userWalletId = userWalletId, value = value)
        }

        private fun forValidatedHex(userWalletId: UserWalletId, value: String): Either<Error, AccountId> = either {
            ensure(value.isNotBlank()) { Error.Empty }
            ensure(value.matches(hexRegex)) { Error.InvalidFormat }

            AccountId(value = value, userWalletId = userWalletId)
        }

        fun forPaymentAccount(userWalletId: UserWalletId): AccountId {
            return AccountId(value = "$PaymentAccountIdPrefix$userWalletId", userWalletId = userWalletId)
        }

        fun forMoneyAccount(
            userWalletId: UserWalletId,
            currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
        ): AccountId {
            val prefix = when (currency) {
                MoneyAccountCurrency.USD -> MoneyAccountIdPrefix
                MoneyAccountCurrency.EUR -> MoneyEurAccountIdPrefix
            }
            return AccountId(value = "$prefix$userWalletId", userWalletId = userWalletId)
        }

        fun forPredictionAccount(userWalletId: UserWalletId): AccountId {
            return AccountId(value = "$PredictionAccountIdPrefix$userWalletId", userWalletId = userWalletId)
        }

        fun forCollectiblesAccount(userWalletId: UserWalletId): AccountId {
            return forCryptoPortfolio(userWalletId = userWalletId, derivationIndex = DerivationIndex.Collectibles)
        }
    }
}