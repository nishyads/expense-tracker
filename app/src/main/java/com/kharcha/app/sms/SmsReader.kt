package com.kharcha.app.sms

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.kharcha.app.KharchaApp
import com.kharcha.app.data.Repository
import com.kharcha.app.data.Settings
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.ui.common.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Reads bank messages already in the inbox. Only the trusted banks' messages are opened. */
object SmsReader {

    private val lock = Mutex()

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Reads the inbox from [sinceMillis] (or from where the last read stopped) and adds new transactions.
     * Returns how many new transactions were found.
     */
    suspend fun scan(context: Context, repo: Repository, settings: Settings, sinceMillis: Long? = null): Int =
        withContext(Dispatchers.IO) {
            if (!hasPermission(context)) return@withContext 0
            lock.withLock {
                // Re-read a day of overlap so nothing near the edge is missed; duplicates are skipped by key.
                val since = sinceMillis ?: (settings.lastScan - 24L * 3600 * 1000).coerceAtLeast(0)
                var added = 0
                var newest = settings.lastScan
                val rows = mutableListOf<Triple<String, String, Long>>()
                context.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    "${Telephony.Sms.DATE} >= ?",
                    arrayOf(since.toString()),
                    "${Telephony.Sms.DATE} ASC",
                )?.use { c ->
                    val ai = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                    val bi = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                    val di = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                    while (c.moveToNext()) {
                        val address = c.getString(ai) ?: continue
                        // Trusted senders only: other messages are never read past the sender name.
                        if (SmsParser.bankForSender(address) == null) continue
                        rows += Triple(address, c.getString(bi) ?: continue, c.getLong(di))
                    }
                }
                rows.forEach { (address, body, date) ->
                    if (repo.ingest(address, body, date) != null) added++
                    if (date > newest) newest = date
                }
                settings.lastScan = maxOf(newest, settings.lastScan)
                added
            }
        }
}

/** Picks up new bank messages the moment they arrive. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        // A long message arrives in parts; join them back into one.
        val sender = messages[0].originatingAddress ?: return
        if (SmsParser.bankForSender(sender) == null) return
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val time = System.currentTimeMillis()
        val app = context.applicationContext as KharchaApp
        val pending = goAsync()
        scope.launch {
            try {
                val t: TxnEntity? = app.repository.ingest(sender, body, time)
                if (t != null && t.needsReview && app.settings.notifyReview) Notifier.needsTag(context, t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
