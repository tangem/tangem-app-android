package com.tangem.data.polymarket.derivation

import com.google.common.truth.Truth.assertThat
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.utils.extensions.hexToBytes
import org.junit.jupiter.api.Test

internal class PolymarketAddressFactoryTest {

    private val factory = PolymarketAddressFactory()

    @Test
    fun `GIVEN known secp256k1 extended public key WHEN createAddress THEN returns canonical ERC-55 address`() {
        // Arrange
        val extendedPublicKey = ExtendedPublicKey(
            publicKey = "0279BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798".hexToBytes(),
            chainCode = "0000000000000000000000000000000000000000000000000000000000000000".hexToBytes(),
        )

        // Act
        val address = factory.createAddress(extendedPublicKey)

        // Assert
        assertThat(address).isEqualTo("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
    }

    @Test
    fun `GIVEN two different public keys WHEN createAddress THEN returns two different addresses`() {
        // Arrange
        val firstKey = extendedPublicKey(FIRST_PUBLIC_KEY)
        val secondKey = extendedPublicKey(SECOND_PUBLIC_KEY)

        // Act
        val firstAddress = factory.createAddress(firstKey)
        val secondAddress = factory.createAddress(secondKey)

        // Assert
        assertThat(firstAddress).isEqualTo("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
        assertThat(secondAddress).isEqualTo("0x2B5AD5c4795c026514f8317c7a215E218DcCD6cF")
    }

    @Test
    fun `GIVEN two keys with the same X and opposite parity WHEN createAddress THEN returns two different addresses`() {
        // Arrange
        val evenKey = extendedPublicKey(FIRST_PUBLIC_KEY)
        val oddKey = extendedPublicKey("03" + FIRST_PUBLIC_KEY.drop(2))

        // Act
        val evenAddress = factory.createAddress(evenKey)
        val oddAddress = factory.createAddress(oddKey)

        // Assert
        assertThat(oddAddress).isNotEqualTo(evenAddress)
    }

    @Test
    fun `GIVEN equal public key in a new array WHEN createAddress again THEN returns the cached address`() {
        // Arrange
        val first = factory.createAddress(extendedPublicKey(FIRST_PUBLIC_KEY))

        // Act
        val second = factory.createAddress(extendedPublicKey(FIRST_PUBLIC_KEY))

        // Assert
        assertThat(second).isSameInstanceAs(first)
    }

    @Test
    fun `GIVEN the same public key with a different chain code WHEN createAddress THEN returns the same address`() {
        // Arrange
        val zeroChainCodeKey = extendedPublicKey(FIRST_PUBLIC_KEY)
        val otherChainCodeKey = ExtendedPublicKey(
            publicKey = FIRST_PUBLIC_KEY.hexToBytes(),
            chainCode = OTHER_CHAIN_CODE.hexToBytes(),
        )

        // Act
        val zeroChainCodeAddress = PolymarketAddressFactory().createAddress(zeroChainCodeKey)
        val otherChainCodeAddress = PolymarketAddressFactory().createAddress(otherChainCodeKey)

        // Assert
        assertThat(otherChainCodeAddress).isEqualTo(zeroChainCodeAddress)
        assertThat(otherChainCodeAddress).isEqualTo("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
    }

    @Test
    fun `GIVEN an invalid public key WHEN createAddress twice THEN both calls throw and a valid key still resolves`() {
        // Arrange
        val invalidKey = extendedPublicKey(INVALID_PUBLIC_KEY)

        // Act
        val firstFailure = runCatching { factory.createAddress(invalidKey) }
        val secondFailure = runCatching { factory.createAddress(invalidKey) }
        val address = factory.createAddress(extendedPublicKey(FIRST_PUBLIC_KEY))

        // Assert
        assertThat(firstFailure.isFailure).isTrue()
        assertThat(secondFailure.isFailure).isTrue()
        assertThat(address).isEqualTo("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
    }

    private fun extendedPublicKey(publicKeyHex: String) = ExtendedPublicKey(
        publicKey = publicKeyHex.hexToBytes(),
        chainCode = ZERO_CHAIN_CODE.hexToBytes(),
    )

    private companion object {
        const val FIRST_PUBLIC_KEY = "0279BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798"
        const val SECOND_PUBLIC_KEY = "02C6047F9441ED7D6D3045406E95C07CD85C778E4B8CEF3CA7ABAC09B95C709EE5"
        const val INVALID_PUBLIC_KEY = "05"
        const val OTHER_CHAIN_CODE = "873DFF81C02F525623FD1FE5167EAC3A55A049DE3D314BB42EE227FFED37D508"
        const val ZERO_CHAIN_CODE = "0000000000000000000000000000000000000000000000000000000000000000"
    }
}