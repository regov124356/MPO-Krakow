package pl.necek.wywoz

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class LiveApiTest {

    @Test
    fun printsCertificateChain() {
        assumeTrue(System.getenv("LIVE_API") == "1")
        val process = ProcessBuilder("bash", File("src/test/resources/certs.sh").absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        println("----- CERTYFIKATY -----\n$output\n-----------------------")
    }

    @Test
    fun webAppParsesRealPdf() {
        assumeTrue(System.getenv("LIVE_API") == "1")
        val process = ProcessBuilder("bash", File("src/test/resources/webcheck.sh").absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        println("----- WEB APP -----\n$output\n-------------------")
    }

    @Test
    fun downloadsAndParsesRealSchedule() {
        assumeTrue(System.getenv("LIVE_API") == "1")
        val street = System.getenv("TEST_STREET") ?: "Romanowicza"
        val number = System.getenv("TEST_NUMBER") ?: "1 DM"

        val streets = MpoApi.streets()
        println("Liczba ulic: ${streets.size}")
        val ids = streets[street] ?: error("Nie znaleziono ulicy $street")

        val numbers = MpoApi.numbers(ids)
        println("Numery dla $street: ${numbers.take(30).joinToString { it.name }}")
        val item = numbers.firstOrNull { it.name == number } ?: error("Nie znaleziono numeru $number")

        val text = PDDocument.load(MpoApi.pdf(item.id)).use { PDFTextStripper().getText(it) }
        println("----- TEKST PDF -----\n$text\n---------------------")

        val pickups = ScheduleParser.parse(text)
        pickups.forEach { println("${it.date}  ${it.types.joinToString(", ")}") }
        assertTrue("Parser nie znalazł żadnych terminów", pickups.isNotEmpty())
    }
}
