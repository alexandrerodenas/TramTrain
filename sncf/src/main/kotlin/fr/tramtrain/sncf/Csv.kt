package fr.tramtrain.sncf

import java.io.BufferedReader

/** Lecteur CSV minimal (RFC 4180) suffisant pour le GTFS, en flux, ligne par ligne. */
internal class CsvReader(private val reader: BufferedReader) {
    val header: List<String> = readRecord()?.map { it.removePrefix("﻿").trim() } ?: emptyList()
    private val index = header.withIndex().associate { it.value to it.index }

    fun column(name: String): Int = index[name] ?: -1

    fun forEach(block: (List<String>) -> Unit) {
        while (true) block(readRecord() ?: return)
    }

    private fun readRecord(): List<String>? {
        val line = reader.readLine() ?: return null
        if ('"' !in line) return line.split(',')
        val fields = ArrayList<String>()
        val sb = StringBuilder()
        var current = line
        var i = 0
        var quoted = false
        while (true) {
            if (i >= current.length) {
                if (quoted) { // retour à la ligne dans un champ entre guillemets
                    sb.append('\n'); current = reader.readLine() ?: break; i = 0; continue
                }
                break
            }
            val c = current[i]
            when {
                quoted && c == '"' && i + 1 < current.length && current[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { fields += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        fields += sb.toString()
        return fields
    }
}

/** "25:10:00" -> secondes depuis minuit. */
internal fun parseGtfsTime(value: String): Int? {
    val parts = value.trim().split(':')
    if (parts.size != 3) return null
    val (h, m, s) = parts.map { it.toIntOrNull() ?: return null }
    return h * 3600 + m * 60 + s
}
