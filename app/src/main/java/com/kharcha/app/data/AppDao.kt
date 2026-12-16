package com.kharcha.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AppDao {
    // Accounts
    @Query("SELECT * FROM accounts ORDER BY type DESC, bank, name")
    abstract fun accounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    abstract suspend fun accountsNow(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE bank = :bank AND type = :type AND last4 = :last4 LIMIT 1")
    abstract suspend fun findAccount(bank: String, type: String, last4: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :id")
    abstract suspend fun account(id: Long): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertAccount(a: AccountEntity): Long

    @Update
    abstract suspend fun updateAccount(a: AccountEntity)

    @Delete
    abstract suspend fun deleteAccount(a: AccountEntity)

    // Transactions
    @Query("SELECT * FROM txns ORDER BY time DESC")
    abstract fun txns(): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txns ORDER BY time DESC")
    abstract suspend fun txnsNow(): List<TxnEntity>

    @Query("SELECT * FROM txns WHERE id = :id")
    abstract fun txn(id: Long): Flow<TxnEntity?>

    @Query("SELECT * FROM txns WHERE id = :id")
    abstract suspend fun txnNow(id: Long): TxnEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertTxn(t: TxnEntity): Long

    @Update
    abstract suspend fun updateTxn(t: TxnEntity)

    @Query("DELETE FROM txns WHERE id = :id")
    abstract suspend fun deleteTxn(id: Long)

    @Query("SELECT COUNT(*) FROM txns WHERE smsKey = :key")
    abstract suspend fun hasSms(key: String): Int

    @Query("UPDATE txns SET accountId = :to WHERE accountId = :from")
    abstract suspend fun moveTxns(from: Long, to: Long)

    @Query("DELETE FROM txns WHERE accountId = :accountId")
    abstract suspend fun deleteTxnsOf(accountId: Long)

    @Query("UPDATE txns SET needsReview = 0 WHERE needsReview = 1")
    abstract suspend fun clearAllReview()

    @Query("UPDATE emis SET accountId = :to WHERE accountId = :from")
    abstract suspend fun moveEmis(from: Long, to: Long)

    // People
    @Query("SELECT * FROM people WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    abstract fun people(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people")
    abstract suspend fun peopleNow(): List<PersonEntity>

    @Insert
    abstract suspend fun insertPerson(p: PersonEntity): Long

    @Update
    abstract suspend fun updatePerson(p: PersonEntity)

    // Categories
    @Query("SELECT * FROM categories ORDER BY sort, name")
    abstract fun categories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories")
    abstract suspend fun categoriesNow(): List<CategoryEntity>

    @Upsert
    abstract suspend fun upsertCategory(c: CategoryEntity)

    @Query("DELETE FROM categories WHERE name = :name")
    abstract suspend fun deleteCategory(name: String)

    // Rules
    @Query("SELECT * FROM rules WHERE merchantKey = :key")
    abstract suspend fun rule(key: String): RuleEntity?

    @Query("SELECT * FROM rules")
    abstract suspend fun rulesNow(): List<RuleEntity>

    @Upsert
    abstract suspend fun upsertRule(r: RuleEntity)

    // EMIs
    @Query("SELECT * FROM emis ORDER BY firstMonth DESC")
    abstract fun emis(): Flow<List<EmiEntity>>

    @Query("SELECT * FROM emis")
    abstract suspend fun emisNow(): List<EmiEntity>

    @Upsert
    abstract suspend fun upsertEmi(e: EmiEntity): Long

    @Query("DELETE FROM emis WHERE id = :id")
    abstract suspend fun deleteEmi(id: Long)

    // Settlements
    @Query("SELECT * FROM settlements ORDER BY time DESC")
    abstract fun settlements(): Flow<List<SettlementEntity>>

    @Query("SELECT * FROM settlements")
    abstract suspend fun settlementsNow(): List<SettlementEntity>

    @Insert
    abstract suspend fun insertSettlement(s: SettlementEntity): Long

    @Query("DELETE FROM settlements WHERE id = :id")
    abstract suspend fun deleteSettlement(id: Long)

    // Restore
    @Query("DELETE FROM txns") abstract suspend fun clearTxns()
    @Query("DELETE FROM accounts") abstract suspend fun clearAccounts()
    @Query("DELETE FROM people") abstract suspend fun clearPeople()
    @Query("DELETE FROM categories") abstract suspend fun clearCategories()
    @Query("DELETE FROM rules") abstract suspend fun clearRules()
    @Query("DELETE FROM emis") abstract suspend fun clearEmis()
    @Query("DELETE FROM settlements") abstract suspend fun clearSettlements()

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putAccounts(l: List<AccountEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putTxns(l: List<TxnEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putPeople(l: List<PersonEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putCategories(l: List<CategoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putRules(l: List<RuleEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putEmis(l: List<EmiEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putSettlements(l: List<SettlementEntity>)

    @Transaction
    open suspend fun replaceAll(
        accounts: List<AccountEntity>, txns: List<TxnEntity>, people: List<PersonEntity>,
        categories: List<CategoryEntity>, rules: List<RuleEntity>, emis: List<EmiEntity>, settlements: List<SettlementEntity>,
    ) {
        clearTxns(); clearAccounts(); clearPeople(); clearCategories(); clearRules(); clearEmis(); clearSettlements()
        putAccounts(accounts); putPeople(people); putCategories(categories); putRules(rules)
        putEmis(emis); putSettlements(settlements); putTxns(txns)
    }
}
