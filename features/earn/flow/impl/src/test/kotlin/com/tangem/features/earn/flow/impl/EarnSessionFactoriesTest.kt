package com.tangem.features.earn.flow.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.product.api.session.EarnSession
import io.mockk.mockk
import org.junit.jupiter.api.Test

internal class EarnSessionFactoriesTest {

    private val lendingFactory: EarnSession.Factory = mockk()
    private val multiOfferFactory: EarnSession.Factory = mockk()

    private val factories = EarnSessionFactories(
        factories = mapOf("lending" to lendingFactory, "multi" to multiOfferFactory),
    )

    @Test
    fun `GIVEN offer id WHEN session factories find THEN factory of its key`() {
        // Act
        val actual = factories.find(EarnProductId.offer(productKey = "multi", variant = "first"))

        // Assert
        assertThat(actual).isSameInstanceAs(multiOfferFactory)
    }

    @Test
    fun `GIVEN legacy id lending WHEN session factories find THEN lending factory`() {
        // Act
        val actual = factories.find(EarnProductId("lending"))

        // Assert
        assertThat(actual).isSameInstanceAs(lendingFactory)
    }

    @Test
    fun `GIVEN unknown key WHEN session factories find THEN null`() {
        // Act
        val actual = factories.find(EarnProductId("unknown:x"))

        // Assert
        assertThat(actual).isNull()
    }
}