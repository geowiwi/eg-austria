package com.energiegemeinschaft.viewer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiegemeinschaft.viewer.data.Analysis
import com.energiegemeinschaft.viewer.data.DataPoint
import com.energiegemeinschaft.viewer.data.Direction
import com.energiegemeinschaft.viewer.data.Period
import com.energiegemeinschaft.viewer.data.PeriodKind
import com.energiegemeinschaft.viewer.data.VIENNA
import com.energiegemeinschaft.viewer.data.Transaction
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------------------
// Setup

@Composable
fun SetupScreen(state: SetupState, vm: AppViewModel) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // While waiting for the mail: if the user copied the login link, pick it up when they come back.
    if (state.step == SetupStep.LINK_SENT && !state.busy) {
        var first by remember { mutableStateOf(true) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            // Skip the first run so an old link left in the clipboard is not used right away.
            if (first) first = false else vm.loginWithLink(clipboard.getText()?.text)
            onPauseOrDispose { }
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Errors go first, so they are visible without scrolling on small screens.
        state.error?.let {
            Card(Modifier.fillMaxWidth()) {
                Text(it, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.background(MaterialTheme.colorScheme.errorContainer).padding(16.dp).fillMaxWidth())
            }
        }
        AppLogo()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Overline("Inoffizielle App · nur lesend")
                when {
                    state.members.isNotEmpty() -> MemberStep(state, vm)
                    state.step == SetupStep.EMAIL -> EmailStep(state, vm)
                    state.step == SetupStep.LINK_SENT -> LinkStep(state, vm) { clipboard.getText()?.text }
                    else -> TokenStep(state, vm)
                }
            }
        }
        Text(
            "Zeigt Verbrauch, Erzeugung und Abrechnung aus dem Mitgliederportal deiner Energiegemeinschaft. " +
                "Nicht von EG Austria. Die App bekommt einen eigenen Lese-Zugang (1 Jahr gültig), der nur verschlüsselt auf diesem Gerät liegt – " +
                "dein Portal-Login selbst wird nicht gespeichert.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        if (state.members.isEmpty() && state.step != SetupStep.TOKEN) {
            TextButton(onClick = vm::startDemo, enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Ohne Anmeldung ausprobieren (Demo)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, fontSize = 32.sp, fontWeight = FontWeight.Medium, lineHeight = 38.sp)

@Composable
private fun EmailStep(state: SetupState, vm: AppViewModel) {
    var email by rememberSaveable { mutableStateOf(state.email) }
    Heading("Login")
    Text("Mit derselben E-Mail-Adresse wie im Mitgliederportal. Du bekommst einen Anmeldelink.",
        style = MaterialTheme.typography.bodyMedium)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("E-Mail", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            placeholder = { Text("Bitte gib deine E-Mail-Adresse ein") },
            singleLine = true,
            enabled = !state.busy,
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = androidx.compose.ui.text.input.ImeAction.Go),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { vm.sendLoginLink(email) }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    BusyButton("Weiter", state.busy, enabled = email.isNotBlank()) { vm.sendLoginLink(email) }
    TextButton(onClick = { vm.setSetupStep(SetupStep.TOKEN) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text("Erweitert: vorhandenen API-Token verwenden")
    }
}

@Composable
private fun LinkStep(state: SetupState, vm: AppViewModel, readClipboard: () -> String?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Heading("Schau in dein Postfach")
    Text((if (state.email.isBlank()) "Der Anmeldelink aus der Portal-Mail" else "Wir haben einen Anmeldelink an ${state.email} geschickt. Er") +
        " ist etwa 1 Stunde gültig.",
        style = MaterialTheme.typography.bodyMedium)
    if (state.busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Anmeldung läuft …")
        }
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("So geht's weiter", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                if (LinkHandling.opensInApp(context))
                    "Tippe in der E-Mail auf den Link – die App öffnet sich und meldet dich an."
                else
                    "Halte den Link in der E-Mail gedrückt, wähle „Link kopieren“ und komm zurück in die App. " +
                        "Oder: Link teilen → „EG Austria inoffiziell“.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    BusyButton("Kopierten Link verwenden", false) {
        val clip = readClipboard()
        if (clip.isNullOrBlank()) vm.toast("Die Zwischenablage ist leer") else vm.loginWithSharedLink(clip)
    }
    if (!LinkHandling.opensInApp(context) && LinkHandling.canConfigure()) {
        OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { LinkHandling.openSettings(context) }, modifier = Modifier.fillMaxWidth()) {
            Text("Links aus der E-Mail direkt in der App öffnen")
        }
        Text("Einmalig: In den Einstellungen „Unterstützte Links öffnen“ aktivieren und portal.eg-austria.at anhaken.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { vm.sendLoginLink(state.email) }) { Text("Link erneut senden") }
        TextButton(onClick = { vm.setSetupStep(SetupStep.EMAIL) }) { Text("Andere E-Mail") }
    }
}

@Composable
private fun TokenStep(state: SetupState, vm: AppViewModel) {
    var token by rememberSaveable { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    Heading("API-Token")
    Text("Für alle, die schon einen persönlichen Token (ecapi_…) haben.", style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = token,
        onValueChange = { token = it },
        placeholder = { Text("ecapi_…") },
        singleLine = true,
        enabled = !state.busy,
        shape = MaterialTheme.shapes.small,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (token.isNotBlank()) vm.submitToken(token) }),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Verbergen" else "Zeigen") } },
        modifier = Modifier.fillMaxWidth(),
    )
    BusyButton("Verbinden", state.busy, enabled = token.isNotBlank()) { vm.submitToken(token) }
    TextButton(onClick = { vm.setSetupStep(SetupStep.EMAIL) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text("Zurück zum Login per E-Mail")
    }
}

@Composable
private fun MemberStep(state: SetupState, vm: AppViewModel) {
    Heading("Mitglied wählen")
    state.members.forEach { m ->
        OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { vm.chooseMember(m) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text(m.displayName ?: "Mitglied ${m.id}")
        }
    }
}

@Composable
private fun BusyButton(label: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Button(shape = MaterialTheme.shapes.small, onClick = onClick, enabled = !busy && enabled, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(label)
    }
}

/** Small green uppercase label, as used above headings in the portal. */
@Composable
fun Overline(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold, fontSize = 11.sp)
}

/** Portal card: white, 24 dp corners, flat. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    androidx.compose.material3.Card(
        modifier,
        shape = MaterialTheme.shapes.large,
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        content = content,
    )

// ---------------------------------------------------------------------------
// Energy

@Composable
fun EnergyScreen(state: UiState, vm: AppViewModel, onExport: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PeriodBar(state.period, onKind = vm::setPeriodKind, onShift = vm::shiftPeriod)
        when (val a = state.analysis) {
            Load.Loading -> Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is Load.Failed -> ErrorCard(a.message, a.authProblem, onRetry = vm::refresh, onLogout = vm::logout)
            is Load.Ok -> AnalysisContent(a.value, state.period, state.direction, vm::setDirection, onExport)
        }
    }
}

@Composable
private fun PeriodBar(period: Period, onKind: (PeriodKind) -> Unit, onShift: (Long) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PeriodKind.entries.forEachIndexed { i, k ->
            SegmentedButton(
                selected = period.kind == k,
                onClick = { onKind(k) },
                shape = SegmentedButtonDefaults.itemShape(i, PeriodKind.entries.size),
            ) { Text(k.label) }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onShift(-1) }) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
        Text(period.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        TextButton(onClick = { onShift(1) }, enabled = !period.shift(1).isInFuture()) {
            Text("›", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun AnalysisContent(a: Analysis, period: Period, direction: Direction, onDirection: (Direction) -> Unit, onExport: () -> Unit) {
    val dir = if (a.hasGeneration) direction else Direction.CONSUMPTION
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Verbrauch", kwh(a.totalConsumption), "${pct(a.communityShare)} aus Gemeinschaft", Modifier.weight(1f), accent = Series.consumptionText)
        if (a.hasGeneration) {
            val share = if (a.totalGeneration > 0) a.totalGenerationToCommunity / a.totalGeneration * 100 else 0.0
            StatCard("Erzeugung", kwh(a.totalGeneration), "${pct(share)} an Gemeinschaft", Modifier.weight(1f), accent = Series.generationText)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Aus Gemeinschaft", kwh(a.totalConsumptionFromCommunity), "Kosten ${eur(a.totalSpendings)}", Modifier.weight(1f), accent = Series.consumptionText)
        if (a.hasGeneration) {
            StatCard("An Gemeinschaft", kwh(a.totalGenerationToCommunity), "Erlös ${eur(a.totalEarnings)}", Modifier.weight(1f), accent = Series.generationText)
        }
    }

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a.hasGeneration) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(Direction.CONSUMPTION to "Verbrauch", Direction.GENERATION to "Erzeugung").forEachIndexed { i, (d, l) ->
                        SegmentedButton(selected = dir == d, onClick = { onDirection(d) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                    }
                }
            }
            val points = if (dir == Direction.CONSUMPTION) a.consumption else a.generation
            val bottomLabel = if (dir == Direction.CONSUMPTION) "aus Gemeinschaft" else "an Gemeinschaft"
            val topLabel = if (dir == Direction.CONSUMPTION) "vom Lieferanten" else "ins Netz (Überschuss)"
            val topColor = if (dir == Direction.CONSUMPTION) Series.consumptionGrid else Series.generationGrid
            val bottomColor = if (dir == Direction.CONSUMPTION) Series.consumptionCommunity else Series.generationCommunity
            if (points.all { (it.total ?: 0.0) == 0.0 }) {
                Text("Für diesen Zeitraum liegen noch keine Daten vor. Netzbetreiber liefern meist mit 1–2 Tagen Verzögerung.",
                    style = MaterialTheme.typography.bodyMedium)
            } else {
                StackedBarChart(points.map { it.toBar(period, bottomLabel, topLabel) }, bottomColor, topColor)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend(bottomColor.first, bottomLabel)
                    Legend(topColor.first, topLabel)
                }
                if (points.any { it.faulty }) {
                    Text("Einige Werte sind vom Netzbetreiber als fehlerhaft/vorläufig markiert.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    OutlinedButton(shape = MaterialTheme.shapes.small, onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Zeitraum als CSV exportieren") }
}

private fun DataPoint.toBar(period: Period, bottomLabel: String, topLabel: String): Bar {
    val t = start.atZone(VIENNA)
    val when_ = when (period.kind) {
        PeriodKind.DAY -> t.format(DateTimeFormatter.ofPattern("HH:mm")) + " Uhr"
        PeriodKind.WEEK, PeriodKind.MONTH -> t.format(DateTimeFormatter.ofPattern("EE d.M.", Period.DE))
        PeriodKind.YEAR -> t.format(DateTimeFormatter.ofPattern("MMMM", Period.DE))
    }
    val detail = if (total == null) "$when_: noch keine Daten"
    else "$when_: ${kwh(total)} – ${kwh(community ?: 0.0)} $bottomLabel, ${kwh(excess ?: 0.0)} $topLabel"
    return Bar(period.bucketLabel(t), community, excess ?: total?.minus(community ?: 0.0), detail)
}

@Composable
internal fun StatCard(title: String, value: String, sub: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Overline(title, accent)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ErrorCard(message: String, auth: Boolean, onRetry: () -> Unit, onLogout: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(shape = MaterialTheme.shapes.small, onClick = onRetry) { Text("Erneut versuchen") }
                if (auth) OutlinedButton(shape = MaterialTheme.shapes.small, onClick = onLogout) { Text("Neuen Token eingeben") }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Money

@Composable
fun MoneyScreen(state: UiState, vm: AppViewModel, onExport: () -> Unit) {
    when (val t = state.transactions) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Load.Failed -> Column(Modifier.padding(16.dp)) { ErrorCard(t.message, t.authProblem, vm::refresh, vm::logout) }
        is Load.Ok -> TransactionList(t.value, (state.pending as? Load.Ok)?.value, onExport)
    }
}

@Composable
private fun TransactionList(list: List<Transaction>, pending: com.energiegemeinschaft.viewer.data.PendingInvoices?, onExport: () -> Unit) {
    val credit = list.filter { it.amount > 0 }.sumOf { it.amount }
    val debit = list.filter { it.amount < 0 }.sumOf { it.amount }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        if (pending != null) item {
            PendingCard(pending)
            Spacer(Modifier.height(8.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Gutschriften", eur(credit), "gesamt", Modifier.weight(1f))
                StatCard("Belastungen", eur(debit), "gesamt", Modifier.weight(1f), accent = Series.consumptionText)
            }
            Spacer(Modifier.height(8.dp))
            StatCard("Saldo", eur(credit + debit), "${list.size} Buchungen", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedButton(shape = MaterialTheme.shapes.small, onClick = onExport, modifier = Modifier.fillMaxWidth(), enabled = list.isNotEmpty()) { Text("Buchungen als CSV exportieren") }
            Spacer(Modifier.height(8.dp))
        }
        if (list.isEmpty()) item { Text("Noch keine Abrechnungen vorhanden.") }
        items(list) { tx ->
            ListItem(
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                headlineContent = { Text(tx.description) },
                supportingContent = {
                    Text(listOfNotNull(tx.date.format(DateTimeFormatter.ofPattern("d.M.yyyy")), tx.communityName).joinToString(" · "))
                },
                trailingContent = {
                    Text(eur(tx.amount), fontWeight = FontWeight.SemiBold,
                        color = if (tx.amount >= 0) Series.generationText else MaterialTheme.colorScheme.error)
                },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun PendingCard(p: com.energiegemeinschaft.viewer.data.PendingInvoices) {
    val monthF = DateTimeFormatter.ofPattern("MMMM yyyy", Period.DE)
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Kommende Abrechnung")
            if (p.items.isEmpty()) {
                Text("Keine offenen Abrechnungen.", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            p.items.forEach { inv ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            inv.month.format(monthF) + if (inv.isMembershipFee) " · Mitgliedsbeitrag" else "",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val note = when {
                            !inv.complete -> "vorläufig – Energiedaten noch nicht komplett"
                            inv.amount < 0 && !inv.sufficient -> "Deckung des Verrechnungskontos zu gering"
                            inv.amount > 0 -> "wird deinem Verrechnungskonto gutgeschrieben"
                            else -> "vom Verrechnungskonto gedeckt"
                        }
                        Text(note, style = MaterialTheme.typography.bodySmall,
                            color = if (inv.amount < 0 && !inv.sufficient) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(eur(inv.amount), fontWeight = FontWeight.SemiBold,
                        color = if (inv.amount >= 0) Series.generationText else MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth()) {
                Text("Summe", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(eur(p.total), fontWeight = FontWeight.SemiBold,
                    color = if (p.total >= 0) Series.generationText else MaterialTheme.colorScheme.error)
            }
            Text("Wird erst mit der nächsten Abrechnung gebucht.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------
// Settings

@Composable
fun SettingsScreen(state: UiState, vm: AppViewModel) {
    var confirm by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Verbunden als", style = MaterialTheme.typography.labelMedium)
                Text(state.memberLabel ?: "–", style = MaterialTheme.typography.titleMedium)
                if (state.isDemo) Text("Es werden erfundene Beispieldaten angezeigt.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Widget", fontWeight = FontWeight.SemiBold)
                Text("Lange auf den Homescreen drücken → Widgets → „EG Austria inoffiziell“. Es zeigt den laufenden Monat bis zum letzten Tag mit Daten (meist 1–2 Tage Verzögerung) samt Vergleich zum Vormonat. Tippen auf die große Zahl wechselt zwischen Bezug und Einspeisung.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Text("Anzeige", style = MaterialTheme.typography.labelMedium)
                val sides = com.energiegemeinschaft.viewer.data.WidgetSide.entries
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    sides.forEachIndexed { i, s ->
                        SegmentedButton(
                            selected = state.widgetSide == s,
                            onClick = { vm.setWidgetSide(s) },
                            shape = SegmentedButtonDefaults.itemShape(i, sides.size),
                        ) { Text(if (s == com.energiegemeinschaft.viewer.data.WidgetSide.AUTO) "Auto" else s.label, maxLines = 1) }
                    }
                }
            }
        }
        NotificationsCard(state.notifications, vm::setNotifications)
        UpdatesCard(state.updateCheck, vm::setUpdateCheck, vm::checkForUpdate)
        OutlinedButton(shape = MaterialTheme.shapes.small, onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("Daten neu laden") }
        OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { uri.openUri("https://portal.eg-austria.at") }, modifier = Modifier.fillMaxWidth()) { Text("Portal im Browser öffnen") }
        if (!confirm) {
            OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Abmelden / Token entfernen") }
        } else {
            Text("Token von diesem Gerät löschen? Im Portal bleibt er gültig, bis du ihn dort widerrufst.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(shape = MaterialTheme.shapes.small, onClick = vm::logout) { Text("Ja, entfernen") }
                TextButton(onClick = { confirm = false }) { Text("Abbrechen") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Inoffizielle App, nicht mit EG Austria verbunden. Daten: Mitgliederportal, nur lesend. " +
            "Version ${com.energiegemeinschaft.viewer.BuildConfig.VERSION_NAME}.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UpdatesCard(enabled: Boolean, onChange: (Boolean) -> Unit, onCheckNow: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Nach Updates suchen", fontWeight = FontWeight.SemiBold)
                    Text("Fragt etwa zweimal täglich bei GitHub nach einer neuen Version. Installiert wird erst, " +
                        "wenn du es bestätigst. Mit eingeschalteten Benachrichtigungen kommt auch eine Benachrichtigung.",
                        style = MaterialTheme.typography.bodySmall)
                }
                androidx.compose.material3.Switch(checked = enabled, onCheckedChange = onChange)
            }
            TextButton(onClick = onCheckNow) { Text("Jetzt prüfen") }
        }
    }
}

/** Shown above every screen while a newer version is available. */
@Composable
fun UpdateBanner(u: UpdateUi, onInstall: () -> Unit, onLater: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(
            Modifier.background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Version ${u.release.version} verfügbar", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            // Shown right away: a few plain sentences, so everyone sees what the update brings.
            val notes = com.energiegemeinschaft.viewer.update.Updater.shortNotes(u.release.notes)
            if (notes.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                notes.forEach { line ->
                    Row {
                        Text("•  ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            u.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (u.downloading) {
                if (u.progress >= 0f) androidx.compose.material3.LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth())
                else androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Wird geladen …", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(shape = MaterialTheme.shapes.small, onClick = onInstall) { Text(if (u.error == null) "Installieren" else "Nochmal versuchen") }
                    TextButton(onClick = onLater) { Text("Später") }
                }
                Text("Android fragt beim ersten Mal, ob diese App Updates installieren darf.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun NotificationsCard(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> onChange(granted) }
    // The user may have switched notifications off in the system settings meanwhile.
    val effective = enabled && com.energiegemeinschaft.viewer.widget.Notifier.allowed(context)
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Benachrichtigungen", fontWeight = FontWeight.SemiBold)
                Text(
                    "Wenn der Netzbetreiber seit ${com.energiegemeinschaft.viewer.data.Insights.DATA_LATE_DAYS} Tagen keine Daten liefert " +
                        "und wenn eine neue Abrechnung im Portal erscheint. Geprüft wird etwa alle 6 Stunden.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            androidx.compose.material3.Switch(
                checked = effective,
                onCheckedChange = { on ->
                    if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else onChange(on)
                },
            )
        }
    }
}

/** App mark: own house symbol with a diagonal "INOFFIZIELL" band, so it is never mistaken for the official app. */
@Composable
fun LogoTile(size: androidx.compose.ui.unit.Dp = 88.dp) {
    Box(
        Modifier.size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(size / 4))
            .background(Portal.brand500),
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.energiegemeinschaft.viewer.R.drawable.ic_logo_house),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().padding(size * 0.06f).offset(y = -size * 0.1f),
        )
        Box(
            Modifier.align(Alignment.Center)
                .offset(y = size * 0.25f)
                .rotate(-20f)
                .requiredWidth(size * 1.6f)
                .background(Color(0xFFFBC02D)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "INOFFIZIELL",
                fontSize = (size.value * 0.105f).sp, fontWeight = FontWeight.Bold,
                letterSpacing = (size.value * 0.012f).sp, color = Color(0xFF1F4A00),
                modifier = Modifier.padding(vertical = size * 0.015f),
            )
        }
    }
}

@Composable
private fun AppLogo() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LogoTile()
        Column {
            Text("EG Austria", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Inoffizielle App fürs Mitgliederportal", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
