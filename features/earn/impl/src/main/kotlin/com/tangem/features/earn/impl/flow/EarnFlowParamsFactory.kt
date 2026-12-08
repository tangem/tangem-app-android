package com.tangem.features.earn.impl.flow

import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnEntryComponent
import com.tangem.features.earn.flow.api.EarnFlowComponent
import com.tangem.features.earn.flow.api.EarnFlowProduct
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.EarnFlowAction
import javax.inject.Inject

internal class EarnFlowParamsFactory @Inject constructor(
    private val registry: EarnProductsRegistry,
) {

    fun flowAction(productId: EarnProductId, actionId: String): EarnFlowAction? =
        registry.find(productId)?.flowAction(actionId)

    fun create(
        route: EarnFlowRoute,
        entry: EarnEntryComponent.Params,
        callback: EarnFlowComponent.ModelCallback,
    ): EarnFlowComponent.Params? {
        val product = registry.find(route.productId) ?: return null
        val productParams = EarnProduct.Params(
            userWalletId = entry.userWalletId,
            currency = entry.cryptoCurrency,
            productId = route.productId,
        )

        return EarnFlowComponent.Params(
            product = productParams,
            flowProduct = EarnFlowProduct(
                productId = route.productId,
                title = product.title,
                provider = product.provider,
                analytics = product.analytics(productParams),
                howItWorks = product.howItWorks,
                legal = product.legal,
            ),
            action = route.action,
            source = entry.source,
            callback = callback,
            opener = route.opener,
        )
    }
}