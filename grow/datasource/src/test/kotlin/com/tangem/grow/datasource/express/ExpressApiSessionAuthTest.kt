package com.tangem.grow.datasource.express

import com.google.common.truth.Truth.assertThat
import com.tangem.grow.datasource.onramp.OnrampApi
import com.tangem.lib.auth.api.RequiresSessionAuth
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class ExpressApiSessionAuthTest {

    @ParameterizedTest
    @ValueSource(classes = [TangemExpressApi::class, OnrampApi::class])
    fun `GIVEN express api WHEN read annotations THEN the whole interface requires session auth`(api: Class<*>) {
        assertThat(api.isAnnotationPresent(RequiresSessionAuth::class.java)).isTrue()
    }
}