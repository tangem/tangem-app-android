package com.tangem.data.jointaccount.safe

import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.blockchains.ethereum.EthereumUtils.ADDRESS_BYTES
import com.tangem.blockchain.blockchains.ethereum.EthereumUtils.WORD_BYTES
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumUtils.toKeccak
import com.tangem.common.extensions.hexToBytes
import com.tangem.common.extensions.toHexString
import com.tangem.domain.jointaccount.safe.SafeAddressCalculator
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

/**
 * Vectors produced by the backend itself cross-checked against `predictSafeAddress` from `@safe-global/protocol-kit`
 * on a live node.
 *
 * The owners are joint owner keys (`m/44'/60'/888888'/0/{index}`) of the standard test mnemonic
 * "test test test test test test test test test test test junk". They are mixed-case on purpose:
 * a case-sensitive sort reorders them, because 'B' (0x42) sorts before 'a' (0x61) while 'b' sorts
 * after it.
 *
 * If a vector fails, the produced value tells which step is wrong:
 * - `0x4C3C6b28…` / `0xB6097024…` / `0xCdd466ce…` / `0xFa05Fd83…` — owners sorted without lowercasing first;
 * - `0x908003D4…` (3-of-5) — owners not sorted at all;
 * - the address from the other singleton's column — the singleton is mixed up.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultSafeAddressCalculatorTest {

    private val calculator = DefaultSafeAddressCalculator()

    @ParameterizedTest
    @ProvideTestModels
    fun compute(model: VectorModel) {
        // Act
        val actual = calculator.compute(
            owners = OWNERS.take(model.members),
            threshold = model.threshold,
            singleton = model.singleton,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected.right())
    }

    private fun provideTestModels() = listOf(
        VectorModel(members = 2, threshold = 2, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0xe7411b2aB7b76a11ca0E6174697714983fC09Cb2"),
        VectorModel(members = 2, threshold = 1, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0xb8Ec0Febbcee24b2AAB1F04FB8E569b108A51160"),
        VectorModel(members = 3, threshold = 2, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0x9295a5836685C5F5f42242f9B64d23E46F8c259F"),
        VectorModel(members = 5, threshold = 1, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0xcb643C8374cA349008bd861F1eEABB36770E7EAd"),
        VectorModel(members = 5, threshold = 2, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0xf620EBab86FcD429BAC2299667E74987b6A490BF"),
        VectorModel(members = 5, threshold = 3, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0x735F25C3e27b370a8424A8935B9B08a5569F1145"),
        VectorModel(members = 5, threshold = 4, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0xd04d4De804c3EcB81d9132d784C62b7203B71d53"),
        VectorModel(members = 5, threshold = 5, DefaultSafeAddressCalculator.SAFE_SINGLETON, "0x29502c6147A7aA296253E297F62f603aACb16429"),
        VectorModel(members = 2, threshold = 2, SAFE_L2_SINGLETON, "0x01460aBb9BE7084b817849e856F249e4cdD73E84"),
        VectorModel(members = 2, threshold = 1, SAFE_L2_SINGLETON, "0x13a6c159fbe94D29Ce337f16D810174BbDfC8368"),
        VectorModel(members = 3, threshold = 2, SAFE_L2_SINGLETON, "0x30bE590176A93C6Ef687F3b07421A3624deaf476"),
        VectorModel(members = 5, threshold = 3, SAFE_L2_SINGLETON, "0x6691785f8458a46b5f080F610f86c4a5B3B0A86b"),
        VectorModel(members = 5, threshold = 5, SAFE_L2_SINGLETON, "0x151bd350ec4dA327a2eF9d711E855614D57F1fb1"),
    )

    @Test
    fun `GIVEN 2-of-2 vector WHEN build initializer THEN bytes and salt match the backend intermediates`() {
        // Act
        val initializer = calculator.initializer(owners = OWNERS.take(2), threshold = 2)
        val salt = (initializer.toKeccak() + ByteArray(size = 32)).toKeccak()

        // Assert
        assertThat(initializer.toHexString().lowercase()).isEqualTo(EXPECTED_INITIALIZER_2_OF_2)
        assertThat(initializer.toKeccak().toHexString().lowercase())
            .isEqualTo("243e7295bbdb34d1fb79dc8de1012aae3b8272dcfad97252eb1d88b01b68af80")
        assertThat(salt.toHexString().lowercase())
            .isEqualTo("9218b0c85d8557a14eed0ca93a9abf7f67db02b365524658a80e2fd0c211b307")
    }

    @Test
    fun `GIVEN shuffled uppercase owners WHEN compute THEN address is the same`() {
        // Arrange
        val shuffled = OWNERS.reversed().map { it.uppercase().replace(oldValue = "0X", newValue = "0x") }

        // Act
        val actual = calculator.compute(owners = shuffled, threshold = 3)

        // Assert
        val expected = calculator.compute(owners = OWNERS, threshold = 3)
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN any owner replaced WHEN compute THEN every address is different`() {
        // Arrange
        val compositions = OWNERS.indices.map { index ->
            OWNERS.toMutableList().apply { set(index, OUTSIDER) }
        }

        // Act
        val actual = (compositions + listOf(OWNERS)).map { owners ->
            calculator.compute(owners = owners, threshold = 3)
        }

        // Assert
        assertThat(actual.mapNotNull { it.getOrNull() }).hasSize(compositions.size + 1)
        assertThat(actual).containsNoDuplicates()
    }

    @Test
    fun `GIVEN proxy creation code WHEN hash THEN matches the factory blob hash`() {
        // Act
        val actual = DefaultSafeAddressCalculator.PROXY_CREATION_CODE.hexToBytes().toKeccak()

        // Assert
        assertThat(actual.toHexString().lowercase())
            .isEqualTo("941b3e88811b2f33b8e26783c7407d2e978404581a21c9f07abf2cad9cb87e12")
    }

    /**
     * Safes the relayer deployed on Polygon. A Safe is deployed together with its first operation, so the factory
     * call is an inner call of a Multicall3 `aggregate3` transaction; the owners and thresholds are read from it.
     */
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Deployment {

        @ParameterizedTest
        @ProvideTestModels
        fun compute(model: DeploymentModel) {
            // Act
            val actual = calculator.compute(owners = model.owners, threshold = model.threshold)

            // Assert
            assertThat(actual.map { it.lowercase() }).isEqualTo(model.safe.right())
        }

        @Test
        fun `GIVEN factory call of a deployed Safe WHEN decode THEN its arguments are the calculator's`() {
            // Arrange
            val arguments = FACTORY_CALLDATA.hexToBytes().drop(n = SELECTOR_BYTES).toByteArray()
            val initializerOffset = arguments.uint(offset = WORD_BYTES)
            val initializerStart = initializerOffset + WORD_BYTES

            // Act
            val actual = FactoryCall(
                singleton = arguments.copyOfRange(WORD_BYTES - ADDRESS_BYTES, WORD_BYTES).toHexString().lowercase(),
                saltNonce = arguments.uint(offset = WORD_BYTES * 2),
                initializer = arguments
                    .copyOfRange(initializerStart, initializerStart + arguments.uint(offset = initializerOffset))
                    .toHexString()
                    .lowercase(),
            )

            // Assert
            val deployment = provideTestModels().first()
            val expected = FactoryCall(
                singleton = DefaultSafeAddressCalculator.SAFE_SINGLETON.removePrefix(prefix = "0x").lowercase(),
                saltNonce = DefaultSafeAddressCalculator.SALT_NONCE,
                initializer = calculator.initializer(owners = deployment.owners, threshold = deployment.threshold)
                    .toHexString()
                    .lowercase(),
            )
            assertThat(actual).isEqualTo(expected)
        }

        private fun ByteArray.uint(offset: Int): Int =
            BigInteger(1, copyOfRange(offset, offset + WORD_BYTES)).intValueExact()

        // tx 0x706767d9…, the call [FACTORY_CALLDATA] is taken from
        private fun provideTestModels() = listOf(
            DeploymentModel(
                threshold = 2,
                safe = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74",
                owners = listOf(
                    "0x83671c8f2b98affbeba363b4fbdac111b0418810",
                    "0x19bea1fdf4e79fbf9282daca0ba301d17e2521bb",
                ),
            ),
            // tx 0x6fbb8b478ed7b9be4df1bd01715829f08a9ccaf52b43187b145cb07bd99fe7d3
            DeploymentModel(
                threshold = 1,
                safe = "0xc753be43d38df0397633b3a5010b428e4b2fa76f",
                owners = listOf(
                    "0x09cadd15d61825698bf04955d069a311225e7e25",
                    "0x5aef8e2d2805e3b9348f460c2d3f508752c4d370",
                ),
            ),
            // tx 0x1a66e5166e7e3bd8298489a066b5a9d60d71637ea7846f30df4bffecac13908f
            DeploymentModel(
                threshold = 2,
                safe = "0x05435b7b43014ab3c34de103aab59c94f477dbf9",
                owners = listOf(
                    "0x4e20d9402b79dcb6cd979690168407bea3b7b545",
                    "0xe69efb748451b04d3fca990da9fdbedff682fb4a",
                ),
            ),
            // tx 0xba2bf2b72cad4b4178ac1f4837e9db2813aebe4d06ab1914966d1ae0f253294b
            DeploymentModel(
                threshold = 1,
                safe = "0xc7b6f422af49404d0a09da8f86d081c827bf376d",
                owners = listOf(
                    "0x19611db95d378a00261d4816ec99403349fc776e",
                    "0x6342e9c3a5f4fa3c6e683c09cee45fc423be5781",
                    "0x957c794b23cbbe0b8b94b5f9d6b3986dde413447",
                ),
            ),
            // tx 0x5df3c8b661abfab5bb0f3b5d1c0726f706b1c8d6d65f05f84f514a10d88cd1e3
            DeploymentModel(
                threshold = 2,
                safe = "0xcd598a6c70ff8ceed913773c02736ee9fdd962e2",
                owners = listOf(
                    "0x1ff344f5a6d637509494673da4852175bbb065e6",
                    "0x93bde3e72bc12f5109ba742261d951b4c1f41154",
                    "0x9ccbb27aaebd30bc93fd7e4f49e72bf290b4cc24",
                ),
            ),
            // tx 0x6c66a2ba523d7b7cd90f725d63832211b9c2fe2a6e6f9752ceb013e66a9de35e
            DeploymentModel(
                threshold = 3,
                safe = "0xb423d6be33b845bf48a4dad577200f787b69885a",
                owners = listOf(
                    "0x076b5717ed8cf3c4b0645fe02771b00e5cdfbe7a",
                    "0x187c130358ae49ac3fcc12bb6b29320ae552e362",
                    "0x25408494793885ed32cbe526f75aace663fd7423",
                ),
            ),
            // tx 0xda0ae82c1cbdf72d73e8737311fdc488cc7e2a61d54372c02b42936e0a5974d5
            DeploymentModel(
                threshold = 3,
                safe = "0x7cc9b24c11bf85ceb35590f1273c4a9dcdfe82cf",
                owners = listOf(
                    "0x1a39f0f6a482fe1d9ea99dd32df1c4477f51d237",
                    "0xac99789707a011fd36d72a4eaf31a0867fdfd506",
                    "0xdf92f8a22576974d5b5f527641bfa4981a2f19f5",
                    "0xfc17b77d9bb2a479a1349128cb86ffc4f972590a",
                ),
            ),
        )
    }

    /**
     * A composition that no Safe can have must be rejected before hashing: every case here would otherwise
     * produce a well-formed address that is not the account's.
     */
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Validation {

        @ParameterizedTest
        @ProvideTestModels
        fun compute(model: ValidationModel) {
            // Act
            val actual = calculator.compute(
                owners = model.owners,
                threshold = model.threshold,
                singleton = DefaultSafeAddressCalculator.SAFE_SINGLETON,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected.left())
        }

        private fun provideTestModels() = listOf(
            ValidationModel(
                owners = emptyList(),
                threshold = 1,
                expected = SafeAddressCalculator.Error.NoOwners,
            ),
            ValidationModel(
                owners = listOf(OWNERS[0].dropLast(n = 1)),
                threshold = 1,
                expected = SafeAddressCalculator.Error.MalformedOwnerAddress(address = OWNERS[0].dropLast(n = 1)),
            ),
            ValidationModel(
                owners = listOf(OWNERS[0] + "00"),
                threshold = 1,
                expected = SafeAddressCalculator.Error.MalformedOwnerAddress(address = OWNERS[0] + "00"),
            ),
            ValidationModel(
                owners = listOf(OWNERS[0].removePrefix(prefix = "0x")),
                threshold = 1,
                expected = SafeAddressCalculator.Error.MalformedOwnerAddress(address = OWNERS[0].removePrefix(prefix = "0x")),
            ),
            ValidationModel(
                owners = listOf(NON_HEX_ADDRESS),
                threshold = 1,
                expected = SafeAddressCalculator.Error.MalformedOwnerAddress(address = NON_HEX_ADDRESS),
            ),
            // A Safe whose owners differ only in case is not deployable, and the duplicate is invisible
            // once the composition is lowercased for the initializer
            ValidationModel(
                owners = listOf(OWNERS[0], OWNERS[0].uppercase().replace(oldValue = "0X", newValue = "0x")),
                threshold = 2,
                expected = SafeAddressCalculator.Error.DuplicateOwners(address = OWNERS[0].lowercase()),
            ),
            ValidationModel(
                owners = OWNERS.take(n = 2),
                threshold = 0,
                expected = SafeAddressCalculator.Error.ThresholdOutOfRange(threshold = 0, ownersCount = 2),
            ),
            ValidationModel(
                owners = OWNERS.take(n = 2),
                threshold = 3,
                expected = SafeAddressCalculator.Error.ThresholdOutOfRange(threshold = 3, ownersCount = 2),
            ),
            // Encoded by `word` as a small positive number rather than two's complement, so it would pass silently
            ValidationModel(
                owners = OWNERS.take(n = 2),
                threshold = -1,
                expected = SafeAddressCalculator.Error.ThresholdOutOfRange(threshold = -1, ownersCount = 2),
            ),
        )
    }

    internal data class ValidationModel(
        val owners: List<String>,
        val threshold: Int,
        val expected: SafeAddressCalculator.Error,
    )

    internal data class DeploymentModel(
        val threshold: Int,
        val safe: String,
        val owners: List<String>,
    )

    internal data class FactoryCall(
        val singleton: String,
        val saltNonce: Int,
        val initializer: String,
    )

    internal data class VectorModel(
        val members: Int,
        val threshold: Int,
        val singleton: String,
        val expected: String,
    )

    private companion object {
        /** SafeL2 v1.5.0: kept in the vectors to show the singleton is part of the address the checks refuse */
        const val SAFE_L2_SINGLETON = "0xEdd160fEBBD92E350D4D398fb636302fccd67C7e"


        const val KECCAK_BITS = 256
        const val NON_HEX_ADDRESS = "0xZZ36482d7d056d6f843f5C6088Ff0123b796bCC1"

        val OWNERS = listOf(
            "0xa9936482d7d056d6f843f5C6088Ff0123b796bCC", // m/44'/60'/888888'/0/3
            "0xB8C09e7abE7e0F70f4F4cAf48eED46cc8BfdA120", // .../30
            "0xD048326c01787c475Af00C51eb0221d2557bfEc2", // .../24
            "0xb79e9A68F9cB4549E026c4c8fa7F1b1A548ae1Aa", // .../7
            "0xF29F3B603773b3d5cC91cD77dEDA1E656381C7C1", // .../47
        )

        const val OUTSIDER = "0x83671c8f2b98affbeba363b4fbdac111b0418810"
        const val SELECTOR_BYTES = 4

        /** `createProxyWithNonce(singleton, initializer, saltNonce)` as the relayer sent it to the factory */
        const val FACTORY_CALLDATA =
            "1688f0b9000000000000000000000000ff51a5898e281db6dfc7855790607438df2ca44b0000000000000000000000000000" +
                "0000000000000000000000000000000000600000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000000184b63e800d0000000000000000000000000000" +
                "0000000000000000000000000000000001000000000000000000000000000000000000000000000000000000000000000002" +
                "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
                "00000000000000000000000001600000000000000000000000003efcbb83a4a7afcb4f68d501e2c2203a38be77f400000000" +
                "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
                "00000000000000000000000000000000000000000000000200000000000000000000000019bea1fdf4e79fbf9282daca0ba3" +
                "01d17e2521bb00000000000000000000000083671c8f2b98affbeba363b4fbdac111b0418810000000000000000000000000" +
                "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"

        const val EXPECTED_INITIALIZER_2_OF_2 =
            "b63e800d00000000000000000000000000000000000000000000000000000000000001000000000000000000000000000000" +
                "0000000000000000000000000000000000020000000000000000000000000000000000000000000000000000000000000000" +
                "00000000000000000000000000000000000000000000000000000000000001600000000000000000000000003efcbb83a4a7" +
                "afcb4f68d501e2c2203a38be77f4000000000000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000000000000000000000000000020000000000000000" +
                "00000000a9936482d7d056d6f843f5c6088ff0123b796bcc000000000000000000000000b8c09e7abe7e0f70f4f4caf48eed" +
                "46cc8bfda1200000000000000000000000000000000000000000000000000000000000000000"
    }
}