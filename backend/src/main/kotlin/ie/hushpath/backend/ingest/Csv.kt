package ie.hushpath.backend.ingest

import java.io.BufferedReader

/** One CSV row, read by column name. */
class CsvRow(private val columns: Map<String, Int>, private val values: List<String>) {
    operator fun get(name: String): String? = columns[name]?.let { values.getOrNull(it) }

    fun getValue(name: String): String = get(name) ?: error("No \"$name\" column")

    /** The values in column order, for files whose columns are only known when read. */
    fun values(): List<String> = values
}

/** Reads CSV one row at a time. Handles quoted fields with commas in them. */
object Csv {

    fun forEachRow(reader: BufferedReader, action: (CsvRow) -> Unit) {
        val header = header(reader)
        if (header.isEmpty()) return
        val columns = header.withIndex().associate { it.value to it.index }
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isNotBlank()) action(CsvRow(columns, split(line)))
        }
    }

    fun header(reader: BufferedReader): List<String> = reader.readLine()?.let { split(it.removePrefix("﻿")) }.orEmpty()

    fun split(line: String): List<String> {
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { fields += field.toString().trim(); field.clear() }
                else -> field.append(c)
            }
            i++
        }
        fields += field.toString().trim()
        return fields
    }
}
