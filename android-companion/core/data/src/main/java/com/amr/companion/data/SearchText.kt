package com.amr.companion.data

/**
 * Normalised search text for the memory full-text index, so Arabic search
 * works the way people type:
 * - letter variants are unified (أ إ آ ٱ -> ا, ة -> ه, ى -> ي), diacritics and tatweel removed;
 * - the article and attached prefixes are removed ("الطلمبات", "والمورد" -> "طلمبات", "مورد");
 * - Latin text is lower-cased.
 * The same normalisation is applied to stored text and to queries.
 */
object SearchText {
    private val PREFIXES = listOf("وال", "بال", "فال", "كال", "لل", "ال")
    private val STOP = setOf(
        "the", "and", "for", "with", "that", "this", "what", "when", "where", "which", "have", "has", "had", "you", "your",
        "are", "was", "were", "from", "about", "can", "could", "will", "would", "please", "need", "want", "tell", "how",
        "did", "does", "any", "all", "there", "they", "them", "who", "why", "into", "out", "our", "not",
        "ايه", "عايز", "عاوز", "عايزه", "ممكن", "انا", "اللي", "علشان", "عشان", "لما", "فين", "امتي", "ازاي", "كده",
        "دلوقتي", "نهارده", "بتاع", "بتاعت", "بتاعه", "علي", "في", "من", "مع", "عن", "هو", "هي", "ده", "دي", "دا", "لو",
        "كان", "كانت", "بس", "هل", "ماذا", "لماذا", "ذي", "تي", "هذا", "هذه", "ذلك", "تلك", "الي", "قولي", "قوللي",
        "فكرني", "افتكر", "عندي", "عندك", "حاجه", "كل", "بقي", "يعني", "طيب", "اخبار",
        "وال", "بال", "فال", "كال", "لل", "ال",
    )

    private fun letters(s: String): String = buildString {
        for (c0 in s.lowercase()) {
            val c = when (c0) { 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ة' -> 'ه'; 'ى' -> 'ي'; else -> c0 }
            when {
                c in '\u064B'..'\u0652' || c == '\u0640' -> {}
                c.isLetterOrDigit() -> append(c)
                else -> append(' ')
            }
        }
    }

    private fun stem(t: String): String =
        PREFIXES.firstOrNull { t.startsWith(it) && t.length - it.length >= 2 }?.let { t.removePrefix(it) } ?: t

    fun tokens(s: String): List<String> = letters(s).split(' ').filter { it.isNotEmpty() }.map(::stem)

    /** Text stored in the index for a record. */
    fun index(vararg parts: String?): String = parts.filterNotNull().flatMap(::tokens).joinToString(" ")

    /** Significant query terms. */
    fun terms(text: String, max: Int = 8): List<String> =
        tokens(text).filter { (it.length >= 2 && !it.all(Char::isDigit) || it.length >= 3) && it !in STOP }.distinct().take(max)

    /**
     * FTS MATCH expression, or null when nothing searchable remains.
     * [all]: every term must appear (search box); otherwise any term (assistant retrieval).
     */
    fun match(text: String, all: Boolean, max: Int = 8): String? =
        terms(text, max).takeIf { it.isNotEmpty() }?.joinToString(if (all) " " else " OR ") { "$it*" }
}
