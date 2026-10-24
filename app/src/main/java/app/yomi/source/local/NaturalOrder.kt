package app.yomi.source.local

/**
 * Chapter files sort the way a person counts: "Chapter 2" before "Chapter 10".
 *
 * Plain string order puts 10 first, which is the most common way a local shelf
 * looks shuffled even though every file is correctly named.
 */
object NaturalOrder : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0

        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]

            if (ca.isDigit() && cb.isDigit()) {
                val startA = i
                while (i < a.length && a[i].isDigit()) i++
                val startB = j
                while (j < b.length && b[j].isDigit()) j++

                val digitsA = digits(a, startA, i)
                val digitsB = digits(b, startB, j)

                if (digitsA.length != digitsB.length) return digitsA.length - digitsB.length
                val byValue = digitsA.compareTo(digitsB)
                if (byValue != 0) return byValue
            } else {
                val lowerA = ca.lowercaseChar()
                val lowerB = cb.lowercaseChar()
                if (lowerA != lowerB) return lowerA.compareTo(lowerB)
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    // Compare decimal values, not Unicode code points. A folder may mix Arabic,
    // Persian and Latin digits, and a run can be too long to fit in a Long.
    private fun digits(text: String, start: Int, end: Int): String = buildString(end - start) {
        for (index in start until end) append('0' + text[index].digitToInt())
    }.trimStart('0').ifEmpty { "0" }
}
