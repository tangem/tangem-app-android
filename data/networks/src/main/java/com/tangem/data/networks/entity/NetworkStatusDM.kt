package com.tangem.data.networks.entity

import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Network status for storage in the local cache. Supports two types - the [Verified] and [NoAccount].
 *
 * @see [com.tangem.domain.models.network.NetworkStatus]
 */
@Serializable(with = NetworkStatusDMSerializer::class)
sealed interface NetworkStatusDM {

    /** Network id */
    val networkId: ID

    /** Derivation path */
    val derivationPath: DerivationPath

    /** Selected address */
    val selectedAddress: String

    /** Available address */
    val availableAddresses: Set<Address>

    /**
     * Verified
     *
     * @property networkId           network id
     * @property derivationPath      derivation path
     * @property selectedAddress     selected address
     * @property availableAddresses  available addresses
     * @property amounts             amounts
     * @property yieldSupplyStatuses yield supply statuses
     */
    @Serializable
    data class Verified(
        @SerialName("network_id")
        override val networkId: ID,
        @SerialName("derivation_path")
        override val derivationPath: DerivationPath,
        @SerialName("selected_address")
        override val selectedAddress: String,
        @SerialName("available_addresses")
        override val availableAddresses: Set<Address>,
        @SerialName("amounts")
        val amounts: List<CurrencyAmount>,
        @SerialName("yield_supply_statuses")
        val yieldSupplyStatuses: List<YieldSupplyStatus>,
    ) : NetworkStatusDM

    /**
     * No account
     *
     * @property networkId             network id
     * @property derivationPath        derivation path
     * @property selectedAddress       selected address
     * @property availableAddresses    available addresses
     * @property amountToCreateAccount amount to create account
     * @property errorMessage          error message
     */
    @Serializable
    data class NoAccount(
        @SerialName("network_id")
        override val networkId: ID,
        @SerialName("derivation_path")
        override val derivationPath: DerivationPath,
        @SerialName("selected_address")
        override val selectedAddress: String,
        @SerialName("available_addresses")
        override val availableAddresses: Set<Address>,
        @SerialName("amount_to_create_account")
        val amountToCreateAccount: SerializedBigDecimal,
        @SerialName("error_message")
        val errorMessage: String,
    ) : NetworkStatusDM

    /**
     * Id
     *
     * @property value blockchain id [com.tangem.blockchain.common.Blockchain.id]
     */
    @Serializable
    data class ID(
        @SerialName("value")
        val value: String,
    )

    @Serializable
    data class DerivationPath(
        @SerialName("value")
        val value: String,
        @SerialName("type")
        val type: Type,
    ) {

        @Serializable
        enum class Type {

            @SerialName("card")
            CARD,

            @SerialName("custom")
            CUSTOM,

            @SerialName("none")
            NONE,

            @SerialName("joint")
            JOINT,
        }
    }

    @Serializable
    data class Address(
        @SerialName("value")
        val value: String,
        @SerialName("type")
        val type: Type,
    ) {

        @Serializable
        enum class Type {

            @SerialName("primary")
            Primary,

            @SerialName("secondary")
            Secondary,
        }
    }

    @Serializable
    data class CurrencyAmount(
        @SerialName("id")
        val id: CurrencyId,
        @SerialName("amount")
        val amount: SerializedBigDecimal,
    )

    @Serializable
    data class YieldSupplyStatus(
        @SerialName("id")
        val id: CurrencyId,
        @SerialName("is_active")
        val isActive: Boolean,
        @SerialName("is_initialized")
        val isInitialized: Boolean,
        @SerialName("is_allowed_to_spend")
        val isAllowedToSpend: Boolean,
        @SerialName("effective_protocol_balance")
        val effectiveProtocolBalance: SerializedBigDecimal? = null,
    )

    @Serializable
    data class CurrencyId(
        @SerialName("value")
        val value: String,
    ) {

        companion object Companion {

            const val CONTRACT_ADDRESS_DELIMITER = '\u2693' // ⚓

            fun createCoinId(coinId: String): CurrencyId {
                return CurrencyId(value = coinId)
            }

            fun createTokenId(rawTokenId: String?, contractAddress: String): CurrencyId {
                return CurrencyId(
                    value = buildString {
                        if (rawTokenId != null) {
                            append(rawTokenId)
                        }
                        append(CONTRACT_ADDRESS_DELIMITER)
                        append(contractAddress)
                    },
                )
            }
        }
    }
}