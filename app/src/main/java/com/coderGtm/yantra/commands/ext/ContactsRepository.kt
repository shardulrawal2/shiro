package com.coderGtm.yantra.commands.ext

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.commands.ContactChoice
import com.coderGtm.yantra.search.FuzzyMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class ContactRecord(
    val contactId: String,
    val displayName: String,
    val normalizedName: String,
    val primaryPhoneNumber: String,
    val phoneLabel: String = "Mobile",
) {
    fun toChoice(): ContactChoice = ContactChoice(
        displayName = displayName,
        phoneNumber = primaryPhoneNumber,
        phoneLabel = phoneLabel,
    )
}

sealed class ContactResolution {
    data object NotFound : ContactResolution()
    data class Unique(val choice: ContactChoice) : ContactResolution()
    data class Ambiguous(val choices: List<ContactChoice>) : ContactResolution()
}

/**
 * Lazy-loaded ContactsContract repository preserving multi-number entries and supporting
 * unambiguous contact resolution (never silently dialing an ambiguous match).
 */
class ContactsRepository(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val appContext = context.applicationContext
    private val _contactsFlow = MutableStateFlow<List<ContactRecord>>(emptyList())
    val contactsFlow: StateFlow<List<ContactRecord>> = _contactsFlow.asStateFlow()

    @Volatile
    var contactsFetched: Boolean = false
        private set

    @Volatile
    private var testOverrideContacts: List<ContactRecord>? = null

    @Volatile
    private var observerRegistered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scope.launch { refreshContacts() }
        }
    }

    fun setContactsForTest(records: List<ContactRecord>) {
        testOverrideContacts = records
        _contactsFlow.value = records
        contactsFetched = true
    }

    fun hasReadContactsPermission(): Boolean {
        if (testOverrideContacts != null) return true
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun ensureLoaded(): List<ContactRecord> {
        testOverrideContacts?.let { return it }
        if (!hasReadContactsPermission()) {
            return emptyList()
        }
        registerObserverIfNeeded()
        if (!contactsFetched) {
            refreshContacts()
        }
        return _contactsFlow.value
    }

    suspend fun refreshContacts(): List<ContactRecord> {
        testOverrideContacts?.let { return it }
        if (!hasReadContactsPermission()) {
            contactsFetched = false
            _contactsFlow.value = emptyList()
            return emptyList()
        }
        registerObserverIfNeeded()
        val loaded = withContext(Dispatchers.IO) {
            val map = linkedMapOf<String, ContactRecord>()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
            )
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getString(idCol).orEmpty() else ""
                    val name = if (nameCol >= 0) cursor.getString(nameCol)?.trim().orEmpty() else ""
                    val num = if (numCol >= 0) cursor.getString(numCol)?.trim().orEmpty() else ""
                    val type = if (typeCol >= 0) cursor.getInt(typeCol) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val customLabel = if (labelCol >= 0) cursor.getString(labelCol) else null
                    val labelStr = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        appContext.resources,
                        type,
                        customLabel,
                    ).toString().ifBlank { "Phone" }
                    val cleanDigits = num.filter { it.isDigit() || it == '+' }
                    val key = "$id|$name|$cleanDigits"
                    if (name.isNotEmpty() && num.isNotEmpty() && !map.containsKey(key)) {
                        map[key] = ContactRecord(
                            contactId = id,
                            displayName = name,
                            normalizedName = AppBlock.normalizeLabel(name),
                            primaryPhoneNumber = num,
                            phoneLabel = labelStr,
                        )
                    }
                }
            }
            map.values.toList()
        }
        contactsFetched = true
        _contactsFlow.value = loaded
        return loaded
    }

    suspend fun resolveContactQuery(query: String): ContactResolution {
        val list = ensureLoaded()
        return resolveFromRecords(query, list)
    }

    suspend fun findBestContact(query: String): ContactRecord? {
        val list = ensureLoaded()
        return when (val res = resolveFromRecords(query, list)) {
            is ContactResolution.Unique -> ContactRecord(
                contactId = "",
                displayName = res.choice.displayName,
                normalizedName = AppBlock.normalizeLabel(res.choice.displayName),
                primaryPhoneNumber = res.choice.phoneNumber,
                phoneLabel = res.choice.phoneLabel,
            )
            else -> null
        }
    }

    private fun registerObserverIfNeeded() {
        if (observerRegistered) return
        synchronized(this) {
            if (observerRegistered) return
            runCatching {
                appContext.contentResolver.registerContentObserver(
                    ContactsContract.Contacts.CONTENT_URI,
                    true,
                    observer,
                )
                observerRegistered = true
            }
        }
    }

    companion object {
        fun isDirectPhoneNumber(raw: String): Boolean {
            val clean = raw.trim()
            return clean.any { it.isDigit() } &&
                clean.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }
        }

        fun resolveFromRecords(query: String, list: List<ContactRecord>): ContactResolution {
            val trimmed = query.trim()
            if (trimmed.isEmpty() || list.isEmpty()) return ContactResolution.NotFound
            val normQuery = AppBlock.normalizeLabel(trimmed)

            // 1. Exact full-name matches (deduped by number)
            val exactMatches = list
                .filter { it.normalizedName == normQuery }
                .distinctBy { "${it.normalizedName}|${it.primaryPhoneNumber.filter(Char::isDigit)}" }
            if (exactMatches.size == 1) {
                return ContactResolution.Unique(exactMatches.first().toChoice())
            }
            if (exactMatches.size > 1) {
                return ContactResolution.Ambiguous(exactMatches.map { it.toChoice() })
            }

            // 2. Substring / word-prefix / fuzzy matches
            val scored = list.mapNotNull { record ->
                val lowerName = record.normalizedName
                val words = lowerName.split(' ').filter { it.isNotEmpty() }
                val startsWithWord = words.any { it.startsWith(normQuery) }
                val contains = lowerName.contains(normQuery)
                val fuzzy = FuzzyMatcher.findSimilarity(trimmed, record.displayName)
                when {
                    startsWithWord -> record to (2.0 + fuzzy)
                    contains -> record to (1.5 + fuzzy)
                    fuzzy >= 0.45 -> record to fuzzy
                    else -> null
                }
            }
                .sortedWith(
                    compareByDescending<Pair<ContactRecord, Double>> { it.second }
                        .thenBy { it.first.displayName.lowercase(Locale.ROOT) },
                )
                .map { it.first }
                .distinctBy { "${it.displayName}|${it.primaryPhoneNumber.filter(Char::isDigit)}" }

            return when (scored.size) {
                0 -> ContactResolution.NotFound
                1 -> ContactResolution.Unique(scored.first().toChoice())
                else -> ContactResolution.Ambiguous(scored.take(20).map { it.toChoice() })
            }
        }
    }
}
