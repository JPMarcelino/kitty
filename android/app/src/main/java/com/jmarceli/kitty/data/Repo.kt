package com.jmarceli.kitty.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.time.LocalDate

/**
 * Firestore layout (rules in /firebase/firestore.rules):
 *   users/{uid}                     profile + payment methods
 *   invites/{code}                  -> subId (get-only, so a code is needed to find a sub)
 *   subs/{id}                       the subscription; memberIds = active, allIds = ever
 *   subs/{id}/members/{uid}         share history, state, waived periods
 *   subs/{id}/payments/{pid}        reported/recorded payments
 *   subs/{id}/requests/{rid}        join / leave / share / split proposals
 *   subs/{id}/events/{eid}          activity feed and the source of notifications
 */
object Repo {
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val uid: String get() = auth.currentUser?.uid ?: ""
    val myName: String get() = auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Someone"

    private fun subs() = db.collection("subs")
    private fun sub(id: String) = subs().document(id)

    // ── Mapping ─────────────────────────────────────────────────────────────

    private fun DocumentSnapshot.long(k: String) = getLong(k) ?: 0L
    private fun DocumentSnapshot.str(k: String) = getString(k) ?: ""
    private fun DocumentSnapshot.millis(k: String) =
        (get(k) as? Timestamp)?.toDate()?.time ?: getLong("clientAt") ?: System.currentTimeMillis()

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.strings(k: String) = (get(k) as? List<String>) ?: emptyList()

    private fun date(s: String?): LocalDate? = s?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun toSub(d: DocumentSnapshot) = Sub(
        id = d.id,
        name = d.str("name"),
        emoji = d.str("emoji").ifBlank { "💳" },
        color = d.long("color"),
        ownerId = d.str("ownerId"),
        ownerName = d.str("ownerName"),
        totalCents = d.long("totalCents"),
        currency = d.str("currency").ifBlank { "EUR" },
        cycle = Cycle.of(d.getString("cycle")),
        anchor = date(d.getString("anchor")) ?: LocalDate.now(),
        inviteCode = d.str("inviteCode"),
        remindBefore = d.long("remindBefore").toInt(),
        note = d.str("note"),
        archived = d.getBoolean("archived") == true,
        memberIds = d.strings("memberIds"),
        allIds = d.strings("allIds"),
    )

    @Suppress("UNCHECKED_CAST")
    fun toMember(d: DocumentSnapshot) = Member(
        uid = d.id,
        name = d.str("name"),
        isOwner = d.getBoolean("isOwner") == true,
        state = when (d.getString("state")) { "left" -> MemberState.LEFT; "removed" -> MemberState.REMOVED; else -> MemberState.ACTIVE },
        joinedOn = date(d.getString("joinedOn")) ?: LocalDate.now(),
        leftOn = date(d.getString("leftOn")),
        shares = ((d.get("shares") as? List<Map<String, Any>>) ?: emptyList()).mapNotNull {
            val f = date(it["from"] as? String) ?: return@mapNotNull null
            ShareStep(f, (it["cents"] as? Number)?.toLong() ?: 0)
        },
        waived = d.strings("waived").mapNotNull { date(it) }.toSet(),
    )

    fun toPayment(d: DocumentSnapshot) = Payment(
        id = d.id, userId = d.str("userId"), userName = d.str("userName"),
        amountCents = d.long("amountCents"), method = d.str("method"), note = d.str("note"),
        state = runCatching { PayState.valueOf(d.str("state").uppercase()) }.getOrDefault(PayState.PENDING),
        createdBy = d.str("createdBy"), createdAt = d.millis("createdAt"), resolveNote = d.str("resolveNote"),
    )

    @Suppress("UNCHECKED_CAST")
    fun toRequest(d: DocumentSnapshot) = Request(
        id = d.id,
        kind = runCatching { ReqKind.valueOf(d.str("kind").uppercase()) }.getOrDefault(ReqKind.SHARE),
        userId = d.str("userId"), userName = d.str("userName"),
        state = runCatching { ReqState.valueOf(d.str("state").uppercase()) }.getOrDefault(ReqState.PENDING),
        cents = d.long("cents"), totalCents = d.long("totalCents"),
        shares = ((d.get("shares") as? Map<String, Any>) ?: emptyMap()).mapValues { (it.value as? Number)?.toLong() ?: 0 },
        from = date(d.getString("from")),
        required = d.strings("required"),
        responses = ((d.get("responses") as? Map<String, Any>) ?: emptyMap()).mapValues { it.value.toString() },
        note = d.str("note"), createdAt = d.millis("createdAt"),
    )

    fun toEvent(d: DocumentSnapshot) = Event(
        id = d.id, actorId = d.str("actorId"), actorName = d.str("actorName"), kind = d.str("kind"),
        text = d.str("text"), targets = d.strings("targets"), refId = d.str("refId"), createdAt = d.millis("createdAt"),
    )

    @Suppress("UNCHECKED_CAST")
    fun toProfile(d: DocumentSnapshot) = UserProfile(
        uid = d.id, name = d.str("name"), email = d.str("email"),
        payMethods = ((d.get("payMethods") as? List<Map<String, Any>>) ?: emptyList()).map {
            PayMethod(it["type"]?.toString() ?: "other", it["value"]?.toString() ?: "", it["label"]?.toString() ?: "")
        },
    )

    // ── Live queries ────────────────────────────────────────────────────────

    private fun <T> listen(q: Query, map: (DocumentSnapshot) -> T): Flow<List<T>> = callbackFlow {
        val reg = q.addSnapshotListener { snap, err ->
            if (snap != null) trySend(snap.documents.map(map))
            else if (err != null) trySend(emptyList())
        }
        awaitClose { reg.remove() }
    }

    fun mySubs(): Flow<List<Sub>> = listen(subs().whereArrayContains("allIds", uid), ::toSub)
    fun subFlow(id: String): Flow<Sub?> = callbackFlow {
        val reg = sub(id).addSnapshotListener { s, _ -> trySend(s?.takeIf { it.exists() }?.let(::toSub)) }
        awaitClose { reg.remove() }
    }
    fun members(id: String) = listen(sub(id).collection("members"), ::toMember)
    fun payments(id: String) = listen(sub(id).collection("payments").orderBy("createdAt", Query.Direction.DESCENDING), ::toPayment)
    fun requests(id: String) = listen(sub(id).collection("requests").orderBy("createdAt", Query.Direction.DESCENDING).limit(100), ::toRequest)
    fun events(id: String, limit: Long = 200) =
        listen(sub(id).collection("events").orderBy("createdAt", Query.Direction.DESCENDING).limit(limit), ::toEvent)
    fun profile(uid: String): Flow<UserProfile?> = callbackFlow {
        val reg = db.collection("users").document(uid).addSnapshotListener { s, _ -> trySend(s?.takeIf { it.exists() }?.let(::toProfile)) }
        awaitClose { reg.remove() }
    }

    // ── One-shot reads (background sync) ────────────────────────────────────

    suspend fun mySubsOnce() = subs().whereArrayContains("allIds", uid).get().await().documents.map(::toSub)
    /** [fresh] = ask the server; otherwise use the local cache (free) and only fall back to the server if it's empty. */
    private suspend fun cached(q: Query, fresh: Boolean) =
        if (fresh) q.get().await()
        else runCatching { q.get(com.google.firebase.firestore.Source.CACHE).await() }.getOrNull()?.takeIf { !it.isEmpty } ?: q.get().await()
    suspend fun membersOnce(id: String, fresh: Boolean = true) = cached(sub(id).collection("members"), fresh).documents.map(::toMember)
    suspend fun paymentsOnce(id: String, fresh: Boolean = true) = cached(sub(id).collection("payments"), fresh).documents.map(::toPayment)
    suspend fun requestsOnce(id: String) =
        sub(id).collection("requests").whereEqualTo("state", "pending").get().await().documents.map(::toRequest)
    suspend fun eventsSince(id: String, afterMillis: Long) =
        sub(id).collection("events").whereGreaterThan("createdAt", Timestamp(java.util.Date(afterMillis)))
            .orderBy("createdAt").limit(50).get().await().documents.map(::toEvent)
    suspend fun myJoinRequest(subId: String, rid: String) =
        sub(subId).collection("requests").document(rid).get().await().takeIf { it.exists() }?.let(::toRequest)

    // ── Profile ─────────────────────────────────────────────────────────────

    suspend fun ensureProfile(name: String? = null) {
        val u = auth.currentUser ?: return
        val ref = db.collection("users").document(u.uid)
        val data = mutableMapOf<String, Any>("email" to (u.email ?: ""))
        val n = name ?: u.displayName
        if (!n.isNullOrBlank()) data["name"] = n
        ref.set(data, SetOptions.merge()).await()
    }

    suspend fun saveProfile(name: String, methods: List<PayMethod>) {
        val u = auth.currentUser ?: return
        if (name.isNotBlank() && name != u.displayName) {
            u.updateProfile(com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
        }
        db.collection("users").document(u.uid).set(
            mapOf("name" to name, "payMethods" to methods.map { mapOf("type" to it.type, "value" to it.value, "label" to it.label) }),
            SetOptions.merge(),
        ).await()
    }

    // ── Events ──────────────────────────────────────────────────────────────

    private fun eventData(kind: String, text: String, targets: List<String> = emptyList(), refId: String = "") = mapOf(
        "actorId" to uid, "actorName" to myName, "kind" to kind, "text" to text, "targets" to targets,
        "refId" to refId, "createdAt" to FieldValue.serverTimestamp(), "clientAt" to System.currentTimeMillis(),
    )

    private fun com.google.firebase.firestore.WriteBatch.event(subId: String, kind: String, text: String,
                                                              targets: List<String> = emptyList(), refId: String = "") {
        set(sub(subId).collection("events").document(), eventData(kind, text, targets, refId))
    }

    suspend fun sendMessage(subId: String, text: String) {
        sub(subId).collection("events").add(eventData("message", text.trim())).await()
    }

    // ── Subscriptions ───────────────────────────────────────────────────────

    private val rnd = SecureRandom()
    private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    fun newCode() = (1..6).map { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }.joinToString("")

    data class SubDraft(
        val name: String, val emoji: String, val color: Long, val totalCents: Long, val currency: String,
        val cycle: Cycle, val anchor: LocalDate, val remindBefore: Int, val note: String,
    )

    suspend fun createSub(d: SubDraft): String {
        val ref = subs().document()
        val code = newCode()
        val b = db.batch()
        b.set(ref, mapOf(
            "name" to d.name, "emoji" to d.emoji, "color" to d.color, "ownerId" to uid, "ownerName" to myName,
            "totalCents" to d.totalCents, "currency" to d.currency, "cycle" to d.cycle.id, "anchor" to d.anchor.toString(),
            "inviteCode" to code, "remindBefore" to d.remindBefore, "note" to d.note, "archived" to false,
            "memberIds" to listOf(uid), "allIds" to listOf(uid),
            "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp(),
        ))
        b.set(ref.collection("members").document(uid), mapOf(
            "name" to myName, "isOwner" to true, "state" to "active", "joinedOn" to LocalDate.now().toString(),
            "shares" to emptyList<Any>(), "waived" to emptyList<String>(),
        ))
        b.set(db.collection("invites").document(code), inviteDoc(ref.id, d.name, d.emoji, d.totalCents, d.currency, d.cycle))
        b.event(ref.id, "created", "$myName started sharing ${d.name}")
        try {
            b.commit().await()
        } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
            if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED)
                throw Exception("Kitty is invite-only. Join someone's group with their invite code first; once they approve you, you can share your own subscriptions too.")
            throw e
        }
        return ref.id
    }

    private fun inviteDoc(subId: String, name: String, emoji: String, total: Long, currency: String, cycle: Cycle) = mapOf(
        "subId" to subId, "ownerId" to uid, "ownerName" to myName, "name" to name, "emoji" to emoji,
        "totalCents" to total, "currency" to currency, "cycle" to cycle.id,
    )

    suspend fun updateSub(s: Sub, d: SubDraft) {
        val b = db.batch()
        if (s.inviteCode.isNotBlank()) b.set(db.collection("invites").document(s.inviteCode), inviteDoc(s.id, d.name, d.emoji, s.totalCents, d.currency, d.cycle))
        b.update(sub(s.id), mapOf(
            "name" to d.name, "emoji" to d.emoji, "color" to d.color, "currency" to d.currency, "cycle" to d.cycle.id,
            "anchor" to d.anchor.toString(), "remindBefore" to d.remindBefore, "note" to d.note,
            "updatedAt" to FieldValue.serverTimestamp(),
        ))
        val changes = buildList {
            if (d.name != s.name) add("renamed it to ${d.name}")
            if (d.cycle != s.cycle || d.anchor != s.anchor) add("changed billing to ${d.cycle.label.lowercase()} from ${Dates.short(d.anchor)}")
            if (d.note != s.note && d.note.isNotBlank()) add("updated the note")
        }
        if (changes.isNotEmpty()) b.event(s.id, "edited", "$myName ${changes.joinToString(", ")}")
        b.commit().await()
    }

    suspend fun resetInvite(s: Sub): String {
        val code = newCode()
        val b = db.batch()
        b.update(sub(s.id), "inviteCode", code)
        b.set(db.collection("invites").document(code), inviteDoc(s.id, s.name, s.emoji, s.totalCents, s.currency, s.cycle))
        if (s.inviteCode.isNotBlank()) b.delete(db.collection("invites").document(s.inviteCode))
        b.commit().await()
        return code
    }

    suspend fun setArchived(s: Sub, archived: Boolean) {
        val b = db.batch()
        b.update(sub(s.id), "archived", archived)
        b.event(s.id, "archived", if (archived) "$myName ended ${s.name}. No more shares will be due." else "$myName reopened ${s.name}")
        b.commit().await()
    }

    // ── Joining ─────────────────────────────────────────────────────────────

    data class Invite(
        val code: String, val subId: String, val ownerId: String, val ownerName: String, val name: String,
        val emoji: String, val totalCents: Long, val currency: String, val cycle: Cycle,
    )

    /** Non-members can't read a sub, so the preview comes from the invite doc (get-only: you need the code). */
    suspend fun lookupInvite(code: String): Invite? {
        val c = code.trim().uppercase()
        if (c.length < 4) return null
        val d = db.collection("invites").document(c).get().await()
        if (!d.exists()) return null
        return Invite(c, d.str("subId"), d.str("ownerId"), d.str("ownerName"), d.str("name"), d.str("emoji").ifBlank { "💳" },
            d.long("totalCents"), d.str("currency").ifBlank { "EUR" }, Cycle.of(d.getString("cycle")))
    }

    suspend fun requestJoin(code: String, message: String): Pair<String, String> {
        val c = code.trim().uppercase()
        val inv = lookupInvite(c) ?: error("That code doesn't match any subscription. Check it with the owner.")
        val subId = inv.subId; val ownerId = inv.ownerId
        if (ownerId == uid) error("That's your own subscription.")
        val ref = sub(subId).collection("requests").document()
        ref.set(mapOf(
            "kind" to "join", "userId" to uid, "userName" to myName, "state" to "pending", "code" to c,
            "required" to listOf(ownerId), "responses" to emptyMap<String, String>(), "note" to message.trim(),
            "createdAt" to FieldValue.serverTimestamp(),
        )).await()
        return subId to ref.id
    }

    // ── Requests ────────────────────────────────────────────────────────────

    suspend fun requestLeave(s: Sub, note: String) {
        val ref = sub(s.id).collection("requests").document()
        val b = db.batch()
        b.set(ref, mapOf("kind" to "leave", "userId" to uid, "userName" to myName, "state" to "pending",
            "required" to listOf(s.ownerId), "responses" to emptyMap<String, String>(), "note" to note.trim(),
            "createdAt" to FieldValue.serverTimestamp()))
        b.event(s.id, "request", "$myName asked to leave${if (note.isNotBlank()) ": \"${note.trim()}\"" else ""}", listOf(s.ownerId), ref.id)
        b.commit().await()
    }

    suspend fun requestShare(s: Sub, cents: Long, note: String) {
        val ref = sub(s.id).collection("requests").document()
        val b = db.batch()
        b.set(ref, mapOf("kind" to "share", "userId" to uid, "userName" to myName, "state" to "pending", "cents" to cents,
            "required" to listOf(s.ownerId), "responses" to emptyMap<String, String>(), "note" to note.trim(),
            "createdAt" to FieldValue.serverTimestamp()))
        b.event(s.id, "request", "$myName proposed paying ${Money.format(cents, s.currency)} per ${s.cycle.per}" +
            if (note.isNotBlank()) ": \"${note.trim()}\"" else "", listOf(s.ownerId), ref.id)
        b.commit().await()
    }

    /**
     * Owner proposes a new price and/or split. Members whose share goes up must agree;
     * if nobody's share goes up it applies straight away.
     */
    suspend fun proposeSplit(s: Sub, members: List<Member>, total: Long, shares: Map<String, Long>, from: LocalDate, note: String) {
        val active = members.filter { it.active && !it.isOwner }
        val required = active.filter { (shares[it.uid] ?: it.currentShare) > it.currentShare }.map { it.uid }
        val ref = sub(s.id).collection("requests").document()
        val b = db.batch()
        val priceText = if (total != s.totalCents) " The price changes to ${Money.format(total, s.currency)}." else ""
        if (required.isEmpty()) {
            b.set(ref, splitDoc(total, shares, from, required, note, "accepted"))
            applySplit(b, s, active, total, shares, from)
            b.event(s.id, "split", "$myName updated the split from ${Dates.short(from)}.$priceText", refId = ref.id)
        } else {
            b.set(ref, splitDoc(total, shares, from, required, note, "pending"))
            b.event(s.id, "request", "$myName proposed a new split from ${Dates.short(from)}.$priceText" +
                (if (note.isNotBlank()) " \"${note.trim()}\"" else "") + " Waiting for ${required.size} to agree.", refId = ref.id)
        }
        b.commit().await()
    }

    private fun splitDoc(total: Long, shares: Map<String, Long>, from: LocalDate, required: List<String>, note: String, state: String) = mapOf(
        "kind" to "split", "userId" to uid, "userName" to myName, "state" to state, "totalCents" to total,
        "shares" to shares, "from" to from.toString(), "required" to required, "responses" to emptyMap<String, String>(),
        "note" to note.trim(), "createdAt" to FieldValue.serverTimestamp(),
    )

    private fun applySplit(b: com.google.firebase.firestore.WriteBatch, s: Sub, active: List<Member>, total: Long, shares: Map<String, Long>, from: LocalDate) {
        b.update(sub(s.id), mapOf("totalCents" to total, "updatedAt" to FieldValue.serverTimestamp()))
        for (m in active) {
            val c = shares[m.uid] ?: continue
            if (c == m.currentShare) continue
            b.update(sub(s.id).collection("members").document(m.uid), "shares", shareList(m.shares, from, c))
        }
    }

    private fun shareList(old: List<ShareStep>, from: LocalDate, cents: Long) =
        (old.filter { it.from.isBefore(from) } + ShareStep(from, cents)).sortedBy { it.from }
            .map { mapOf("from" to it.from.toString(), "cents" to it.cents) }

    /** A member answers a split proposal. */
    suspend fun answerSplit(s: Sub, r: Request, accept: Boolean) {
        val b = db.batch()
        val ref = sub(s.id).collection("requests").document(r.id)
        if (accept) {
            b.update(ref, "responses.$uid", "accepted")
            b.event(s.id, "answer", "$myName agreed to the new split", refId = r.id)
        } else {
            b.update(ref, mapOf("responses.$uid" to "declined", "state" to "declined"))
            b.event(s.id, "answer", "$myName declined the new split", refId = r.id)
        }
        b.commit().await()
    }

    /** Owner's app applies a split once everyone required has agreed. Safe to call repeatedly. */
    suspend fun finalizeSplits(s: Sub, members: List<Member>, requests: List<Request>) {
        if (s.ownerId != uid) return
        for (r in requests) {
            if (r.kind != ReqKind.SPLIT || r.state != ReqState.PENDING || !r.everyoneAgreed) continue
            val b = db.batch()
            b.update(sub(s.id).collection("requests").document(r.id), mapOf("state" to "accepted", "resolvedAt" to FieldValue.serverTimestamp()))
            applySplit(b, s, members.filter { it.active && !it.isOwner }, r.totalCents, r.shares, r.from ?: LocalDate.now())
            b.event(s.id, "split", "Everyone agreed. The new split applies from ${Dates.short(r.from ?: LocalDate.now())}.", refId = r.id)
            b.commit().await()
        }
    }

    suspend fun cancelRequest(s: Sub, r: Request) {
        val b = db.batch()
        b.update(sub(s.id).collection("requests").document(r.id), "state", "cancelled")
        b.event(s.id, "answer", "$myName withdrew their ${r.kind.name.lowercase()} request", if (r.kind == ReqKind.SPLIT) emptyList() else listOf(s.ownerId), r.id)
        b.commit().await()
    }

    /** Owner answers a join / leave / share request. [shareCents] is the new member's share for a join. */
    suspend fun resolveRequest(s: Sub, r: Request, accept: Boolean, shareCents: Long = 0, note: String = "") {
        val b = db.batch()
        val reqRef = sub(s.id).collection("requests").document(r.id)
        b.update(reqRef, mapOf("state" to if (accept) "accepted" else "declined", "responses.$uid" to if (accept) "accepted" else "declined",
            "resolvedAt" to FieldValue.serverTimestamp(), "resolveNote" to note.trim()))
        val today = LocalDate.now()
        val memberRef = sub(s.id).collection("members").document(r.userId)
        val why = if (note.isNotBlank()) " \"${note.trim()}\"" else ""
        when (r.kind) {
            ReqKind.JOIN -> if (accept) {
                b.set(memberRef, mapOf(
                    "name" to r.userName, "isOwner" to false, "state" to "active", "joinedOn" to today.toString(),
                    "shares" to listOf(mapOf("from" to today.toString(), "cents" to shareCents)), "waived" to emptyList<String>(),
                ))
                b.update(sub(s.id), mapOf("memberIds" to FieldValue.arrayUnion(r.userId), "allIds" to FieldValue.arrayUnion(r.userId)))
                // Being approved into a group is what lets someone share their own subscriptions.
                b.set(db.collection("users").document(r.userId), mapOf("trusted" to true), SetOptions.merge())
                b.event(s.id, "joined", "${r.userName} joined. Their share is ${Money.format(shareCents, s.currency)} per ${s.cycle.per}.$why", refId = r.id)
            } else {
                b.event(s.id, "answer", "$myName declined ${r.userName}'s request to join.$why", listOf(uid), r.id)
            }
            ReqKind.LEAVE -> if (accept) {
                b.update(memberRef, mapOf("state" to "left", "leftOn" to today.toString()))
                b.update(sub(s.id), "memberIds", FieldValue.arrayRemove(r.userId))
                b.event(s.id, "left", "${r.userName} left. They're not charged after ${Dates.short(today)}.$why", refId = r.id)
            } else {
                b.event(s.id, "answer", "$myName asked ${r.userName} to stay.$why", listOf(r.userId, uid), r.id)
            }
            ReqKind.SHARE -> {
                if (accept) {
                    val m = sub(s.id).collection("members").document(r.userId).get().await().let(::toMember)
                    val from = Ledger.nextBilling(s, today.plusDays(1))
                    b.update(memberRef, "shares", shareList(m.shares, from, r.cents))
                    b.event(s.id, "share", "$myName accepted ${r.userName}'s new share of ${Money.format(r.cents, s.currency)} from ${Dates.short(from)}.$why", refId = r.id)
                } else {
                    b.event(s.id, "answer", "$myName declined ${r.userName}'s share change.$why", listOf(r.userId, uid), r.id)
                }
            }
            ReqKind.SPLIT -> {}
        }
        b.commit().await()
    }

    // ── Members (owner) ─────────────────────────────────────────────────────

    suspend fun removeMember(s: Sub, m: Member, note: String) {
        val b = db.batch()
        b.update(sub(s.id).collection("members").document(m.uid), mapOf("state" to "removed", "leftOn" to LocalDate.now().toString()))
        b.update(sub(s.id), "memberIds", FieldValue.arrayRemove(m.uid))
        b.event(s.id, "removed", "$myName removed ${m.name}." + if (note.isNotBlank()) " \"${note.trim()}\"" else "")
        b.commit().await()
    }

    suspend fun setWaived(s: Sub, m: Member, period: LocalDate, waived: Boolean) {
        val b = db.batch()
        b.update(sub(s.id).collection("members").document(m.uid), "waived",
            if (waived) FieldValue.arrayUnion(period.toString()) else FieldValue.arrayRemove(period.toString()))
        b.event(s.id, "waived", if (waived) "$myName let ${m.name} off for ${Dates.month(period)} 🎁" else "$myName un-waived ${m.name}'s ${Dates.month(period)} share",
            listOf(m.uid))
        b.commit().await()
    }

    suspend fun nudge(s: Sub, m: Member, owed: Long) {
        sub(s.id).collection("events").add(eventData("nudge",
            "$myName sent ${m.name} a reminder: ${Money.format(owed, s.currency)} for ${s.name}", listOf(m.uid, uid))).await()
    }

    // ── Payments ────────────────────────────────────────────────────────────

    /** A member reports a payment (pending until the owner confirms), or the owner records one (confirmed). */
    suspend fun addPayment(s: Sub, forUser: String, forName: String, cents: Long, method: String, note: String) {
        val owner = s.ownerId == uid && forUser != uid
        val ref = sub(s.id).collection("payments").document()
        val b = db.batch()
        b.set(ref, mapOf(
            "userId" to forUser, "userName" to forName, "amountCents" to cents, "method" to method, "note" to note.trim(),
            "state" to if (owner) "confirmed" else "pending", "createdBy" to uid,
            "createdAt" to FieldValue.serverTimestamp(), "resolveNote" to "",
        ))
        val amount = Money.format(cents, s.currency)
        val via = if (method.isNotBlank()) " via ${PayMethod(method, "", method).title}" else ""
        if (owner) b.event(s.id, "payment", "$myName recorded $amount from $forName$via ✅", listOf(forUser, uid), ref.id)
        else b.event(s.id, "payment", "$myName says they paid $amount$via. Waiting for ${s.ownerName} to confirm.", listOf(s.ownerId, uid), ref.id)
        b.commit().await()
    }

    suspend fun resolvePayment(s: Sub, p: Payment, confirm: Boolean, note: String = "") {
        val b = db.batch()
        b.update(sub(s.id).collection("payments").document(p.id), mapOf(
            "state" to if (confirm) "confirmed" else "rejected", "resolvedAt" to FieldValue.serverTimestamp(), "resolveNote" to note.trim(),
        ))
        val amount = Money.format(p.amountCents, s.currency)
        b.event(s.id, "payment",
            if (confirm) "$myName confirmed $amount from ${p.userName} ✅"
            else "$myName didn't receive ${p.userName}'s $amount" + if (note.isNotBlank()) ": \"${note.trim()}\"" else "",
            listOf(p.userId, uid), p.id)
        b.commit().await()
    }

    suspend fun cancelPayment(s: Sub, p: Payment) {
        val b = db.batch()
        b.update(sub(s.id).collection("payments").document(p.id), "state", "cancelled")
        b.event(s.id, "payment", "$myName withdrew their ${Money.format(p.amountCents, s.currency)} payment report", listOf(s.ownerId, uid), p.id)
        b.commit().await()
    }
}
