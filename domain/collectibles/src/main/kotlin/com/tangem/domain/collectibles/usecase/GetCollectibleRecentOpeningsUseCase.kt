package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import com.tangem.utils.coroutines.runSuspendCatching
import javax.inject.Inject

class GetCollectibleRecentOpeningsUseCase @Inject constructor(private val repository: CollectiblesRepository) {

    suspend operator fun invoke(externalId: String): Either<CollectiblesError, List<CollectibleRecentOpening>> {
        return runSuspendCatching { repository.getRecentOpenings(externalId = externalId) }
            .fold(
                onSuccess = { it.right() },
                onFailure = { CollectiblesError.Api(it).left() },
            )
    }
}