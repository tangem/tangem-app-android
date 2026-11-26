package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleImages
import com.tangem.utils.Provider
import org.junit.jupiter.api.Test

internal class CollectibleImagesFactoryTest {

    private var baseUrl = "[REDACTED_ENV_URL]"
    private val factory = CollectibleImagesFactory(baseUrl = Provider { baseUrl })

    @Test
    fun `GIVEN an nft address WHEN create THEN faces link the backend at fixed widths`() {
        // Act
        val actual = factory.create(nftAddress = "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ")

        // Assert
        val expected = CollectibleImages(
            front = "[REDACTED_ENV_URL]" +
                "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ/front?width=1024",
            back = "[REDACTED_ENV_URL]" +
                "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ/back?width=1024",
            thumbnail = "[REDACTED_ENV_URL]" +
                "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ/front?width=512",
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN the api environment switched WHEN create THEN links use the new backend`() {
        // Arrange
        baseUrl = "https://collectibles.tangem.com/"

        // Act
        val actual = factory.create(nftAddress = "nft").front

        // Assert
        assertThat(actual).isEqualTo("https://collectibles.tangem.com/api/v1/nft-metadata/nft/front?width=1024")
    }
}