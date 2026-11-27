package com.tangem.core.abtests.manager.impl

import com.amplitude.experiment.ExperimentUser
import com.tangem.core.abtests.manager.ABTestsUser
import com.tangem.core.analytics.models.AnalyticsParam

internal fun experimentUser(
    userId: String?,
    batch: String?,
    productType: String?,
    firmware: String?,
    deviceId: String? = null,
): ExperimentUser {
    val userProperties = mutableMapOf<String, Any>()
    batch?.let { userProperties[AnalyticsParam.BATCH] = it }
    productType?.let { userProperties[AnalyticsParam.PRODUCT_TYPE] = it }
    firmware?.let { userProperties[AnalyticsParam.FIRMWARE] = it }

    return ExperimentUser
        .builder()
        .userId(userId)
        .deviceId(deviceId)
        .userProperties(userProperties)
        .build()
}

internal fun ABTestsUser.toExperimentUser(deviceId: String?): ExperimentUser = experimentUser(
    userId = userId,
    batch = batch,
    productType = productType,
    firmware = firmware,
    deviceId = deviceId,
)