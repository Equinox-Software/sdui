package nyx.sdui.ui

import nyx.sdui.components.base.TableRow

/**
 * Reads a table cell as a number when it looks like one ("4", "1.299,00 €",
 * "12.5 m"), so price and stock columns sort by value instead of by text.
 * Returns null for plain text.
 */
internal fun cellNumber(cell: String): Double? {
    val cleaned = cell
        .replace("€", "")
        .replace(" ", "")
        .replace("\u00A0", "")
        .trim()
    if (cleaned.isEmpty()) return null
    val lastComma = cleaned.lastIndexOf(',')
    val lastDot = cleaned.lastIndexOf('.')
    // Both separators present: the last one is the decimal separator.
    val normalized = when {
        lastComma > lastDot -> cleaned.replace(".", "").replace(',', '.')
        lastComma >= 0 && lastDot > lastComma -> cleaned.replace(",", "")
        // A single separator with exactly two trailing digits reads as decimals ("12.50").
        lastDot >= 0 && cleaned.length - lastDot == 3 -> cleaned
        lastComma >= 0 && cleaned.length - lastComma == 3 -> cleaned.replace(',', '.')
        // Otherwise a lone separator is a thousands separator ("1.299").
        lastDot >= 0 -> cleaned.replace(".", "")
        lastComma >= 0 -> cleaned.replace(",", "")
        else -> cleaned
    }
    // Drop unit suffixes like "m" or "pcs" after the number; percentages count as fractions.
    val number = normalized.takeWhile { it.isDigit() || it == '.' || it == '-' }.toDoubleOrNull()
    return if (normalized.endsWith("%")) number?.div(100) else number
}

/**
 * Sorts [rows] by [key]: numerically when every cell in that column reads as a
 * number, alphabetically otherwise. Rows missing the column sort last.
 */
internal fun sortTableRows(rows: List<TableRow>, key: String, ascending: Boolean): List<TableRow> {
    val allNumeric = rows.all { cellNumber(it.cells[key].orEmpty()) != null }
    val comparator: Comparator<TableRow> = if (allNumeric) {
        compareBy { row -> cellNumber(row.cells[key].orEmpty()) ?: 0.0 }
    } else {
        compareBy { row -> row.cells[key].orEmpty().lowercase() }
    }
    return if (ascending) rows.sortedWith(comparator) else rows.sortedWith(comparator.reversed())
}
