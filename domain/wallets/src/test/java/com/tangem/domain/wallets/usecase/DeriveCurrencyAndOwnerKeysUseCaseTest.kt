package com.tangem.domain.wallets.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.common.extensions.hexToBytes
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerKeysRepository
import com.tangem.domain.jointaccount.repository.JointOwnerKeysRepository
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.domain.wallets.derivations.HotMapDerivationsRepository
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DeriveCurrencyAndOwnerKeysUseCaseTest {

    private val derivationsRepository: DerivationsRepository = mockk()
    private val hotDerivationsRepository: HotMapDerivationsRepository = mockk()
    private val jointOwnerKeysRepository: JointOwnerKeysRepository = mockk()
    private val collectiblesOwnerKeysRepository: CollectiblesOwnerKeysRepository = mockk()

    private val useCase = DeriveCurrencyAndOwnerKeysUseCase(
        derivationsRepository = derivationsRepository,
        hotDerivationsRepository = hotDerivationsRepository,
        jointOwnerKeysRepository = jointOwnerKeysRepository,
        collectiblesOwnerKeysRepository = collectiblesOwnerKeysRepository,
    )

    private val userWalletId = UserWalletId("011")
    private val currencies = listOf<CryptoCurrency>(mockk())
    private val currencySeedKey = ByteArrayKey("01AA".hexToBytes())
    private val jointSeedKey = ByteArrayKey("02BB".hexToBytes())
    private val currencyPath = DerivationPath(rawPath = "m/44'/60'/0'/0/0")
    private val jointPath = DerivationPath(rawPath = "m/44'/60'/888888'/0/2")
    private val solanaSeedKey = ByteArrayKey("03CC".hexToBytes())
    private val collectiblesPath = DerivationPath(rawPath = "m/44'/501'/999799'/0'/0'")
    private val derivedKey: ExtendedPublicKey = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(
            derivationsRepository,
            hotDerivationsRepository,
            jointOwnerKeysRepository,
            collectiblesOwnerKeysRepository,
        )
        coEvery { collectiblesOwnerKeysRepository.findMissingOwnerKeyDerivation(userWalletId) } returns emptyMap()
        coEvery { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) } returns
            mapOf(currencySeedKey to ExtendedPublicKeysMap(mapOf(currencyPath to derivedKey)))
    }

    @Test
    fun `GIVEN only currency derivations missing WHEN invoke THEN derived alone`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
        coVerify(exactly = 1) {
            derivationsRepository.derivePublicKeys(userWalletId, mapOf(currencySeedKey to listOf(currencyPath)))
        }
    }

    @Test
    fun `GIVEN collectibles owner key missing with a currency WHEN invoke THEN both derived in one call`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()
        coEvery { collectiblesOwnerKeysRepository.findMissingOwnerKeyDerivation(userWalletId) } returns
            mapOf(solanaSeedKey to listOf(collectiblesPath))

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
        coVerify(exactly = 1) {
            derivationsRepository.derivePublicKeys(
                userWalletId,
                mapOf(currencySeedKey to listOf(currencyPath), solanaSeedKey to listOf(collectiblesPath)),
            )
        }
    }

    @Test
    fun `GIVEN only joint owner keys missing WHEN invoke THEN derived alone`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns emptyMap()
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
            mapOf(jointSeedKey to listOf(jointPath))

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
        coVerify(exactly = 1) {
            derivationsRepository.derivePublicKeys(userWalletId, mapOf(jointSeedKey to listOf(jointPath)))
        }
    }

    @Test
    fun `GIVEN currency and joint derivations missing under different seed keys WHEN invoke THEN merged in one call`() =
        runTest {
            // Arrange
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
                mapOf(jointSeedKey to listOf(jointPath))

            // Act
            val actual = useCase(userWalletId, currencies)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
            coVerify(exactly = 1) {
                derivationsRepository.derivePublicKeys(
                    userWalletId,
                    mapOf(currencySeedKey to listOf(currencyPath), jointSeedKey to listOf(jointPath)),
                )
            }
        }

    @Test
    fun `GIVEN currency and joint derivations share a seed key WHEN invoke THEN their paths are combined`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
            mapOf(currencySeedKey to listOf(jointPath))

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
        coVerify(exactly = 1) {
            derivationsRepository.derivePublicKeys(
                userWalletId,
                mapOf(currencySeedKey to listOf(currencyPath, jointPath)),
            )
        }
    }

    @Test
    fun `GIVEN nothing missing WHEN invoke THEN nothing is derived`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns emptyMap()
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.NOTHING_MISSING)
        coVerify(exactly = 0) { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN card derives nothing WHEN invoke THEN outcome is NOTHING_DERIVED`(derivedKeys: DerivedKeysModel) =
        runTest {
            // Arrange
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()
            coEvery { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) } returns
                derivedKeys.keys

            // Act
            val actual = useCase(userWalletId, currencies)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.NOTHING_DERIVED)
        }

    @Test
    fun `GIVEN card derives a part of the requested keys WHEN invoke THEN outcome is DERIVED`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
            mapOf(jointSeedKey to listOf(jointPath))
        coEvery { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) } returns mapOf(
            currencySeedKey to ExtendedPublicKeysMap(mapOf(currencyPath to derivedKey)),
            jointSeedKey to ExtendedPublicKeysMap(emptyMap()),
        )

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
    }

    @Test
    fun `GIVEN the wallet could not derive at all WHEN invoke THEN outcome is not NOTHING_DERIVED`() = runTest {
        // Arrange — a locked mobile wallet answers with no entries instead of empty key maps
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()
        coEvery { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) } returns emptyMap()

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
    }

    @Test
    fun `GIVEN the only missing wallet has no paths WHEN invoke THEN nothing is derived`() = runTest {
        // Arrange
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to emptyList())
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.NOTHING_MISSING)
        coVerify(exactly = 0) { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) }
    }

    private fun provideTestModels() = listOf(
        DerivedKeysModel(
            case = "an empty key map for the only requested wallet",
            keys = mapOf(currencySeedKey to ExtendedPublicKeysMap(emptyMap())),
        ),
        DerivedKeysModel(
            case = "an empty key map for every requested wallet",
            keys = mapOf(
                currencySeedKey to ExtendedPublicKeysMap(emptyMap()),
                jointSeedKey to ExtendedPublicKeysMap(emptyMap()),
            ),
        ),
    )

    internal data class DerivedKeysModel(
        val case: String,
        val keys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
    ) {
        override fun toString(): String = case
    }

    @Test
    fun `GIVEN derivation throws WHEN invoke THEN Left is returned`() = runTest {
        // Arrange
        val error = IllegalStateException("Card session failed")
        coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
            mapOf(currencySeedKey to listOf(currencyPath))
        coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()
        coEvery { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) } throws error

        // Act
        val actual = useCase(userWalletId, currencies)

        // Assert
        assertThat(actual.leftOrNull()).isEqualTo(error)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class InvokeWithHotUnlock {

        private val hotWalletId = HotWalletId(value = "hot", authType = HotWalletId.AuthType.Password)
        private val unlockHotWallet = UnlockHotWallet(walletId = hotWalletId, auth = HotAuth.Contextual)
        private val hotWallet = UserWallet.Hot(
            name = "Wallet",
            walletId = userWalletId,
            hotWalletId = hotWalletId,
            wallets = emptyList(),
            isBackedUp = true,
        )
        private val derivedKeys = mapOf(currencySeedKey to ExtendedPublicKeysMap(mapOf(currencyPath to derivedKey)))

        @Test
        fun `GIVEN missing keys WHEN invoke with unlock THEN derived with that unlock AND stored`() = runTest {
            // Arrange
            val derivations = mapOf(currencySeedKey to listOf(currencyPath), jointSeedKey to listOf(jointPath))
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
                mapOf(jointSeedKey to listOf(jointPath))
            coEvery {
                hotDerivationsRepository.derivePublicKeysWithUnlock(hotWallet, derivations, unlockHotWallet)
            } returns derivedKeys
            coEvery { derivationsRepository.storeDerivedKeys(userWalletId, derivedKeys) } returns Unit

            // Act
            val actual = useCase(hotWallet, currencies, unlockHotWallet)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.DERIVED)
            coVerify(exactly = 1) { derivationsRepository.storeDerivedKeys(userWalletId, derivedKeys) }
            coVerify(exactly = 0) { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) }
        }

        @Test
        fun `GIVEN nothing missing WHEN invoke with unlock THEN nothing derived`() = runTest {
            // Arrange
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns emptyMap()
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()

            // Act
            val actual = useCase(hotWallet, currencies, unlockHotWallet)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(DerivationOutcome.NOTHING_MISSING)
            coVerify(exactly = 0) { hotDerivationsRepository.derivePublicKeysWithUnlock(any(), any(), any()) }
        }

        @Test
        fun `GIVEN unlock no longer valid WHEN invoke with unlock THEN Left AND nothing stored`() = runTest {
            // Arrange
            val error = IllegalStateException("no context")
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns emptyMap()
            coEvery { hotDerivationsRepository.derivePublicKeysWithUnlock(any(), any(), any()) } throws error

            // Act
            val actual = useCase(hotWallet, currencies, unlockHotWallet)

            // Assert
            assertThat(actual.leftOrNull()).isEqualTo(error)
            coVerify(exactly = 0) { derivationsRepository.storeDerivedKeys(any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HasMissingKeys {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN missing derivations WHEN hasMissingKeys THEN answers without deriving`(model: HasMissingKeysModel) =
            runTest {
                // Arrange
                coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                    model.currencyDerivations
                coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
                    model.jointDerivations
                coEvery { collectiblesOwnerKeysRepository.findMissingOwnerKeyDerivation(userWalletId) } returns
                    model.collectiblesDerivations

                // Act
                val actual = useCase.hasMissingKeys(userWalletId, currencies)

                // Assert
                assertThat(actual.getOrNull()).isEqualTo(model.expected)
                coVerify(exactly = 0) {
                    derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any())
                }
            }

        @Test
        fun `GIVEN lookup throws WHEN hasMissingKeys THEN returns the error`() = runTest {
            // Arrange
            val error = IllegalStateException("lookup failed")
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } throws error

            // Act
            val actual = useCase.hasMissingKeys(userWalletId, currencies)

            // Assert
            assertThat(actual.leftOrNull()).isEqualTo(error)
        }

        private fun provideTestModels() = listOf(
            HasMissingKeysModel(currencyDerivations = mapOf(currencySeedKey to listOf(currencyPath)), expected = true),
            HasMissingKeysModel(jointDerivations = mapOf(jointSeedKey to listOf(jointPath)), expected = true),
            HasMissingKeysModel(
                collectiblesDerivations = mapOf(solanaSeedKey to listOf(collectiblesPath)),
                expected = true,
            ),
            HasMissingKeysModel(currencyDerivations = mapOf(currencySeedKey to emptyList()), expected = false),
            HasMissingKeysModel(expected = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FindCurrenciesWithMissingKeys {

        @Test
        fun `GIVEN some currencies miss keys WHEN findCurrenciesWithMissingKeys THEN only they are returned`() = runTest {
            // Arrange
            val missing = mockk<CryptoCurrency>()
            val derived = mockk<CryptoCurrency>()
            val empty = mockk<CryptoCurrency>()
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, listOf(missing)) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, listOf(derived)) } returns emptyMap()
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, listOf(empty)) } returns
                mapOf(currencySeedKey to emptyList())

            // Act
            val actual = useCase.findCurrenciesWithMissingKeys(userWalletId, listOf(missing, derived, empty))

            // Assert
            assertThat(actual.getOrNull()).containsExactly(missing)
            coVerify(exactly = 0) { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(any()) }
            coVerify(exactly = 0) { collectiblesOwnerKeysRepository.findMissingOwnerKeyDerivation(any()) }
        }

        @Test
        fun `GIVEN lookup throws WHEN findCurrenciesWithMissingKeys THEN returns the error`() = runTest {
            // Arrange
            val error = IllegalStateException("lookup failed")
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, any()) } throws error

            // Act
            val actual = useCase.findCurrenciesWithMissingKeys(userWalletId, currencies)

            // Assert
            assertThat(actual.leftOrNull()).isEqualTo(error)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetMissingDerivations {

        @Test
        fun `GIVEN currency and joint paths missing WHEN getMissingDerivations THEN merged paths returned`() = runTest {
            // Arrange
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } returns
                mapOf(currencySeedKey to listOf(currencyPath))
            coEvery { jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId) } returns
                mapOf(jointSeedKey to listOf(jointPath))

            // Act
            val actual = useCase.getMissingDerivations(userWalletId, currencies)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(
                mapOf(currencySeedKey to listOf(currencyPath), jointSeedKey to listOf(jointPath)),
            )
            coVerify(exactly = 0) { derivationsRepository.derivePublicKeys(userWalletId = any(), derivations = any()) }
        }

        @Test
        fun `GIVEN lookup throws WHEN getMissingDerivations THEN returns the error`() = runTest {
            // Arrange
            val error = IllegalStateException("lookup failed")
            coEvery { derivationsRepository.findMissingDerivations(userWalletId, currencies) } throws error

            // Act
            val actual = useCase.getMissingDerivations(userWalletId, currencies)

            // Assert
            assertThat(actual.leftOrNull()).isEqualTo(error)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StoreDerivedKeys {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN keys from a tap WHEN storeDerivedKeys THEN stored AND outcome reported`(model: StoreModel) =
            runTest {
                // Arrange
                coEvery { derivationsRepository.storeDerivedKeys(userWalletId, model.derivedKeys) } returns Unit

                // Act
                val actual = useCase.storeDerivedKeys(userWalletId, model.derivedKeys)

                // Assert
                assertThat(actual.getOrNull()).isEqualTo(model.expected)
                coVerify(exactly = 1) { derivationsRepository.storeDerivedKeys(userWalletId, model.derivedKeys) }
            }

        @Test
        fun `GIVEN storing throws WHEN storeDerivedKeys THEN returns the error`() = runTest {
            // Arrange
            val error = IllegalStateException("save failed")
            val keys = mapOf(currencySeedKey to ExtendedPublicKeysMap(mapOf(currencyPath to derivedKey)))
            coEvery { derivationsRepository.storeDerivedKeys(userWalletId, keys) } throws error

            // Act
            val actual = useCase.storeDerivedKeys(userWalletId, keys)

            // Assert
            assertThat(actual.leftOrNull()).isEqualTo(error)
        }

        private fun provideTestModels() = listOf(
            StoreModel(
                derivedKeys = mapOf(currencySeedKey to ExtendedPublicKeysMap(mapOf(currencyPath to derivedKey))),
                expected = DerivationOutcome.DERIVED,
            ),
            StoreModel(
                derivedKeys = mapOf(currencySeedKey to ExtendedPublicKeysMap(emptyMap())),
                expected = DerivationOutcome.NOTHING_DERIVED,
            ),
        )
    }

    internal data class StoreModel(
        val derivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
        val expected: DerivationOutcome,
    )

    internal data class HasMissingKeysModel(
        val currencyDerivations: Map<ByteArrayKey, List<DerivationPath>> = emptyMap(),
        val jointDerivations: Map<ByteArrayKey, List<DerivationPath>> = emptyMap(),
        val collectiblesDerivations: Map<ByteArrayKey, List<DerivationPath>> = emptyMap(),
        val expected: Boolean,
    )
}