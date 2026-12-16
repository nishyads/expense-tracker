package com.kharcha.app.sms

import java.time.LocalDate
import java.time.Month

enum class Bank(val label: String) { SBI("SBI"), KOTAK("Kotak"), ICICI("ICICI"), HDFC("HDFC"), AXIS("Axis"), OTHER("Bank") }

enum class AccountType { BANK, CARD }

enum class SmsKind {
    /** Money went out (spend, UPI send, ATM, transfer). */
    DEBIT,
    /** Money came in to a bank account. */
    CREDIT,
    /** A refund or reversal of an earlier spend. */
    REFUND,
    /** A payment made towards the credit card bill. */
    CARD_PAYMENT,
    /** Monthly card statement: total due, minimum due, due date. */
    STATEMENT,
}

data class ParsedSms(
    val kind: SmsKind,
    val bank: Bank,
    val accountType: AccountType,
    val last4: String?,
    val amountPaise: Long,
    val merchant: String? = null,
    val vpa: String? = null,
    val balancePaise: Long? = null,
    val availableLimitPaise: Long? = null,
    val minDuePaise: Long? = null,
    val dueDate: LocalDate? = null,
    /** True when the message says it went to/towards a credit card (paying the card bill from a bank account). */
    val towardsCard: Boolean = false,
    /** Every account/card number in the message, most likely to be yours first. */
    val last4Candidates: List<String> = listOfNotNull(last4),
)

/**
 * Reads bank transaction SMS from the trusted banks only and pulls out the amount,
 * direction, account, merchant and balance. Everything else (OTPs, offers, reminders,
 * failed or requested payments) is ignored.
 */
object SmsParser {

    /** Which banks' messages we read. Anything from any other sender is never looked at. */
    fun bankForSender(sender: String): Bank? {
        val s = sender.uppercase().replace(Regex("[^A-Z0-9]"), "")
        return when {
            "ICICI" in s -> Bank.ICICI
            "KOTAK" in s || "KMBANK" in s || "KMBL" in s -> Bank.KOTAK
            "SBI" in s || "SBIN" in s -> Bank.SBI
            "HDFC" in s -> Bank.HDFC
            "AXIS" in s -> Bank.AXIS
            else -> null
        }
    }

    private val ignoreWords = listOf(
        "otp", "one time password", "verification code", "do not share",
        "will be debited", "will be credited", "has requested", "requested money", "collect request",
        "request of", "is requesting", "declined", "failed", "unsuccessful", "could not be", "not processed",
        "pre-approved", "preapproved", "eligible for", "apply now", "get up to", "limit increase", "click here",
        "insta loan", "auto debit is scheduled", "autopay is scheduled", "e-mandate", "mandate is", "standing instruction",
        "reminder", "is due on", "overdue",
    )

    private const val NUM = "([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
    private const val CUR = "(?:rs\\.?|inr|₹)"
    private val amountRe = Regex("$CUR\\s*$NUM", RegexOption.IGNORE_CASE)
    private val bareAmountRe = Regex("(?:debited by|credited by|debited for|credited with|debit of|credit of)\\s*$CUR?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val balanceRe = Regex("(?:avl\\.?\\s*bal(?:ance)?|available\\s+bal(?:ance)?|a/c\\s+bal(?:ance)?|clear\\s+bal(?:ance)?|\\bbal(?:ance)?)\\s*(?:is|:|-|of)?\\s*:?\\s*$CUR?\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val limitRe = Regex("(?:avl\\.?\\s*(?:lmt|limit|credit\\s+limit)|available\\s+(?:credit\\s+)?(?:limit|lmt))\\s*(?:is|:|-|of)?\\s*:?\\s*$CUR?\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val last4Re = Regex("\\b(?:card|a/?c|acct|account)[\\s:.#-]*(?:no\\.?|number|ending(?:\\s+with|\\s+in)?)?[\\s:.#-]*([xX*•.\\d]*\\d{3,4})(?!\\d)", RegexOption.IGNORE_CASE)
    private val vpaRe = Regex("\\b([a-zA-Z0-9][a-zA-Z0-9._-]{1,60}@[a-zA-Z][a-zA-Z0-9]{1,20})\\b")

    fun parse(sender: String, body: String): ParsedSms? {
        val bank = bankForSender(sender) ?: return null
        val text = body.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        val lower = text.lowercase()
        if (ignoreWords.any { it in lower } && !isStatement(lower)) return null

        // "debited ... trf to ICICI Credit Card" is a bank account paying the card bill, not a card message.
        val paysCard = Regex("\\b(a/?c|acct|account)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            towardsCardRe.containsMatchIn(text) && !Regex("payment of|payment received|received on your", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val isCard = !paysCard && isCardMessage(lower, sender)
        val type = if (isCard) AccountType.CARD else AccountType.BANK
        val candidates = findLast4s(text)
        val last4 = candidates.firstOrNull()
        val balance = if (!isCard) balanceRe.find(text)?.let { toPaise(it.groupValues[1]) } else null
        val limit = limitRe.find(text)?.let { toPaise(it.groupValues[1]) }

        if (isStatement(lower)) {
            if (!isCard) return null
            val total = Regex("total(?:\\s+amount)?(?:\\s+amt)?(?:\\s+due)?(?:\\s+of)?[\\s:]*$CUR\\s*$NUM", RegexOption.IGNORE_CASE)
                .find(text)?.let { toPaise(it.groupValues[1]) }
                ?: firstTxnAmount(text) ?: return null
            val min = Regex("min(?:imum)?(?:\\s+amount)?(?:\\s+amt)?(?:\\s+due)?(?:\\s+of)?[\\s:]*$CUR\\s*$NUM", RegexOption.IGNORE_CASE)
                .find(text)?.let { toPaise(it.groupValues[1]) }
            return ParsedSms(SmsKind.STATEMENT, bank, type, last4, total, minDuePaise = min, dueDate = findDueDate(text), availableLimitPaise = limit, last4Candidates = candidates)
        }

        val amount = firstTxnAmount(text) ?: return null
        if (amount <= 0) return null

        if (isCard && ("payment of" in lower || "payment" in lower && ("received" in lower || "credited" in lower))
            && !("spent" in lower)
        ) {
            return ParsedSms(SmsKind.CARD_PAYMENT, bank, type, last4, amount, availableLimitPaise = limit, last4Candidates = candidates)
        }

        val kind = when {
            Regex("\\brefund|\\breversal|\\breversed|\\bcashback").containsMatchIn(lower) -> SmsKind.REFUND
            else -> direction(lower) ?: return null
        }
        val vpa = vpaRe.find(text)?.groupValues?.get(1)?.lowercase()?.takeUnless { it.endsWith("@sbi") && it.startsWith("x") }
        val merchant = findMerchant(text, kind)
            ?: if (kind == SmsKind.DEBIT && Regex("\\batm\\b|cash withdrawal|cash wdl").containsMatchIn(lower)) "ATM withdrawal" else null
        val towardsCard = paysCard && kind == SmsKind.DEBIT
        return ParsedSms(
            kind = kind,
            bank = bank,
            accountType = type,
            last4 = last4,
            amountPaise = amount,
            merchant = merchant,
            vpa = vpa,
            balancePaise = balance,
            availableLimitPaise = limit,
            towardsCard = towardsCard,
            last4Candidates = candidates,
        )
    }

    private val towardsCardRe = Regex("(towards|to|for)\\s+(your\\s+)?(\\w+\\s+){0,3}credit\\s*card|\\bcred\\b|\\bcc\\s*(bill|payment)|card\\s+bill", RegexOption.IGNORE_CASE)

    private fun isStatement(lower: String) =
        "statement" in lower && ("due" in lower || "minimum" in lower || "min amt" in lower || "min. amt" in lower)

    private fun isCardMessage(lower: String, sender: String): Boolean {
        val s = sender.uppercase()
        if ("SBICRD" in s || "SBICARD" in s || "SBMSMS" in s) return true
        if ("debit card" in lower) return false
        if ("credit card" in lower) return true
        if (Regex("\\bcard\\b").containsMatchIn(lower) && ("limit" in lower || "lmt" in lower)) return true
        if (Regex("\\bcard\\b").containsMatchIn(lower) && "spent" in lower && !Regex("\\ba/?c\\b|account").containsMatchIn(lower)) return true
        return false
    }

    /** Debit or credit, decided by whichever keyword appears first in the message. */
    private fun direction(lower: String): SmsKind? {
        val debit = Regex("\\b(debited|spent|sent|withdrawn|withdrawal|has a debit|debit of|paid|purchase|used at|used for|txn of|transferred to|transfer to)\\b").find(lower)?.range?.first
        val credit = Regex("\\b(credited|received|deposited|has a credit|credit of|to your a/?c|to your account|in your a/?c)").find(lower)?.range?.first
        return when {
            debit == null && credit == null -> null
            credit == null -> SmsKind.DEBIT
            debit == null -> SmsKind.CREDIT
            debit < credit -> SmsKind.DEBIT
            else -> SmsKind.CREDIT
        }
    }

    /** The transaction amount: the first rupee amount that isn't a balance or limit. */
    private fun firstTxnAmount(text: String): Long? {
        val lower = text.lowercase()
        val excluded = (balanceRe.findAll(text) + limitRe.findAll(text)).map { it.groups[1]!!.range }.toList()
        val candidates = (amountRe.findAll(text).map { it.groups[1]!! } + bareAmountRe.findAll(text).map { it.groups[1]!! })
            .filter { g -> excluded.none { it.first == g.range.first } }
            .filter { g ->
                val before = lower.substring(maxOf(0, g.range.first - 22), g.range.first)
                !Regex("bal|limit|lmt|min(imum)?\\s").containsMatchIn(before)
            }
            .sortedBy { it.range.first }
            .toList()
        return candidates.firstOrNull()?.let { toPaise(it.value) }
    }

    fun toPaise(num: String): Long? {
        val clean = num.replace(",", "").trimEnd('.')
        val d = clean.toBigDecimalOrNull() ?: return null
        return d.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    /**
     * Account/card numbers in the message, best guess for *yours* first. Messages about money
     * arriving often name the sender's account too ("credited to your A/c X1234 from A/c X9988"),
     * so numbers after "your" come first and numbers after "from", "by", "remitter" etc. come last.
     */
    fun findLast4s(text: String): List<String> {
        val lower = text.lowercase()
        data class Hit(val digits: String, val score: Int, val pos: Int)
        val hits = mutableListOf<Hit>()
        last4Re.findAll(text).forEach { m ->
            val raw = m.groupValues[1]
            val digits = raw.filter { it.isDigit() }
            if (!(digits.length in 3..6 || raw.any { it == 'x' || it == 'X' || it == '*' })) return@forEach
            val before = lower.substring(maxOf(0, m.range.first - 18), m.range.first)
            val score = when {
                Regex("\\b(your|ur|yr)\\s*(\\w+\\s+){0,3}$").containsMatchIn(before) -> 0
                Regex("\\b(from|by|of|remitter|sender|beneficiary|payee|benef)\\s*(\\w+\\s+){0,2}$").containsMatchIn(before) -> 2
                Regex("\\b(to|trf to|transfer to|credited to|sent to)\\s*(\\w+\\s+){0,2}$").containsMatchIn(before) && "debited" in lower -> 2
                else -> 1
            }
            hits += Hit(digits.takeLast(4), score, m.range.first)
        }
        return hits.sortedWith(compareBy({ it.score }, { it.pos })).map { it.digits }.distinct()
    }

    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )

    fun findDueDate(text: String): LocalDate? {
        val m = Regex("due\\s*(?:by|on|date)?\\s*(?:is)?[\\s:]*(\\d{1,2})[-/ ]?([A-Za-z]{3,9}|\\d{1,2})[-/ ,]*(\\d{2,4})", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val day = m.groupValues[1].toInt()
        val mon = m.groupValues[2].let { it.toIntOrNull() ?: months[it.take(3).lowercase()] } ?: return null
        var year = m.groupValues[3].toInt()
        if (year < 100) year += 2000
        return runCatching { LocalDate.of(year, Month.of(mon), day) }.getOrNull()
    }

    private val stopTail = Regex(
        "\\s*(?:\\bon\\s+\\d|\\bon\\s+date|\\bref\\b|\\brefno|\\bref\\s*no|\\bupi\\s*ref|\\bavl|\\bavailable|\\bif not|\\bnot you|\\bcall\\b|\\bto dispute|\\bthank|\\(|\\. |\\.$|,|\\btxn|\\bimps|\\bvia\\b).*$",
        RegexOption.IGNORE_CASE,
    )

    fun findMerchant(text: String, kind: SmsKind): String? {
        val patterns = buildList {
            add(Regex("UPI[-/](?:P2[AM]/)?\\d{6,}[-/]([^/.\\n]+?)(?:[-/.]|\\s+on\\s|$)", RegexOption.IGNORE_CASE))
            add(Regex("\\bon\\s+\\d{1,2}[-/ ][A-Za-z0-9]{2,3}[-/ ]\\d{2,4}\\s+(?:at|on|for)\\s+(.+)", RegexOption.IGNORE_CASE))
            add(Regex("\\b(?:at|@)\\s+([A-Za-z0-9].+)", RegexOption.IGNORE_CASE))
            add(Regex("\\btrf to\\s+(.+)", RegexOption.IGNORE_CASE))
            if (kind == SmsKind.CREDIT || kind == SmsKind.REFUND) {
                add(Regex("\\b(?:transfer from|trf from|from)\\s+(?:a/?c\\s+\\S+\\s+of\\s+)?(?:vpa\\s+)?(.+)", RegexOption.IGNORE_CASE))
                add(Regex("\\bby\\s+(?!transfer\\b)(.+)", RegexOption.IGNORE_CASE))
            } else {
                add(Regex("\\b(?:to|towards)\\s+(?:vpa\\s+)?(?!your\\b|a/c\\b)(.+)", RegexOption.IGNORE_CASE))
            }
            add(Regex("\\binfo[:\\s]+(?:upi/\\w+/\\d+/)?(.+)", RegexOption.IGNORE_CASE))
        }
        for (p in patterns) {
            val raw = p.find(text)?.groupValues?.get(1) ?: continue
            val cleaned = cleanMerchant(raw)
            if (cleaned != null) return cleaned
        }
        return null
    }

    private fun cleanMerchant(raw: String): String? {
        var s = raw.replace(stopTail, "").trim().trim('.', '-', ':', '/', ' ')
        if ('@' in s) {
            // A UPI ID: keep the part before @, but use the whole ID if that's all we have.
            s = s.substringBefore('@').replace(Regex("[._-]+"), " ").trim()
        }
        s = s.replace(Regex("^(mr|mrs|ms|m/s)\\.?\\s+", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("\\b\\d{6,}\\b"), "").replace(Regex("\\s+"), " ").trim()
        if (s.length < 2 || s.length > 48) return null
        if (s.all { it.isDigit() || it == ' ' }) return null
        val bad = listOf("your", "a/c", "ac ", "account", "card", "rs", "inr", "date", "the", "you", "self")
        if (bad.any { s.equals(it, ignoreCase = true) }) return null
        if (Regex("^(your|a/c|ac)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)) return null
        return titleCase(s)
    }

    private val acronyms = setOf(
        "ATM", "UPI", "SBI", "ICICI", "HDFC", "IMPS", "NEFT", "RTGS", "PVR", "KFC", "BBQ", "LIC", "EMI", "IRCTC",
        "HP", "BP", "IOCL", "HPCL", "BPCL", "OYO", "MRF", "DLF", "ITC", "TCS", "H&M", "NA", "IN",
    ).minus(setOf("NA", "IN"))

    /** "SWIGGY" -> "Swiggy", "RAJU TEA STALL" -> "Raju Tea Stall", keeping real acronyms like ATM, IRCTC. */
    fun titleCase(s: String): String = s.split(' ').joinToString(" ") { w ->
        when {
            w.uppercase() in acronyms -> w.uppercase()
            w.any { it.isDigit() } -> w
            else -> w.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}
