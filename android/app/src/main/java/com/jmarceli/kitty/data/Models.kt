package com.jmarceli.kitty.data

import java.time.LocalDate

/** How often a subscription bills. */
enum class Cycle(val id: String, val label: String, val per: String) {
    WEEKLY("weekly", "Weekly", "week"),
    MONTHLY("monthly", "Monthly", "month"),
    YEARLY("yearly", "Yearly", "year");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: MONTHLY
    }
}

/** A share amount that applies from [from] (inclusive) onwards. */
data class ShareStep(val from: LocalDate, val cents: Long)

data class PayMethod(val type: String, val value: String, val label: String = "") {
    val title: String
        get() = when (type) {
            "mbway" -> "MB WAY"
            "iban" -> "Bank transfer"
            "paypal" -> "PayPal"
            "revolut" -> "Revolut"
            "cash" -> "Cash"
            else -> label.ifBlank { "Other" }
        }

    companion object {
        val TYPES = listOf("mbway", "iban", "paypal", "revolut", "other")
    }
}

data class UserProfile(
    val uid: String,
    val name: String,
    val email: String = "",
    val payMethods: List<PayMethod> = emptyList(),
)

data class Sub(
    val id: String,
    val name: String,
    val emoji: String,
    val color: Long,
    val ownerId: String,
    val ownerName: String,
    val totalCents: Long,
    val currency: String,
    val cycle: Cycle,
    val anchor: LocalDate,
    val inviteCode: String,
    val remindBefore: Int,
    val note: String,
    val archived: Boolean,
    val memberIds: List<String>,
    val allIds: List<String>,
)

enum class MemberState { ACTIVE, LEFT, REMOVED }

data class Member(
    val uid: String,
    val name: String,
    val isOwner: Boolean,
    val state: MemberState,
    val joinedOn: LocalDate,
    val leftOn: LocalDate?,
    val shares: List<ShareStep>,
    val waived: Set<LocalDate>,
) {
    val active get() = state == MemberState.ACTIVE
    fun shareOn(day: LocalDate): Long =
        shares.sortedBy { it.from }.lastOrNull { !it.from.isAfter(day) }?.cents
            ?: shares.minByOrNull { it.from }?.cents ?: 0L
    val currentShare: Long get() = shareOn(LocalDate.now().plusYears(50))
}

enum class PayState { PENDING, CONFIRMED, REJECTED, CANCELLED }

data class Payment(
    val id: String,
    val userId: String,
    val userName: String,
    val amountCents: Long,
    val method: String,
    val note: String,
    val state: PayState,
    val createdBy: String,
    val createdAt: Long,
    val resolveNote: String,
)

enum class ReqKind { JOIN, LEAVE, SHARE, SPLIT }
enum class ReqState { PENDING, ACCEPTED, DECLINED, CANCELLED }

data class Request(
    val id: String,
    val kind: ReqKind,
    val userId: String,
    val userName: String,
    val state: ReqState,
    /** For SHARE: the proposed share. */
    val cents: Long,
    /** For SPLIT: new total and per-member shares, effective from [from]. */
    val totalCents: Long,
    val shares: Map<String, Long>,
    val from: LocalDate?,
    val required: List<String>,
    val responses: Map<String, String>,
    val note: String,
    val createdAt: Long,
) {
    val everyoneAgreed get() = required.all { responses[it] == "accepted" }
}

data class Event(
    val id: String,
    val actorId: String,
    val actorName: String,
    val kind: String,
    val text: String,
    val targets: List<String>,
    val refId: String,
    val createdAt: Long,
) {
    val isMessage get() = kind == "message"
    fun concerns(uid: String) = targets.isEmpty() || uid in targets
}
