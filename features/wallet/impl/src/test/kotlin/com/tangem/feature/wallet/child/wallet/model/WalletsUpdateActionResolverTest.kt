package com.tangem.feature.wallet.child.wallet.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.card.common.util.getCardsCount
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.feature.wallet.child.wallet.model.WalletsUpdateActionResolver.Action
import com.tangem.feature.wallet.presentation.wallet.state.model.NOT_INITIALIZED_WALLET_INDEX
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletAdditionalInfo
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletCardState
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletNotification
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletScreenState
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletState
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletType
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class WalletsUpdateActionResolverTest {

    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase = mockk()

    private val resolver = WalletsUpdateActionResolver(
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        isWalletBackedUpUseCase = isWalletBackedUpUseCase,
    )

    private val hotWallet = createHotWallet()
    private val coldWallet = createColdWallet()
    private val secondHotWallet = createHotWallet(id = UserWalletId(stringValue = "0033"), name = "Mobile Wallet 2")

    @BeforeEach
    fun resetMocks() {
        clearMocks(getSelectedWalletSyncUseCase, isWalletBackedUpUseCase)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EmptyWallets {

        @Test
        fun `GIVEN initialized screen WHEN all wallets removed THEN EmptyWallets`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet))

            // Act
            val action = resolver.resolve(wallets = emptyList(), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.EmptyWallets)
            verify(exactly = 0) { getSelectedWalletSyncUseCase() }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class InitializeWallets {

        @Test
        fun `GIVEN not initialized screen WHEN resolve THEN InitializeWallets with selected index`() = runTest {
            // Arrange
            val state = screenState(selectedWalletIndex = NOT_INITIALIZED_WALLET_INDEX)
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.InitializeWallets(
                    selectedWalletIndex = 1,
                    selectedWallet = coldWallet,
                    wallets = listOf(hotWallet, coldWallet),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class UnlockWallet {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN locked wallet WHEN wallet unlocked THEN UnlockWallet`(lockedState: WalletState) = runTest {
            // Arrange
            val state = screenState(lockedState)
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.UnlockWallet(selectedWallet = coldWallet, unlockedWallets = listOf(coldWallet)),
            )
        }

        @Test
        fun `GIVEN locked and unlocked wallets WHEN unlocked THEN only just unlocked wallet included`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), lockedState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.UnlockWallet(selectedWallet = hotWallet, unlockedWallets = listOf(coldWallet)),
            )
        }

        @Test
        fun `GIVEN locked wallet WHEN unlocked and wallet added THEN UnlockWallet`() = runTest {
            // Arrange
            val state = screenState(lockedState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(coldWallet, hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.UnlockWallet(selectedWallet = coldWallet, unlockedWallets = listOf(coldWallet)),
            )
        }

        @Test
        fun `GIVEN locked wallet WHEN wallet still locked THEN Unknown`() = runTest {
            // Arrange
            val lockedColdWallet = createColdWallet(isLocked = true)
            val state = screenState(lockedState(lockedColdWallet))
            every { getSelectedWalletSyncUseCase() } returns lockedColdWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(lockedColdWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.Unknown)
        }

        private fun provideTestModels() = listOf(
            lockedState(coldWallet),
            lockedState(coldWallet, isSingleCurrency = true),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeleteWallet {

        @Test
        fun `GIVEN selected wallet WHEN it is deleted THEN DeleteWallet selects remaining wallet`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), contentState(coldWallet), selectedWalletIndex = 1)
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.DeleteWallet(
                    selectedWallet = hotWallet,
                    selectedWalletIndex = 0,
                    deletedWalletId = coldWallet.walletId,
                    deletedWalletIndex = 1,
                ),
            )
        }

        @Test
        fun `GIVEN selected wallet WHEN another wallet deleted THEN DeleteWallet keeps selected wallet`() = runTest {
            // Arrange
            val state = screenState(
                contentState(hotWallet),
                contentState(coldWallet),
                contentState(secondHotWallet),
                selectedWalletIndex = 2,
            )
            every { getSelectedWalletSyncUseCase() } returns secondHotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, secondHotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.DeleteWallet(
                    selectedWallet = secondHotWallet,
                    selectedWalletIndex = 1,
                    deletedWalletId = coldWallet.walletId,
                    deletedWalletIndex = 2,
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AddWallet {

        @Test
        fun `GIVEN selected wallet WHEN wallet added THEN AddWallet selects added wallet`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), contentState(coldWallet), selectedWalletIndex = 1)
            val wallets = listOf(hotWallet, coldWallet, secondHotWallet)
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = wallets, currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.AddWallet(prevWalletIndex = 1, selectedWalletIndex = 2, selectedWallet = secondHotWallet),
            )
        }

        @Test
        fun `GIVEN backed up hot wallet with activation banner WHEN cold wallet added THEN AddWallet`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet, isHotBackedUp = true, bannerIsBackupExists = true))
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()
            coEvery { isWalletBackedUpUseCase(hotWallet) } returns true

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.AddWallet(prevWalletIndex = 0, selectedWalletIndex = 1, selectedWallet = coldWallet),
            )
        }

        @Test
        fun `GIVEN not backed up hot wallet WHEN cold wallet added and hot backed up THEN AddWallet`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet, isHotBackedUp = false, bannerIsBackupExists = false))
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()
            coEvery { isWalletBackedUpUseCase(hotWallet) } returns true

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.AddWallet(prevWalletIndex = 0, selectedWalletIndex = 1, selectedWallet = coldWallet),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReorderWallets {

        @Test
        fun `GIVEN two wallets WHEN order changed THEN ReorderWallets`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), contentState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(coldWallet, hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.ReorderWallets(wallets = listOf(coldWallet, hotWallet)))
        }

        @Test
        fun `GIVEN two wallets WHEN order changed and wallet renamed THEN ReorderWallets`() = runTest {
            // Arrange
            val renamedColdWallet = coldWallet.copy(name = RENAMED_WALLET_NAME)
            val state = screenState(contentState(hotWallet), contentState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(renamedColdWallet, hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.ReorderWallets(wallets = listOf(renamedColdWallet, hotWallet)))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RenameWallets {

        @Test
        fun `GIVEN two wallets WHEN one renamed THEN RenameWallets with renamed wallet only`() = runTest {
            // Arrange
            val renamedColdWallet = coldWallet.copy(name = RENAMED_WALLET_NAME)
            val state = screenState(contentState(hotWallet), contentState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, renamedColdWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.RenameWallets(renamedWallets = listOf(renamedColdWallet)))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReinitializeWallets {

        @Test
        fun `GIVEN hot wallet WHEN upgraded to cold THEN ReinitializeWallets with upgraded wallet only`() = runTest {
            // Arrange
            val upgradedWallet = createColdWallet(id = hotWallet.walletId, name = hotWallet.name)
            val state = screenState(contentState(hotWallet), contentState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns upgradedWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(upgradedWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.ReinitializeWallets(selectedWallet = upgradedWallet, wallets = listOf(upgradedWallet)),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReloadWallets {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN hot wallet shown not backed up WHEN backed up THEN ReloadWallets`(
            model: NotBackedUpHotWalletModel,
        ) = runTest {
            // Arrange
            val state = screenState(
                contentState(
                    wallet = hotWallet,
                    isHotBackedUp = model.isHotBackedUp,
                    bannerIsBackupExists = model.bannerIsBackupExists,
                ),
            )
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()
            coEvery { isWalletBackedUpUseCase(hotWallet) } returns true

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.ReloadWallets(wallets = listOf(hotWallet)))
        }

        @Test
        fun `GIVEN hot wallet shown not backed up WHEN still not backed up THEN Unknown`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet, isHotBackedUp = false, bannerIsBackupExists = false))
            every { getSelectedWalletSyncUseCase() } returns hotWallet.right()
            coEvery { isWalletBackedUpUseCase(hotWallet) } returns false

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.Unknown)
        }

        @Test
        fun `GIVEN backed up hot wallet with access code banner WHEN nothing changed THEN no reload action`() =
            runTest {
                // Arrange
                val state = screenState(contentState(hotWallet, isHotBackedUp = true, bannerIsBackupExists = true))
                every { getSelectedWalletSyncUseCase() } returns hotWallet.right()
                coEvery { isWalletBackedUpUseCase(hotWallet) } returns true

                // Act
                val action = resolver.resolve(wallets = listOf(hotWallet), currentState = state)

                // Assert
                assertThat(action).isEqualTo(Action.Unknown)
            }

        private fun provideTestModels() = listOf(
            NotBackedUpHotWalletModel(isHotBackedUp = false, bannerIsBackupExists = false),
            NotBackedUpHotWalletModel(isHotBackedUp = false, bannerIsBackupExists = null),
            NotBackedUpHotWalletModel(isHotBackedUp = true, bannerIsBackupExists = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReinitializeNewWallet {

        @Test
        fun `GIVEN unchanged wallets WHEN another wallet selected THEN ReinitializeNewWallet`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), contentState(coldWallet), selectedWalletIndex = 0)
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(
                Action.ReinitializeNewWallet(prevWalletId = hotWallet.walletId, selectedWallet = coldWallet),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class UpdateWalletCardCount {

        @Test
        fun `GIVEN selected cold wallet WHEN backup cards added THEN UpdateWalletCardCount`() = runTest {
            // Arrange
            val backedUpColdWallet = createColdWallet(backupCardsCount = 2)
            val state = screenState(contentState(coldWallet))
            every { getSelectedWalletSyncUseCase() } returns backedUpColdWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(backedUpColdWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.UpdateWalletCardCount(selectedWallet = backedUpColdWallet))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Unknown {

        @Test
        fun `GIVEN no selected wallet WHEN resolve THEN Unknown`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet))
            every { getSelectedWalletSyncUseCase() } returns GetUserWalletError.UserWalletNotFound.left()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.Unknown)
        }

        @Test
        fun `GIVEN initialized screen WHEN nothing changed THEN Unknown`() = runTest {
            // Arrange
            val state = screenState(contentState(hotWallet), contentState(coldWallet), selectedWalletIndex = 1)
            every { getSelectedWalletSyncUseCase() } returns coldWallet.right()

            // Act
            val action = resolver.resolve(wallets = listOf(hotWallet, coldWallet), currentState = state)

            // Assert
            assertThat(action).isEqualTo(Action.Unknown)
        }
    }

    data class NotBackedUpHotWalletModel(val isHotBackedUp: Boolean, val bannerIsBackupExists: Boolean?)

    private fun createHotWallet(
        id: UserWalletId = UserWalletId(stringValue = "0011"),
        name: String = HOT_WALLET_NAME,
    ): UserWallet.Hot = UserWallet.Hot(
        name = name,
        walletId = id,
        hotWalletId = HotWalletId(value = id.stringValue, authType = HotWalletId.AuthType.NoPassword),
        wallets = emptyList(),
        isBackedUp = false,
    )

    private fun createColdWallet(
        id: UserWalletId = UserWalletId(stringValue = "0022"),
        name: String = COLD_WALLET_NAME,
        isLocked: Boolean = false,
        backupCardsCount: Int? = null,
    ): UserWallet.Cold {
        val wallet = MockUserWalletFactory.create()
        val card = wallet.scanResponse.card.copy(
            wallets = if (isLocked) emptyList() else wallet.scanResponse.card.wallets,
            backupStatus = backupCardsCount?.let(CardDTO.BackupStatus::Active),
        )

        return wallet.copy(name = name, walletId = id, scanResponse = wallet.scanResponse.copy(card = card))
    }

    private fun screenState(vararg walletStates: WalletState, selectedWalletIndex: Int = 0): WalletScreenState = mockk {
        every { this@mockk.selectedWalletIndex } returns selectedWalletIndex
        every { wallets } returns persistentListOf(*walletStates)
    }

    private fun contentState(
        wallet: UserWallet,
        isHotBackedUp: Boolean = true,
        bannerIsBackupExists: Boolean? = null,
    ): WalletState {
        val cardState = WalletCardState.Content(
            id = wallet.walletId,
            title = wallet.name,
            additionalInfo = additionalInfo(isHotBackedUp = isHotBackedUp),
            imageResId = null,
            dropDownItems = persistentListOf(),
            isBalanceFlickering = false,
            cardCount = (wallet as? UserWallet.Cold)?.getCardsCount(),
            balance = "",
            isZeroBalance = null,
        )

        return mockk<WalletState.MultiCurrency.Content> {
            every { walletCardState } returns cardState
            every { warnings } returns activationWarnings(bannerIsBackupExists)
            every { type } returns wallet.walletType()
        }
    }

    private fun lockedState(wallet: UserWallet, isSingleCurrency: Boolean = false): WalletState {
        val cardState = WalletCardState.LockedContent(
            id = wallet.walletId,
            title = wallet.name,
            additionalInfo = additionalInfo(isHotBackedUp = true),
            imageResId = null,
            dropDownItems = persistentListOf(),
        )

        return if (isSingleCurrency) {
            mockk<WalletState.SingleCurrency.Locked> {
                every { walletCardState } returns cardState
                every { warnings } returns persistentListOf()
            }
        } else {
            mockk<WalletState.MultiCurrency.Locked> {
                every { walletCardState } returns cardState
                every { warnings } returns persistentListOf()
                every { type } returns wallet.walletType()
            }
        }
    }

    private fun additionalInfo(isHotBackedUp: Boolean) = WalletAdditionalInfo(
        isHideable = true,
        content = WalletAdditionalInfo.Content.Text(text = WalletCardState.EMPTY_BALANCE_TEXT),
        isHotBackedUp = isHotBackedUp,
    )

    private fun activationWarnings(bannerIsBackupExists: Boolean?): ImmutableList<WalletNotification> {
        if (bannerIsBackupExists == null) return persistentListOf()

        val banner: WalletNotification.FinishWalletActivation = mockk {
            every { isBackupExists } returns bannerIsBackupExists
        }

        return persistentListOf(banner)
    }

    private fun UserWallet.walletType(): WalletType = when (this) {
        is UserWallet.Hot -> WalletType.Hot
        is UserWallet.Cold -> WalletType.Cold
    }

    private companion object {
        const val HOT_WALLET_NAME = "Mobile Wallet"
        const val COLD_WALLET_NAME = "Wallet"
        const val RENAMED_WALLET_NAME = "Renamed Wallet"
    }
}