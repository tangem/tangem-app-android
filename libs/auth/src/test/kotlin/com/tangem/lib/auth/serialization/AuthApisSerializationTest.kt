package com.tangem.lib.auth.serialization

import com.tangem.lib.auth.api.AuthApi
import com.tangem.lib.auth.social.internal.SocialRecoveryApi
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertRetrofitApiSerializable
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AuthApisSerializationTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN Auth API WHEN look up kotlinx serializers THEN every body and response has one`(api: KClass<*>) {
        assertRetrofitApiSerializable(api)
    }

    private fun provideTestModels(): List<KClass<*>> = AUTH_APIS
}

internal val AUTH_APIS: List<KClass<*>> = listOf(
    AuthApi::class,
    SocialRecoveryApi::class,
)