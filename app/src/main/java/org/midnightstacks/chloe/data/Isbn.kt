package org.midnightstacks.chloe.data

object Isbn {
    fun normalize(input: String): String? {
        val value = input.uppercase().filter { it.isDigit() || it == 'X' }
        return when {
            value.length == 13 && valid13(value) && (value.startsWith("978") || value.startsWith("979")) -> value
            value.length == 10 && valid10(value) -> to13(value)
            else -> null
        }
    }

    fun valid10(value: String): Boolean = value.length == 10 && value.take(9).all(Char::isDigit) && (value.last().isDigit() || value.last() == 'X') && value.mapIndexed { i, c -> (10 - i) * if (c == 'X') 10 else c.digitToInt() }.sum() % 11 == 0
    fun valid13(value: String): Boolean = value.length == 13 && value.all(Char::isDigit) && value.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum() % 10 == 0
    fun to13(value: String): String {
        val base = "978" + value.take(9)
        val sum = base.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
        return base + ((10 - sum % 10) % 10)
    }
}
