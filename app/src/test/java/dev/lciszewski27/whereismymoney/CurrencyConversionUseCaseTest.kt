package dev.lciszewski27.whereismymoney

import dev.lciszewski27.whereismymoney.domain.model.ExchangeRate
import dev.lciszewski27.whereismymoney.domain.usecase.CurrencyConversionUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CurrencyConversionUseCaseTest {

    private val engine = CurrencyConversionUseCase()

    @Test
    fun convert_sameCurrency_isIdentity() {
        assertEquals(1234L, engine.convert(1234L, "PLN", "PLN"))
    }

    @Test
    fun convert_withoutRate_returnsNullNotOneToOne() {
        // 100 EUR must never silently become 100 PLN just because no rate
        // is configured: null = "cannot convert", callers bucket it apart.
        assertNull(engine.convert(1000L, "EUR", "PLN"))
        assertNull(engine.convert(1000L, "PLN", "EUR"))
    }

    @Test
    fun convert_jpyScaleFourToTwoDecimals() {
        // 1000 JPY (scale 1) at 0.025 PLN/JPY = 25 PLN = 2500 PLN cents.
        engine.setRate("JPY", "PLN", 0.025)
        assertEquals(2500L, engine.convert(1000L, "JPY", "PLN"))
        // And back: 2500 PLN cents = 25 PLN = 1000 JPY.
        assertEquals(1000L, engine.convert(2500L, "PLN", "JPY"))
    }

    @Test
    fun convert_roundsFractionalMinorUnits() {
        engine.setRate("EUR", "PLN", 4.567)
        // 3.33 EUR * 4.567 = 15.20811 PLN -> 1521 cents (rounded, not truncated).
        assertEquals(1521L, engine.convert(333L, "EUR", "PLN"))
        engine.setRate("USD", "PLN", 2.5)
        // 1.01 USD * 2.5 = 2.525 PLN -> 253 cents (half rounds up).
        assertEquals(253L, engine.convert(101L, "USD", "PLN"))
    }

    @Test
    fun convert_missingRateInOneDirectionOnly() {
        engine.setRate("EUR", "PLN", 4.5)
        assertEquals(4500L, engine.convert(1000L, "EUR", "PLN"))
        // No USD rate in either direction.
        assertNull(engine.convert(1000L, "USD", "PLN"))
        assertNull(engine.convert(1000L, "PLN", "USD"))
        assertNull(engine.convert(1000L, "EUR", "USD"))
    }

    @Test
    fun convert_usesConfiguredRate() {
        engine.setRate("EUR", "PLN", 4.5)
        assertEquals(4500L, engine.convert(1000L, "EUR", "PLN"))
    }

    @Test
    fun convert_usesInverseRateWhenOnlyReverseConfigured() {
        engine.setRate("EUR", "PLN", 4.0)
        assertEquals(250L, engine.convert(1000L, "PLN", "EUR"))
    }

    @Test
    fun findRate_returnsNullWhenAbsent() {
        assertNull(engine.findRate("USD", "PLN"))
    }

    @Test
    fun setRate_replacesExistingPair() {
        engine.setRate("EUR", "PLN", 4.0)
        engine.setRate("EUR", "PLN", 5.0)
        assertEquals(5000L, engine.convert(1000L, "EUR", "PLN"))
        assertEquals(1, engine.getAllRates().size)
    }

    @Test
    fun setRate_ignoresInvalidInput() {
        engine.setRate("EUR", "PLN", 0.0)
        engine.setRate("EUR", "PLN", -2.0)
        engine.setRate("EUR", "PLN", Double.NaN)
        engine.setRate("EUR", "EUR", 2.0)
        assertEquals(0, engine.getAllRates().size)
    }

    @Test
    fun removeRate_dropsPair() {
        engine.setRate("EUR", "PLN", 4.0)
        engine.removeRate("EUR", "PLN")
        assertNull(engine.findRate("EUR", "PLN"))
    }

    @Test
    fun syncRates_replacesTableAndSkipsInvalidEntries() {
        engine.setRate("USD", "PLN", 3.0)
        engine.syncRates(
            listOf(
                ExchangeRate("EUR", "PLN", 4.0),
                ExchangeRate("GBP", "PLN", 5.0),
                ExchangeRate("CHF", "PLN", 0.0),
                ExchangeRate("JPY", "JPY", 1.0)
            )
        )
        assertNull(engine.findRate("USD", "PLN"))
        assertEquals(4000L, engine.convert(1000L, "EUR", "PLN"))
        assertEquals(5000L, engine.convert(1000L, "GBP", "PLN"))
        assertNull(engine.findRate("CHF", "PLN"))
        assertEquals(2, engine.getAllRates().size)
    }

    @Test
    fun syncRates_lastDuplicateWins() {
        engine.syncRates(
            listOf(
                ExchangeRate("EUR", "PLN", 4.0),
                ExchangeRate("EUR", "PLN", 4.5)
            )
        )
        assertEquals(4500L, engine.convert(1000L, "EUR", "PLN"))
        assertEquals(1, engine.getAllRates().size)
    }

    /**
     * syncRates rewrites the table from the app-level collector while
     * convert runs inside Room flow combinators on IO threads. Readers must
     * never observe a half-cleared table (which silently degrades every
     * total to 1:1) nor throw a ConcurrentModificationException.
     */
    @Test
    fun concurrentSyncAndConvert_neverSeesHalfClearedTable() {
        val rates = listOf(ExchangeRate("EUR", "PLN", 4.0), ExchangeRate("GBP", "PLN", 5.0))
        engine.syncRates(rates)

        val done = AtomicBoolean(false)
        val failure = AtomicBoolean(false)
        val start = CountDownLatch(1)

        val reader = Thread {
            start.await()
            while (!done.get()) {
                try {
                    // With a complete table, every conversion is exact.
                    if (engine.convert(1000L, "EUR", "PLN") != 4000L ||
                        engine.convert(1000L, "GBP", "PLN") != 5000L
                    ) {
                        failure.set(true)
                    }
                } catch (e: Throwable) {
                    failure.set(true)
                }
            }
        }

        val writer = Thread {
            start.await()
            while (!done.get()) {
                engine.syncRates(rates)
            }
        }

        reader.start()
        writer.start()
        start.countDown()
        Thread.sleep(200)
        done.set(true)
        reader.join(TimeUnit.SECONDS.toMillis(5))
        writer.join(TimeUnit.SECONDS.toMillis(5))

        assertEquals("readers must never see a partially synced rate table", false, failure.get())
    }
}