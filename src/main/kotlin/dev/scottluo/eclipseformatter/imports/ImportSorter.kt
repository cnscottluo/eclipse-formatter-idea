package dev.scottluo.eclipseformatter.imports

internal object ImportSorter {
    private const val STATIC = "static "
    private val withinGroup = compareBy<String> {
        if (it.startsWith(STATIC)) it.substringBeforeLast('.') else ""
    }.thenBy { it }

    fun sort(imports: List<String>, order: List<String>): List<String> {
        val groups = order.map { group ->
            group.split('|').map { item ->
                val prefix = item.trim().removePrefix("\\")
                if (prefix.startsWith('#')) STATIC + prefix.drop(1) else prefix
            }
        }.toMutableList()
        val configured = groups.flatten()
        if (STATIC !in configured) {
            groups.add(0, listOf(STATIC))
        }
        if ("" !in configured) {
            groups.add(listOf(""))
        }

        val lastGroup = buildMap {
            groups.forEachIndexed { index, group -> group.forEach { put(it, index) } }
        }
        val prefixes = lastGroup.keys.sortedByDescending { it.length }
        val matching = imports.groupBy { name -> prefixes.first { matches(name.removeSuffix(".*"), it) } }
        return buildList {
            for ((index, group) in groups.withIndex()) {
                val names = group.distinct().filter { lastGroup[it] == index }
                    .flatMap { matching[it].orEmpty().sortedWith(withinGroup) }
                if (names.isNotEmpty()) {
                    if (isNotEmpty()) add("")
                    addAll(names)
                }
            }
        }
    }

    private fun matches(name: String, prefix: String): Boolean {
        if (name.startsWith(STATIC) != prefix.startsWith(STATIC)) {
            return false
        }
        return prefix.isEmpty() || prefix == STATIC || name == prefix || name.startsWith("$prefix.")
    }
}
