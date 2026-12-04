package com.srizwan.video.home

import java.text.Collator

/**
 * The sort orders of the Video app. Plain Kotlin (no Android classes). The constant names are what
 * gets saved in [com.srizwan.video.player.VideoPrefs], so renaming one resets the saved choice.
 */
enum class VideoSort(val label: String) {
    DATE_NEW("Date: newest first"),
    DATE_OLD("Date: oldest first"),
    NAME_AZ("Name: A to Z"),
    NAME_ZA("Name: Z to A"),
    TIME_LONG("Duration: longest first"),
    TIME_SHORT("Duration: shortest first"),
    SIZE_LARGE("Size: largest first"),
    SIZE_SMALL("Size: smallest first"),
    RES_HIGH("Resolution: highest first"),
    RES_LOW("Resolution: lowest first");

    /** What a video needs to offer to be sorted. */
    interface Sortable {
        val name: String
        val durationMs: Long
        val size: Long
        val dateSec: Long
        val width: Int
        val height: Int
    }

    /** A sorted copy of [list]. Videos that are equal in the chosen field are ordered by name. */
    fun <T : Sortable> sorted(list: List<T>): List<T> {
        val collator = Collator.getInstance().apply { strength = Collator.SECONDARY } // ignores case
        val byName = Comparator<T> { a, b -> naturalCompare(a.name, b.name, collator) }
        val order: Comparator<T> = when (this) {
            DATE_NEW -> compareByDescending<T> { it.dateSec }.then(byName)
            DATE_OLD -> compareBy<T> { it.dateSec }.then(byName)
            NAME_AZ -> byName
            NAME_ZA -> byName.reversed()
            TIME_LONG -> compareByDescending<T> { it.durationMs }.then(byName)
            TIME_SHORT -> compareBy<T> { it.durationMs }.then(byName)
            SIZE_LARGE -> compareByDescending<T> { it.size }.then(byName)
            SIZE_SMALL -> compareBy<T> { it.size }.then(byName)
            RES_HIGH -> compareByDescending<T> { pixels(it) }.then(byName)
            RES_LOW -> compareBy<T> { pixels(it) }.then(byName)
        }
        return list.sortedWith(order)
    }

    private fun pixels(v: Sortable): Long = v.width.toLong() * v.height

    /** Like a file manager: "Part 2" comes before "Part 10". Works with Bangla digits too. */
    private fun naturalCompare(a: String, b: String, collator: Collator): Int {
        val x = CHUNK.findAll(a).map { it.value }.toList()
        val y = CHUNK.findAll(b).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val p = x[i]
            val q = y[i]
            val result = if (p[0].isDigit() && q[0].isDigit()) {
                digits(p).toBigInteger().compareTo(digits(q).toBigInteger())
            } else {
                collator.compare(p, q)
            }
            if (result != 0) return result
        }
        return x.size.compareTo(y.size)
    }

    private fun digits(s: String): String = s.map { Character.digit(it, 10) }.joinToString("")

    private companion object {
        val CHUNK = Regex("\\p{Nd}+|\\P{Nd}+")
    }
}
