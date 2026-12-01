package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.File

/**
 * Розбір звіту 1С ядром на Rust дає той самий результат, що й Kotlin-розбір (NetworkStockParser), — і швидше.
 * Потрібне зібране ядро для ПК: `cd core && cargo build --release --lib`.
 * Замір на файлі розміру реального звіту: CHUDO_BENCH=1 ./gradlew :app:testDebugUnitTest --tests '*RustStockReportTest*'
 */
class RustStockReportTest {
    companion object {
        private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/Cargo.toml").exists() }
        private val lib = File(root, "core/target/release")

        @BeforeClass @JvmStatic fun setUp() {
            System.setProperty("jna.library.path", lib.absolutePath)
            Xlsx.newParser = { KXmlParser() }
        }
    }

    /** Ядро для ПК зібране й завантажується (Windows із Smart App Control може заборонити щойно зібрану бібліотеку — тоді пропускаємо). */
    private fun coreBuilt() = lib.listFiles().orEmpty().any { it.name.startsWith("chudo_core.") || it.name.startsWith("libchudo_core.") } &&
        runCatching { uniffi.chudo_core.internalEan13("x") }.isSuccess

    private fun kotlin(file: File) = NetworkStockParser.parse({ file.inputStream() })

    private fun same(expected: NetworkStock, actual: NetworkStock) {
        assertEquals(expected.stores, actual.stores)
        assertEquals(expected.noBarcode, actual.noBarcode)
        assertEquals(expected.items.keys, actual.items.keys)
        for ((bc, item) in expected.items) assertEquals("штрихкод $bc", item, actual.items[bc])
    }

    @Test fun sameResultAsKotlin() {
        assumeTrue(coreBuilt())
        val stores = listOf("ЧО 22 Київ (ТЦ «Ocean Plaza»)", "ЧО 62 Одеса (ТРЦ Острів)", "ЧО 7 Біла Церква ТЦ Гермес", "ЧО 22 Київ дубль")
        val rows = Report1C.report(
            stores,
            listOf(
                Triple("Лялька \"Барбі\", рожева & біла, BOC000001, 42233", listOf("4820000000001", "4820000000001"), listOf(3, "2,5")),
                Triple("М'яч <гумовий>, BOC000002", listOf(null, 4.820000000002E12), listOf(null, 1)),
                Triple("Без штрихкоду, BOC000003", listOf(null, null), listOf(5, null)),
                Triple("Нуль всюди, BOC000004", listOf("4820000000004"), listOf(0, 0)),
                Triple("Лялька \"Барбі\", рожева & біла, BOC000001, 42233", listOf("4820000000001"), listOf(1)),
                Triple("Пазл, ODR000005,", listOf(null, null, "4820000000005", "4820000000005"), listOf(null, null, "1 000", 2)),
            ),
        )
        val file = File.createTempFile("rust-report", ".xlsx")
        try {
            file.writeBytes(Report1C.xlsx(rows))
            val expected = kotlin(file)
            val actual = RustStockReport.parse(file)
            same(expected, actual)
            assertEquals(3, actual.items.size)
            assertEquals(mapOf("22" to 4.0, "62" to 2.5), actual.items["4820000000001"]!!.q)
        } finally {
            file.delete()
        }
    }

    @Test fun errorsInUkrainian() {
        assumeTrue(coreBuilt())
        val file = File.createTempFile("not-xlsx", ".xlsx")
        try {
            file.writeText("Звичайний текст")
            val e = runCatching { RustStockReport.parse(file) }.exceptionOrNull()
            assertTrue(e is StockFileException && e.message!!.contains(".xlsx"))
            file.writeBytes(Report1C.xlsx(listOf(listOf("Щось інше"))))
            val header = runCatching { RustStockReport.parse(file) }.exceptionOrNull()
            assertTrue(header is StockFileException && header.message!!.contains("шапку звіту"))
        } finally {
            file.delete()
        }
    }

    @Test fun fullSizeSpeed() {
        assumeTrue(coreBuilt() && System.getenv("CHUDO_BENCH") != null)
        val stores = (1..46).map { "ЧО %02d Місто$it (ТЦ «Центр $it»)".format(it) }
        val file = File.createTempFile("network-stock", ".xlsx")
        try {
            val rows = sequence {
                yieldAll(Report1C.report(stores, emptyList(), total = false))
                for (i in 1..23_780) {
                    val bc = (4_820_000_000_000L + i).toString()
                    yield(listOf<Any?>(i, "Товар $i, з комою, \"лапки\", BOC%06d, %d".format(i, 10_000 + i)) +
                        (0 until 46).flatMap { k -> listOf(bc, if ((i + k) % 3 == 0) null else (i + k) % 7) })
                }
            }
            file.outputStream().buffered().use { Report1C.write(rows, it) }
            System.getenv("CHUDO_BENCH_OUT")?.let { file.copyTo(File(it), overwrite = true) }
            // Прогрів обох (JIT, завантаження бібліотеки), потім по три заміри — беремо найкращий.
            kotlin(file); RustStockReport.parse(file)
            fun best(run: () -> NetworkStock): Pair<Long, NetworkStock> {
                var result: NetworkStock? = null
                val ms = (1..3).minOf { val t = System.nanoTime(); result = run(); (System.nanoTime() - t) / 1_000_000 }
                return ms to result!!
            }
            val (kt, expected) = best { kotlin(file) }
            val (rs, actual) = best { RustStockReport.parse(file) }
            same(expected, actual)
            println("BENCH file=${file.length() / 1024 / 1024} MB items=${actual.items.size} kotlin=$kt ms rust=$rs ms (×%.1f)".format(kt.toDouble() / rs))
        } finally {
            file.delete()
        }
    }
}
