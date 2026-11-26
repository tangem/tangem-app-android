package com.tangem.features.polymarket.impl.common.ui.cryptochart

import kotlin.math.floor

/** Thins a line that has more points than pixels, as the iOS chart does, without changing how it looks. */
internal object CryptoLineDecimation {

    /**
     * Of the points that fall into one column of [columnWidth], the first, the lowest, the highest and the last
     * are kept, in their order: the column is drawn the same with at most four of them.
     */
    inline fun <T> decimate(points: List<T>, columnWidth: Float, x: (T) -> Float, value: (T) -> Double): List<T> {
        if (columnWidth <= 0 || points.size <= 2) return points
        val result = ArrayList<T>(points.size)
        var start = 0
        while (start < points.size) {
            val column = floor(x(points[start]) / columnWidth)
            var lowest = start
            var highest = start
            var end = start + 1
            while (end < points.size && floor(x(points[end]) / columnWidth) == column) {
                if (value(points[end]) < value(points[lowest])) lowest = end
                if (value(points[end]) > value(points[highest])) highest = end
                end++
            }
            val earlier = minOf(lowest, highest)
            val later = maxOf(lowest, highest)
            result += points[start]
            if (earlier > start) result += points[earlier]
            if (later > earlier) result += points[later]
            if (end - 1 > later) result += points[end - 1]
            start = end
        }
        return result
    }
}