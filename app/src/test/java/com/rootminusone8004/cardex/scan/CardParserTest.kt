package com.rootminusone8004.cardex.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardParserTest {

    private fun lines(vararg l: Pair<String, Float>) = l.map { OcrLine(it.first, it.second) }

    @Test
    fun typicalCard() {
        val card = CardParser.parse(
            lines(
                "Acme Technologies Ltd." to 0.08f,
                "JANE DOE" to 0.07f,
                "Senior Software Engineer" to 0.04f,
                "Mobile: +880 1712-345678" to 0.03f,
                "Tel: 02 9876 5432" to 0.03f,
                "Fax: 02 9876 5433" to 0.03f,
                "jane.doe@acme.com" to 0.03f,
                "www.acme.com" to 0.03f,
                "House 12, Road 5, Dhanmondi" to 0.03f,
                "Dhaka 1209, Bangladesh" to 0.03f,
            )
        )
        assertEquals("Jane Doe", card.name)
        assertEquals("Senior Software Engineer", card.jobTitle)
        assertEquals("Acme Technologies Ltd.", card.company)
        assertEquals(listOf("+880 1712-345678", "02 9876 5432"), card.phones)
        assertEquals(listOf("jane.doe@acme.com"), card.emails)
        assertEquals(listOf("www.acme.com"), card.websites)
        assertEquals("House 12, Road 5, Dhanmondi, Dhaka 1209, Bangladesh", card.address)
    }

    @Test
    fun namePrefixIsNotTakenAsTitle() {
        val card = CardParser.parse(
            lines(
                "Md. Karim Hossain" to 0.07f,
                "Managing Director" to 0.04f,
                "karim@brightpath.io" to 0.03f,
                "+1 (415) 555-0134" to 0.03f,
            )
        )
        assertEquals("Md. Karim Hossain", card.name)
        assertEquals("Managing Director", card.jobTitle)
        assertEquals("Brightpath", card.company) // falls back to email domain
        assertEquals(listOf("+1 (415) 555-0134"), card.phones)
        assertTrue(card.websites.isEmpty())
    }

    @Test
    fun freeMailDomainIsNotACompany() {
        val card = CardParser.parse(lines("John Smith" to 0.05f, "john.smith@gmail.com" to 0.03f))
        assertEquals("", card.company)
        assertEquals("John Smith", card.name)
    }

    @Test
    fun datesAreNotPhones() {
        val card = CardParser.parse(lines("Est. 12/05/2019" to 0.02f))
        assertTrue(card.phones.isEmpty())
    }

    @Test
    fun banglaCard() {
        val card = CardParser.parse(
            lines(
                "রহিম ট্রেডার্স লিমিটেড" to 0.06f,
                "মোঃ রহিম উদ্দিন" to 0.07f,
                "ব্যবস্থাপনা পরিচালক" to 0.04f,
                "মোবাইল: ০১৭১২-৩৪৫৬৭৮" to 0.03f,
                "ফ্যাক্স: ০২-৯৮৭৬৫৪৩" to 0.03f,
                "ইমেইল: rahim@rahimtraders.com" to 0.03f,
                "বাড়ি ১২, রোড ৫, ধানমন্ডি, ঢাকা-১২০৯" to 0.03f,
            )
        )
        assertEquals("মোঃ রহিম উদ্দিন", card.name)
        assertEquals("ব্যবস্থাপনা পরিচালক", card.jobTitle)
        assertEquals("রহিম ট্রেডার্স লিমিটেড", card.company)
        assertEquals(listOf("01712-345678"), card.phones)
        assertEquals(listOf("rahim@rahimtraders.com"), card.emails)
        assertEquals("বাড়ি 12, রোড 5, ধানমন্ডি, ঢাকা-1209", card.address)
    }

    @Test
    fun bilingualCardKeepsOneOfEachNumber() {
        val card = CardParser.parse(
            listOf(
                OcrLine("Karim Hossain", 0.07f),
                OcrLine("করিম হোসেন", 0.05f),
                OcrLine("Senior Executive, Sales", 0.04f),
                OcrLine("Mobile: +880 1819-123456", 0.03f),
                // The same number read again from the Bangla side and by the second pass.
                OcrLine("মোবাইল: ০১৮১৯-১২৩৪৫৬", 0.03f),
                OcrLine("+88 01819 123456", 0.03f, structuredOnly = true),
                OcrLine("karim@abcbank.com.bd", 0.03f),
            )
        )
        assertEquals("Karim Hossain", card.name)
        assertEquals("Senior Executive, Sales", card.jobTitle)
        assertEquals(listOf("+880 1819-123456"), card.phones)
        assertEquals("Abcbank", card.company)
    }

    @Test
    fun repairsTypicalRecognitionSlips() {
        val card = CardParser.parse(
            lines(
                "JOHN SMITH" to 0.07f,
                "Mobile: +88O 17l2-345678" to 0.03f,
                "E-mail : john . smith @ gmailcom" to 0.03f,
                "www . brightpath . io" to 0.03f,
            )
        )
        assertEquals("John Smith", card.name)
        assertEquals(listOf("+880 1712-345678"), card.phones)
        assertEquals(listOf("john.smith@gmail.com"), card.emails)
        assertEquals(listOf("www.brightpath.io"), card.websites)
    }

    @Test
    fun atInBracketsAndCommasInTheDomain() {
        val card = CardParser.parse(lines("Contact: sara(at)orbit,com,bd" to 0.03f))
        assertEquals(listOf("sara@orbit.com.bd"), card.emails)
    }

    @Test
    fun companyFoundThroughTheEmailDomainNotTakenAsAName() {
        val card = CardParser.parse(
            lines(
                "Bright Path" to 0.09f,
                "John Smith" to 0.05f,
                "Product Designer" to 0.035f,
                "john@brightpath.io" to 0.03f,
            )
        )
        assertEquals("Bright Path", card.company)
        assertEquals("John Smith", card.name)
    }

    @Test
    fun secondOpinionLinesNeverBecomeTheName() {
        val card = CardParser.parse(
            listOf(
                OcrLine("Nusrat Jahan", 0.05f),
                OcrLine("Gibberish Line Here", 0.09f, structuredOnly = true),
                OcrLine("nusrat@example.org", 0.03f, structuredOnly = true),
            )
        )
        assertEquals("Nusrat Jahan", card.name)
        assertEquals(listOf("nusrat@example.org"), card.emails)
    }

    @Test
    fun hotlineShortCode() {
        val card = CardParser.parse(lines("Hotline: 16247" to 0.03f))
        assertEquals(listOf("16247"), card.phones)
    }
}
