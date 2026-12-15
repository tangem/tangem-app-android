package com.tangem.feature.walletsettings.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.models.CsvExportSource
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.feature.walletsettings.analytics.ExportHistoryAnalyticsEvent
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM.ExportHistory.State
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.joda.time.format.ISODateTimeFormat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class ExportHistoryDelegateTest {

    private val manager: CsvHistoryLoadManager = mockk()
    private val toggles: TxHistoryFeatureToggles = mockk()
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val wallet: UserWallet.Hot = mockk()

    private val walletId = UserWalletId("0102030405060708")
    private val reportFile = File("wallet.csv")
    private val loadState = MutableStateFlow<CsvHistoryLoadState>(CsvHistoryLoadState.NotStarted)

    @BeforeEach
    fun setUp() {
        clearMocks(manager, toggles, shareManager, analyticsEventHandler)
        every { manager.state } returns loadState
        every { toggles.isCsvExportEnabled } returns true
        every { manager.start(walletId, any()) } just Runs
        mockkObject(DateTimeFormatters)
        every { DateTimeFormatters.dateMMMdYYYY } returns ISODateTimeFormat.date()
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(DateTimeFormatters)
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
        verify(exactly = 1) { manager.start(walletId, CsvExportSource.Upload) }
    }

    @Test
    fun `GIVEN the loading of this wallet failed WHEN retry is clicked THEN the loading starts again`() = runTest {
        // Arrange
        loadState.value = CsvHistoryLoadState.Failed(walletId)
        val delegate = createDelegate()
        val failed = delegate.exportItemFlow(wallet).first()?.state as State.Failed

        // Act
        failed.onRetryClick()

        // Assert
        verify(exactly = 1) { manager.start(walletId, CsvExportSource.ExportAgain) }
    }

    @Test
    fun `GIVEN an exported file WHEN export again is clicked THEN the loading starts as export again`() = runTest {
        // Arrange
        loadState.value = CsvHistoryLoadState.Completed(walletId, reportFile, completedAtMillis = 1L)
        val delegate = createDelegate()
        val exported = delegate.exportItemFlow(wallet).first()?.state as State.Exported

        // Act
        exported.onExportAgainClick()

        // Assert
        verify(exactly = 1) { manager.start(walletId, CsvExportSource.ExportAgain) }
    }

    @Test
    fun `GIVEN an exported file WHEN share is clicked THEN the share event is sent and the file is shared`() = runTest {
        // Arrange
        loadState.value = CsvHistoryLoadState.Completed(walletId, reportFile, completedAtMillis = 1L)
        val delegate = createDelegate()
        val exported = delegate.exportItemFlow(wallet).first()?.state as State.Exported

        // Act
        exported.onShareClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(ExportHistoryAnalyticsEvent.ButtonShare) }
        verify(exactly = 1) { shareManager.shareFile(file = reportFile, mimeType = "text/csv") }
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

    private fun createDelegate() = ExportHistoryDelegate(
        paramsContainer = MutableParamsContainer(WalletSettingsComponent.Params(userWalletId = walletId)),
        csvHistoryLoadManager = manager,
        txHistoryFeatureToggles = toggles,
        itemBuilder = ExportHistoryItemBuilder(),
        shareManager = shareManager,
        analyticsEventHandler = analyticsEventHandler,
    )
}