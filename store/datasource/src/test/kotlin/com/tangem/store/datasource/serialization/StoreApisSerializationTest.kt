package com.tangem.store.datasource.serialization

import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.store.datasource.addressbook.AddressBookApi
import com.tangem.store.datasource.blockaid.BlockAidApi
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.store.datasource.markets.TangemTechMarketsApi
import com.tangem.store.datasource.news.NewsApi
import com.tangem.store.datasource.surveysparrow.SurveySparrowApi
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertRetrofitApiSerializable
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StoreApisSerializationTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN Store API WHEN look up kotlinx serializers THEN every body and response has one`(api: KClass<*>) {
        assertRetrofitApiSerializable(api)
    }

    private fun provideTestModels(): List<KClass<*>> = STORE_APIS
}

internal val STORE_APIS: List<KClass<*>> = listOf(
    SurveySparrowApi::class,
    AddressBookApi::class,
    NewsApi::class,
    BlockAidApi::class,
    JointAccountApi::class,
    TangemTechMarketsApi::class,
    TangemTechApi::class,
)