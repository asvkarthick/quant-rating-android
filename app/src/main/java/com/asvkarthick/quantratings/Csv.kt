package com.asvkarthick.quantratings

/** A CSV file with a header row. Understands quoted fields, as written by pandas. */
class Csv(val header: List<String>, val rows: List<List<String>>) {
    private val index = header.withIndex().associate { it.value to it.index }

    fun has(column: String) = column in index

    fun text(row: List<String>, column: String): String = index[column]?.let(row::getOrNull) ?: ""

    /** NaN when the column or the value is missing. pandas writes infinity as "inf". */
    fun number(row: List<String>, column: String): Double = when (val s = text(row, column)) {
        "" -> Double.NaN
        "inf" -> Double.POSITIVE_INFINITY
        "-inf" -> Double.NEGATIVE_INFINITY
        else -> s.toDoubleOrNull() ?: Double.NaN
    }

    companion object {
        fun parse(text: String): Csv {
            val out = ArrayList<List<String>>()
            var row = ArrayList<String>()
            val cell = StringBuilder()
            var quoted = false
            var i = 0
            fun endCell() { row.add(cell.toString()); cell.setLength(0) }
            fun endRow() { endCell(); if (row.size > 1 || row[0].isNotEmpty()) out.add(row); row = ArrayList() }
            while (i < text.length) {
                val c = text[i]
                when {
                    quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                    c == '"' -> quoted = !quoted
                    quoted -> cell.append(c)
                    c == ',' -> endCell()
                    c == '\n' -> endRow()
                    c != '\r' -> cell.append(c)
                }
                i++
            }
            if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
            return if (out.isEmpty()) Csv(emptyList(), emptyList()) else Csv(out[0], out.drop(1))
        }
    }
}
