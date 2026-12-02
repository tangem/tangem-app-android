package com.tangem.grow.datasource.gasless

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink

class SingleDeliveryJsonBody(json: String) : RequestBody() {

    private val content = json.toByteArray(Charsets.UTF_8)

    override fun contentType(): MediaType = JSON_MEDIA_TYPE

    override fun contentLength(): Long = content.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        sink.write(content)
    }

    override fun isOneShot(): Boolean = true

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    }
}