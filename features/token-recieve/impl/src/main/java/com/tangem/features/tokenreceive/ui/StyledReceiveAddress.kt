package com.tangem.features.tokenreceive.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.tangem.features.tokenreceive.entity.receiveAddressDimmedRange

@Composable
internal fun styledReceiveAddress(address: String, primary: Color, secondary: Color): AnnotatedString {
    return remember(address, primary, secondary) {
        val dimmed = receiveAddressDimmedRange(address)
        if (dimmed == null) {
            AnnotatedString(text = address, spanStyle = SpanStyle(color = primary))
        } else {
            buildAnnotatedString {
                withStyle(SpanStyle(color = primary)) { append(address.substring(0, dimmed.first)) }
                withStyle(SpanStyle(color = secondary)) { append(address.substring(dimmed)) }
                withStyle(SpanStyle(color = primary)) { append(address.substring(dimmed.last + 1)) }
            }
        }
    }
}