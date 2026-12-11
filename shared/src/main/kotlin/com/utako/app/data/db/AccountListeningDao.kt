package com.utako.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AccountListeningDao {
    @Query("SELECT * FROM account_listens WHERE userId = :user ORDER BY startedAt, deviceId")
    abstract fun observeRows(user: String): Flow<List<AccountListenEntity>>
    @Query("SELECT * FROM account_recoveries WHERE userId = :user ORDER BY date")
    abstract fun observeRecoveries(user: String): Flow<List<AccountRecoveryEntity>>
    @Query("SELECT * FROM account_listens WHERE userId = :user ORDER BY startedAt, deviceId")
    abstract suspend fun rows(user: String): List<AccountListenEntity>
    @Query("SELECT * FROM account_recoveries WHERE userId = :user ORDER BY date")
    abstract suspend fun recoveries(user: String): List<AccountRecoveryEntity>
    @Query("SELECT COALESCE((SELECT clearedBefore FROM account_listening_state WHERE userId = :user), 0)")
    abstract suspend fun clearedBefore(user: String): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insertState(state: AccountListeningStateEntity)
    @Query("UPDATE account_listening_state SET clearedBefore = MAX(clearedBefore, :before) WHERE userId = :user")
    protected abstract suspend fun advanceClear(user: String, before: Long)
    @Query("DELETE FROM account_listens WHERE userId = :user AND startedAt <= :before")
    protected abstract suspend fun deleteRows(user: String, before: Long)
    @Query("DELETE FROM account_recoveries WHERE userId = :user AND recoveredAt <= :before")
    protected abstract suspend fun deleteRecoveries(user: String, before: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insertRow(row: AccountListenEntity)
    @Query("UPDATE account_listens SET secondsHeard = MAX(secondsHeard, :seconds), skipped = :skipped, pending = 1 WHERE userId = :user AND deviceId = :device AND startedAt = :at AND secondsHeard <= :seconds")
    abstract suspend fun heard(user: String, device: String, at: Long, seconds: Int, skipped: Boolean)
    @Query("SELECT * FROM account_listens WHERE userId = :user AND deviceId = :device AND pending = 1 AND songId NOT LIKE 'local:%' ORDER BY startedAt LIMIT :limit")
    abstract suspend fun pending(user: String, device: String, limit: Int): List<AccountListenEntity>
    @Query("UPDATE account_listens SET pending = 0 WHERE userId = :user AND deviceId = :device AND startedAt = :at AND secondsHeard = :seconds AND skipped = :skipped")
    abstract suspend fun acknowledge(user: String, device: String, at: Long, seconds: Int, skipped: Boolean)
    @Query("UPDATE account_listens SET secondsHeard = MAX(secondsHeard, :seconds), skipped = CASE WHEN :seconds >= secondsHeard THEN :skipped ELSE skipped END WHERE userId = :user AND deviceId = :device AND startedAt = :at")
    protected abstract suspend fun mergeSeconds(user: String, device: String, at: Long, seconds: Int, skipped: Boolean)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertRecovery(row: AccountRecoveryEntity)
    @Query("UPDATE account_recoveries SET pending = 0 WHERE userId = :user AND date = :date AND recoveredAt = :at")
    abstract suspend fun acknowledgeRecovery(user: String, date: String, at: Long)

    @Transaction open suspend fun record(row: AccountListenEntity) {
        require(row.secondsHeard >= 0 && row.startedAt > 0)
        if (row.startedAt > clearedBefore(row.userId)) {
            insertRow(row)
            if (row.pending) heard(row.userId, row.deviceId, row.startedAt, row.secondsHeard, row.skipped)
        }
    }

    @Transaction open suspend fun clear(user: String, before: Long) {
        insertState(AccountListeningStateEntity(user, before))
        advanceClear(user, before)
        val cutoff = clearedBefore(user)
        deleteRows(user, cutoff)
        deleteRecoveries(user, cutoff)
    }

    @Transaction open suspend fun merge(user: String, before: Long, rows: List<AccountListenEntity>, recoveries: List<AccountRecoveryEntity>) {
        clear(user, before)
        val cutoff = clearedBefore(user)
        rows.forEach { row ->
            require(row.userId == user && row.secondsHeard >= 0)
            if (row.startedAt > cutoff) {
                insertRow(row.copy(pending = false))
                mergeSeconds(user, row.deviceId, row.startedAt, row.secondsHeard, row.skipped)
            }
        }
        recoveries.forEach { row ->
            require(row.userId == user)
            if (row.recoveredAt > cutoff) insertRecovery(row.copy(pending = false))
        }
    }

    @Transaction open suspend fun importGuest(user: String, rows: List<AccountListenEntity>, recoveries: List<AccountRecoveryEntity>) {
        rows.forEach { require(it.userId == user); record(it) }
        // Import cannot revive a history already cleared in this account.
        if (clearedBefore(user) == 0L) recoveries.forEach { require(it.userId == user); insertRecovery(it) }
    }

    @Transaction open suspend fun snapshot(user: String): Pair<List<AccountListenEntity>, List<AccountRecoveryEntity>> =
        rows(user) to recoveries(user)
}
