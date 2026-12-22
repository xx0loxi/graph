package com.example.powerschedule

import com.example.powerschedule.data.TelegramScheduleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TelegramScheduleParserTest {

    @Test
    fun parsesRealKrasnokutskNewsPostsAndFiltersNoise() {
        val sampleHtml = """
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3543">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼💡Завтра, 21 грудня будемо без світла з 11:30-15:30.<br/><br/>🔃Поділись зі знайомими та рідними.<br/><br/>🔵@krasnokutsk_news</div>
                <time datetime="2026-12-20T19:14:48+00:00"></time>
              </div>
            </div>
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3544">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼️~3х ударних БпЛА в напрямку Краснокутська, обережно!</div>
                <time datetime="2026-12-20T21:17:49+00:00"></time>
              </div>
            </div>
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3549">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼💡Очікуємо на повернення світла приблизно о 15:30.</div>
                <time datetime="2026-12-21T10:15:15+00:00"></time>
              </div>
            </div>
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3551">
                <div class="tgme_widget_message_text js-message_text" dir="auto">❗️ У Краснокутську відкрили СПІЛЬНУ ЗАКУПІВЛЮ люксової парфумерії! ЗИ ЗНИЖКОЮ ДО 85%!</div>
                <time datetime="2026-12-21T18:00:05+00:00"></time>
              </div>
            </div>
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3552">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼💡Завтра, 22 грудня будемо без світла з 08:00-12:30.<br/><br/>🔵@krasnokutsk_news</div>
                <time datetime="2026-12-21T18:20:10+00:00"></time>
              </div>
            </div>
        """.trimIndent()

        val result = TelegramScheduleParser.parseChannelHtml(
            html = sampleHtml,
            today = LocalDate.of(2026, 12, 21)
        )
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()

        // 3 power posts matched (3543, 3549, 3552); drone & perfume ad ignored
        assertEquals(3, parsed.matchedPostsCount)

        val today = parsed.todaySchedule
        assertNotNull(today)
        assertEquals(1, today!!.outageIntervals.size)
        assertEquals("11:30 – 15:30", today.outageIntervals[0].formatRange())

        val tomorrow = parsed.tomorrowSchedule
        assertNotNull(tomorrow)
        assertEquals(1, tomorrow!!.outageIntervals.size)
        assertEquals("08:00 – 12:30", tomorrow.outageIntervals[0].formatRange())
        assertTrue(tomorrow.isPartialForecast)
        val tomorrowCells = tomorrow.buildHourlyCells()
        assertEquals(com.example.powerschedule.data.HourCellStatus.PARTIAL_OUTAGE, tomorrowCells[12].status)
        assertEquals(com.example.powerschedule.data.HourCellStatus.UNKNOWN, tomorrowCells[13].status)
        assertEquals(com.example.powerschedule.data.HourCellStatus.UNKNOWN, tomorrowCells[23].status)

        assertEquals(3, parsed.changelog.size)
        assertFalse(parsed.changelog.any { it.title.contains("БпЛА") || it.title.contains("парфумер") })
    }

    @Test
    fun parsesMultipleOutageRangesInOnePost() {
        val sampleHtml = """
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3536">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼💡Завтра, 19 грудня будемо без світла з 07:00-14:00, 17:30-21:00.</div>
                <time datetime="2026-12-18T18:30:24+00:00"></time>
              </div>
            </div>
        """.trimIndent()

        val parsed = TelegramScheduleParser.parseChannelHtml(
            html = sampleHtml,
            today = LocalDate.of(2026, 12, 19)
        ).getOrThrow()

        val today = parsed.todaySchedule!!
        assertEquals(2, today.outageIntervals.size)
        assertEquals("07:00 – 14:00", today.outageIntervals[0].formatRange())
        assertEquals("17:30 – 21:00", today.outageIntervals[1].formatRange())
    }

    @Test
    fun parsesFreshOperationalReturnNotice() {
        val nowInstant = java.time.Instant.parse("2026-12-21T10:25:00Z")
        val sampleHtml = """
            <div class="tgme_widget_message_wrap js-widget_message_wrap">
              <div class="tgme_widget_message" data-post="krasnokutsk_news/3549">
                <div class="tgme_widget_message_text js-message_text" dir="auto">‼💡Очікуємо на повернення світла приблизно о 15:30.<br/><br/>🔵@krasnokutsk_news</div>
                <time datetime="2026-12-21T10:15:15+00:00"></time>
              </div>
            </div>
        """.trimIndent()

        val parsed = TelegramScheduleParser.parseChannelHtml(
            html = sampleHtml,
            nowMillis = nowInstant.toEpochMilli(),
            today = LocalDate.of(2026, 12, 21)
        ).getOrThrow()

        assertNotNull(parsed.liveNotice)
        assertTrue(parsed.liveNotice!!.isPowerReturning)
        assertTrue(parsed.liveNotice!!.text.contains("15:30"))
        assertEquals(1, parsed.changelog.size)
    }
}
