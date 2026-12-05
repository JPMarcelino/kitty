package com.jmarceli.kitty.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Everything money-related is derived, never stored: dues come from the subscription's
 * cycle and each member's share history, balances from dues minus confirmed payments.
 * That keeps every phone in agreement without a server doing bookkeeping.
 */
object Ledger {
    /** Days after a billing date before an unpaid share counts as overdue. */
    const val GRACE_DAYS = 3L

    fun periodStart(anchor: LocalDate, cycle: Cycle, k: Long): LocalDate = when (cycle) {
        Cycle.WEEKLY -> anchor.plusWeeks(k)
        Cycle.MONTHLY -> anchor.plusMonths(k)
        Cycle.YEARLY -> anchor.plusYears(k)
    }

    /** Index of the period containing [day] (the latest start on or before it); 0 if before the anchor. */
    fun periodIndex(anchor: LocalDate, cycle: Cycle, day: LocalDate): Long {
        if (!day.isAfter(anchor)) return 0
        var k = when (cycle) {
            Cycle.WEEKLY -> ChronoUnit.WEEKS.between(anchor, day)
            Cycle.MONTHLY -> ChronoUnit.MONTHS.between(anchor, day)
            Cycle.YEARLY -> ChronoUnit.YEARS.between(anchor, day)
        }
        while (k > 0 && periodStart(anchor, cycle, k).isAfter(day)) k--
        while (!periodStart(anchor, cycle, k + 1).isAfter(day)) k++
        return k
    }

    fun nextBilling(sub: Sub, today: LocalDate = LocalDate.now()): LocalDate {
        if (!today.isAfter(sub.anchor)) return sub.anchor
        val k = periodIndex(sub.anchor, sub.cycle, today)
        val s = periodStart(sub.anchor, sub.cycle, k)
        return if (s == today) s else periodStart(sub.anchor, sub.cycle, k + 1)
    }

    fun currentPeriodStart(sub: Sub, today: LocalDate = LocalDate.now()): LocalDate =
        if (today.isBefore(sub.anchor)) sub.anchor
        else periodStart(sub.anchor, sub.cycle, periodIndex(sub.anchor, sub.cycle, today))

    data class Due(
        val start: LocalDate,
        val amount: Long,
        val waived: Boolean,
        /** How much of it confirmed payments cover (FIFO, oldest first). */
        val covered: Long = 0,
        val upcoming: Boolean = false,
    ) {
        val paid get() = waived || covered >= amount
        val partial get() = !paid && covered > 0
    }

    /**
     * Dues for a non-owner member, oldest first. A member owes from the period they joined
     * in, up to the period containing the day they left, and one upcoming period once it is
     * within the reminder window (so people can pay ahead).
     */
    fun dues(sub: Sub, m: Member, today: LocalDate = LocalDate.now()): List<Due> {
        if (m.isOwner) return emptyList()
        val horizon = today.plusDays(sub.remindBefore.toLong().coerceAtLeast(0))
        val first = periodIndex(sub.anchor, sub.cycle, m.joinedOn)
        val out = ArrayList<Due>()
        var k = first
        while (true) {
            val s = periodStart(sub.anchor, sub.cycle, k)
            if (s.isAfter(horizon)) break
            if (m.leftOn != null && s.isAfter(m.leftOn)) break
            if (out.size > 600) break // safety: 50 years of months
            out += Due(s, m.shareOn(s), s in m.waived, upcoming = s.isAfter(today))
            k++
        }
        return out
    }

    enum class Status { SETTLED, AWAITING, DUE, OVERDUE, UPCOMING }

    data class Standing(
        val dues: List<Due>,
        /** Owed now (billing dates up to today) minus confirmed payments; negative = credit. */
        val balance: Long,
        /** Sum of payments the member reported that the owner hasn't confirmed yet. */
        val pending: Long,
        val status: Status,
        /** The next unpaid due (could be upcoming). */
        val nextUnpaid: Due?,
        val oldestUnpaid: Due?,
    ) {
        val toPay get() = (balance - pending).coerceAtLeast(0)
    }

    fun standing(sub: Sub, m: Member, payments: List<Payment>, today: LocalDate = LocalDate.now()): Standing {
        val raw = dues(sub, m, today)
        val mine = payments.filter { it.userId == m.uid }
        val paid = mine.filter { it.state == PayState.CONFIRMED }.sumOf { it.amountCents }
        val pending = mine.filter { it.state == PayState.PENDING }.sumOf { it.amountCents }
        var left = paid
        val dues = raw.map { d ->
            if (d.waived) d else {
                val c = minOf(left, d.amount); left -= c
                d.copy(covered = c)
            }
        }
        val owedNow = dues.filter { !it.waived && !it.upcoming }.sumOf { it.amount }
        val balance = owedNow - paid
        val oldest = dues.firstOrNull { !it.paid && !it.upcoming }
        val next = dues.firstOrNull { !it.paid }
        val status = when {
            balance <= 0 && next != null && next.upcoming && pending < next.amount - next.covered -> Status.UPCOMING
            balance <= 0 -> Status.SETTLED
            balance - pending <= 0 -> Status.AWAITING
            oldest != null && ChronoUnit.DAYS.between(oldest.start, today) > GRACE_DAYS -> Status.OVERDUE
            else -> Status.DUE
        }
        return Standing(dues, balance, pending, status, next, oldest)
    }

    /** The owner's share is whatever the members don't cover. */
    fun ownerShare(sub: Sub, members: List<Member>): Long =
        sub.totalCents - members.filter { !it.isOwner && it.active }.sumOf { it.currentShare }

    /** An even split of [total] over [n] people, in cents; the owner absorbs the rounding. */
    fun evenShare(total: Long, n: Int): Long = if (n <= 0) 0 else total / n
}
