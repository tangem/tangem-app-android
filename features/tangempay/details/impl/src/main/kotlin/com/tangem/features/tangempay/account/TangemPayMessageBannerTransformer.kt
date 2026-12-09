package com.tangem.features.tangempay.account

import com.tangem.features.tangempay.common.session.withRenewSessionProgress
import com.tangem.utils.transformer.Transformer

internal class TangemPayMessageBannerTransformer(
    private val shouldShowProgress: Boolean,
) : Transformer<TangemPayDetailsUM> {

    override fun transform(prevState: TangemPayDetailsUM): TangemPayDetailsUM {
        val banner = prevState.messageBanner ?: return prevState

        return prevState.copy(
            messageBanner = banner.copy(state = banner.state.withRenewSessionProgress(shouldShowProgress)),
        )
    }
}