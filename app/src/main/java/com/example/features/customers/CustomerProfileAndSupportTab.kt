package com.example.features.customers

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.StatusPill
import com.example.domain.models.FavoriteItem
import com.example.domain.models.NotificationRecord
import com.example.domain.models.Product
import com.example.domain.models.SavedAddress
import com.example.domain.models.ShopSettings
import com.example.domain.models.SupportRequest
import com.example.domain.models.UserRecord
import com.example.domain.usecases.CustomerCommerceRules

@Composable
fun CustomerProfileAndSupportTab(
    currentUser: UserRecord,
    settings: ShopSettings,
    addresses: List<SavedAddress>,
    favorites: List<FavoriteItem>,
    products: List<Product>,
    notifications: List<NotificationRecord>,
    supportRequests: List<SupportRequest>,
    isBusy: Boolean,
    onUpdateProfile: (String, String) -> Unit,
    onDeleteAddress: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAddToCart: (Product) -> Unit,
    onMarkNotificationRead: (NotificationRecord) -> Unit,
    onSubmitSupport: (String, String, String, String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var name by remember(currentUser.name) { mutableStateOf(currentUser.name) }
    var phone by remember(currentUser.phone) { mutableStateOf(currentUser.phone) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    val favoriteProducts = remember(favorites, products) {
        val ids = favorites.map { it.productId }.toSet()
        products.filter { it.id in ids && it.active }
    }
    val shopPhone = settings.supportPhone.ifBlank { settings.phone }
    val whatsAppUrl = CustomerCommerceRules.buildWhatsAppUrl(
        settings.supportWhatsApp.ifBlank { shopPhone }
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Profile Editor
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account Profile", style = MaterialTheme.typography.titleLarge)
                    Text(currentUser.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(
                        onClick = { onUpdateProfile(name, phone) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_profile_button")
                    ) { Text("Save Profile") }
                }
            }
        }

        // Favorites
        if (favoriteProducts.isNotEmpty()) {
            item { Text("Favourites (${favoriteProducts.size})", style = MaterialTheme.typography.titleMedium) }
            items(favoriteProducts, key = { "fav_${it.id}" }) { prod ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, style = MaterialTheme.typography.titleMedium)
                            Text(MoneyFormatter.formatPaisa(prod.sellingPricePaisa), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onAddToCart(prod) }, enabled = prod.stockQuantity > 0L) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add favourite to cart")
                        }
                        IconButton(onClick = { onToggleFavorite(prod.id) }) {
                            Icon(Icons.Rounded.Favorite, contentDescription = "Remove favourite", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // Saved Addresses
        if (addresses.isNotEmpty()) {
            item { Text("Saved Addresses (${addresses.size})", style = MaterialTheme.typography.titleMedium) }
            items(addresses, key = { it.id }) { addr ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${addr.label} • ${addr.recipientName}", style = MaterialTheme.typography.titleSmall)
                            Text("${addr.address}, ${addr.city} (${addr.phone})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteAddress(addr.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete address")
                        }
                    }
                }
            }
        }

        // Support Contact & Form
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Customer Support", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Contact ${settings.shopName.ifBlank { "Malik Zidii" }} for order help, delivery timing, or payment questions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (shopPhone.isNotBlank() || whatsAppUrl != null) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (shopPhone.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$shopPhone")))
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Call Shop")
                                }
                            }
                            if (whatsAppUrl != null) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(whatsAppUrl)))
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("WhatsApp")
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text("Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("support_subject_input")
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Message") },
                        modifier = Modifier.fillMaxWidth().testTag("support_message_input")
                    )
                    Button(
                        onClick = {
                            if (subject.isNotBlank() && message.isNotBlank()) {
                                onSubmitSupport(name.ifBlank { currentUser.name }, phone.ifBlank { currentUser.phone }, subject, message)
                                subject = ""
                                message = ""
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_support_button")
                    ) { Text("Send Support Request") }
                }
            }
        }

        // Support Request History
        if (supportRequests.isNotEmpty()) {
            item { Text("Your Support Requests (${supportRequests.size})", style = MaterialTheme.typography.titleMedium) }
            items(supportRequests, key = { it.id }) { req ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(req.subject, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = req.status,
                                isPositive = req.status == "RESOLVED",
                                isWarning = req.status == "OPEN"
                            )
                        }
                        Text(req.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (req.adminReply.isNotBlank()) {
                            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) {
                                Text(
                                    "Shop Reply: ${req.adminReply}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Notifications
        if (notifications.isNotEmpty()) {
            item { Text("Notifications (${notifications.size})", style = MaterialTheme.typography.titleMedium) }
            items(notifications, key = { it.id }) { n ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall)
                            Text(n.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!n.read) {
                            IconButton(onClick = { onMarkNotificationRead(n) }) {
                                Icon(Icons.Rounded.MarkEmailRead, contentDescription = "Mark notification read")
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("customer_sign_out_button")
            ) {
                Text(stringResource(R.string.sign_out))
            }
        }
    }
}
