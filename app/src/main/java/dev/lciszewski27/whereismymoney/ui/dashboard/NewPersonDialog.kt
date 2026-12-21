package dev.lciszewski27.whereismymoney.ui.dashboard

import android.content.ContentResolver
import android.provider.ContactsContract
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lciszewski27.whereismymoney.ui.components.ExpressiveLoadingIndicator
import dev.lciszewski27.whereismymoney.ui.components.PersonAvatar
import dev.lciszewski27.whereismymoney.ui.theme.MoneySpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A contact row read from the device address book. */
internal data class DeviceContact(
    val id: String,
    val name: String
)

/** Saves a Set<String> across configuration changes (dialogs hold selection state). */
private val StringSetSaver = Saver<Set<String>, List<String>>(
    save = { it.toList() },
    restore = { it.toSet() }
)

/**
 * Combined "add person" dialog: a name input that doubles as a filter over an
 * in-app contact list, so picking someone never leaves the app (unlike the
 * system document-style contact picker).
 *
 * - Tapping a contact toggles it into the selection; selected names appear as
 *   chips and are all created on confirm.
 * - A typed name that matches no known person is created as a new person.
 * - Names already tracked are filtered out of the list and typed names that
 *   collide with them are flagged instead of duplicated.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewPersonDialog(
    existingNames: List<String>,
    hasContactsPermission: Boolean,
    onRequestContactsPermission: () -> Unit,
    onCreatePerson: (String) -> Unit,
    onImportContacts: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedNames by rememberSaveable(stateSaver = StringSetSaver) {
        mutableStateOf(emptySet<String>())
    }

    // Device contacts load lazily and live in memory only; null means loading.
    val context = LocalContext.current
    var contacts by remember { mutableStateOf<List<DeviceContact>?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(hasContactsPermission, reloadKey) {
        if (!hasContactsPermission) {
            contacts = null
            return@LaunchedEffect
        }
        contacts = withContext(Dispatchers.IO) { loadDeviceContacts(context.contentResolver) }
    }

    val existingLower = remember(existingNames) {
        existingNames.mapTo(HashSet()) { it.lowercase(java.util.Locale.ROOT) }
    }
    val trimmedQuery = query.trim()
    val queryLower = trimmedQuery.lowercase(java.util.Locale.ROOT)

    // Contacts still available for picking: match the query, skip tracked names.
    val available = remember(contacts, queryLower, existingLower) {
        contacts
            ?.filter { contact ->
                val nameLower = contact.name.lowercase()
                nameLower.contains(queryLower) && nameLower !in existingLower
            }
            .orEmpty()
    }
    val isLoading = hasContactsPermission && contacts == null

    // A typed name is treated as a new person only when it does not exactly
    // match a contact row or an already-tracked person.
    val typedConflict = trimmedQuery.isNotEmpty() &&
            (queryLower in existingLower || selectedNames.any { it.equals(trimmedQuery, true) })
    val typedIsNewName = trimmedQuery.isNotEmpty() &&
            !typedConflict &&
            available.none { it.name.equals(trimmedQuery, true) }

    val plannedNames = buildList {
        addAll(selectedNames)
        if (typedIsNewName) add(trimmedQuery)
    }.distinctBy { it.lowercase() }

    // Adding must be one smooth motion: the dialog opens with the keyboard
    // already up and the field focused (type a name straight away), Done on
    // the keyboard confirms immediately, and picking a contact dismisses
    // the keyboard so the list and the confirm button are reachable.
    val keyboardController = LocalSoftwareKeyboardController.current
    val nameFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { nameFocusRequester.requestFocus() }
        keyboardController?.show()
    }
    val confirmAdd = {
        if (plannedNames.size == 1) onCreatePerson(plannedNames.first())
        else onImportContacts(plannedNames)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Add person",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search contacts or type a name") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { if (plannedNames.isNotEmpty()) confirmAdd() }
                    ),
                    leadingIcon = {
                        Icon(Icons.Filled.PersonSearch, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocusRequester),
                    shape = MaterialTheme.shapes.large
                )

                // Selected contacts as removable chips.
                AnimatedVisibility(
                    visible = selectedNames.isNotEmpty(),
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 }
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = MoneySpacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(MoneySpacing.xs)
                    ) {
                        selectedNames.forEach { name ->
                            InputChip(
                                selected = true,
                                onClick = { selectedNames = selectedNames - name },
                                label = {
                                    Text(
                                        name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove $name",
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.width(160.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(MoneySpacing.sm))

                when {
                    // ── Permission not granted: offer it, typing still works ──
                    !hasContactsPermission -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Outlined.Contacts,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(MoneySpacing.sm))
                            Text(
                                "Or pick straight from your address book",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(MoneySpacing.sm))
                            FilledTonalButton(onClick = onRequestContactsPermission) {
                                Text("Allow contacts access")
                            }
                        }
                    }

                    // ── Loading the address book ─────────────────────────
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ExpressiveLoadingIndicator()
                        }
                    }

                    // ── No matches for the current query ─────────────────
                    available.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (queryLower.isEmpty()) "No contacts found on this device"
                                else "No contacts matching “$trimmedQuery”",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // ── Contact rows ─────────────────────────────────────
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(MoneySpacing.xxs)
                        ) {
                            items(available, key = { it.id }) { contact ->
                                val isSelected = contact.name in selectedNames
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable {
                                            selectedNames = if (isSelected) {
                                                selectedNames - contact.name
                                            } else {
                                                selectedNames + contact.name
                                            }
                                            query = ""
                                            keyboardController?.hide()
                                        }
                                        .padding(
                                            horizontal = MoneySpacing.xs,
                                            vertical = MoneySpacing.xs
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PersonAvatar(
                                        name = contact.name,
                                        colorSeed = contact.name.hashCode().toLong(),
                                        size = 40.dp
                                    )
                                    Spacer(Modifier.width(MoneySpacing.md))
                                    Text(
                                        contact.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Feedback for a typed name that would duplicate a tracked person.
                AnimatedVisibility(visible = typedConflict) {
                    Text(
                        "“$trimmedQuery” is already on your list",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = MoneySpacing.xs)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = confirmAdd,
                enabled = plannedNames.isNotEmpty(),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(
                    if (plannedNames.size > 1) "Add ${plannedNames.size} people"
                    else "Add person"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = MaterialTheme.shapes.extraLarge
    )
}

/** Reads every named contact's display name, sorted, blanks dropped. */
private fun loadDeviceContacts(resolver: ContentResolver): List<DeviceContact> =
    runCatching {
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME
            ),
            null,
            null,
            ContactsContract.Contacts.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)?.trim().orEmpty()
                    if (name.isNotEmpty()) {
                        add(DeviceContact(id = cursor.getString(0) ?: continue, name = name))
                    }
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())
