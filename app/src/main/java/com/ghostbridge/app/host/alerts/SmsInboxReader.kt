package com.ghostbridge.app.host.alerts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.SmsMessageEntry
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmsInboxReader(private val context: Context) {
    private val tag = "SmsInbox"

    suspend fun loadMessages(query: String = "", limit: Int = 40): List<SmsMessageEntry> =
        withContext(Dispatchers.IO) {
            if (!PermissionHelper.hasSmsPermissions(context)) {
                return@withContext emptyList()
            }
            val maxItems = limit.coerceIn(1, 80)
            val trimmed = query.trim()
            val selection: String?
            val selectionArgs: Array<String>?
            if (trimmed.isEmpty()) {
                selection = null
                selectionArgs = null
            } else {
                selection = "${Telephony.Sms.ADDRESS} LIKE ? OR ${Telephony.Sms.BODY} LIKE ?"
                val like = "%$trimmed%"
                selectionArgs = arrayOf(like, like)
            }

            val nameCache = HashMap<String, String>()
            val results = mutableListOf<SmsMessageEntry>()
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE
            )

            runCatching {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(Telephony.Sms._ID)
                    val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                    val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)

                    while (cursor.moveToNext() && results.size < maxItems) {
                        val id = if (idIdx >= 0) cursor.getLong(idIdx) else results.size.toLong()
                        val address = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else "SMS"
                        val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                        val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val rawType = if (typeIdx >= 0) cursor.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                        val isSent = rawType == Telephony.Sms.MESSAGE_TYPE_SENT

                        val contactName = nameCache.getOrPut(address) {
                            resolveContactName(address)
                        }
                        results.add(
                            SmsMessageEntry(
                                id = id,
                                address = address,
                                contactName = contactName,
                                body = body,
                                timestampMs = dateMs,
                                isSent = isSent,
                                otpCode = if (isSent) null else OtpExtractor.extract(body)
                            )
                        )
                    }
                }
            }.onFailure {
                DiagnosticLog.error(tag, "Failed to query SMS inbox", it)
            }
            results
        }

    private fun resolveContactName(address: String): String {
        if (address.isBlank() || !PermissionHelper.hasContactsPermission(context)) return ""
        if (address.any { it.isLetter() }) return ""
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }
}
