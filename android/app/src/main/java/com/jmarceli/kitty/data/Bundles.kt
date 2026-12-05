package com.jmarceli.kitty.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import java.time.LocalDate

/** A subscription with everything needed to show it, kept live. */
data class SubBundle(
    val sub: Sub,
    val members: List<Member>,
    val payments: List<Payment>,
    val requests: List<Request>,
) {
    val me get() = Repo.uid
    val isOwner get() = sub.ownerId == me
    val myMember get() = members.firstOrNull { it.uid == me }
    val amActive get() = me in sub.memberIds
    val activeMembers get() = members.filter { it.active }.sortedWith(compareBy({ !it.isOwner }, { it.name.lowercase() }))
    val payers get() = activeMembers.filter { !it.isOwner }

    fun standing(m: Member, today: LocalDate = LocalDate.now()) = Ledger.standing(sub, m, payments, today)
    val myStanding get() = myMember?.takeIf { !it.isOwner }?.let { standing(it) }

    val pendingPayments get() = payments.filter { it.state == PayState.PENDING }
    val pendingRequests get() = requests.filter { it.state == ReqState.PENDING }

    /** Things waiting on me, for the home screen's "Needs you" list. */
    val myTodo: List<String>
        get() = buildList {
            if (isOwner) {
                val p = pendingPayments
                if (p.isNotEmpty()) add(if (p.size == 1) "Confirm ${p[0].userName}'s ${Money.format(p[0].amountCents, sub.currency)}"
                    else "Confirm ${p.size} payments")
                for (r in pendingRequests) when (r.kind) {
                    ReqKind.JOIN -> add("${r.userName} wants to join")
                    ReqKind.LEAVE -> add("${r.userName} wants to leave")
                    ReqKind.SHARE -> add("${r.userName} proposed ${Money.format(r.cents, sub.currency)}")
                    ReqKind.SPLIT -> {}
                }
            } else {
                for (r in pendingRequests) if (r.kind == ReqKind.SPLIT && me in r.required && r.responses[me] == null)
                    add("Review the new split")
                val st = myStanding
                if (st != null && amActive && st.toPay > 0) add("Pay ${Money.format(st.toPay, sub.currency)}")
            }
        }

    /** Owner view: what members still owe, net of reports waiting for confirmation. */
    val owedToMe get() = if (isOwner) payers.sumOf { standing(it).toPay } else 0L
    val paidThisCycle: Pair<Int, Int>
        get() {
            val start = Ledger.currentPeriodStart(sub)
            val ps = payers
            val paid = ps.count { m -> standing(m).dues.lastOrNull { !it.start.isAfter(start) }?.paid != false }
            return paid to ps.size
        }
}

private data class Detail(val m: List<Member>, val p: List<Payment>, val r: List<Request>)

@OptIn(ExperimentalCoroutinesApi::class)
object Bundles {
    private fun detail(id: String) = combine(Repo.members(id), Repo.payments(id), Repo.requests(id)) { m, p, r -> Detail(m, p, r) }

    fun one(subId: String): Flow<SubBundle?> =
        combine(Repo.subFlow(subId), detail(subId)) { s, d -> s?.let { SubBundle(it, d.m, d.p, d.r) } }

    /** All my subs. Member/payment listeners only restart when the set of subs changes. */
    fun all(): Flow<List<SubBundle>?> = channelFlow {
        send(null)
        val subs = Repo.mySubs().shareIn(this, SharingStarted.Eagerly, 1)
        val details = subs.map { l -> l.map { it.id }.sorted() }.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyMap())
            else combine(ids.map { id -> detail(id).map { id to it } }) { it.toMap() }
        }
        combine(subs, details) { l, d -> l.mapNotNull { s -> d[s.id]?.let { SubBundle(s, it.m, it.p, it.r) } } }
            .collect { send(it) }
    }
}
