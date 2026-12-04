package com.glimpse.files.data

import java.util.Locale

enum class RomanizeMode(val key: String, val label: String) {
    Off("off", "Off"),
    UnderEachLine("under", "Under each line"),
    UnderEachLineAll("under_all", "Under each line · English lyrics too"),
    Instead("instead", "Instead"),
    InsteadAll("instead_all", "Instead · English lyrics too");

    val isEnabled: Boolean get() = this != Off
    val isInstead: Boolean get() = this == Instead || this == InsteadAll
    val isUnderLine: Boolean get() = this == UnderEachLine || this == UnderEachLineAll
    val includeEnglish: Boolean get() = this == UnderEachLineAll || this == InsteadAll

    companion object {
        fun fromKey(k: String?): RomanizeMode =
            entries.firstOrNull { it.key == k } ?: Off
    }
}

/**
 * Offline lyrics romanizer optimized for Hindi (Devanagari -> natural Hinglish),
 * with fallback support for other Indian/Urdu scripts and optional English phonetic respelling.
 */
object LyricsRomanizer {

    fun containsNonLatinScript(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if (code in 0x0900..0x0D7F || // Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam
                code in 0x0600..0x06FF || // Arabic / Urdu
                code in 0x0E00..0x0E7F || // Thai
                code in 0x3040..0x30FF || // Hiragana / Katakana
                code in 0x4E00..0x9FFF || // CJK
                code in 0xAC00..0xD7AF    // Hangul
            ) {
                return true
            }
        }
        return false
    }

    fun romanizeLine(text: String, mode: RomanizeMode): String? {
        if (!mode.isEnabled || text.isBlank()) return null
        val hasNonLatin = containsNonLatinScript(text)
        if (!hasNonLatin && !mode.includeEnglish) return null

        val converted = if (hasNonLatin) {
            transliterateMixedText(text, alsoPhoneticEnglish = mode.includeEnglish)
        } else {
            phoneticEnglishLine(text)
        }

        val cleanOrig = text.trim()
        val cleanConv = converted.trim()
        if (cleanConv.isEmpty() || cleanConv == cleanOrig) return null
        return cleanConv
    }

    fun romanizeLineWords(line: LyricLine, mode: RomanizeMode): LyricLine {
        if (!mode.isEnabled || line.isInstrumental) return line
        val hasNonLatin = containsNonLatinScript(line.text)
        if (!hasNonLatin && !mode.includeEnglish) return line

        if (line.words.isEmpty()) {
            val romText = romanizeLine(line.text, mode) ?: return line
            return line.copy(text = romText)
        }

        val mappedWords = line.words.mapIndexed { idx, w ->
            val rawRom = if (containsNonLatinScript(w.text)) {
                transliterateMixedText(w.text, alsoPhoneticEnglish = mode.includeEnglish)
            } else if (mode.includeEnglish) {
                phoneticEnglishWord(w.text)
            } else {
                w.text
            }
            val finalWord = if (idx == 0) capitalizeFirstLetter(rawRom) else rawRom
            w.copy(text = finalWord)
        }
        val joined = mappedWords.joinToString(" ") { it.text }.trim()
        return line.copy(
            text = joined.ifEmpty { line.text },
            words = mappedWords
        )
    }

    private fun capitalizeFirstLetter(s: String): String {
        val idx = s.indexOfFirst { it.isLetter() }
        if (idx < 0) return s
        return s.substring(0, idx) + s[idx].uppercaseChar() + s.substring(idx + 1)
    }

    private fun transliterateMixedText(input: String, alsoPhoneticEnglish: Boolean): String {
        val tokenRegex = Regex("""(\s+|[^\s]+)""")
        val sb = StringBuilder(input.length + 12)
        var isFirstWord = true

        for (match in tokenRegex.findAll(input)) {
            val token = match.value
            if (token.isBlank()) {
                sb.append(token)
                continue
            }
            val converted = when {
                containsDevanagari(token) -> transliterateDevanagariToken(token)
                containsOtherIndicOrUrdu(token) -> transliterateFallbackScript(token)
                alsoPhoneticEnglish -> phoneticEnglishWord(token)
                else -> token
            }
            val cased = if (isFirstWord) {
                isFirstWord = false
                capitalizeFirstLetter(converted)
            } else {
                converted
            }
            sb.append(cased)
        }
        return sb.toString()
    }

    private fun containsDevanagari(s: String): Boolean =
        s.any { it.code in 0x0900..0x097F }

    private fun containsOtherIndicOrUrdu(s: String): Boolean =
        s.any { it.code in 0x0980..0x0D7F || it.code in 0x0600..0x06FF }

    // Devanagari (Hindi) -> Natural Hinglish Transliteration
    private val independentVowels = mapOf(
        'अ' to "a",   // अ
        'आ' to "aa",  // आ
        'इ' to "i",   // इ
        'ई' to "ee",  // ई
        'उ' to "u",   // उ
        'ऊ' to "oo",  // ऊ
        'ऋ' to "ri",  // ऋ
        'ऍ' to "e",   // ऍ
        'ऎ' to "e",   // ऎ
        'ए' to "e",   // ए
        'ऐ' to "ai",  // ऐ
        'ऑ' to "o",   // ऑ
        'ऒ' to "o",   // ऒ
        'ओ' to "o",   // ओ
        'औ' to "au",  // औ
        'ॲ' to "a"    // ॲ
    )

    private val vowelMatras = mapOf(
        'ा' to "aa",  // ा
        'ि' to "i",   // ि
        'ी' to "ee",  // ी
        'ु' to "u",   // ु
        'ू' to "oo",  // ू
        'ृ' to "ri",  // ृ
        'ॅ' to "e",   // ॅ
        'ॆ' to "e",   // ॆ
        'े' to "e",   // े
        'ै' to "ai",  // ै
        'ॉ' to "o",   // ॉ
        'ॊ' to "o",   // ॊ
        'ो' to "o",   // ो
        'ौ' to "au"   // ौ
    )

    private val consonants = mapOf(
        'क' to "k",    // क
        'ख' to "kh",   // ख
        'ग' to "g",    // ग
        'घ' to "gh",   // घ
        'ङ' to "ng",   // ङ
        'च' to "ch",   // च
        'छ' to "chh",  // छ
        'ज' to "j",    // ज
        'झ' to "jh",   // झ
        'ञ' to "ny",   // ञ
        'ट' to "t",    // ट
        'ठ' to "th",   // ठ
        'ड' to "d",    // ड
        'ढ' to "dh",   // ढ
        'ण' to "n",    // ण
        'त' to "t",    // त
        'थ' to "th",   // थ
        'द' to "d",    // द
        'ध' to "dh",   // ध
        'न' to "n",    // न
        'ऩ' to "n",    // ऩ
        'प' to "p",    // प
        'फ' to "ph",   // फ
        'ब' to "b",    // ब
        'भ' to "bh",   // भ
        'म' to "m",    // म
        'य' to "y",    // य
        'र' to "r",    // र
        'ऱ' to "r",    // ऱ
        'ल' to "l",    // ल
        'ळ' to "l",    // ळ
        'ऴ' to "l",    // ऴ
        'व' to "v",    // व
        'श' to "sh",   // श
        'ष' to "sh",   // ष
        'स' to "s",    // स
        'ह' to "h",    // ह
        // Precomposed Nukta characters
        'क़' to "q",    // क़
        'ख़' to "kh",   // ख़
        'ग़' to "gh",   // ग़
        'ज़' to "z",    // ज़
        'ड़' to "r",    // ड़
        'ढ़' to "rh",   // ढ़
        'फ़' to "f",    // फ़
        'य़' to "y"     // य़
    )

    private val nuktaOverrides = mapOf(
        'क' to "q",    // क + ़ -> q
        'ख' to "kh",   // ख + ़ -> kh
        'ग' to "gh",   // ग + ़ -> gh
        'ज' to "z",    // ज + ़ -> z
        'ड' to "r",    // ड + ़ -> r
        'ढ' to "rh",   // ढ + ़ -> rh
        'फ' to "f",    // फ + ़ -> f
        'य' to "y"     // य + ़ -> y
    )

    private val devanagariDigits = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    private data class DevUnit(
        val base: String,
        val isConsonant: Boolean,
        val rawConsonant: Char?,
        val explicitVowel: String?, // non-null if matra or independent vowel
        val hasHalant: Boolean,
        val nasalAfter: Boolean,
        val visargaAfter: Boolean
    )

    private fun transliterateDevanagariToken(token: String): String {
        val units = ArrayList<DevUnit>()
        var i = 0
        val n = token.length

        while (i < n) {
            val ch = token[i]

            if (devanagariDigits.containsKey(ch)) {
                units.add(DevUnit(devanagariDigits[ch].toString(), false, null, "", false, false, false))
                i++
                continue
            }

            if (ch == '।' || ch == '॥') { // । or ॥
                units.add(DevUnit(".", false, null, "", false, false, false))
                i++
                continue
            }

            val indVowel = independentVowels[ch]
            if (indVowel != null) {
                var nasal = false
                var visarga = false
                var j = i + 1
                while (j < n && (token[j] == 'ँ' || token[j] == 'ं' || token[j] == 'ः')) {
                    if (token[j] == 'ँ' || token[j] == 'ं') nasal = true
                    if (token[j] == 'ः') visarga = true
                    j++
                }
                units.add(DevUnit(indVowel, false, null, indVowel, false, nasal, visarga))
                i = j
                continue
            }

            val consBase = consonants[ch]
            if (consBase != null) {
                var j = i + 1
                var resolvedBase = consBase
                // Check combining Nukta (़)
                if (j < n && token[j] == '़') {
                    resolvedBase = nuktaOverrides[ch] ?: consBase
                    j++
                }

                // Special conjuncts: क्ष (ksh), ज्ञ (gy)
                if (ch == 'क' && j + 1 < n && token[j] == '्' && token[j + 1] == 'ष') {
                    resolvedBase = "ksh"
                    j += 2
                } else if (ch == 'ज' && j + 1 < n && token[j] == '्' && token[j + 1] == 'ञ') {
                    resolvedBase = "gy"
                    j += 2
                }

                var hasHalant = false
                var explicitVowel: String? = null
                var nasal = false
                var visarga = false

                while (j < n) {
                    val nextCh = token[j]
                    when {
                        nextCh == '्' -> { // Halant
                            hasHalant = true
                            j++
                        }
                        vowelMatras.containsKey(nextCh) -> {
                            explicitVowel = vowelMatras[nextCh]
                            hasHalant = false
                            j++
                        }
                        nextCh == 'ँ' || nextCh == 'ं' -> { // Chandrabindu / Anusvara
                            nasal = true
                            j++
                        }
                        nextCh == 'ः' -> { // Visarga
                            visarga = true
                            j++
                        }
                        else -> break
                    }
                }

                units.add(
                    DevUnit(
                        base = resolvedBase,
                        isConsonant = true,
                        rawConsonant = ch,
                        explicitVowel = explicitVowel,
                        hasHalant = hasHalant,
                        nasalAfter = nasal,
                        visargaAfter = visarga
                    )
                )
                i = j
                continue
            }

            // Punctuation or Latin characters mixed inside token
            units.add(DevUnit(ch.toString(), false, null, "", false, false, false))
            i++
        }

        // Apply Hindi schwa rules across units
        val sb = StringBuilder()
        val consonantIndices = units.indices.filter { units[it].isConsonant }
        val lastConsIdx = consonantIndices.lastOrNull() ?: -1

        for (idx in units.indices) {
            val u = units[idx]
            if (!u.isConsonant) {
                sb.append(u.base)
                if (u.nasalAfter) sb.append(resolveNasal(units, idx))
                if (u.visargaAfter) sb.append("h")
                continue
            }

            sb.append(u.base)

            val vowelToEmit = when {
                u.hasHalant -> ""
                u.explicitVowel != null -> u.explicitVowel
                else -> {
                    // Inherent schwa decision for Hindi
                    val isWordFinal = (idx == lastConsIdx)
                    val prevUnit = units.getOrNull(idx - 1)
                    val nextUnit = units.getOrNull(idx + 1)
                    val prevHadHalant = prevUnit?.isConsonant == true && prevUnit.hasHalant

                    when {
                        // Single consonant word like "न" -> "na"
                        consonantIndices.size == 1 && units.size == 1 -> "a"
                        // Word-final consonant: drop schwa unless preceded by halant conjunct (e.g., प्रिय -> priya)
                        isWordFinal -> if (prevHadHalant) "a" else ""
                        // Medial schwa deletion: VC_CV where previous consonant had an explicit/inherent vowel and next has an explicit vowel
                        idx > 0 &&
                            !prevHadHalant &&
                            prevUnit?.isConsonant == true &&
                            nextUnit?.isConsonant == true &&
                            !nextUnit.hasHalant &&
                            (nextUnit.explicitVowel != null || idx + 1 == lastConsIdx) &&
                            idx + 1 != lastConsIdx -> ""
                        // Colloquial 'ह' before consonant (रहना -> rehna, पहले -> pehle)
                        u.rawConsonant == 'ह' && nextUnit?.isConsonant == true && !nextUnit.hasHalant -> "e"
                        else -> "a"
                    }
                }
            }

            sb.append(vowelToEmit)
            if (u.nasalAfter) sb.append(resolveNasal(units, idx))
            if (u.visargaAfter) sb.append("h")
        }

        // Clean common Hindi word endings (e.g., "mein", "hain", "nahin", "kyon")
        return sb.toString()
            .replace(Regex("""^men$"""), "mein")
            .replace(Regex("""^hain$"""), "hain")
            .replace(Regex("""^nahin$"""), "nahin")
    }

    private fun resolveNasal(units: List<DevUnit>, idx: Int): String {
        val next = units.getOrNull(idx + 1)
        val nextCons = next?.rawConsonant
        return if (nextCons in setOf('प', 'फ', 'ब', 'भ', 'म')) "m" else "n"
    }

    // Fallback transliteration for other Indian/Urdu scripts
    private fun transliterateFallbackScript(token: String): String {
        val sb = StringBuilder()
        for (ch in token) {
            val code = ch.code
            val mapped = when {
                // Urdu / Arabic common letters
                ch == 'ا' || ch == 'آ' -> "aa"
                ch == 'ب' -> "b"
                ch == 'پ' -> "p"
                ch == 'ت' || ch == 'ط' -> "t"
                ch == 'ث' || ch == 'س' || ch == 'ص' -> "s"
                ch == 'ج' -> "j"
                ch == 'چ' -> "ch"
                ch == 'ح' || ch == 'ہ' || ch == 'ھ' -> "h"
                ch == 'خ' -> "kh"
                ch == 'د' -> "d"
                ch == 'ذ' || ch == 'ز' || ch == 'ظ' || ch == 'ض' -> "z"
                ch == 'ر' || ch == 'ڑ' -> "r"
                ch == 'ژ' -> "zh"
                ch == 'ش' -> "sh"
                ch == 'ع' -> "a"
                ch == 'غ' -> "gh"
                ch == 'ف' -> "f"
                ch == 'ق' -> "q"
                ch == 'ک' || ch == 'ك' -> "k"
                ch == 'گ' -> "g"
                ch == 'ل' -> "l"
                ch == 'م' -> "m"
                ch == 'ن' || ch == 'ں' -> "n"
                ch == 'و' -> "o"
                ch == 'ی' || ch == 'ي' || ch == 'ے' -> "e"
                // Other Indic blocks (Bengali, Gurmukhi, Gujarati, Tamil, Telugu, Kannada, Malayalam)
                code in 0x0980..0x0D7F -> {
                    val offset = code and 0x7F
                    when (offset) {
                        0x05 -> "a"
                        0x06, 0x3E -> "aa"
                        0x07, 0x3F -> "i"
                        0x08, 0x40 -> "ee"
                        0x09, 0x41 -> "u"
                        0x0A, 0x42 -> "oo"
                        0x0F, 0x47 -> "e"
                        0x10, 0x48 -> "ai"
                        0x13, 0x4B -> "o"
                        0x14, 0x4C -> "au"
                        0x15 -> "ka"
                        0x16 -> "kha"
                        0x17 -> "ga"
                        0x18 -> "gha"
                        0x1A -> "cha"
                        0x1B -> "chha"
                        0x1C -> "ja"
                        0x1D -> "jha"
                        0x1F, 0x24 -> "ta"
                        0x20, 0x25 -> "tha"
                        0x21, 0x26 -> "da"
                        0x22, 0x27 -> "dha"
                        0x23, 0x28 -> "na"
                        0x2A -> "pa"
                        0x2B -> "pha"
                        0x2C -> "ba"
                        0x2D -> "bha"
                        0x2E -> "ma"
                        0x2F -> "ya"
                        0x30 -> "ra"
                        0x32 -> "la"
                        0x35 -> "va"
                        0x36, 0x37 -> "sha"
                        0x38 -> "sa"
                        0x39 -> "ha"
                        0x02, 0x01 -> "n"
                        0x4D -> ""
                        else -> ""
                    }
                }
                else -> ch.toString()
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    // Lightweight English phonetic / syllable-guided respelling when "English lyrics too" is chosen
    private fun phoneticEnglishLine(line: String): String {
        return line.split(Regex("""\s+""")).joinToString(" ") { phoneticEnglishWord(it) }
    }

    private fun phoneticEnglishWord(word: String): String {
        if (word.length <= 2) return word.lowercase(Locale.ENGLISH)
        val leading = word.takeWhile { !it.isLetterOrDigit() }
        val trailing = word.takeLastWhile { !it.isLetterOrDigit() }
        val core = word.substring(leading.length, (word.length - trailing.length).coerceAtLeast(leading.length))
        if (core.isEmpty()) return word

        var p = core.lowercase(Locale.ENGLISH)
            .replace("tion", "shun")
            .replace("sion", "zhun")
            .replace("ight", "ite")
            .replace("ough", "oh")
            .replace("ph", "f")
            .replace("kn", "n")
            .replace("wr", "r")
            .replace("qu", "kw")
            .replace("ck", "k")
            .replace("ee", "ee")
            .replace("oo", "oo")
        if (p.length > 3 && p.endsWith("e") && p[p.length - 2] !in "aeiouy") {
            p = p.dropLast(1)
        }
        return leading + p + trailing
    }
}
