package ly.anoma.hex.keyboard

internal data class HoldRows<T>(val rows: List<List<T>>, val defaultIndex: Int, val alignRight: Boolean)

private const val MAX_HOLD_COLUMNS = 5

internal fun shouldWrapHold(count: Int, availableWidth: Int, comfortableCell: Int): Boolean =
    count > 1 && (count > MAX_HOLD_COLUMNS || availableWidth / count < comfortableCell)

/** Automatic rows read away from the near edge, starting with the row containing the default. */
internal fun <T> holdRows(options: List<List<T>>, default: Int, wrap: Boolean, reverse: Boolean): HoldRows<T> {
    val first = options.first()
    val selected = default.coerceIn(first.indices)
    if (options.size > 1) return HoldRows(options, selected, false)
    val rowsInOrder = if (wrap && first.size > 1) {
        val rowCount = maxOf(2, (first.size + MAX_HOLD_COLUMNS - 1) / MAX_HOLD_COLUMNS)
        val baseSize = first.size / rowCount
        val largerRows = first.size % rowCount
        var offset = 0
        List(rowCount) { row ->
            val size = baseSize + if (row < largerRows) 1 else 0
            first.subList(offset, offset + size).also { offset += size }
        }
    } else listOf(first)
    var end = 0
    val defaultRow = rowsInOrder.indexOfFirst { row ->
        val contains = selected < end + row.size
        end += row.size
        contains
    }.coerceAtLeast(0)
    val start = rowsInOrder.take(defaultRow).sumOf { it.size }
    val index = selected - start
    val rows = if (rowsInOrder.size == 1) rowsInOrder else
        listOf(rowsInOrder[defaultRow]) + rowsInOrder.filterIndexed { i, _ -> i != defaultRow }
    return if (reverse) HoldRows(rows.map { it.asReversed() }, rows.first().lastIndex - index, true)
        else HoldRows(rows, index, false)
}

/** Popup coordinates shared by drawing and pointer selection. Row 0 is nearest the key. */
internal data class HoldGeometry(
    val lengths: List<Int>, val left: Int, val top: Int, val cell: Int,
    val rowHeight: Int, val pad: Int, val defaultIndex: Int, val alignRight: Boolean,
) {
    val width = lengths.max() * cell + 2 * pad
    val height = lengths.size * rowHeight + 2 * pad
    fun rowLeft(row: Int): Int = left + if (alignRight) width - pad - lengths[row] * cell else pad

    fun strictHit(x: Float, y: Float): Pair<Int, Int>? {
        if (y < top + pad || y >= top + pad + lengths.size * rowHeight) return null
        val row = lengths.lastIndex - ((y - top - pad) / rowHeight).toInt()
        val start = rowLeft(row)
        if (x < start || x >= start + lengths[row] * cell) return null
        return row to ((x - start) / cell).toInt()
    }

    fun hit(x: Float, y: Float): Pair<Int, Int> {
        val fromTop = ((y - top - pad) / rowHeight).toInt().coerceIn(0, lengths.lastIndex)
        val row = lengths.lastIndex - fromTop
        val index = ((x - rowLeft(row)) / cell).toInt().coerceIn(0, lengths[row] - 1)
        return row to index
    }
}

internal fun holdGeometry(lengths: List<Int>, default: Int, hostWidth: Int, hostHeight: Int,
                          anchorX: Int, anchorTop: Int, targetCell: Int, targetHeight: Int,
                          padding: Int, edge: Int, gap: Int, alignRight: Boolean = false, minTop: Int = 0): HoldGeometry? {
    val columns = lengths.maxOrNull() ?: return null
    if (lengths.any { it <= 0 } || hostWidth < columns || hostHeight < lengths.size) return null
    val availableHeight = hostHeight - minTop
    val pad = minOf(padding, (hostWidth - columns) / 2, (availableHeight - lengths.size) / 2)
    val inset = minOf(edge, (hostWidth - 2 * pad - columns) / 2)
    val cell = minOf(targetCell, (hostWidth - 2 * (inset + pad)) / columns)
    val rowHeight = minOf(targetHeight, (availableHeight - 2 * pad) / lengths.size)
    if (cell <= 0 || rowHeight <= 0) return null
    val width = cell * columns + 2 * pad
    val height = rowHeight * lengths.size + 2 * pad
    val selected = default.coerceIn(0, lengths[0] - 1)
    val leadingCells = if (alignRight) columns - lengths[0] else 0
    val left = (anchorX - pad - cell * (leadingCells + selected) - cell / 2).coerceIn(inset, hostWidth - width - inset)
    val top = (anchorTop - height - gap).coerceIn(minTop, hostHeight - height)
    return HoldGeometry(lengths, left, top, cell, rowHeight, pad, selected, alignRight)
}
