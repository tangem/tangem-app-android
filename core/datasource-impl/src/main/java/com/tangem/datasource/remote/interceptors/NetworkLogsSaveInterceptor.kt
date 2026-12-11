package com.tangem.datasource.remote.interceptors

import com.tangem.datasource.local.logs.AppLogsStore
import com.tangem.datasource.local.logs.SensitiveUrlMasker
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.EOFException
import okio.GzipSource
import okio.IOException
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private const val JSON_INDENT_SPACES = 4

/**
 * Interceptor for save network requests and responses logs
 *
 * @property appLogsStore app logs store
 * @property sensitiveUrlMasker masker for sensitive data in URLs
 * @property shouldCheckResponseBodySize whether to skip logging large response bodies
 *
[REDACTED_AUTHOR]
 */
class NetworkLogsSaveInterceptor(
    private val appLogsStore: AppLogsStore,
    private val sensitiveUrlMasker: SensitiveUrlMasker? = null,
    private val shouldCheckResponseBodySize: Boolean = false,
) : Interceptor {

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host
        val path = request.url.encodedPath
        val isRestrictedUrl = restrictedForLogURLs.contains(host + path)
        val isRestrictedHost = restrictedForLogHosts.any { host.contains(it) }

        if (isRestrictedUrl || isRestrictedHost) {
            logEmptyRequestMessage(chain, request)
        } else {
            logRequestMessage(chain, request)
        }

        val startNs = System.nanoTime()
        val response: Response
        try {
            response = chain.proceed(request)
        } catch (e: Exception) {
            saveLogMessage("<-- HTTP FAILED: $e")
            throw e
        }

        if (isRestrictedUrl || isRestrictedHost) {
            logResponseWithEmptyMessage(response, startNs)
        } else {
            logResponseMessage(response, startNs)
        }

        return response
    }

    private fun logEmptyRequestMessage(chain: Interceptor.Chain, request: Request) {
        val connection = chain.connection()
        val connectionProtocol = if (connection != null) " ${connection.protocol()}" else ""

        saveLogMessage("--> ${request.method} ${request.url.maskSensitiveInfo()}$connectionProtocol\n")
    }

    private fun logRequestMessage(chain: Interceptor.Chain, request: Request) {
        val connection = chain.connection()
        val connectionProtocol = if (connection != null) " ${connection.protocol()}" else ""

        saveLogMessage(
            "--> ${request.method} ${request.url.maskSensitiveInfo()}$connectionProtocol\n",
            createRequestEndMessage(request),
        )
    }

    private fun createRequestEndMessage(request: Request): String {
        val requestBody = request.body
        val method = request.method

        return if (requestBody == null) {
            "--> END $method"
        } else if (bodyHasUnknownEncoding(request.headers)) {
            "--> END $method (encoded body omitted)"
        } else if (requestBody.isDuplex()) {
            "--> END $method (duplex request body omitted)"
        } else if (requestBody.isOneShot()) {
            "--> END $method (one-shot body omitted)"
        } else {
            val buffer = Buffer()
            requestBody.writeTo(buffer)

            val contentType = requestBody.contentType()
            val charset: Charset = contentType?.charset(StandardCharsets.UTF_8) ?: StandardCharsets.UTF_8

            if (buffer.isProbablyUtf8()) {
                val json = buffer.readString(charset).beautifyJson()
                "$json\n--> END $method (${requestBody.contentLength()}-byte body)"
            } else {
                "--> END $method (binary ${requestBody.contentLength()}-byte body omitted)"
            }
        }
    }

    private fun logResponseWithEmptyMessage(response: Response, startNs: Long) {
        val tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
        saveLogMessage(
            "<-- ${response.code}",
            " ${response.request.url.maskSensitiveInfo()} (${tookMs}ms)\n",
        )
    }

    private fun logResponseMessage(response: Response, startNs: Long) {
        val responseHeaders = response.headers
        val responseBody = requireNotNull(response.body)
        val contentLength = responseBody.contentLength()

        val message = if (!response.promisesBody()) {
            "<-- END HTTP"
        } else if (bodyHasUnknownEncoding(response.headers)) {
            "<-- END HTTP (encoded body omitted)"
        } else if (shouldCheckResponseBodySize && contentLength > WRITE_LOG_THRESHOLD_BYTES_SIZE) {
            "Response size too large: $contentLength bytes \n<-- END HTTP"
        } else {
            val source = responseBody.source()
            source.request(Long.MAX_VALUE)
            var buffer = source.buffer

            if (shouldCheckResponseBodySize && buffer.size > WRITE_LOG_THRESHOLD_BYTES_SIZE) {
                "Response size too large: ${buffer.size} bytes \n<-- END HTTP"
            } else {
                var gzippedLength: Long? = null
                if ("gzip".equals(responseHeaders["Content-Encoding"], ignoreCase = true)) {
                    gzippedLength = buffer.size
                    GzipSource(buffer.clone()).use { gzippedResponseBody ->
                        buffer = Buffer()
                        buffer.writeAll(gzippedResponseBody)
                    }
                }

                val contentType = responseBody.contentType()
                val charset: Charset = contentType?.charset(StandardCharsets.UTF_8) ?: StandardCharsets.UTF_8

                if (!buffer.isProbablyUtf8()) {
                    "<-- END HTTP (binary ${buffer.size}-byte body omitted)"
                } else {
                    val json = if (contentLength != 0L) {
                        buffer.clone().readString(charset).beautifyJson()
                    } else {
                        ""
                    }

                    val end = if (gzippedLength != null) {
                        "<-- END HTTP (${buffer.size}-byte, $gzippedLength-gzipped-byte body)"
                    } else {
                        "<-- END HTTP (${buffer.size}-byte body)"
                    }

                    "$json\n$end"
                }
            }
        }

        val tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

        val spaceBeforeResponseMessage = if (response.message.isEmpty()) "" else ' ' + response.message

        saveLogMessage(
            "<-- ${response.code}",
            spaceBeforeResponseMessage,
            " ${response.request.url.maskSensitiveInfo()} (${tookMs}ms)\n",
            message,
        )
    }

    /**
     * Whether the response claims to have a body per RFC 7230, section 3.3. Mirrors OkHttp's
     * `okhttp3.internal.http.promisesBody` — internal APIs aren't stable across OkHttp upgrades,
     * so the check is kept local instead of importing it.
     */
    private fun Response.promisesBody(): Boolean {
        if (request.method == "HEAD") return false

        val isInformational = code in HTTP_CONTINUE until HttpURLConnection.HTTP_OK
        if (!isInformational &&
            code != HttpURLConnection.HTTP_NO_CONTENT &&
            code != HttpURLConnection.HTTP_NOT_MODIFIED
        ) {
            return true
        }

        val contentLength = header("Content-Length")?.toLongOrNull() ?: -1L
        return contentLength != -1L || "chunked".equals(header("Transfer-Encoding"), ignoreCase = true)
    }

    private fun HttpUrl.maskSensitiveInfo(): String {
        val url = toString()
        return sensitiveUrlMasker?.mask(url) ?: url
    }

    private fun bodyHasUnknownEncoding(headers: Headers): Boolean {
        val contentEncoding = headers["Content-Encoding"] ?: return false
        return !contentEncoding.equals("identity", ignoreCase = true) &&
            !contentEncoding.equals("gzip", ignoreCase = true)
    }

    private fun Buffer.isProbablyUtf8(): Boolean {
        try {
            val prefix = Buffer()
            val byteCount = size.coerceAtMost(maximumValue = 64)
            copyTo(out = prefix, offset = 0, byteCount = byteCount)

            @Suppress("MagicNumber", "UnusedPrivateMember")
            for (i in 0 until 16) {
                if (prefix.exhausted()) break

                val codePoint = prefix.readUtf8CodePoint()
                if (Character.isISOControl(codePoint) && !Character.isWhitespace(codePoint)) return false
            }

            return true
        } catch (_: EOFException) {
            return false
        }
    }

    private fun String.beautifyJson(): String {
        beautifyIfObject(json = this)?.let {
            return it
        }

        beautifyIfArray(json = this)?.let {
            return it
        }

        return this
    }

    private fun beautifyIfObject(json: String): String? {
        return try {
            JSONObject(json).toString(JSON_INDENT_SPACES)
        } catch (e: Exception) {
            null
        }
    }

    private fun beautifyIfArray(json: String): String? {
        return try {
            JSONArray(json).toString(JSON_INDENT_SPACES)
        } catch (e: Exception) {
            null
        }
    }

    private fun saveLogMessage(vararg messages: String) {
        appLogsStore.saveLogMessage(tag = "NetworkLogs", *messages)
    }

    private companion object {

        const val WRITE_LOG_THRESHOLD_BYTES_SIZE = 2_048_000L
        const val HTTP_CONTINUE = 100

        /**
         * List of URLs (host + path) for which logging is restricted
         */
        val restrictedForLogURLs = listOf(
            "api.stakek.it/v1/yields/enabled",
            "data-api.polymarket.com/v2/prices-history",
        )
        val restrictedForLogHosts = listOf(
            "us.paera.com",
            "surveysparrow.com",
        )
    }
}