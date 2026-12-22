package com.example.powerschedule

import com.example.powerschedule.data.EnergyUaParser
import com.example.powerschedule.data.HourCellStatus
import com.example.powerschedule.data.IntervalType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EnergyUaParserTest {

    @Test
    fun parsesPeriodItemsAndBuildsFullDay() {
        val sampleHtml = """
            <html>
              <body>
                <h1>смт. Краснокутськ, вул. Базарна</h1>
                <div class="queue-info">4 черга 2 підгрупа</div>
                <div class="date">21 грудня</div>
                <div class="periods_items">
                  <div class="periods_item outage">07:00 - 07:30</div>
                  <div class="periods_item outage">12:30 – 13:30</div>
                  <div class="periods_item outage">18:30 - 21:30</div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val result = EnergyUaParser.parse(
            html = sampleHtml,
            today = LocalDate.of(2026, 12, 21)
        )
        assertTrue(result.isSuccess)

        val schedule = result.getOrThrow()
        assertEquals("4 черга · 2 підгрупа", schedule.queueLabel)
        assertEquals("21 груд", schedule.dateLabel)
        assertEquals(3, schedule.outageIntervals.size)
        assertEquals(270, schedule.totalOutageMinutes) // 4h 30m

        val cells = schedule.buildHourlyCells()
        assertEquals(24, cells.size)
        assertEquals(HourCellStatus.ON, cells[0].status)
        assertEquals(HourCellStatus.PARTIAL_OUTAGE, cells[7].status)
        assertEquals(HourCellStatus.PARTIAL_OUTAGE, cells[12].status)
        assertEquals(HourCellStatus.PARTIAL_OUTAGE, cells[13].status)
        assertEquals(HourCellStatus.PARTIAL_OUTAGE, cells[18].status)
        assertEquals(HourCellStatus.OUTAGE, cells[19].status)
        assertEquals(HourCellStatus.OUTAGE, cells[20].status)
        assertEquals(HourCellStatus.PARTIAL_OUTAGE, cells[21].status)
        assertEquals(HourCellStatus.ON, cells[22].status)
    }

    @Test
    fun parsesDotQueueAndMergesOverlappingOutages() {
        val sampleHtml = """
            <html>
              <body>
                <p>Черга 3.1</p>
                <p>Відключення світла: 08:00 - 10:00</p>
                <p>Відключення світла: 09:30 - 11:00</p>
              </body>
            </html>
        """.trimIndent()

        val schedule = EnergyUaParser.parse(sampleHtml).getOrThrow()
        assertEquals("3 черга · 1 підгрупа", schedule.queueLabel)
        assertEquals(1, schedule.outageIntervals.size)
        assertEquals(8 * 60, schedule.outageIntervals[0].startMinutes)
        assertEquals(11 * 60, schedule.outageIntervals[0].endMinutes)
    }

    @Test
    fun parsesNoOutagesMessage() {
        val sampleHtml = """
            <html>
              <body>
                <div>Черга 4.2</div>
                <p>На сьогодні відключень не заплановано</p>
              </body>
            </html>
        """.trimIndent()

        val schedule = EnergyUaParser.parse(sampleHtml).getOrThrow()
        assertTrue(schedule.outageIntervals.isEmpty())
        assertEquals(1, schedule.intervals.size)
        assertEquals(IntervalType.ON, schedule.intervals[0].type)
    }

    @Test
    fun detectsChallengePage() {
        val html = "<html><title>Just a moment...</title><body>Checking your browser</body></html>"
        val result = EnergyUaParser.parse(html)
        assertTrue(result.isFailure)
    }

    @Test
    fun activeIntervalAndCountdownWorkCorrectly() {
        val sampleHtml = """
            <div class="periods_items">
              <div class="periods_item outage">07:00 - 07:30</div>
              <div class="periods_item outage">12:30 - 13:30</div>
              <div class="periods_item outage">18:30 - 21:30</div>
            </div>
        """.trimIndent()
        val schedule = EnergyUaParser.parse(sampleHtml).getOrThrow()
        val nowMinute = 13 * 60 + 56
        val active = schedule.activeIntervalAt(nowMinute)!!
        assertEquals(IntervalType.ON, active.type)
        assertEquals("13:30 – 18:30", active.formatRange())
        val next = schedule.nextOppositeIntervalAfter(active)!!
        assertEquals("18:30 – 21:30", next.formatRange())
    }
}
