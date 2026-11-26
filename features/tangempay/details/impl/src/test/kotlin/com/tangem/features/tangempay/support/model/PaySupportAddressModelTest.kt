package com.tangem.features.tangempay.support.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ToastMessage
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.details.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.info.AppInfoProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaySupportAddressModelTest : TangemPayModelTestBase() {

    private val clipboardManager: ClipboardManager = mockk(relaxed = true)
    private val appInfoProvider: AppInfoProvider = mockk()
    private val shareManager: ShareManager = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        clearMocks(clipboardManager, appInfoProvider, shareManager, analytics, uiMessageSender)
        every { appInfoProvider.sdkVersion } returns ANDROID_13
    }

    @Test
    fun `GIVEN sheet WHEN copy clicked THEN address copied and event sent`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCopyClick()
        runCurrent()

        // Assert
        verify(exactly = 1) { clipboardManager.setText(text = ADDRESS, isSensitive = false, label = any()) }
        verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.SupportEmailCopied(sourceId = SOURCE_ID)) }
        assertThat(model.uiState.value.isCopied).isTrue()
    }

    @Test
    fun `GIVEN copied WHEN 1500 ms pass THEN chip shows copy icon again`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onCopyClick()

        // Act
        advanceTimeBy(COPIED_ICON_DURATION_MS)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.isCopied).isFalse()
    }

    @Test
    fun `GIVEN copied WHEN copied again after 1000 ms THEN check mark lasts 1500 ms from second tap`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onCopyClick()
        advanceTimeBy(1_000L)
        runCurrent()

        // Act
        model.uiState.value.onCopyClick()
        advanceTimeBy(1_000L)
        runCurrent()
        val isCopiedBeforeTimeout = model.uiState.value.isCopied
        advanceTimeBy(500L)
        runCurrent()

        // Assert
        assertThat(isCopiedBeforeTimeout).isTrue()
        assertThat(model.uiState.value.isCopied).isFalse()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN sdk version WHEN copy clicked THEN toast only below Android 13`(model: ToastModel) = runTest {
        // Arrange
        every { appInfoProvider.sdkVersion } returns model.sdkVersion
        val sut = createModel(testScope = this)

        // Act
        sut.uiState.value.onCopyClick()
        runCurrent()

        // Assert
        verify(exactly = model.expectedToasts) {
            uiMessageSender.send(ToastMessage(message = resourceReference(R.string.common_copied)))
        }
    }

    @Test
    fun `GIVEN archive exists WHEN share logs clicked THEN file shared as zip`(@TempDir logsDir: File) = runTest {
        // Arrange
        val archive = File(logsDir, "log.zip").apply { writeText("logs") }
        val model = createModel(testScope = this, logsPath = archive.path)

        // Act
        model.uiState.value.onShareLogsClick()
        runCurrent()

        // Assert
        verify(exactly = 1) { shareManager.shareFile(file = archive, mimeType = "application/zip") }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["missing/log.zip"])
    fun `GIVEN no archive WHEN share logs clicked THEN nothing shared`(logsPath: String?) = runTest {
        // Arrange
        val model = createModel(testScope = this, logsPath = logsPath)

        // Act
        model.uiState.value.onShareLogsClick()
        runCurrent()

        // Assert
        verify(exactly = 0) { shareManager.shareFile(any(), any()) }
    }

    private fun provideTestModels() = listOf(
        ToastModel(sdkVersion = ANDROID_12L, expectedToasts = 1),
        ToastModel(sdkVersion = ANDROID_13, expectedToasts = 0),
    )

    data class ToastModel(val sdkVersion: Int, val expectedToasts: Int)

    private fun createModel(testScope: TestScope, logsPath: String? = null): PaySupportAddressModel {
        return PaySupportAddressModel(
            paramsContainer = MutableParamsContainer(
                PaySupportAddressComponent.Params(address = ADDRESS, sourceId = SOURCE_ID, logsPath = logsPath),
            ),
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            clipboardManager = clipboardManager,
            analytics = analytics,
            uiMessageSender = uiMessageSender,
            appInfoProvider = appInfoProvider,
            shareManager = shareManager,
        ).destroyAfterTest()
    }

    private companion object {
        const val ADDRESS = "support@tangempay.com"
        const val SOURCE_ID = "card_screen_menu"
        const val ANDROID_12L = 32
        const val ANDROID_13 = 33
        const val COPIED_ICON_DURATION_MS = 1_500L
    }
}