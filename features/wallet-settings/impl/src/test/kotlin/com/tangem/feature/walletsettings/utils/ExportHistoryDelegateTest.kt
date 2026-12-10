package com.tangem.feature.walletsettings.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM.ExportHistory.State
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
internal class ExportHistoryDelegateTest {

    private val manager: CsvHistoryLoadManager = mockk()
    private val toggles: TxHistoryFeatureToggles = mockk()
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val wallet: UserWallet.Hot = mockk()

    private val walletId = UserWalletId("0102030405060708")
    private val loadState = MutableStateFlow<CsvHistoryLoadState>(CsvHistoryLoadState.NotStarted)

    @BeforeEach
    fun setUp() {
        clearMocks(manager, toggles, shareManager)
        every { manager.state } returns loadState
        every { toggles.isCsvExportEnabled } returns true
        coEvery { manager.start(walletId) } just Runs
    }

    @Test
    fun `GIVEN the export toggle is off WHEN exportItemFlow THEN no item`() = runTest {
        // Arrange
        every { toggles.isCsvExportEnabled } returns false
        val delegate = createDelegate()

        // Act
        val actual = delegate.exportItemFlow(wallet).first()

        // Assert
        assertThat(actual).isNull()
        verify(exactly = 0) { manager.state }
    }

    @Test
    fun `GIVEN nothing started WHEN the export is clicked THEN the loading of this wallet starts`() = runTest {
        // Arrange
        val delegate = createDelegate()
        val available = delegate.exportItemFlow(wallet).first()?.state as State.Available

        // Act
        available.onClick()

        // Assert
        coVerify(exactly = 1) { manager.start(walletId) }
    }

    @Test
    fun `GIVEN the start fails WHEN the export is clicked THEN the item is failed until it is retried`() = runTest {
        // Arrange
        coEvery { manager.start(walletId) } throws IOException("disk full") andThen Unit
        val delegate = createDelegate()
        (delegate.exportItemFlow(wallet).first()?.state as State.Available).onClick()

        // Act
        val failed = delegate.exportItemFlow(wallet).first()?.state
        (failed as State.Failed).onRetryClick()
        val retried = delegate.exportItemFlow(wallet).first()?.state

        // Assert
        assertThat(retried).isInstanceOf(State.Available::class.java)
        coVerify(exactly = 2) { manager.start(walletId) }
    }

    @Test
    fun `GIVEN another wallet is loading WHEN exportItemFlow THEN the export is unavailable`() = runTest {
        // Arrange
        loadState.value = CsvHistoryLoadState.InProgress(UserWalletId("0807060504030201"))
        val delegate = createDelegate()

        // Act
        val actual = delegate.exportItemFlow(wallet).first()?.state

        // Assert
        assertThat(actual).isInstanceOf(State.Unavailable::class.java)
    }

    private fun TestScope.createDelegate() = ExportHistoryDelegate(
        paramsContainer = MutableParamsContainer(WalletSettingsComponent.Params(userWalletId = walletId)),
        csvHistoryLoadManager = manager,
        txHistoryFeatureToggles = toggles,
        itemBuilder = ExportHistoryItemBuilder(),
        shareManager = shareManager,
        appScope = TestAppCoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
    )
}