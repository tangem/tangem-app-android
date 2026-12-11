package com.tangem.features.tangempay.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.tangem.core.decompose.ui.stack.LocalIsStackTransitionRunning
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.media.ui.VideoSurface
import com.tangem.features.tangempay.onboarding.impl.R

private const val BACKDROP_ASPECT_RATIO = 9f / 16f

@Composable
internal fun TangemPayBundleBackdrop(video: VideoSurfaceState?) {
    val modifier = Modifier
        .fillMaxWidth()
        .wrapContentHeight(align = Alignment.Top, unbounded = true)
        .aspectRatio(BACKDROP_ASPECT_RATIO)

    // A SurfaceView ignores the scale and clip of a transition, predictive back included, and two SurfaceViews in
    // one window have no defined order: this video could show through the hole of the screen below.
    if (video == null || LocalIsStackTransitionRunning.current) {
        Poster(modifier = modifier)
    } else {
        VideoSurface(state = video, modifier = modifier) {
            Poster(modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
private fun Poster(modifier: Modifier = Modifier) {
    Image(
        modifier = modifier,
        painter = painterResource(R.drawable.ill_tangem_pay_bundle_poster),
        contentDescription = null,
        contentScale = ContentScale.Crop,
    )
}