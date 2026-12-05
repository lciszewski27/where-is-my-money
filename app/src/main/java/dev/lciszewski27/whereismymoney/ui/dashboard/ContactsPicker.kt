package dev.lciszewski27.whereismymoney.ui.dashboard

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract

/**
 * Builds and reads the device's own contact-picker intent.
 *
 * Using ACTION_GET_CONTENT with the Contacts directory lets the user choose
 * one or more contacts in the system UI, so the app only ever receives the
 * contacts the user explicitly picked. It needs no INTERNET access and never
 * leaves the device.
 */
internal object ContactsPicker {

    /** MIME type for the contacts directory (one URI per contact). */
    private const val CONTACTS_DIR_MIME = "vnd.android.cursor.dir/contact"

    /** Multi-select contact picker. */
    fun intent(): Intent =
        Intent(Intent.ACTION_GET_CONTENT).apply {
            type = CONTACTS_DIR_MIME
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }

    /**
     * Extract display names from a picker result. Handles both the single
     * (`data`) and multi (`clipData`) shapes. Returns de-duplicated, trimmed,
     * non-empty names in the order the user picked them.
     *
     * [resolver] is needed to read each contact's display name.
     */
    fun parseResult(resolver: ContentResolver, result: Intent?): List<String> {
        if (result == null) return emptyList()
        val uris = mutableListOf<Uri>()
        result.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        }
        result.data?.let { uris.add(it) }

        val names = linkedSetOf<String>()
        for (uri in uris) {
            displayNameFor(resolver, uri)?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
        }
        return names.toList()
    }

    private fun displayNameFor(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(
                uri,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)
                } else null
            }
        }.getOrNull()
}