package ru.nnk.tabletcatalog.content

/** Russian plural: plural(3, "модель", "модели", "моделей") = "3 модели". */
fun plural(n: Int, one: String, few: String, many: String): String {
    val n100 = n % 100
    val n10 = n % 10
    val word = when {
        n100 in 11..14 -> many
        n10 == 1 -> one
        n10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}
