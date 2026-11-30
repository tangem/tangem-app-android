package com.tangem.common.ui.navigationButtons

import com.tangem.core.navigation.Route

interface NavigationModelCallback {
    fun onBackClick(currentRoute: Route)
    fun onNextClick(currentRoute: Route)
}