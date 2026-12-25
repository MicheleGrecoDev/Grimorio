package com.grimorio.core.model.util

/**
 * Allocation-light Natural Sort comparator (e.g., "page_2.jpg" < "page_10.jpg",
 * "001.png" < "002.png", "Ch. 2.cbz" < "Ch. 10.cbz").
 * Pure Kotlin JVM implementation shared across metadata, cover extraction,comic reader, and UI.
 */
object NaturalSortComparator : Comparator<String> {

    override fun compare(a: String?, b: String?): Int {
        if (a === b) return 0
        if (a == null) return -1
        if (b == null) return 1

        var ia = 0
        var ib = 0
        val lenA = a.length
        val lenB = b.length

        while (ia < lenA && ib < lenB) {
            val ca = a[ia]
            val cb = b[ib]

            if (ca.isDigit() && cb.isDigit()) {
                // Skip leading zeros while remembering total digit run length as tie-breaker
                val startA = ia
                while (ia < lenA && a[ia] == '0') ia++
                val sigStartA = ia
                while (ia < lenA && a[ia].isDigit()) ia++
                val sigLenA = ia - sigStartA

                val startB = ib
                while (ib < lenB && b[ib] == '0') ib++
                val sigStartB = ib
                while (ib < lenB && b[ib].isDigit()) ib++
                val sigLenB = ib - sigStartB

                // Longer significant digit sequence means strictly larger integer
                if (sigLenA != sigLenB) {
                    return sigLenA.compareTo(sigLenB)
                }

                // Same number of significant digits: compare digit-by-digit (handles arbitrary length)
                for (offset in 0 until sigLenA) {
                    val diff = a[sigStartA + offset].compareTo(b[sigStartB + offset])
                    if (diff != 0) return diff
                }

                // Equal numeric value (e.g. "01" vs "1"): fewer leading zeros first, or deterministic
                val totalDigitsA = ia - startA
                val totalDigitsB = ib - startB
                if (totalDigitsA != totalDigitsB) {
                    return totalDigitsA.compareTo(totalDigitsB)
                }
            } else {
                val lowerA = ca.lowercaseChar()
                val lowerB = cb.lowercaseChar()
                if (lowerA != lowerB) {
                    return lowerA.compareTo(lowerB)
                }
                ia++
                ib++
            }
        }

        return (lenA - ia).compareTo(lenB - ib)
    }
}
