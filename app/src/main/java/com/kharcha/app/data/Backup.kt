package com.kharcha.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Everything in the app as one JSON file: for moving to a new phone or keeping a copy. */
object Backup {

    data class Data(
        val accounts: List<AccountEntity>,
        val txns: List<TxnEntity>,
        val people: List<PersonEntity>,
        val categories: List<CategoryEntity>,
        val rules: List<RuleEntity>,
        val emis: List<EmiEntity>,
        val settlements: List<SettlementEntity>,
    )

    fun toJson(d: Data): String = JSONObject().apply {
        put("app", "Kharcha")
        put("format", 1)
        put("accounts", JSONArray().apply {
            d.accounts.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id); put("bank", a.bank); put("type", a.type); put("last4", a.last4); put("name", a.name)
                    put("hidden", a.hidden); putOpt("balance", a.balancePaise); put("balanceAt", a.balanceAt)
                    putOpt("limit", a.limitPaise); put("limitAt", a.limitAt); put("statementDay", a.statementDay); put("dueDay", a.dueDay)
                    putOpt("statement", a.statementPaise); putOpt("minDue", a.minDuePaise); putOpt("dueDate", a.dueDate); put("statementAt", a.statementAt); putOpt("mergedInto", a.mergedIntoId); put("trackFrom", a.trackFrom); putOpt("creditLimit", a.creditLimitPaise)
                })
            }
        })
        put("txns", JSONArray().apply {
            d.txns.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); putOpt("accountId", t.accountId); put("amount", t.amountPaise); put("kind", t.kind)
                    put("merchant", t.merchant); put("merchantKey", t.merchantKey); putOpt("vpa", t.vpa); put("category", t.category)
                    putOpt("personId", t.personId); put("needsReview", t.needsReview); put("excluded", t.excluded); put("note", t.note)
                    put("time", t.time); putOpt("smsKey", t.smsKey); putOpt("sms", t.smsBody); put("source", t.source)
                })
            }
        })
        put("people", JSONArray().apply {
            d.people.forEach { put(JSONObject().apply { put("id", it.id); put("name", it.name); put("archived", it.archived) }) }
        })
        put("categories", JSONArray().apply {
            d.categories.forEach { put(JSONObject().apply { put("name", it.name); put("emoji", it.emoji); put("sort", it.sort) }) }
        })
        put("rules", JSONArray().apply {
            d.rules.forEach { r ->
                put(JSONObject().apply { put("key", r.merchantKey); putOpt("category", r.category); putOpt("personId", r.personId); put("personSet", r.personSet); put("ignore", r.ignore) })
            }
        })
        put("emis", JSONArray().apply {
            d.emis.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id); putOpt("personId", e.personId); putOpt("accountId", e.accountId); put("label", e.label)
                    put("monthly", e.monthlyPaise); put("months", e.months); put("firstMonth", e.firstMonth); put("note", e.note)
                })
            }
        })
        put("settlements", JSONArray().apply {
            d.settlements.forEach { s ->
                put(JSONObject().apply { put("id", s.id); put("personId", s.personId); put("amount", s.amountPaise); put("time", s.time); put("note", s.note) })
            }
        })
    }.toString()

    private fun JSONObject.longOrNull(k: String) = if (has(k) && !isNull(k)) getLong(k) else null
    private fun JSONObject.strOrNull(k: String) = if (has(k) && !isNull(k)) getString(k) else null
    private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    fun fromJson(text: String): Data {
        val o = JSONObject(text)
        require(o.optString("app") == "Kharcha") { "This isn't a Kharcha backup file." }
        return Data(
            accounts = o.optJSONArray("accounts").map { a ->
                AccountEntity(
                    id = a.getLong("id"), bank = a.getString("bank"), type = a.getString("type"), last4 = a.getString("last4"),
                    name = a.getString("name"), hidden = a.optBoolean("hidden"), balancePaise = a.longOrNull("balance"),
                    balanceAt = a.optLong("balanceAt"), limitPaise = a.longOrNull("limit"), limitAt = a.optLong("limitAt"),
                    statementDay = a.optInt("statementDay", 3), dueDay = a.optInt("dueDay", 20),
                    statementPaise = a.longOrNull("statement"), minDuePaise = a.longOrNull("minDue"),
                    dueDate = a.longOrNull("dueDate"), statementAt = a.optLong("statementAt"),
                    mergedIntoId = a.longOrNull("mergedInto"), trackFrom = a.optLong("trackFrom"), creditLimitPaise = a.longOrNull("creditLimit"),
                )
            },
            txns = o.optJSONArray("txns").map { t ->
                TxnEntity(
                    id = t.getLong("id"), accountId = t.longOrNull("accountId"), amountPaise = t.getLong("amount"),
                    kind = t.getString("kind"), merchant = t.getString("merchant"), merchantKey = t.optString("merchantKey"),
                    vpa = t.strOrNull("vpa"), category = t.getString("category"), personId = t.longOrNull("personId"),
                    needsReview = t.optBoolean("needsReview"), excluded = t.optBoolean("excluded"), note = t.optString("note"),
                    time = t.getLong("time"), smsKey = t.strOrNull("smsKey"), smsBody = t.strOrNull("sms"), source = t.optString("source", "SMS"),
                )
            },
            people = o.optJSONArray("people").map { PersonEntity(it.getLong("id"), it.getString("name"), it.optBoolean("archived")) },
            categories = o.optJSONArray("categories").map { CategoryEntity(it.getString("name"), it.optString("emoji", "📦"), it.optInt("sort", 100)) },
            rules = o.optJSONArray("rules").map {
                RuleEntity(it.getString("key"), it.strOrNull("category"), it.longOrNull("personId"), it.optBoolean("personSet"), it.optBoolean("ignore"))
            },
            emis = o.optJSONArray("emis").map { e ->
                EmiEntity(
                    id = e.getLong("id"), personId = e.longOrNull("personId"), accountId = e.longOrNull("accountId"),
                    label = e.getString("label"), monthlyPaise = e.getLong("monthly"), months = e.getInt("months"),
                    firstMonth = e.getString("firstMonth"), note = e.optString("note"),
                )
            },
            settlements = o.optJSONArray("settlements").map { s ->
                SettlementEntity(s.getLong("id"), s.getLong("personId"), s.getLong("amount"), s.getLong("time"), s.optString("note"))
            },
        )
    }
}
