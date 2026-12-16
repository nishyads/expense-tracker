package com.kharcha.app.data

import com.kharcha.app.domain.Categories
import com.kharcha.app.domain.Categorizer
import com.kharcha.app.sms.AccountType
import com.kharcha.app.sms.ParsedSms
import com.kharcha.app.sms.SmsKind
import com.kharcha.app.sms.SmsParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.security.MessageDigest
import java.time.ZoneId

class Repository(private val dao: AppDao, private val settings: Settings) {

    val snapshot: Flow<Snapshot> = combine(
        dao.accounts(), dao.txns(), dao.people(), dao.emis(), dao.settlements(),
    ) { a, t, p, e, s -> Snapshot(a, t, p, e, s) }
        .combine(settings.cardOnlyFlow) { s, cardOnly ->
            if (!cardOnly) s
            else s.copy(accounts = s.accounts.map { if (it.isCard) it else it.copy(hidden = true) }, cardOnly = true)
        }

    val categories: Flow<List<CategoryEntity>> = dao.categories()
    val people: Flow<List<PersonEntity>> = dao.people()

    fun txn(id: Long) = dao.txn(id)

    suspend fun seedIfEmpty() {
        if (dao.categoriesNow().isEmpty()) {
            Categories.defaults.forEachIndexed { i, (name, emoji) -> dao.upsertCategory(CategoryEntity(name, emoji, i)) }
        }
    }

    // ---- Reading messages ------------------------------------------------------------

    /**
     * Turns one bank SMS into a transaction (or a balance/statement update).
     * Returns the new transaction, or null if it was already seen or isn't a transaction.
     */
    suspend fun ingest(sender: String, body: String, time: Long): TxnEntity? {
        val key = smsKey(sender, body)
        if (dao.hasSms(key) > 0) return null
        val p = SmsParser.parse(sender, body) ?: return null
        // Card-only mode: bank messages aren't read at all (nothing is stored, so they can be read later if it's turned off).
        if (settings.cardOnly && p.accountType != AccountType.CARD) return null
        val account = accountFor(p)
        if (account.mergedIntoId == DELETED_ACCOUNT) return null

        // Keep the latest balance / available limit / statement.
        var acc = account
        if (p.balancePaise != null && time >= acc.balanceAt) acc = acc.copy(balancePaise = p.balancePaise, balanceAt = time)
        if (p.availableLimitPaise != null && time >= acc.limitAt) acc = acc.copy(limitPaise = p.availableLimitPaise, limitAt = time)
        if (p.kind == SmsKind.STATEMENT) {
            if (time >= acc.statementAt) {
                acc = acc.copy(
                    statementPaise = p.amountPaise,
                    minDuePaise = p.minDuePaise,
                    dueDate = p.dueDate?.toEpochDay(),
                    statementAt = time,
                    dueDay = p.dueDate?.dayOfMonth ?: acc.dueDay,
                )
            }
            if (acc != account) dao.updateAccount(acc)
            return null
        }
        if (acc != account) dao.updateAccount(acc)

        val kind = when (p.kind) {
            SmsKind.DEBIT -> if (p.towardsCard) Kinds.TRANSFER else Kinds.SPEND
            SmsKind.CREDIT -> Kinds.INCOME
            SmsKind.REFUND -> Kinds.REFUND
            SmsKind.CARD_PAYMENT -> Kinds.CARD_PAYMENT
            SmsKind.STATEMENT -> return null
        }
        val merchant = p.merchant ?: defaultLabel(kind, p)
        val mKey = Categorizer.merchantKey(p.merchant, p.vpa) ?: ""
        val rule = if (mKey.isNotBlank()) dao.rule(ruleKey(kind, mKey)) else null
        val guessed = Categorizer.guess(p.merchant, p.vpa)
        val category = when (kind) {
            Kinds.INCOME -> Categories.INCOME
            Kinds.REFUND -> Categories.REFUND
            Kinds.CARD_PAYMENT, Kinds.TRANSFER -> Categories.CARD_PAYMENT
            else -> rule?.category ?: guessed ?: Categories.OTHER
        }
        val personId = if (rule?.personSet == true) rule.personId else null
        val ignored = rule?.ignore == true
        // Only spends we can't place go to "Needs a tag".
        val review = !ignored && kind == Kinds.SPEND && rule == null && (guessed == null || p.merchant == null)

        val t = TxnEntity(
            accountId = acc.id,
            amountPaise = p.amountPaise,
            kind = kind,
            merchant = merchant,
            merchantKey = mKey,
            vpa = p.vpa,
            category = category,
            personId = personId,
            needsReview = review,
            excluded = ignored,
            time = time,
            smsKey = key,
            smsBody = body,
        )
        // The message names another of *your* accounts or your card: it's money moving between your own accounts.
        val own = dao.accountsNow().filter { it.mergedIntoId == null && !it.hidden && it.id != acc.id }
        val otherOwn = p.last4Candidates.drop(1).firstNotNullOfOrNull { c -> own.firstOrNull { it.last4 == c } }
        val tt = when {
            otherOwn == null || ignored -> t
            otherOwn.isCard && kind == Kinds.SPEND ->
                t.copy(kind = Kinds.TRANSFER, category = Categories.CARD_PAYMENT, needsReview = false, personId = null)
            !otherOwn.isCard && kind == Kinds.SPEND ->
                t.copy(kind = Kinds.SELF_OUT, merchant = "To ${otherOwn.name}", category = Categories.TRANSFERS, needsReview = false, personId = null)
            !otherOwn.isCard && kind == Kinds.INCOME ->
                t.copy(kind = Kinds.SELF_IN, merchant = "From ${otherOwn.name}", category = Categories.TRANSFERS, needsReview = false, personId = null)
            else -> t
        }
        val id = dao.insertTxn(tt)
        if (id <= 0) return null
        val saved = tt.copy(id = id)
        return if (!ignored) pairTransfers(saved, acc) else saved
    }

    /**
     * Spots money that only moved between your own accounts, so it isn't counted as spending or income:
     * - a bank debit and an ICICI "payment received" of the same amount → paying the card bill;
     * - a debit in one of your bank accounts and a credit of the same amount in another → a transfer.
     * Returns the transaction as it now stands.
     */
    private suspend fun pairTransfers(t: TxnEntity, acc: AccountEntity): TxnEntity {
        val accounts = dao.accountsNow()
        fun isBank(id: Long?) = accounts.any { it.id == id && !it.isCard }
        val all = dao.txnsNow()
        val day = 24L * 3600 * 1000
        fun near(o: TxnEntity, days: Long) = o.id != t.id && !o.excluded && o.amountPaise == t.amountPaise &&
            kotlin.math.abs(o.time - t.time) <= days * day

        fun asCardBill(x: TxnEntity) = x.copy(kind = Kinds.TRANSFER, category = Categories.CARD_PAYMENT, needsReview = false, personId = null)
        fun nameOf(id: Long?) = accounts.firstOrNull { it.id == id }?.name ?: "your other account"
        // Named after the other side: "To Kotak ••5678" / "From SBI ••4321".
        fun asSelf(x: TxnEntity, out: Boolean, other: TxnEntity) = x.copy(
            kind = if (out) Kinds.SELF_OUT else Kinds.SELF_IN,
            merchant = (if (out) "To " else "From ") + nameOf(other.accountId),
            category = Categories.TRANSFERS, needsReview = false, personId = null,
        )

        when {
            acc.isCard && t.kind == Kinds.CARD_PAYMENT -> {
                all.firstOrNull { near(it, 4) && (it.kind == Kinds.SPEND || it.kind == Kinds.SELF_OUT) && isBank(it.accountId) }
                    ?.let { dao.updateTxn(asCardBill(it)) }
            }
            !acc.isCard && (t.kind == Kinds.SPEND || t.kind == Kinds.SELF_OUT) -> {
                all.firstOrNull { near(it, 4) && it.kind == Kinds.CARD_PAYMENT }?.let {
                    val updated = asCardBill(t); dao.updateTxn(updated); return updated
                }
                if (t.amountPaise >= SELF_TRANSFER_MIN && t.personId == null) {
                    all.firstOrNull { near(it, 3) && (it.kind == Kinds.INCOME || it.kind == Kinds.SELF_IN) && it.personId == null && it.accountId != t.accountId && isBank(it.accountId) }?.let {
                        dao.updateTxn(asSelf(it, out = false, other = t))
                        val updated = asSelf(t, out = true, other = it); dao.updateTxn(updated); return updated
                    }
                }
            }
            !acc.isCard && (t.kind == Kinds.INCOME || t.kind == Kinds.SELF_IN) && t.amountPaise >= SELF_TRANSFER_MIN && t.personId == null -> {
                all.firstOrNull { near(it, 3) && (it.kind == Kinds.SPEND || it.kind == Kinds.SELF_OUT) && it.personId == null && it.accountId != t.accountId && isBank(it.accountId) }?.let {
                    dao.updateTxn(asSelf(it, out = true, other = t))
                    val updated = asSelf(t, out = false, other = it); dao.updateTxn(updated); return updated
                }
            }
        }
        return t
    }

    private fun defaultLabel(kind: String, p: ParsedSms) = when (kind) {
        Kinds.INCOME -> "Money in"
        Kinds.REFUND -> "Refund"
        Kinds.CARD_PAYMENT -> "Card bill paid"
        Kinds.TRANSFER -> "Card bill payment"
        else -> if (p.accountType == AccountType.CARD) "Card spend" else "Payment"
    }

    private suspend fun accountFor(p: ParsedSms): AccountEntity {
        val type = if (p.accountType == AccountType.CARD) AccountTypes.CARD else AccountTypes.BANK
        // If the message names more than one account, prefer one we already know.
        val known = dao.accountsNow().filter { it.bank == p.bank.name && it.type == type }
        val last4 = p.last4Candidates.firstOrNull { c -> known.any { it.last4 == c } } ?: p.last4 ?: run {
            // No account number in the message: use the only account of that bank and type, if there is one.
            dao.accountsNow().filter { it.bank == p.bank.name && it.type == type && it.mergedIntoId == null }.singleOrNull()?.last4 ?: ""
        }
        dao.findAccount(p.bank.name, type, last4)?.let { found ->
            // Messages for a merged account go to the one it was merged into; a deleted one keeps its marker.
            if (found.mergedIntoId == DELETED_ACCOUNT) return found
            return found.mergedIntoId?.let { dao.account(it) } ?: found
        }
        val name = buildString {
            append(p.bank.label)
            if (type == AccountTypes.CARD) append(" Card")
            if (last4.isNotBlank()) append(" ••").append(last4)
        }
        val id = dao.insertAccount(
            AccountEntity(
                bank = p.bank.name, type = type, last4 = last4, name = name,
                statementDay = settings.defaultStatementDay, dueDay = settings.defaultDueDay,
            ),
        )
        return dao.account(id) ?: dao.findAccount(p.bank.name, type, last4)!!
    }

    // ---- Editing ---------------------------------------------------------------------

    /**
     * Saves a change to a transaction. With [remember], every future (and still untagged)
     * transaction at the same merchant gets the same person and category.
     */
    suspend fun saveTxn(t: TxnEntity, remember: Boolean) {
        val saved = t.copy(needsReview = false)
        if (saved.id == 0L) dao.insertTxn(saved) else dao.updateTxn(saved)
        if (remember && t.merchantKey.isNotBlank() && (t.kind == Kinds.SPEND || t.kind == Kinds.INCOME || t.kind == Kinds.REFUND)) {
            val rk = ruleKey(t.kind, t.merchantKey)
            dao.upsertRule(
                RuleEntity(
                    merchantKey = rk,
                    category = t.category.takeUnless { it in Categories.system },
                    personId = t.personId,
                    personSet = true,
                    ignore = t.excluded,
                ),
            )
            dao.txnsNow().filter {
                it.id != t.id && it.merchantKey == t.merchantKey && it.kind == t.kind &&
                    (it.needsReview || it.excluded != t.excluded)
            }.forEach { other ->
                dao.updateTxn(other.copy(category = t.category, personId = t.personId, needsReview = false, excluded = t.excluded))
            }
        }
    }

    suspend fun markReviewed(t: TxnEntity) = dao.updateTxn(t.copy(needsReview = false))

    /** Changes a transaction without touching its "needs a tag" state or any rules. */
    suspend fun update(t: TxnEntity) = dao.updateTxn(t)

    suspend fun allReviewedAsMine(list: List<TxnEntity>) =
        list.forEach { dao.updateTxn(it.copy(needsReview = false, personId = null)) }

    suspend fun deleteTxn(id: Long) = dao.deleteTxn(id)

    suspend fun addPerson(name: String): Long {
        val clean = name.trim()
        dao.peopleNow().firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let {
            if (it.archived) dao.updatePerson(it.copy(archived = false))
            return it.id
        }
        return dao.insertPerson(PersonEntity(name = clean))
    }

    suspend fun renamePerson(p: PersonEntity, name: String) = dao.updatePerson(p.copy(name = name.trim()))
    suspend fun archivePerson(p: PersonEntity) = dao.updatePerson(p.copy(archived = true))

    suspend fun addCategory(name: String, emoji: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        dao.upsertCategory(CategoryEntity(clean, emoji.ifBlank { "🏷️" }, 50))
    }

    suspend fun deleteCategory(name: String) = dao.deleteCategory(name)

    suspend fun updateAccount(a: AccountEntity) = dao.updateAccount(a)

    /** You typed the real balance: it becomes the starting point, and later transactions are added to it. */
    suspend fun setBalance(a: AccountEntity, paise: Long, startFresh: Boolean) {
        val now = System.currentTimeMillis()
        dao.updateAccount(
            a.copy(balancePaise = paise, balanceAt = now, trackFrom = if (startFresh) now else a.trackFrom),
        )
    }

    /**
     * Starting balances you typed in: each is your balance right now, and only transactions after this
     * moment are added to it. A fresh start, so the "Needs a tag" list is cleared too.
     */
    suspend fun setStartingBalances(changes: List<Pair<AccountEntity, Long>>) {
        val now = System.currentTimeMillis()
        changes.forEach { (a, paise) -> dao.updateAccount(a.copy(balancePaise = paise, balanceAt = now)) }
        dao.clearAllReview()
    }

    /** Removes the account and its transactions; messages for it are ignored from now on. */
    suspend fun deleteAccount(a: AccountEntity) {
        dao.deleteTxnsOf(a.id)
        dao.moveEmis(a.id, 0)
        dao.updateAccount(a.copy(mergedIntoId = DELETED_ACCOUNT, hidden = true, balancePaise = null))
    }

    /** [from] is really the same account as [into]: move everything over and send its future messages there. */
    suspend fun mergeAccount(from: AccountEntity, into: AccountEntity) {
        if (from.id == into.id) return
        dao.moveTxns(from.id, into.id)
        dao.moveEmis(from.id, into.id)
        // Anything earlier merged into [from] now points to [into] too.
        dao.accountsNow().filter { it.mergedIntoId == from.id }.forEach { dao.updateAccount(it.copy(mergedIntoId = into.id)) }
        var target = into
        if ((from.balancePaise != null) && from.balanceAt > into.balanceAt && !into.isCard) {
            target = target.copy(balancePaise = from.balancePaise, balanceAt = from.balanceAt)
        }
        if (target != into) dao.updateAccount(target)
        dao.updateAccount(from.copy(mergedIntoId = into.id, hidden = true))
    }

    suspend fun saveEmi(e: EmiEntity) = dao.upsertEmi(e)
    suspend fun deleteEmi(id: Long) = dao.deleteEmi(id)

    suspend fun recordPayment(personId: Long, amountPaise: Long, note: String) =
        dao.insertSettlement(SettlementEntity(personId = personId, amountPaise = amountPaise, time = System.currentTimeMillis(), note = note))

    suspend fun deleteSettlement(id: Long) = dao.deleteSettlement(id)

    // ---- Backup ------------------------------------------------------------------------

    suspend fun dump() = Backup.Data(
        dao.accountsNow(), dao.txnsNow(), dao.peopleNow(), dao.categoriesNow(),
        dao.rulesNow(), dao.emisNow(), dao.settlementsNow(),
    )

    suspend fun restore(d: Backup.Data) =
        dao.replaceAll(d.accounts, d.txns, d.people, d.categories, d.rules, d.emis, d.settlements)

    companion object {
        /** Self-transfers are matched only from ₹1,000 up, so a ₹200 Swiggy order and a friend's ₹200 aren't paired by chance. */
        const val SELF_TRANSFER_MIN = 1_000_00L

        fun ruleKey(kind: String, merchantKey: String) = (if (kind == Kinds.INCOME) "in:" else "out:") + merchantKey

        fun smsKey(sender: String, body: String): String {
            val core = sender.uppercase().substringAfterLast('-').filter { it.isLetterOrDigit() }
            val digest = MessageDigest.getInstance("SHA-1").digest("$core|${body.trim()}".toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }

        val zone: ZoneId get() = ZoneId.systemDefault()
    }
}
