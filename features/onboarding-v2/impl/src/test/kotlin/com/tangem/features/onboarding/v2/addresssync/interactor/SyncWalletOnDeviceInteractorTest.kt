package com.tangem.features.onboarding.v2.addresssync.interactor

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.model.WalletKeysAndTangemPayData
import com.tangem.domain.tangempay.usecase.IsTangemPaySyncRequiredUseCase
import com.tangem.domain.tangempay.usecase.StoreTangemPayInitialDataUseCase
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor.WalletSyncOutcome
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.time.Duration.Companion.seconds

internal class SyncWalletOnDeviceInteractorTest {

    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase = mockk()
    private val isTangemPaySyncRequiredUseCase: IsTangemPaySyncRequiredUseCase = mockk()
    private val storeTangemPayInitialDataUseCase: StoreTangemPayInitialDataUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val tangemSdkManager: TangemSdkManager = mockk()

    private val coldWallet: UserWallet.Cold = mockk { every { walletId } returns WALLET_ID }
    private val tangemPayInitialData: TangemPayInitialData = mockk()

    private lateinit var interactor: SyncWalletOnDeviceInteractor

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            deriveCurrencyAndOwnerKeysUseCase,
            isTangemPaySyncRequiredUseCase,
            storeTangemPayInitialDataUseCase,
            getUserWalletUseCase,
            tangemSdkManager,
        )
        every { getUserWalletUseCase(WALLET_ID) } returns Either.Right(coldWallet)
        coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns Either.Right(true)
        coEvery { deriveCurrencyAndOwnerKeysUseCase.getMissingDerivations(WALLET_ID, CURRENCIES) } returns
            Either.Right(DERIVATIONS)
        coEvery { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) } returns
            Either.Right(DerivationOutcome.DERIVED)
        coEvery { storeTangemPayInitialDataUseCase(WALLET_ID, tangemPayInitialData) } returns Either.Right(Unit)
        interactor = SyncWalletOnDeviceInteractor(
            deriveCurrencyAndOwnerKeysUseCase = deriveCurrencyAndOwnerKeysUseCase,
            isTangemPaySyncRequiredUseCase = isTangemPaySyncRequiredUseCase,
            storeTangemPayInitialDataUseCase = storeTangemPayInitialDataUseCase,
            getUserWalletUseCase = getUserWalletUseCase,
            tangemSdkManager = tangemSdkManager,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CountMissingKeysByAccount {

        private val firstAccountCurrencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
        private val secondAccountCurrencies = listOf<CryptoCurrency>(mockk(), mockk())
        private val accountList: AccountList = mockk {
            every { accounts } returns listOf(
                mockk<Account.Personal> { every { cryptoCurrencies } returns firstAccountCurrencies },
                mockk<Account.Payment>(),
                mockk<Account.Personal> { every { cryptoCurrencies } returns secondAccountCurrencies },
            )
        }

        @Test
        fun `GIVEN personal and payment accounts WHEN countMissingKeysByAccount THEN counts personal accounts only`() =
            runTest {
                // Arrange
                coEvery {
                    deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(WALLET_ID, firstAccountCurrencies)
                } returns Either.Right(firstAccountCurrencies.take(2))
                coEvery {
                    deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(WALLET_ID, secondAccountCurrencies)
                } returns Either.Right(emptyList())

                // Act
                val actual = interactor.countMissingKeysByAccount(WALLET_ID, accountList)

                // Assert
                assertThat(actual).containsExactly(2, 0).inOrder()
            }

        @Test
        fun `GIVEN the lookup fails WHEN countMissingKeysByAccount THEN the account counts zero`() = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(WALLET_ID, any()) } returns
                Either.Left(IllegalStateException())

            // Act
            val actual = interactor.countMissingKeysByAccount(WALLET_ID, accountList)

            // Assert
            assertThat(actual).containsExactly(0, 0)
        }

        @Test
        fun `GIVEN no account list WHEN countMissingKeysByAccount THEN returns empty`() = runTest {
            // Act
            val actual = interactor.countMissingKeysByAccount(WALLET_ID, accountList = null)

            // Assert
            assertThat(actual).isEmpty()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HasSomethingToSync {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN missing keys and Tangem Pay state WHEN hasSomethingToSync THEN true when either needs a sync`(
            model: HasSomethingToSyncModel,
        ) = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                model.hasMissingKeys
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns model.isTangemPaySyncRequired

            // Act
            val actual = interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN Tangem Pay check is slow WHEN hasSomethingToSync THEN Tangem Pay is not counted`() = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                Either.Right(false)
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } coAnswers {
                delay(60.seconds)
                Either.Right(true)
            }

            // Act
            val actual = interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isFalse()
        }

        @Test
        fun `GIVEN missing keys WHEN hasSomethingToSync THEN Tangem Pay is not checked`() = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                Either.Right(true)

            // Act
            val actual = interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { isTangemPaySyncRequiredUseCase(any()) }
        }

        @Test
        fun `GIVEN a mobile wallet WHEN hasSomethingToSync THEN Tangem Pay is not checked`() = runTest {
            // Arrange
            every { getUserWalletUseCase(WALLET_ID) } returns Either.Right(mockk<UserWallet.Hot>())
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                Either.Right(false)

            // Act
            val actual = interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isFalse()
            coVerify(exactly = 0) { isTangemPaySyncRequiredUseCase(any()) }
        }

        private fun provideTestModels() = listOf(
            HasSomethingToSyncModel(Either.Right(true), Either.Right(false), expected = true),
            HasSomethingToSyncModel(Either.Left(IllegalStateException()), Either.Right(false), expected = true),
            HasSomethingToSyncModel(Either.Right(false), Either.Right(true), expected = true),
            HasSomethingToSyncModel(Either.Right(false), Either.Right(false), expected = false),
            HasSomethingToSyncModel(Either.Right(false), Either.Left(TangemPayApiError.Unspecified), expected = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncWithoutTangemPay {

        @ParameterizedTest
        @EnumSource(ColdWalletRegistrationOutcomeType::class)
        fun `GIVEN Tangem Pay needs no sync WHEN invoke THEN keys are derived on the card with the registration outcome`(
            type: ColdWalletRegistrationOutcomeType,
        ) = runTest {
            // Arrange
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns Either.Right(false)
            coEvery { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, false) } returns
                Either.Right(WalletKeysAndTangemPayData(DERIVED_KEYS, tangemPay = null, registration = type.outcome))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, type.outcome))
            coVerify(exactly = 1) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) }
            coVerify(exactly = 0) { storeTangemPayInitialDataUseCase(any(), any()) }
            coVerify(exactly = 0) { deriveCurrencyAndOwnerKeysUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN nothing to derive AND Tangem Pay needs no sync WHEN invoke THEN the card is not tapped`() = runTest {
            // Arrange
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns Either.Right(false)
            coEvery { deriveCurrencyAndOwnerKeysUseCase.getMissingDerivations(WALLET_ID, CURRENCIES) } returns
                Either.Right(mapOf(SEED_KEY to emptyList()))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(WalletSyncOutcome(DerivationOutcome.NOTHING_MISSING, null)))
            coVerify(exactly = 0) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(any(), any(), any()) }
        }

        @Test
        fun `GIVEN a mobile wallet WHEN invoke THEN Tangem Pay is not checked`() = runTest {
            // Arrange
            every { getUserWalletUseCase(WALLET_ID) } returns Either.Right(mockk<UserWallet.Hot>())
            coEvery { deriveCurrencyAndOwnerKeysUseCase(WALLET_ID, CURRENCIES) } returns
                Either.Right(DerivationOutcome.DERIVED)

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(WalletSyncOutcome(DerivationOutcome.DERIVED, registration = null)))
            coVerify(exactly = 0) { isTangemPaySyncRequiredUseCase(any()) }
            coVerify(exactly = 0) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(any(), any(), any()) }
        }

        @Test
        fun `GIVEN Tangem Pay checked on screen start WHEN invoke THEN it is not checked again`() = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                Either.Right(false)
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns Either.Right(false)
            coEvery { deriveCurrencyAndOwnerKeysUseCase.getMissingDerivations(WALLET_ID, CURRENCIES) } returns
                Either.Right(emptyMap())
            interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Act
            interactor(WALLET_ID, CURRENCIES)

            // Assert
            coVerify(exactly = 1) { isTangemPaySyncRequiredUseCase(WALLET_ID) }
        }

        @Test
        fun `GIVEN Tangem Pay check failed on screen start WHEN invoke THEN it is checked again`() = runTest {
            // Arrange
            coEvery { deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(WALLET_ID, CURRENCIES) } returns
                Either.Right(false)
            coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returnsMany listOf(
                Either.Left(TangemPayApiError.Unspecified),
                Either.Right(true),
            )
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))
            interactor.hasSomethingToSync(WALLET_ID, CURRENCIES)

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = true))
            coVerify(exactly = 2) { isTangemPaySyncRequiredUseCase(WALLET_ID) }
            coVerify(exactly = 1) { storeTangemPayInitialDataUseCase(WALLET_ID, tangemPayInitialData) }
        }
    }

    @Nested
    inner class SyncWithTangemPay {

        @Test
        fun `GIVEN keys and Tangem Pay produced WHEN invoke THEN both are stored in one tap`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = true))
            coVerify(exactly = 1) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, true) }
            coVerify(exactly = 1) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) }
            coVerify(exactly = 1) { storeTangemPayInitialDataUseCase(WALLET_ID, tangemPayInitialData) }
            coVerify(exactly = 0) { deriveCurrencyAndOwnerKeysUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN Tangem Pay fails in the tap WHEN invoke THEN keys are stored AND sync succeeds`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Left(IllegalStateException("backend")), REGISTERED))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = false))
            coVerify(exactly = 1) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) }
            coVerify(exactly = 0) { storeTangemPayInitialDataUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN only Tangem Pay needs a sync AND it is stored WHEN invoke THEN outcome is DERIVED`() = runTest {
            // Arrange
            stubTapWithoutKeys(tangemPay = Either.Right(tangemPayInitialData))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = true))
            coVerify(exactly = 0) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(any(), any()) }
        }

        @Test
        fun `GIVEN only Tangem Pay needs a sync AND it failed WHEN invoke THEN outcome is NOTHING_MISSING`() =
            runTest {
                // Arrange
                stubTapWithoutKeys(tangemPay = Either.Left(IllegalStateException("backend")))

                // Act
                val actual = interactor(WALLET_ID, CURRENCIES)

                // Assert
                assertThat(actual).isEqualTo(tapped(DerivationOutcome.NOTHING_MISSING, REGISTERED, isTangemPaySynced = false))
                coVerify(exactly = 0) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(any(), any()) }
            }

        private fun stubTapWithoutKeys(tangemPay: Either<Throwable, TangemPayInitialData>) {
            coEvery { deriveCurrencyAndOwnerKeysUseCase.getMissingDerivations(WALLET_ID, CURRENCIES) } returns
                Either.Right(emptyMap())
            coEvery { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, emptyMap(), true) } returns
                Either.Right(WalletKeysAndTangemPayData(emptyMap(), tangemPay, REGISTERED))
        }

        @Test
        fun `GIVEN the card derived nothing AND Tangem Pay stored WHEN invoke THEN outcome is DERIVED`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))
            coEvery { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) } returns
                Either.Right(DerivationOutcome.NOTHING_DERIVED)

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = true))
        }

        @Test
        fun `GIVEN the card derived nothing AND Tangem Pay failed WHEN invoke THEN outcome is NOTHING_DERIVED`() =
            runTest {
                // Arrange
                stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Left(IllegalStateException("backend")), REGISTERED))
                coEvery { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) } returns
                    Either.Right(DerivationOutcome.NOTHING_DERIVED)

                // Act
                val actual = interactor(WALLET_ID, CURRENCIES)

                // Assert
                assertThat(actual).isEqualTo(tapped(DerivationOutcome.NOTHING_DERIVED, REGISTERED, isTangemPaySynced = false))
            }

        @Test
        fun `GIVEN Tangem Pay stored WHEN invoke again THEN Tangem Pay is not produced again`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))
            coEvery { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, false) } returns
                Either.Right(WalletKeysAndTangemPayData(DERIVED_KEYS, tangemPay = null, registration = REGISTERED))
            interactor(WALLET_ID, CURRENCIES)

            // Act
            interactor(WALLET_ID, CURRENCIES)

            // Assert
            coVerify(exactly = 1) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, true) }
            coVerify(exactly = 1) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, false) }
        }

        @Test
        fun `GIVEN Tangem Pay failed WHEN invoke again THEN Tangem Pay is tried again`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Left(IllegalStateException("backend")), REGISTERED))
            interactor(WALLET_ID, CURRENCIES)

            // Act
            interactor(WALLET_ID, CURRENCIES)

            // Assert
            coVerify(exactly = 2) { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, true) }
            coVerify(exactly = 1) { isTangemPaySyncRequiredUseCase(WALLET_ID) }
        }

        @Test
        fun `GIVEN storing keys fails WHEN invoke THEN error returned AND Tangem Pay still stored`() = runTest {
            // Arrange
            val error = IllegalStateException("storage")
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))
            coEvery { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(WALLET_ID, DERIVED_KEYS) } returns
                Either.Left(error)

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(error))
            coVerify(exactly = 1) { storeTangemPayInitialDataUseCase(WALLET_ID, tangemPayInitialData) }
        }

        @Test
        fun `GIVEN storing Tangem Pay fails WHEN invoke THEN sync still succeeds`() = runTest {
            // Arrange
            stubTap(WalletKeysAndTangemPayData(DERIVED_KEYS, Either.Right(tangemPayInitialData), REGISTERED))
            coEvery { storeTangemPayInitialDataUseCase(WALLET_ID, tangemPayInitialData) } returns
                Either.Left(IllegalStateException("storage"))

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(tapped(DerivationOutcome.DERIVED, REGISTERED, isTangemPaySynced = false))
        }

        @Test
        fun `GIVEN the tap fails WHEN invoke THEN error returned AND nothing stored`() = runTest {
            // Arrange
            val error = IllegalStateException("tag lost")
            coEvery { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, true) } returns
                Either.Left(error)

            // Act
            val actual = interactor(WALLET_ID, CURRENCIES)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(error))
            coVerify(exactly = 0) { deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(any(), any()) }
            coVerify(exactly = 0) { storeTangemPayInitialDataUseCase(any(), any()) }
        }
    }

    private fun stubTap(data: WalletKeysAndTangemPayData) {
        coEvery { tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(coldWallet, DERIVATIONS, true) } returns
            Either.Right(data)
    }

    enum class ColdWalletRegistrationOutcomeType(val outcome: ColdWalletRegistrationOutcome) {
        Registered(ColdWalletRegistrationOutcome.Registered),
        Skipped(ColdWalletRegistrationOutcome.Skipped),
        Failed(ColdWalletRegistrationOutcome.Failed(reason = "Test")),
    }

    internal data class HasSomethingToSyncModel(
        val hasMissingKeys: Either<Throwable, Boolean>,
        val isTangemPaySyncRequired: Either<TangemPayApiError, Boolean>,
        val expected: Boolean,
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val CURRENCIES = listOf<CryptoCurrency>(mockk())
        val SEED_KEY = ByteArrayKey(byteArrayOf(1, 2, 3))
        val DERIVATIONS = mapOf(SEED_KEY to listOf(DerivationPath("m/44'/0'/0'/0/0")))
        val DERIVED_KEYS = mapOf(SEED_KEY to ExtendedPublicKeysMap(emptyMap()))
        val REGISTERED = ColdWalletRegistrationOutcome.Registered
    }
}

private fun tapped(
    derivation: DerivationOutcome,
    registration: ColdWalletRegistrationOutcome?,
    isTangemPaySynced: Boolean? = null,
): Either<Throwable, WalletSyncOutcome> = Either.Right(
    WalletSyncOutcome(derivation, registration, isCardTapped = true, isTangemPaySynced = isTangemPaySynced),
)