package com.amitjha.kosh.ui.features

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
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.amitjha.kosh.designsystem.components.AmountText
import com.amitjha.kosh.designsystem.components.BankBadge
import com.amitjha.kosh.designsystem.components.EmptyState
import com.amitjha.kosh.designsystem.components.FilterChipsRow
import com.amitjha.kosh.designsystem.components.KoshCard
import com.amitjha.kosh.designsystem.components.tr
import com.amitjha.kosh.designsystem.theme.AmountStyles
import com.amitjha.kosh.designsystem.theme.KoshTheme
import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateStatus
import com.amitjha.kosh.model.Money
import com.amitjha.kosh.repo.MandateItem
import com.amitjha.kosh.ui.common.Fmt
import com.amitjha.kosh.ui.common.KoshScreen
import com.amitjha.kosh.ui.common.LocalContainer
import com.amitjha.kosh.ui.common.LocalHideAmounts
import com.amitjha.kosh.ui.common.Pill
import com.amitjha.kosh.ui.common.rememberSmsPermissionRequest
import com.amitjha.kosh.ui.nav.popBackSafely
import com.amitjha.kosh.ui.settings.hasSmsPermission
import com.amitjha.kosh.util.Time
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val FILTER_ALL = "All"

/**
 * Dedicated screen showing UPI AutoPay, card AutoPay, e-mandate, NACH and standing-instruction
 * mandates detected from bank SMS. Read-only: shows only SMS-detected information.
 */
@Composable
fun AutoPayScreen(nav: NavController) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val hidden = LocalHideAmounts.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val mandates by remember { c.mandates.observeAll() }.collectAsState(initial = emptyList())
    var hasPermission by remember { mutableStateOf(context.hasSmsPermission()) }
    var scanning by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(FILTER_ALL) }

    fun scanSms(silentIfZero: Boolean = false) {
        if (scanning) return
        scanning = true
        scope.launch {
            val updated = runCatching {
                val n = c.smsImporter.scanMandatesFromInbox()
                c.featurePrefs.setMandatesScanned(true)
                n
            }.getOrElse {
                snackbar.showSnackbar("Couldn't scan SMS for mandates")
                scanning = false
                return@launch
            }
            scanning = false
            if (!silentIfZero || updated > 0) {
                snackbar.showSnackbar(
                    if (updated > 0) "Found or updated $updated mandate${if (updated == 1) "" else "s"}"
                    else "Checked SMS · mandates are up to date",
                )
            }
        }
    }

    val requestSms = rememberSmsPermissionRequest {
        hasPermission = true
        scanSms(silentIfZero = false)
    }

    LaunchedEffect(Unit) {
        hasPermission = context.hasSmsPermission()
        if (hasPermission && !c.featurePrefs.current().mandatesScanned) {
            scanSms(silentIfZero = true)
        }
    }

    val filtered = remember(mandates, selectedFilter) {
        if (selectedFilter == FILTER_ALL) mandates
        else mandates.filter { it.status.displayName == selectedFilter }
    }

    val activeCount = mandates.count { it.status == MandateStatus.ACTIVE }
    val filterOptions = remember(mandates) {
        listOf(FILTER_ALL) + MandateStatus.entries.map { it.displayName }
    }

    KoshScreen(
        title = "AutoPay & mandates",
        subtitle = "Detected from your bank SMS",
        onBack = { nav.popBackSafely() },
        snackbar = snackbar,
        actions = {
            if (scanning) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 16.dp).size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                IconButton(
                    onClick = {
                        if (context.hasSmsPermission()) {
                            hasPermission = true
                            scanSms(silentIfZero = false)
                        } else {
                            requestSms()
                        }
                    },
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = "Scan SMS for mandates")
                }
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!hasPermission) {
                item(key = "perm") {
                    KoshCard(Modifier.padding(horizontal = 20.dp), color = KoshTheme.colors.warning.copy(alpha = 0.12f)) {
                        Text(tr("SMS access is off"), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Allow SMS access to detect AutoPay registrations, pre-debit alerts and mandate updates."),
                            style = MaterialTheme.typography.bodySmall,
                            color = KoshTheme.colors.subtleText,
                        )
                        TextButton(onClick = requestSms) { Text(tr("Allow SMS access")) }
                    }
                }
            }

            if (mandates.isNotEmpty()) {
                item(key = "summary") {
                    val activeTotal = mandates
                        .filter { it.status == MandateStatus.ACTIVE }
                        .mapNotNull { it.entity.amount }
                        .sum()
                    KoshCard(Modifier.padding(horizontal = 20.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "$activeCount active mandate${if (activeCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "${mandates.size} total detected from SMS",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = KoshTheme.colors.subtleText,
                                )
                            }
                            if (activeTotal > 0) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        tr("Active total"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = KoshTheme.colors.subtleText,
                                    )
                                    AmountText(activeTotal, style = AmountStyles.medium, hidden = hidden)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("Shows SMS-detected details only. Cancel or pause mandates directly in your UPI app or bank."),
                            style = MaterialTheme.typography.bodySmall,
                            color = KoshTheme.colors.subtleText,
                        )
                    }
                }

                item(key = "filters") {
                    FilterChipsRow(
                        options = filterOptions,
                        selected = setOf(selectedFilter),
                        onToggle = { selectedFilter = it },
                    )
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = if (mandates.isEmpty()) "No mandates detected yet" else "No matching mandates",
                        message = if (mandates.isEmpty()) {
                            "UPI AutoPay, card AutoPay, e-mandate and NACH alerts from your bank SMS will appear here automatically."
                        } else {
                            "No mandates match the selected status."
                        },
                        modifier = Modifier.padding(top = 24.dp),
                        icon = Icons.Outlined.Autorenew,
                        actionLabel = if (mandates.isEmpty() && !scanning) "Scan SMS now" else null,
                        onAction = if (mandates.isEmpty() && !scanning) {
                            {
                                if (context.hasSmsPermission()) {
                                    hasPermission = true
                                    scanSms(silentIfZero = false)
                                } else {
                                    requestSms()
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    MandateCard(
                        item = item,
                        hidden = hidden,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MandateCard(
    item: MandateItem,
    hidden: Boolean,
    modifier: Modifier = Modifier,
) {
    val e = item.entity
    val bankDisplay = if (item.bank == Bank.OTHER) "Unknown" else item.bank.displayName
    val amountText = when {
        e.amount == null -> "Unknown"
        hidden -> "₹ ••••"
        else -> Money.format(e.amount, showPaise = true)
    }
    val amountLabel = if (e.isMaxLimit) "Max limit" else "Mandate amount"
    val regDateText = e.registrationDateMillis?.let { Fmt.fullDate(Time.toDate(it)) } ?: "Unknown"
    val nextDateText = e.nextPaymentDateEpochDay?.let { Fmt.fullDate(LocalDate.ofEpochDay(it)) } ?: "Unknown"

    KoshCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BankBadge(item.bank, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.merchantDisplay,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "$bankDisplay · ${item.maskedAccountDisplay}",
                    style = MaterialTheme.typography.bodySmall,
                    color = KoshTheme.colors.subtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Pill(item.status.displayName, statusColor(item.status))
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = KoshTheme.colors.divider)
        Spacer(Modifier.height(10.dp))

        DetailLine("Payment medium", item.medium.displayName)
        DetailLine("Bank", bankDisplay)
        DetailLine("Account / card", item.maskedAccountDisplay)
        DetailLine("UPI ID", e.upiId ?: "Unknown")
        DetailLine("Mandate ID", e.mandateId ?: "Unknown")
        DetailLine(amountLabel, amountText)
        DetailLine("Registered on", regDateText)
        DetailLine("Frequency", item.frequency.displayName)
        DetailLine("Next payment", nextDateText)
        DetailLine("Status", item.status.displayName)
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            tr(label),
            style = MaterialTheme.typography.bodySmall,
            color = KoshTheme.colors.subtleText,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun statusColor(status: MandateStatus): Color = when (status) {
    MandateStatus.ACTIVE -> KoshTheme.colors.good
    MandateStatus.PAUSED -> KoshTheme.colors.warning
    MandateStatus.CANCELLED -> KoshTheme.colors.alert
    MandateStatus.EXPIRED -> KoshTheme.colors.subtleText
    MandateStatus.UNKNOWN -> KoshTheme.colors.subtleText
}
