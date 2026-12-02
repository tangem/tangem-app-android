package com.tangem.domain.collectibles.blockaid

import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict

interface BuybackBlockaidGate {

    suspend fun verify(ownerAddress: String, transaction: String): BuybackBlockaidVerdict
}