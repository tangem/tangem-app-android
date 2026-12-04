package com.tangem.features.feed.components.v2.blocks

import com.arkivanov.essenty.instancekeeper.InstanceKeeperDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.create
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.start
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ModelsEntryPoint
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.feed.components.v2.blocks.model.FeedVideoBannerModel
import com.tangem.features.feed.impl.R
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import dagger.hilt.EntryPoints
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import javax.inject.Provider

@OptIn(ExperimentalCoroutinesApi::class)
internal class FeedVideoBannerComponentTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = TestingCoroutineDispatcherProvider(
        main = dispatcher,
        mainImmediate = dispatcher,
        io = dispatcher,
        default = dispatcher,
        single = dispatcher,
    )
    private val lifecycle = LifecycleRegistry()
    private val instanceKeeper = InstanceKeeperDispatcher()
    private val bannerVideo: LoopingVideoController = mockk(relaxed = true)
    private val videoFactory: LoopingVideoController.Factory = mockk()
    private val shtorkaExpansion = MutableStateFlow(ShtorkaExpansion.FULL)
    private val isOnScreen = MutableStateFlow(true)
    private val isRowSettled = MutableStateFlow(true)
    private val isBlockVisible = MutableStateFlow(true)
    private val params = FeedVideoBannerComponent.Params(
        caption = stringReference("Caption"),
        message = stringReference("Message"),
        poster = R.drawable.ill_collectibles_feed_banner_poster,
        video = R.raw.collectibles_feed_banner,
        diagnosticsSubject = "Test banner video",
    )

    @BeforeEach
    fun setUp() {
        every { videoFactory.create(any(), any(), any(), any(), any()) } returns bannerVideo
        every { bannerVideo.state } returns MutableStateFlow(mockk(relaxed = true))
        lifecycle.doOnDestroy(instanceKeeper::destroy)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(EntryPoints::class)
    }

    @Test
    fun `GIVEN every other condition holds WHEN the screen is never resumed THEN the video never runs`() {
        // Arrange
        createComponent()

        // Act
        lifecycle.create()
        lifecycle.start()

        // Assert
        verify(exactly = 0) { bannerVideo.setRunning(isRunning = true) }
    }

    @Test
    fun `GIVEN a started screen WHEN it resumes THEN the video runs`() {
        // Arrange
        createComponent()
        lifecycle.create()
        lifecycle.start()

        // Act
        lifecycle.resume()

        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = true) }
    }

    @Test
    fun `GIVEN a running video WHEN the screen pauses and resumes THEN the video stops and runs again`() {
        // Arrange
        createComponent()
        lifecycle.resume()
        clearMocks(bannerVideo, answers = false)

        // Act
        lifecycle.pause()
        lifecycle.resume()

        // Assert
        verifyOrder {
            bannerVideo.setRunning(isRunning = false)
            bannerVideo.setRunning(isRunning = true)
        }
    }

    @Test
    fun `GIVEN a sheet opened halfway WHEN the screen resumes THEN the video runs`() {
        // Arrange
        shtorkaExpansion.value = ShtorkaExpansion.PARTIAL
        createComponent()

        // Act
        lifecycle.resume()

        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = true) }
    }

    @Test
    fun `GIVEN a resumed screen WHEN the sheet stays collapsed THEN no player is created`() {
        // Arrange
        shtorkaExpansion.value = ShtorkaExpansion.PILL
        createComponent()

        // Act
        lifecycle.resume()

        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a running video WHEN the sheet collapses THEN the video stops`() {
        // Arrange
        createComponent()
        lifecycle.resume()
        clearMocks(bannerVideo, answers = false)

        // Act
        shtorkaExpansion.value = ShtorkaExpansion.PILL

        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = false) }
    }

    @Test
    fun `GIVEN the sheet opened and closed many times WHEN the screen is destroyed THEN one player is created and released`() {
        // Arrange
        createComponent()
        lifecycle.resume()
        repeat(times = 5) {
            shtorkaExpansion.value = ShtorkaExpansion.PILL
            shtorkaExpansion.value = ShtorkaExpansion.FULL
        }

        // Act
        lifecycle.destroy()

        // Assert
        verify(exactly = 1) { videoFactory.create(any(), any(), any(), any(), any()) }
        verify(exactly = 1) { bannerVideo.release() }
    }

    @Test
    fun `GIVEN a destroyed screen WHEN the sheet opens again THEN no player is created`() {
        // Arrange
        shtorkaExpansion.value = ShtorkaExpansion.PILL
        createComponent()
        lifecycle.resume()
        lifecycle.destroy()

        // Act
        shtorkaExpansion.value = ShtorkaExpansion.PARTIAL

        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the screen never showed the video WHEN destroyed THEN no player is created or released`() {
        // Arrange
        isRowSettled.value = false
        createComponent()
        lifecycle.resume()

        // Act
        lifecycle.destroy()

        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { bannerVideo.release() }
    }

    @Test
    fun `GIVEN a hidden block WHEN the screen resumes THEN no player is created`() {
        // Arrange
        isBlockVisible.value = false
        createComponent()

        // Act
        lifecycle.resume()

        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a hidden block on a resumed screen WHEN the block appears THEN the video runs`() {
        // Arrange
        isBlockVisible.value = false
        createComponent()
        lifecycle.resume()

        // Act
        isBlockVisible.value = true

        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = true) }
    }

    private fun createComponent() = FeedVideoBannerComponent(
        context = createAppComponentContext(),
        params = params,
        isBlockVisible = isBlockVisible,
        shtorkaExpansion = shtorkaExpansion,
        isOnScreen = isOnScreen,
        isRowSettled = isRowSettled,
        onClick = {},
    )

    private fun createModel(): FeedVideoBannerModel {
        val paramsContainer: ParamsContainer = mockk()
        every { paramsContainer.require<FeedVideoBannerComponent.Params>() } returns params
        return FeedVideoBannerModel(
            dispatchers = dispatchers,
            paramsContainer = paramsContainer,
            videoFactory = videoFactory,
        )
    }

    private fun createAppComponentContext(): AppComponentContext {
        val hiltComponentBuilder: ModelComponent.Builder = mockk()
        every { hiltComponentBuilder.router(any()) } returns hiltComponentBuilder
        every { hiltComponentBuilder.uiMessageSender(any()) } returns hiltComponentBuilder
        every { hiltComponentBuilder.paramsContainer(any()) } returns hiltComponentBuilder
        every { hiltComponentBuilder.build() } returns mockk()

        val entryPoint: ModelsEntryPoint = mockk()
        every { entryPoint.models() } returns mapOf(
            FeedVideoBannerModel::class.java to Provider<Model> { createModel() },
        )
        mockkStatic(EntryPoints::class)
        every { EntryPoints.get(any(), ModelsEntryPoint::class.java) } returns entryPoint

        val componentScope = CoroutineScope(dispatcher + SupervisorJob())
        lifecycle.doOnDestroy(componentScope::cancel)

        return mockk<AppComponentContext>(relaxed = true).also {
            every { it.lifecycle } returns lifecycle
            every { it.instanceKeeper } returns instanceKeeper
            every { it.tags } returns HashMap()
            every { it.hiltComponentBuilder } returns hiltComponentBuilder
            every { it.componentScope } returns componentScope
        }
    }
}