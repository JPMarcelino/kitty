package com.jmarceli.kitty

import com.jmarceli.kitty.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LedgerTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun sub(anchor: String, cycle: Cycle = Cycle.MONTHLY, remind: Int = 3) = Sub(
        "s", "Spotify", "🎵", 0, "owner", "Owner", 1799, "EUR", cycle, d(anchor), "ABC123",
        remind, "", false, listOf("owner", "a"), listOf("owner", "a"),
    )
    private fun member(joined: String, cents: Long = 300, left: String? = null, waived: Set<String> = emptySet()) = Member(
        "a", "Ana", false, MemberState.ACTIVE, d(joined), left?.let(::d),
        listOf(ShareStep(d(joined), cents)), waived.map(::d).toSet(),
    )
    private fun pay(cents: Long, state: PayState = PayState.CONFIRMED) =
        Payment("p", "a", "Ana", cents, "mbway", "", state, "a", 0, "")

    @Test fun monthEndAnchorsKeepTheirDay() {
        val a = d("2026-01-31")
        assertEquals(d("2026-02-28"), Ledger.periodStart(a, Cycle.MONTHLY, 1))
        assertEquals(d("2026-03-31"), Ledger.periodStart(a, Cycle.MONTHLY, 2))
        assertEquals(1, Ledger.periodIndex(a, Cycle.MONTHLY, d("2026-03-30")))
        assertEquals(2, Ledger.periodIndex(a, Cycle.MONTHLY, d("2026-03-31")))
    }

    @Test fun owesFromThePeriodTheyJoinedIn() {
        val s = sub("2026-01-10")
        val dues = Ledger.dues(s, member("2026-03-15"), d("2026-05-01"))
        assertEquals(listOf(d("2026-03-10"), d("2026-04-10")), dues.map { it.start })
    }

    @Test fun upcomingDueAppearsInsideReminderWindow() {
        val s = sub("2026-01-10", remind = 3)
        val dues = Ledger.dues(s, member("2026-01-01"), d("2026-02-07"))
        assertEquals(2, dues.size)
        assertTrue(dues.last().upcoming)
    }

    @Test fun balancesAllocateOldestFirst() {
        val s = sub("2026-01-10")
        val st = Ledger.standing(s, member("2026-01-01"), listOf(pay(400), pay(100, PayState.PENDING)), d("2026-03-20"))
        assertEquals(900 - 400, st.balance)
        assertEquals(100, st.pending)
        assertTrue(st.dues[0].paid)
        assertTrue(st.dues[1].partial)
        assertEquals(Ledger.Status.OVERDUE, st.status)
    }

    @Test fun waivedAndLeftStopCounting() {
        val s = sub("2026-01-10")
        val m = member("2026-01-01", left = "2026-02-20", waived = setOf("2026-01-10"))
        val st = Ledger.standing(s, m, emptyList(), d("2026-06-01"))
        assertEquals(2, st.dues.size)
        assertEquals(300, st.balance)
    }

    @Test fun shareChangesApplyFromTheirDate() {
        val s = sub("2026-01-10")
        val m = member("2026-01-01").copy(shares = listOf(ShareStep(d("2026-01-01"), 300), ShareStep(d("2026-02-10"), 500)))
        val st = Ledger.standing(s, m, listOf(pay(800)), d("2026-02-11"))
        assertEquals(0, st.balance)
        assertEquals(Ledger.Status.SETTLED, st.status)
    }

    @Test fun parsesMoney() {
        assertEquals(425L, Money.parse("4,25"))
        assertEquals(425L, Money.parse("€ 4.25"))
        assertEquals(123456L, Money.parse("1.234,56"))
        assertEquals(1200L, Money.parse("12"))
    }
}
