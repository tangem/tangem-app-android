package com.tangem.features.feed.components.v2.blocks

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.navigation.pushZooming
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_sign_plus_28
import com.tangem.core.ui.utils.zoomTransitionSource
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.v2.FeedIconTile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Shortcut into the All Services screen. Takes the Add Account block's place while All Services is enabled. */
internal class ServicesBlockComponent(
    context: AppComponentContext,
) : FeedBlockComponent(context = context, key = KEY) {

    override val size: FeedBlock.Size = FeedBlock.Size.Tile

    override val isVisible: StateFlow<Boolean> = MutableStateFlow(true)

    @Composable
    override fun Content(modifier: Modifier) {
        FeedIconTile(
            title = stringResourceSafe(R.string.all_services_title),
            shape = CircleShape,
            onClick = { router.pushZooming(route = AllServicesFeatureEntry, sourceKey = SHARED_TRANSITION_KEY) },
            modifier = modifier.zoomTransitionSource(key = SHARED_TRANSITION_KEY, shape = CircleShape),
        ) {
            Icon(
                imageVector = Icons.ic_sign_plus_28,
                contentDescription = null,
                tint = TangemTheme.colors3.icon.primary,
                modifier = Modifier.size(size = 28.dp),
            )
        }
    }

    companion object {
        const val KEY = "services"
        const val SHARED_TRANSITION_KEY = "feed_services_block"
    }
}