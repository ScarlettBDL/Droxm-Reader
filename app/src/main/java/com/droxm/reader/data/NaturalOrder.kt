package com.droxm.reader.data

import java.text.Normalizer

/**
 * Orden natural: los números se comparan por su valor ("Tomo 2" antes que "Tomo 10"),
 * estén al principio, al final o en el medio. Ignora mayúsculas y tildes, y trata
 * espacios, guiones, puntos y guiones bajos como el mismo separador.
 */
object NaturalOrder : Comparator<String> {
    private val chunks = Regex("[0-9]+|[^0-9]+")
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[\\s._-]+")

    private fun split(text: String): List<String> {
        val clean = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase()
            .replace(separators, " ")
            .trim()
        return chunks.findAll(clean).map { it.value }.toList()
    }

    private fun String.isNumber() = first() in '0'..'9'

    override fun compare(a: String, b: String): Int {
        val left = split(a)
        val right = split(b)
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            val result = if (x.isNumber() && y.isNumber()) {
                // Sin convertir a entero: así no desborda con números larguísimos.
                val p = x.trimStart('0')
                val q = y.trimStart('0')
                if (p.length != q.length) p.length.compareTo(q.length) else p.compareTo(q)
            } else {
                x.compareTo(y)
            }
            if (result != 0) return result
        }
        // Desempate estable para nombres equivalentes, como "01" y "1".
        return if (left.size != right.size) left.size.compareTo(right.size) else a.compareTo(b)
    }
}
