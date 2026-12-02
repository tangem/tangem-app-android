package com.tangem.features.collectibles.impl.common.buyback

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict
import io.mockk.clearMocks
import io.mockk.MockKMatcherScope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

internal class BuybackBlockaidDelegateTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val continued = mutableListOf<PendingBuyback>()

    private val delegate = BuybackBlockaidDelegate(analyticsEventHandler).apply {
        bind(onCancel = {}, onContinue = { continued += it })
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
        continued.clear()
    }

    @Test
    fun `GIVEN a malicious buyback WHEN handled THEN the sheet waits and the malicious issue is sent`() {
        // Arrange
        val pending = pending(BuybackBlockaidVerdict.Malicious(classification = "untrusted_contract"))

        // Act
        delegate.handle(pending)

        // Assert
        assertThat(continued).isEmpty()
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        verify(exactly = 1) { analyticsEventHandler.send(issue(mapOf("result_type" to "malicious", "classification" to "untrusted_contract"))) }
    }

    @Test
    fun `GIVEN a warning buyback WHEN handled THEN it goes on and the warning issue is sent`() {
        // Arrange
        val pending = pending(BuybackBlockaidVerdict.Warning(classification = "untrusted_contract"))

        // Act
        delegate.handle(pending)

        // Assert
        assertThat(continued).containsExactly(pending)
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        verify(exactly = 1) { analyticsEventHandler.send(issue(mapOf("result_type" to "warning", "classification" to "untrusted_contract"))) }
    }

    @Test
    fun `GIVEN a warning without a classification WHEN handled THEN the issue is sent without it`() {
        // Arrange
        val pending = pending(BuybackBlockaidVerdict.Warning(classification = null))

        // Act
        delegate.handle(pending)

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(issue(mapOf("result_type" to "warning"))) }
    }

    @ParameterizedTest
    @MethodSource("silentVerdicts")
    fun `GIVEN a safe or unchecked buyback WHEN handled THEN it goes on without events`(
        verdict: BuybackBlockaidVerdict,
    ) {
        // Arrange
        val pending = pending(verdict)

        // Act
        delegate.handle(pending)

        // Assert
        assertThat(continued).containsExactly(pending)
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    private fun MockKMatcherScope.issue(params: Map<String, String>) = match<AnalyticsEvent> { event ->
        event.category == "Collectibles Errors" &&
            event.event == "Warning - Buyback Blockaid Issue" &&
            event.params == params
    }

    private fun pending(verdict: BuybackBlockaidVerdict): PendingBuyback = mockk {
        every { prepared.verdict } returns verdict
    }

    private companion object {

        @JvmStatic
        fun silentVerdicts() = listOf(BuybackBlockaidVerdict.Safe, BuybackBlockaidVerdict.Unchecked)
    }
}