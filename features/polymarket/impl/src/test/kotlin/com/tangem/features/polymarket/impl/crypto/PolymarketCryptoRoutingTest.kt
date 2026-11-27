package com.tangem.features.polymarket.impl.crypto

import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.instancekeeper.InstanceKeeperDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.create
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.start
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ModelsEntryPoint
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoEventModel
import com.tangem.features.polymarket.impl.details.PolymarketEventDetailsComponent
import com.tangem.features.polymarket.impl.details.model.PolymarketEventDetailsModel
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.navigation.createEventDetailsComponent
import dagger.hilt.EntryPoints
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import javax.inject.Provider

internal class PolymarketCryptoRoutingTest {

    private val crypto: PolymarketCryptoEventModel = mockk(relaxed = true)
    private val ordinary: PolymarketEventDetailsModel = mockk(relaxed = true)
    private val lifecycle = LifecycleRegistry()

    @AfterEach
    fun tearDown() {
        unmockkStatic(EntryPoints::class)
    }

    @ParameterizedTest
    @CsvSource("true,true,true", "false,true,false", "true,false,false", "false,false,false")
    fun `GIVEN route and toggle WHEN opened and paused THEN only the screen they name lives`(
        isToggleOn: Boolean,
        isNamedUpDown: Boolean,
        expectsCrypto: Boolean,
    ) {
        // Arrange
        val route = PolymarketRoute.EventDetails("w1", UserWalletId("011"), isCryptoUpDown = isNamedUpDown)
        val context = context()

        // Act
        val component = route.createEventDetailsComponent(
            context = context,
            toggles = mockk {
                every { isPolymarketCryptoUpDownEnabled } returns isToggleOn
                every { isPolymarketSoccerMatchEnabled } returns false
            },
        )
        lifecycle.create()
        lifecycle.start()
        lifecycle.resume()
        lifecycle.pause()

        // Assert
        assertThat(component).isInstanceOf(
            if (expectsCrypto) PolymarketCryptoEventComponent::class.java else PolymarketEventDetailsComponent::class.java,
        )
        verify(exactly = if (expectsCrypto) 1 else 0) {
            crypto.onResume()
            crypto.onPause()
        }
        verify(exactly = if (expectsCrypto) 0 else 1) {
            ordinary.onResume()
            ordinary.onPause()
        }
    }

    private fun context(): AppComponentContext {
        val builder: ModelComponent.Builder = mockk()
        every { builder.router(any()) } returns builder
        every { builder.uiMessageSender(any()) } returns builder
        every { builder.paramsContainer(any()) } returns builder
        every { builder.build() } returns mockk()
        val entryPoint: ModelsEntryPoint = mockk()
        every { entryPoint.models() } returns mapOf(
            PolymarketCryptoEventModel::class.java to Provider<Model> { crypto },
            PolymarketEventDetailsModel::class.java to Provider<Model> { ordinary },
        )
        mockkStatic(EntryPoints::class)
        every { EntryPoints.get(any(), ModelsEntryPoint::class.java) } returns entryPoint
        return mockk<AppComponentContext>(relaxed = true).also {
            every { it.instanceKeeper } returns InstanceKeeperDispatcher()
            every { it.tags } returns HashMap()
            every { it.hiltComponentBuilder } returns builder
            every { it.lifecycle } returns lifecycle
            every { it.stateKeeper } returns StateKeeperDispatcher()
            every { it.backHandler } returns BackDispatcher()
            every { it.activity } throws IllegalStateException("No Android activity in this JVM test")
        }
    }
}