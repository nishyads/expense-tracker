package com.kharcha.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object AccountTypes {
    const val BANK = "BANK"
    const val CARD = "CARD"
}

/** What a transaction is, which decides whether it counts as spending. */
object Kinds {
    /** Money spent (card swipe, UPI, ATM, etc.). Counts as spending. */
    const val SPEND = "SPEND"
    /** Money into a bank account. */
    const val INCOME = "INCOME"
    /** A refund back to the account; reduces spending. */
    const val REFUND = "REFUND"
    /** Paying off the credit card. Never counted as spending. */
    const val CARD_PAYMENT = "CARD_PAYMENT"
    /** Bank money sent to pay the card bill. Never counted as spending. */
    const val TRANSFER = "TRANSFER"
    /** Moved from this account to another of your own. Not spending. */
    const val SELF_OUT = "SELF_OUT"
    /** Arrived from another of your own accounts. Not income. */
    const val SELF_IN = "SELF_IN"

    fun isOut(kind: String) = kind == SPEND || kind == TRANSFER || kind == SELF_OUT
    fun isSelf(kind: String) = kind == SELF_OUT || kind == SELF_IN
}

@Entity(tableName = "accounts", indices = [Index(value = ["bank", "type", "last4"], unique = true)])
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bank: String,
    val type: String,
    val last4: String,
    val name: String,
    val hidden: Boolean = false,
    val balancePaise: Long? = null,
    val balanceAt: Long = 0,
    val limitPaise: Long? = null,
    val limitAt: Long = 0,
    /** Card only: day of month the statement is generated. */
    val statementDay: Int = 3,
    /** Card only: day of month the bill is due. */
    val dueDay: Int = 20,
    val statementPaise: Long? = null,
    val minDuePaise: Long? = null,
    /** Epoch day of the latest statement's due date. */
    val dueDate: Long? = null,
    /** When the latest statement message arrived (millis). */
    val statementAt: Long = 0,
    /** Set when this turned out to be the same as another account (e.g. a debit card number): its messages go there. */
    val mergedIntoId: Long? = null,
    /** Transactions before this time (millis) are hidden: "start fresh" for a messy bank history. 0 = show all. */
    @ColumnInfo(defaultValue = "0")
    val trackFrom: Long = 0,
    /** Card only: total credit limit, typed in once (banks only send the available limit). */
    val creditLimitPaise: Long? = null,
)

/** mergedIntoId value for an account the person deleted: its messages are ignored from then on. */
const val DELETED_ACCOUNT = -1L

val AccountEntity.isCard: Boolean get() = type == AccountTypes.CARD

@Entity(
    tableName = "txns",
    indices = [Index(value = ["smsKey"], unique = true), Index("time"), Index("accountId")],
)
data class TxnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val amountPaise: Long,
    val kind: String,
    val merchant: String,
    val merchantKey: String = "",
    val vpa: String? = null,
    val category: String,
    /** Who this was for (spends) or who paid it back (money in). Null means it's yours. */
    val personId: Long? = null,
    val needsReview: Boolean = false,
    /** "Don't track": hidden from every list and total (kept so the SMS isn't read again). */
    val excluded: Boolean = false,
    val note: String = "",
    val time: Long,
    val smsKey: String? = null,
    val smsBody: String? = null,
    val source: String = "SMS",
)

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val archived: Boolean = false,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val emoji: String = "📦",
    val sort: Int = 100,
)

/** What the app learned from a correction: every spend at this merchant gets this category and person. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: String? = null,
    val personId: Long? = null,
    /** True when the person choice was "me" explicitly (so personId null is a real choice). */
    val personSet: Boolean = false,
    /** Don't track anything from this merchant. */
    @ColumnInfo(defaultValue = "0")
    val ignore: Boolean = false,
)

/** A card EMI being paid for someone (or for you when personId is null). */
@Entity(tableName = "emis")
data class EmiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long?,
    val accountId: Long?,
    val label: String,
    val monthlyPaise: Long,
    val months: Int,
    /** First instalment month, "2026-11". */
    val firstMonth: String,
    val note: String = "",
)

/** Money someone paid back outside the tracked accounts (cash, someone else's account). */
@Entity(tableName = "settlements")
data class SettlementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val amountPaise: Long,
    val time: Long,
    val note: String = "",
)
