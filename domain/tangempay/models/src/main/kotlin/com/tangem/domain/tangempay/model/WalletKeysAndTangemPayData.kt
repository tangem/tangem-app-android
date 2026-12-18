package com.tangem.domain.tangempay.model

import arrow.core.Either
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.operations.derivation.ExtendedPublicKeysMap

data class WalletKeysAndTangemPayData(
    val walletDerivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
    val tangemPay: Either<Throwable, TangemPayInitialData>?,
    val registration: ColdWalletRegistrationOutcome,
)