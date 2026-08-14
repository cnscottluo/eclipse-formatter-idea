package dev.scottluo.eclipseformatter.imports

internal object ImportSorter {
    const val NEW_LINE: String = "\n"

    fun sort(imports: List<String>, order: List<String>, comparator: Comparator<String>): List<String> {
        val template = ArrayList(normalize(order))
        val orderItems = template.toSet()
        val matching = LinkedHashMap<String, MutableList<String>>()
        val notMatching = ArrayList<String>()

        for (item in imports) {
            val best = bestMatch(item, orderItems)
            if (best != null) {
                matching.getOrPut(best) { ArrayList() }.add(item)
            } else {
                notMatching.add(item)
            }
        }

        var i = 0
        while (i < template.size) {
            val item = template[i]
            if (item !in orderItems) {
                i++
                continue
            }
            val matched = matching[item]
            if (matched.isNullOrEmpty()) {
                template.removeAt(i)
                continue
            }
            matched.sortWith(comparator)
            template.removeAt(i)
            if (i != 0 && template[i - 1] != NEW_LINE) {
                template.add(i, NEW_LINE)
                i++
            }
            if (i < template.size && template[i] != NEW_LINE) {
                template.add(i, NEW_LINE)
            }
            template.addAll(i, matched)
            i += matched.size
        }

        template.add(NEW_LINE)
        notMatching.sortedWith(comparator)
            .filterNot { it.startsWith("static ") || it in orderItems }
            .forEach { template.add(it) }

        return toImportStatements(trimNewLines(template))
    }

    private fun normalize(order: List<String>): MutableList<String> {
        val result = order.map { item ->
            when {
                item.startsWith("\\#") || item.startsWith("#") -> item.replace("\\#", "static ").replace("#", "static ")
                else -> item
            }
        }.toMutableList()
        if (result.none { it == "static " }) {
            result.add(0, "static ")
        }
        return result
    }

    private fun bestMatch(anImport: String, orderItems: Set<String>): String? {
        var matching: String? = null
        for (item in orderItems) {
            val prefix = if (item == "static " || item.isEmpty()) item else "$item."
            if (!anImport.startsWith(prefix)) {
                continue
            }
            matching = if (matching == null) item else betterMatching(matching, item, anImport)
        }
        return matching
    }

    internal fun betterMatching(order1: String, order2: String, anImport: String): String {
        if (order1 == order2) {
            return order1
        }
        val limit = (anImport.length - 1).coerceAtLeast(0)
        for (i in 0 until limit) {
            if (order1.length - 1 == i && order2.length - 1 != i) {
                return order2
            }
            if (order2.length - 1 == i && order1.length - 1 != i) {
                return order1
            }
            val left = order1.getOrElse(i) { ' ' }
            val right = order2.getOrElse(i) { ' ' }
            val current = anImport[i]
            if (current == left && current != right) {
                return order1
            }
            if (current != left && current == right) {
                return order2
            }
        }
        return order1
    }

    private fun trimNewLines(items: List<String>): List<String> {
        val compacted = ArrayList<String>()
        var previousNewLine = false
        var anyContent = false
        for (item in items) {
            if (item == NEW_LINE) {
                if (!anyContent || previousNewLine) {
                    continue
                }
                compacted.add(item)
                previousNewLine = true
            } else {
                compacted.add(item)
                previousNewLine = false
                anyContent = true
            }
        }
        while (compacted.isNotEmpty() && compacted.last() == NEW_LINE) {
            compacted.removeAt(compacted.lastIndex)
        }
        return compacted
    }

    private fun toImportStatements(items: List<String>): List<String> {
        return items.map { item ->
            if (item == NEW_LINE) item else "import $item;${NEW_LINE}"
        }
    }
}
