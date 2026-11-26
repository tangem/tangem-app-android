package com.tangem.core.navigation.share

import java.io.File

class DummyShareManager : ShareManager {

    override fun shareText(text: String) {
        /* no-op */
    }

    override fun shareFile(file: File, mimeType: String) {
        /* no-op */
    }
}