package com.rootminusone8004.cardex.scan

data class ParsedCard(
    val name: String = "",
    val jobTitle: String = "",
    val company: String = "",
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val websites: List<String> = emptyList(),
    val address: String = "",
    val rawText: String = "",
)

/**
 * Extracts contact fields from recognised card text, in English and Bangla.
 *
 * Structured items (emails, phones, websites) come from patterns, after repairing the usual
 * recognition slips: letters read into numbers (O for 0, l for 1), spaces inside emails and web
 * addresses, "(at)" for "@", a dropped dot before "com", Bangla digits and labels. Name, job
 * title and company are then scored from the remaining lines using keywords in both languages,
 * text size, letter shape, and agreement with the email and web domain. The result is a
 * starting point the user reviews.
 */
object CardParser {

    // region Vocabulary

    private val TITLE_WORDS = setOf(
        "ceo", "cto", "cfo", "coo", "cmo", "cio", "vp", "svp", "evp", "gm", "agm", "dgm", "avp",
        "founder", "co-founder", "cofounder", "owner", "president", "chairman", "chairperson",
        "director", "manager", "head", "lead", "chief", "officer", "executive", "partner",
        "engineer", "developer", "designer", "architect", "consultant", "analyst", "specialist",
        "assistant", "associate", "coordinator", "advisor", "adviser", "accountant", "supervisor",
        "representative", "agent", "administrator", "secretary", "intern", "trainee", "principal",
        "professor", "lecturer", "doctor", "surgeon", "lawyer", "advocate", "attorney", "sales",
        "marketing", "operations", "senior", "junior", "sr", "jr", "deputy", "general",
        "proprietor", "programmer", "technician", "scientist", "researcher", "editor", "photographer",
        "managing", "physician", "consultant", "teacher", "instructor", "dean", "registrar",
        // Bangla
        "পরিচালক", "ব্যবস্থাপক", "ব্যবস্থাপনা", "ম্যানেজার", "প্রধান", "নির্বাহী", "কর্মকর্তা",
        "চেয়ারম্যান", "সভাপতি", "সম্পাদক", "প্রকৌশলী", "ইঞ্জিনিয়ার", "অধ্যাপক", "প্রভাষক",
        "শিক্ষক", "উপদেষ্টা", "প্রতিষ্ঠাতা", "মালিক", "স্বত্বাধিকারী", "সহকারী", "ঊর্ধ্বতন",
        "বিক্রয়", "হিসাবরক্ষক", "এমডি", "সিইও", "আইনজীবী", "অ্যাডভোকেট", "এডভোকেট", "চিকিৎসক",
        "বিশেষজ্ঞ", "উপ-পরিচালক", "উপপরিচালক", "নির্বাহী", "প্রতিনিধি", "কনসালটেন্ট", "অফিসার",
        "এক্সিকিউটিভ", "ডিরেক্টর", "প্রোপ্রাইটর", "সিনিয়র", "জুনিয়র", "মহাব্যবস্থাপক", "উপমহাব্যবস্থাপক",
    )
    private val COMPANY_WORDS = setOf(
        "ltd", "limited", "inc", "llc", "llp", "corp", "corporation", "company", "co", "group",
        "gmbh", "plc", "pvt", "pte", "sa", "ag", "bv", "technologies", "technology", "tech",
        "solutions", "systems", "industries", "enterprise", "enterprises", "associates", "bank",
        "agency", "studio", "studios", "international", "global", "services", "consulting",
        "holdings", "trading", "software", "labs", "media", "foundation", "university", "hospital",
        "clinic", "school", "college", "institute", "pharmaceuticals", "pharma", "traders",
        "corporation", "store", "stores", "garments", "textiles", "builders", "properties",
        // Bangla
        "লিমিটেড", "লিঃ", "লি", "কোম্পানি", "কোম্পানী", "গ্রুপ", "এন্টারপ্রাইজ", "এন্টারপ্রাইজেস",
        "ট্রেডার্স", "ইন্ডাস্ট্রিজ", "ব্যাংক", "ফার্মেসী", "ফার্মেসি", "হাসপাতাল", "ক্লিনিক",
        "বিশ্ববিদ্যালয়", "কলেজ", "স্কুল", "বিদ্যালয়", "ইনস্টিটিউট", "সংস্থা", "প্রতিষ্ঠান", "এজেন্সি",
        "স্টোর", "বিপণী", "ভান্ডার", "সলিউশনস", "টেকনোলজিস", "ফাউন্ডেশন", "কর্পোরেশন", "ইন্টারন্যাশনাল",
        "সার্ভিসেস", "গার্মেন্টস", "টেক্সটাইল", "বিল্ডার্স", "প্রপার্টিজ", "মিডিয়া", "ল্যাব",
    )
    private val ADDRESS_WORDS = setOf(
        "road", "rd", "street", "st", "avenue", "ave", "lane", "ln", "boulevard", "blvd", "drive",
        "house", "floor", "flr", "suite", "ste", "block", "sector", "building", "bldg", "tower",
        "plaza", "level", "unit", "apt", "po", "box", "city", "district", "zip", "highway", "hwy",
        "square", "sq", "park", "village", "post", "state", "province", "area", "colony", "nagar",
        "dhaka", "chittagong", "chattogram", "sylhet", "khulna", "rajshahi", "barisal", "rangpur",
        "gazipur", "narayanganj", "comilla", "mymensingh", "bangladesh", "india", "usa", "uk",
        "germany", "canada", "australia", "singapore", "gulshan", "banani", "dhanmondi", "uttara",
        "motijheel", "mirpur", "mohakhali", "tejgaon", "flat", "holding", "thana", "upazila",
        // Bangla
        "সড়ক", "রোড", "বাড়ি", "বাসা", "বাড়ী", "ঢাকা", "চট্টগ্রাম", "সিলেট", "খুলনা", "রাজশাহী",
        "বরিশাল", "রংপুর", "ময়মনসিংহ", "গাজীপুর", "নারায়ণগঞ্জ", "কুমিল্লা", "জেলা", "উপজেলা",
        "থানা", "ডাকঘর", "পোস্ট", "গ্রাম", "ফ্ল্যাট", "তলা", "ব্লক", "সেক্টর", "লেন", "বাজার",
        "ভবন", "টাওয়ার", "প্লাজা", "মার্কেট", "বাংলাদেশ", "গুলশান", "বনানী", "ধানমন্ডি", "উত্তরা",
        "মতিঝিল", "মিরপুর", "মহাখালী", "তেজগাঁও", "হোল্ডিং", "সিটি", "মহল্লা", "পৌরসভা",
    )
    private val NAME_PREFIXES = setOf(
        "dr", "mr", "mrs", "ms", "md", "mohammad", "mohammed", "muhammad", "engr", "eng", "prof", "sheikh",
        "মোঃ", "মো", "মোহাম্মদ", "মুহাম্মদ", "ডাঃ", "ডা", "জনাব", "বেগম", "শ্রী", "শ্রীমতী", "প্রকৌশলী",
    )
    private val FREE_MAIL = setOf(
        "gmail", "yahoo", "hotmail", "outlook", "live", "icloud", "aol", "proton", "protonmail",
        "ymail", "mail", "msn", "rocketmail", "gmx", "zoho", "yandex",
    )

    // endregion

    // region Patterns

    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}""")
    private val WEBSITE = Regex(
        """(?i)\b((?:https?://)?(?:www\.)?[a-z0-9\-]+(?:\.[a-z0-9\-]+)*\.(?:com|net|org|io|co|biz|info|edu|gov|me|app|dev|tech|xyz|ai|bd|[a-z]{2})(?:\.[a-z]{2})?(?:/[^\s]*)?)\b"""
    )
    private val PHONE = Regex("""(?:\+|00)?\d[\d\s().\-/]{5,}\d""")
    private val SHORT_HOTLINE = Regex("""\b\d{4,6}\b""")
    private val FAX = Regex("""(?i)(\bfax\b|\bf\s*[:.]|ফ্যাক্স)""")
    private val HOTLINE = Regex("""(?i)(hotline|হটলাইন)""")
    private val LABEL = Regex(
        """(?i)^\s*(tel|telephone|phone|ph|mob|mobile|cell|cell phone|m|t|p|hotline|office|o|direct|d|e-?mail|email|e|web|website|w|url|""" +
            """মোবাইল|মোবা|মো|ফোন|টেলিফোন|টেলি|হটলাইন|অফিস|ই-?মেইল|ইমেইল|ওয়েব|ওয়েবসাইট)\s*[:.\-]+\s*"""
    )
    private val ADDRESS_START = Regex("""(?i)^\s*(address|addr|add|office|location|head office|ঠিকানা|অফিস|প্রধান কার্যালয়)\s*[:.\-]\s*""")
    private val DATE = Regex("""^\d{1,2}[./\-]\d{1,2}[./\-]\d{2,4}$""")

    // endregion

    fun parse(lines: List<OcrLine>): ParsedCard {
        val clean = lines
            .map { it.copy(text = normalise(it.text)) }
            .filter { it.text.isNotEmpty() }
        val rawText = clean.filter { !it.structuredOnly }.joinToString("\n") { it.text }

        val emails = linkedSetOf<String>()
        val websites = linkedSetOf<String>()
        val phones = linkedMapOf<String, String>() // digits -> as printed
        val used = mutableSetOf<Int>()

        // Main reading first, so its version of a number wins over a second opinion's.
        val order = clean.indices.sortedBy { if (clean[it].structuredOnly) 1 else 0 }
        for (i in order) {
            var text = clean[i].text

            val emailText = repairEmail(text)
            EMAIL.findAll(emailText).forEach { m ->
                emails += m.value.lowercase().trimEnd('.')
                used += i
            }
            if (emailText.contains('@')) {
                text = EMAIL.replace(emailText, " ")
            }

            WEBSITE.findAll(repairWebsite(text)).forEach { m ->
                val v = m.value.trimEnd('.', ',', '/')
                if (looksLikeWebsite(v)) {
                    websites += v.lowercase()
                    used += i
                }
            }
            text = WEBSITE.replace(repairWebsite(text)) { if (looksLikeWebsite(it.value)) " " else it.value }

            if (FAX.containsMatchIn(text)) {
                // Fax numbers are not useful contacts; drop the line from further parsing.
                if (PHONE.containsMatchIn(repairDigits(text))) used += i
                continue
            }
            val digitsText = repairDigits(text)
            var foundPhone = false
            PHONE.findAll(digitsText).forEach { m ->
                val digits = m.value.count { it.isDigit() }
                if (digits in 7..15 && !DATE.matches(m.value.trim())) {
                    val printed = tidyPhone(m.value)
                    phones.putIfAbsent(phoneKey(printed), printed)
                    foundPhone = true
                }
            }
            if (!foundPhone && HOTLINE.containsMatchIn(text)) {
                SHORT_HOTLINE.findAll(digitsText).forEach { phones.putIfAbsent(it.value, it.value); foundPhone = true }
            }
            if (foundPhone) used += i
        }
        // Websites that only repeat an email's domain are still useful; drop exact duplicates of emails.
        val emailDomains = emails.map { it.substringAfter('@') }.toSet()
        val domainNames = (emailDomains + websites.map { siteDomain(it) })
            .map { it.substringBefore('.') }
            .filter { it.isNotBlank() && it !in FREE_MAIL }
            .toSet()

        val candidates = clean.indices.filter { it !in used && !clean[it].structuredOnly }

        // Address: lines with address vocabulary or a postcode.
        val addressIdx = candidates.filter { looksLikeAddress(clean[it].text) }
        val address = addressIdx.joinToString(", ") {
            clean[it].text.replace(ADDRESS_START, "").trim().trimEnd(',')
        }
        val rest = candidates - addressIdx.toSet()

        val titleIdx = rest
            .map { it to titleScore(clean[it].text) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first

        val companyIdx = rest
            .filter { it != titleIdx }
            .map { it to companyScore(clean[it].text, domainNames) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first

        val localParts = emails.map { it.substringBefore('@').filter(Char::isLetter) }
        val nameIdx = rest
            .filter { it != titleIdx && it != companyIdx }
            .map { it to nameScore(clean[it], clean, localParts, domainNames) }
            .filter { it.second > 0f }
            .maxByOrNull { it.second }?.first

        val company = companyIdx?.let { clean[it].text }
            ?: companyFromDomain(emails.firstOrNull())
            ?: ""

        return ParsedCard(
            name = nameIdx?.let { tidyName(stripLabel(clean[it].text)) } ?: "",
            jobTitle = titleIdx?.let { clean[it].text } ?: "",
            company = company,
            phones = phones.values.toList(),
            emails = emails.toList(),
            websites = websites.filter { site -> emails.none { it == site } }.toList(),
            address = address,
            rawText = rawText,
        )
    }

    // region Repairs

    /** Bangla digits to ASCII, unusual spaces and look-alike punctuation to plain ones. */
    fun normalise(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            sb.append(
                when (c) {
                    in '০'..'৯' -> '0' + (c - '০')
                    '＠' -> '@'
                    '：' -> ':'
                    '．', '。' -> '.'
                    '，' -> ','
                    '–', '—', '‒' -> '-'
                    ' ', ' ', ' ' -> ' '
                    else -> c
                }
            )
        }
        return sb.toString().replace(Regex("""\s+"""), " ").trim()
    }

    /** Repairs a line that holds an email: "(at)", spaces around "@" and ".", "gmailcom". */
    private fun repairEmail(text: String): String {
        var t = text
            .replace(Regex("""(?i)\s*[(\[{]\s*at\s*[)\]}]\s*"""), "@")
            .replace(Regex("""(?i)\s*[(\[{]\s*dot\s*[)\]}]\s*"""), ".")
        if (!t.contains('@')) return text
        // Drop a leading label such as "E-mail:" so it doesn't fuse with the address.
        t = t.replace(LABEL, "")
        t = t.replace(Regex("""\s*@\s*"""), "@")
        // OCR puts spaces around dots: "jane . doe" -> "jane.doe".
        t = t.replace(Regex("""(?<=[A-Za-z0-9])\s*\.\s*(?=[A-Za-z0-9])"""), ".")
        // ...and reads dots in the domain as commas: "@acme,com" -> "@acme.com".
        while (true) {
            val fixed = t.replace(Regex("""(@[A-Za-z0-9.\-]+)\s*,\s*(?=[A-Za-z]{2,})"""), "$1.")
            if (fixed == t) break
            t = fixed
        }
        // "gmailcom" -> "gmail.com" for well-known providers and common endings.
        t = t.replace(Regex("""(?i)@(gmail|yahoo|hotmail|outlook|live|icloud|ymail|aol|msn)(com)\b""")) { m ->
            "@${m.groupValues[1]}.${m.groupValues[2]}"
        }
        return t
    }

    /** "www . acme . com" and "www,acme,com" back to "www.acme.com". */
    private fun repairWebsite(text: String): String {
        if (!Regex("""(?i)\bwww\b|https?:""").containsMatchIn(text)) return text
        return text.replace(Regex("""(?i)(www|https?://\S*?)\s*[.,]\s*""")) { "${it.groupValues[1]}." }
            .replace(Regex("""(?i)(?<=www\.)([a-z0-9\-]+)\s*[.,]\s*(?=[a-z]{2,})""")) { "${it.groupValues[1]}." }
            .replace(Regex("""(?i)(?<=\.[a-z]{2,3})\s*[.,]\s*(?=[a-z]{2}\b)"""), ".")
    }

    /**
     * Inside runs that are mostly digits, turns letters OCR confuses with digits back into
     * digits ("+88O 17l2-345678" -> "+880 1712-345678").
     */
    private fun repairDigits(text: String): String =
        text.replace(Regex("""[+(]?[\dOoIlSB|][\dOoIlSB|\s().\-/]{5,}[\dOoIlSB|]""")) { m ->
            val v = m.value
            val digits = v.count { it.isDigit() }
            val confusable = v.count { it in "OoIlSB|" }
            if (digits >= 5 && digits >= confusable * 3) {
                v.map {
                    when (it) {
                        'O', 'o' -> '0'
                        'I', 'l', '|' -> '1'
                        'S' -> '5'
                        'B' -> '8'
                        else -> it
                    }
                }.joinToString("")
            } else v
        }

    private fun tidyPhone(v: String): String =
        v.replace(Regex("""\s+"""), " ").trim().trimEnd('-', '/', '.').trim()

    /** Same number regardless of formatting; "+880 1712..." and "01712..." match. */
    private fun phoneKey(v: String): String {
        val d = v.filter { it.isDigit() }
        return when {
            d.startsWith("880") && d.length >= 12 -> d.substring(2)
            d.startsWith("00880") -> d.substring(4)
            else -> d
        }
    }

    private fun stripLabel(text: String) = text.replace(Regex("""(?i)^\s*(name|নাম)\s*[:.\-]\s*"""), "")

    // endregion

    // region Scoring

    /** Words in either script: letters with their combining marks (Bangla vowel signs). */
    private fun words(text: String): List<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{M}\-]+""")).map { it.trim('-') }.filter { it.isNotEmpty() }

    private fun isLetterLike(c: Char) = c.isLetter() || Character.getType(c).let {
        it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun looksLikeWebsite(v: String): Boolean {
        val lower = v.lowercase()
        if ('@' in lower) return false
        // Plain "word.xx" matches too much OCR noise; require a web hint or a common ending.
        return lower.startsWith("http") || lower.startsWith("www.") ||
            Regex("""\.(com|net|org|io|co|biz|info|app|dev|tech|ai|xyz|bd)(\.[a-z]{2})?(/.*)?$""").containsMatchIn(lower)
    }

    private fun siteDomain(site: String): String =
        site.lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')

    private fun looksLikeAddress(text: String): Boolean {
        if (ADDRESS_START.containsMatchIn(text)) return true
        val w = words(text)
        val hits = w.count { it in ADDRESS_WORDS }
        val hasNumber = text.any { it.isDigit() }
        return hits >= 2 || (hits >= 1 && hasNumber) ||
            text.contains(Regex("""(?i)\bp\.?\s?o\.?\s?box\b"""))
    }

    private fun titleScore(text: String): Int {
        if (text.any { it.isDigit() }) return 0
        val w = words(text)
        if (w.isEmpty() || w.size > 8) return 0
        return w.count { it in TITLE_WORDS } * 2 - (if (w.any { it in COMPANY_WORDS }) 1 else 0)
    }

    private fun squash(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private fun companyScore(text: String, domains: Set<String>): Int {
        val w = words(text)
        if (w.isEmpty() || w.size > 9) return 0
        var score = w.count { it in COMPANY_WORDS } * 2 + (if (text.contains('&')) 1 else 0)
        val s = squash(text)
        if (s.length >= 3 && domains.any { d -> d.length >= 3 && (s.contains(d) || d.contains(s)) }) score += 3
        return score
    }

    private fun nameScore(line: OcrLine, all: List<OcrLine>, localParts: List<String>, domains: Set<String>): Float {
        val text = stripLabel(line.text)
        if (text.any { it.isDigit() } || text.contains('@') || text.contains('/')) return 0f
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.size !in 2..5) return 0f
        val letters = text.count { isLetterLike(it) }
        if (letters < 4 || letters < text.count { !it.isWhitespace() } * 0.8) return 0f
        val w = words(text)
        if (w.any { it in COMPANY_WORDS || it in ADDRESS_WORDS }) return 0f
        // The company's own name, matched by the web/email domain, isn't a person.
        val s = squash(text)
        if (domains.any { d -> d.length >= 4 && (s.contains(d) || d.contains(s)) }) return 0f

        var score = 1f
        val cased = tokens.filter { t -> t.first().isLetter() && t.first().uppercaseChar() != t.first().lowercaseChar() }
        score += if (cased.isEmpty()) 0.6f else cased.count { it.first().isUpperCase() }.toFloat() / cased.size
        if (tokens.size in 2..3) score += 0.5f
        if (w.any { it.trimEnd('.', ':', 'ঃ') in NAME_PREFIXES || it in NAME_PREFIXES }) score += 0.5f
        // The email's local part often spells the name: "jane.doe@" or "jdoe@".
        val latin = s.filter { it in 'a'..'z' }
        if (latin.length >= 4 && localParts.any { lp -> lp.length >= 3 && sharesRun(latin, lp, 4) }) score += 1.5f
        // Larger text tends to be the name (the company logo is usually not read as a line).
        val maxHeight = all.filter { !it.structuredOnly }.maxOfOrNull { it.height } ?: 0f
        if (maxHeight > 0f) score += 1.5f * (line.height / maxHeight)
        return score
    }

    /** True when [a] and [b] share a run of at least [n] letters (or one contains the other). */
    private fun sharesRun(a: String, b: String, n: Int): Boolean {
        if (a.contains(b) || b.contains(a)) return true
        if (b.length < n) return false
        for (i in 0..b.length - n) if (a.contains(b.substring(i, i + n))) return true
        return false
    }

    private fun tidyName(text: String): String =
        if (text.any { it in 'A'..'Z' } && text == text.uppercase()) {
            text.lowercase().split(' ').joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        } else text

    private fun companyFromDomain(email: String?): String? {
        val domain = email?.substringAfter('@')?.substringBefore('.') ?: return null
        if (domain in FREE_MAIL || domain.isBlank()) return null
        return domain.replaceFirstChar { it.uppercase() }
    }

    // endregion
}
