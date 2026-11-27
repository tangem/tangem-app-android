package com.tangem.features.introduction

sealed class InitScreenLaunchMode {

    data object Standard : InitScreenLaunchMode()

    data object WithCardScan : InitScreenLaunchMode()
}