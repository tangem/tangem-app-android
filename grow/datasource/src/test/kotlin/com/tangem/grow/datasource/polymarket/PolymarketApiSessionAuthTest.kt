package com.tangem.grow.datasource.polymarket

import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.api.RequiresSessionAuth
import org.junit.jupiter.api.Test

internal class PolymarketApiSessionAuthTest {

    @Test
    fun `GIVEN polymarket api WHEN read annotations THEN the whole interface requires session auth`() {
        assertThat(PolymarketApi::class.java.isAnnotationPresent(RequiresSessionAuth::class.java)).isTrue()
    }
}