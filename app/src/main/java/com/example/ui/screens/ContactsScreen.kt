package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.models.DeviceContact
import com.example.data.models.DuplicateContactGroup
import com.example.ui.components.NexusGlassCard
import com.example.ui.components.UserAvatarCircle
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.JetBrainsMono

@Composable
fun ContactsScreen(
    contacts: List<DeviceContact>,
    duplicates: List<DuplicateContactGroup>,
    onCall: (String) -> Unit,
    onSms: (String) -> Unit,
    onCreateContact: (String, String) -> Unit,
    onUpdateContact: (Long, String, String) -> Unit,
    onDeleteContact: (Long) -> Unit,
    onToggleFavorite: (DeviceContact) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    var selectedContact by remember { mutableStateOf<DeviceContact?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<DeviceContact?>(null) }
    var confirmDeleteContact by remember { mutableStateOf<DeviceContact?>(null) }
    var showDuplicates by remember { mutableStateOf(false) }

    val displayed = remember(contacts, search, filter) {
        val base = when (filter) {
            "FAVORITES" -> contacts.filter { it.starred }
            "FREQUENT" -> contacts.filter { it.timesContacted > 0 }.sortedByDescending { it.timesContacted }
            else -> contacts
        }
        if (search.isBlank()) base
        else base.filter { c ->
            c.displayName.contains(search, true) || c.phoneNumbers.any { it.contains(search, true) }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search device contacts by name or number") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All (${contacts.size})") })
                FilterChip(selected = filter == "FAVORITES", onClick = { filter = "FAVORITES" }, label = { Text("Favorites") })
                FilterChip(selected = filter == "FREQUENT", onClick = { filter = "FREQUENT" }, label = { Text("Frequent") })
            }
            if (duplicates.isNotEmpty()) {
                TextButton(onClick = { showDuplicates = true }) {
                    Text("${duplicates.size} potential duplicate contact groups found • Review")
                }
            }
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (displayed.isEmpty()) {
                    item {
                        NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No matching contacts. Grant Contacts permission or tap + to add a new contact.")
                        }
                    }
                } else {
                    items(displayed, key = { it.id }) { contact ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().clickable { selectedContact = contact }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatarCircle(contact.displayName, contact.photoUri, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contact.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(contact.primaryPhone, style = MaterialTheme.typography.bodyMedium, fontFamily = JetBrainsMono, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onToggleFavorite(contact) }) {
                                    Icon(
                                        if (contact.starred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                        contentDescription = "Favorite",
                                        tint = if (contact.starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onCall(contact.primaryPhone) }) {
                                    Icon(Icons.Filled.Call, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp).testTag("add_contact_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Create Contact")
        }
    }

    selectedContact?.let { c ->
        AlertDialog(
            onDismissRequest = { selectedContact = null },
            title = { Text(c.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.phoneNumbers.forEach { num ->
                        Text(num, fontFamily = JetBrainsMono)
                    }
                    Text("Contacted ${c.timesContacted} times", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onCall(c.primaryPhone); selectedContact = null }) {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Call")
                        }
                        OutlinedButton(onClick = { onSms(c.primaryPhone); selectedContact = null }) {
                            Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("SMS")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingContact = c; selectedContact = null }) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteContact = c; selectedContact = null }) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = CallDeclineRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = CallDeclineRed)
                }
            }
        )
    }

    if (showCreateDialog || editingContact != null) {
        val editing = editingContact
        var nameInput by remember(editing) { mutableStateOf(editing?.displayName ?: "") }
        var phoneInput by remember(editing) { mutableStateOf(editing?.primaryPhone ?: "") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false; editingContact = null },
            title = { Text(if (editing == null) "New Device Contact" else "Edit Contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Full Name") }, singleLine = true)
                    OutlinedTextField(value = phoneInput, onValueChange = { phoneInput = it }, label = { Text("Phone Number") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (editing == null) onCreateContact(nameInput, phoneInput)
                    else onUpdateContact(editing.id, nameInput, phoneInput)
                    showCreateDialog = false
                    editingContact = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false; editingContact = null }) { Text("Cancel") }
            }
        )
    }

    confirmDeleteContact?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDeleteContact = null },
            title = { Text("Delete ${c.displayName}?") },
            text = { Text("This permanently deletes the contact from your Android device.") },
            confirmButton = {
                Button(onClick = { onDeleteContact(c.id); confirmDeleteContact = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteContact = null }) { Text("Cancel") }
            }
        )
    }

    if (showDuplicates) {
        AlertDialog(
            onDismissRequest = { showDuplicates = false },
            title = { Text("Duplicate Contacts Detected") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    duplicates.take(6).forEach { grp ->
                        Text("${grp.reason}: ${grp.contacts.joinToString(", ") { it.displayName }}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDuplicates = false }) { Text("Close") }
            }
        )
    }
}
