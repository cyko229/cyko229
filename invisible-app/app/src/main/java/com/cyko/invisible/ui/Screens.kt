package com.cyko.invisible.ui

import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.cyko.invisible.core.MainApp
import com.cyko.invisible.core.PrivateApp
import com.cyko.invisible.core.Protocol.Notif
import com.cyko.invisible.core.Protocol.Policy

@Composable
fun InvisibleRoot(vm: VaultViewModel) {
    when (vm.gate) {
        Gate.SETUP -> SetupPinScreen(vm)
        Gate.LOCKED -> UnlockScreen(vm)
        Gate.OPEN -> VaultScaffold(vm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultScaffold(vm: VaultViewModel) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let { snack.showSnackbar(it); vm.message = null }
    }
    BackHandler(enabled = vm.page != Page.HOME) { vm.page = if (vm.page == Page.LIMITS) Page.SETTINGS else Page.HOME }
    val title = when (vm.page) {
        Page.HOME -> "Invisible"
        Page.ADD -> "Ajouter une application"
        Page.SETTINGS -> "Confidentialité"
        Page.LIMITS -> "Ce qu'Android permet"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    if (vm.page != Page.HOME) IconButton(onClick = { vm.page = if (vm.page == Page.LIMITS) Page.SETTINGS else Page.HOME }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Retour")
                    }
                },
                actions = {
                    if (vm.page == Page.HOME) {
                        IconButton(onClick = { vm.page = Page.SETTINGS }) { Icon(Icons.Outlined.Settings, "Réglages") }
                        IconButton(onClick = vm::lockVault) { Icon(Icons.Outlined.Lock, "Fermer le coffre") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            if (vm.page == Page.HOME && vm.space is SpaceState.Ready) {
                ExtendedFloatingActionButton(
                    onClick = { vm.loadMainApps(); vm.page = Page.ADD },
                    icon = { Icon(Icons.Outlined.Add, null) },
                    text = { Text("Ajouter") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
            when (vm.page) {
                Page.HOME -> HomePage(vm)
                Page.ADD -> AddPage(vm)
                Page.SETTINGS -> SettingsPage(vm)
                Page.LIMITS -> LimitsPage()
            }
        }
    }
    vm.offerMainUninstall?.let { app ->
        AlertDialog(
            onDismissRequest = { vm.offerMainUninstall = null },
            title = { Text("Retirer ${app.label} du profil principal ?") },
            text = {
                Text(
                    "La copie privée est installée. Tant que l'original reste dans le profil principal, " +
                        "il apparaît toujours dans Paramètres → Applications et sur l'écran d'accueil.\n\n" +
                        "Android va vous demander de confirmer la désinstallation de l'original. " +
                        "Ses données du profil principal seront supprimées ; la copie privée démarre avec des données vierges " +
                        "(reconnectez-vous à votre compte dans l'espace privé)."
                )
            },
            confirmButton = { Button(onClick = { vm.uninstallFromMain(app.packageName) }) { Text("Retirer l'original") } },
            dismissButton = { TextButton(onClick = { vm.offerMainUninstall = null }) { Text("Plus tard") } },
        )
    }
}

// ---- home ----------------------------------------------------------------

@Composable
private fun HomePage(vm: VaultViewModel) {
    when (val s = vm.space) {
        SpaceState.Unknown -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is SpaceState.Absent -> CreateSpaceCard(s.canCreate, vm)
        is SpaceState.Unreachable -> Column(Modifier.padding(16.dp)) {
            Notice(Icons.Outlined.Warning, "Espace privé injoignable", s.reason, warn = true)
            Spacer(Modifier.height(12.dp))
            Button(onClick = vm::refresh) { Text("Réessayer") }
        }
        is SpaceState.Ready -> {
            val apps = s.snapshot.apps
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::lockAll, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Tout verrouiller")
                        }
                        OutlinedButton(onClick = vm::openStore, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Storefront, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play Store privé")
                        }
                    }
                }
                if (apps.isEmpty()) item {
                    Notice(
                        Icons.Outlined.Shield, "Votre espace privé est prêt",
                        "Ajoutez une application déjà installée avec « Ajouter », ou installez-en une nouvelle " +
                            "directement depuis le Play Store privé : elle n'existera alors jamais dans le profil principal.",
                    )
                }
                items(apps, key = { it.packageName }) { PrivateAppRow(it, vm) }
            }
        }
    }
}

@Composable
private fun CreateSpaceCard(canCreate: Boolean, vm: VaultViewModel) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(
            Icons.Outlined.Shield, "Créer l'espace privé",
            "Invisible crée un profil Android séparé (profil administré) dont il est le propriétaire. " +
                "Les applications placées dedans ont leur propre stockage chiffré, n'apparaissent pas dans " +
                "Paramètres → Applications du profil principal, et Invisible peut les masquer complètement " +
                "lorsqu'elles sont verrouillées.\n\nAndroid affiche ensuite son assistant de création : " +
                "acceptez-le. Comptez environ une minute.",
        )
        if (canCreate) {
            Button(onClick = vm::createSpace, modifier = Modifier.fillMaxWidth()) { Text("Créer l'espace privé") }
        } else {
            Notice(
                Icons.Outlined.Warning, "Création impossible sur cet appareil",
                "Android refuse un nouveau profil administré. Causes habituelles : un profil professionnel existe " +
                    "déjà (une seule par appareil, ex. Shelter, Island ou le profil de votre employeur), l'appareil est " +
                    "géré par une entreprise, ou le constructeur a désactivé cette fonction.",
                warn = true,
            )
        }
        TextButton(onClick = { vm.page = Page.LIMITS }) { Text("Ce qu'Android permet et ne permet pas") }
    }
}

@Composable
private fun PrivateAppRow(app: PrivateApp, vm: VaultViewModel) {
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app.icon)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (app.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen, null, Modifier.size(14.dp),
                            tint = if (app.locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            (if (app.locked) "Verrouillée · invisible" else "Visible dans l'onglet de l'espace") +
                                if (app.notifications == Notif.BLOCKED) " · notifications bloquées" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(onClick = { vm.launch(app) }) { Text("Ouvrir") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (app.locked) "Rendre visible dans l'espace" else "Verrouiller") },
                            onClick = { menu = false; vm.setLocked(app, !app.locked) },
                        )
                        if (app.notifications != Notif.UNSUPPORTED) DropdownMenuItem(
                            text = { Text(if (app.notifications == Notif.BLOCKED) "Autoriser les notifications" else "Bloquer les notifications") },
                            onClick = { menu = false; vm.setNotifications(app, app.notifications == Notif.BLOCKED) },
                        )
                        DropdownMenuItem(text = { Text("Retirer de l'espace privé") }, onClick = { menu = false; confirmRemove = true })
                    }
                }
            }
            if (app.stillInMainProfile) {
                Spacer(Modifier.height(10.dp))
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "L'original est encore installé dans le profil principal : il reste visible.",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = { vm.uninstallFromMain(app.packageName) }) { Text("Retirer") }
                    }
                }
            }
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Retirer ${app.label} ?") },
        text = {
            Text(
                "La copie privée et toutes ses données seront désinstallées de l'espace privé (Android demande confirmation)." +
                    if (!app.stillInMainProfile) "\n\nElle n'existe plus dans le profil principal : réinstallez-la depuis le Play Store si besoin." else ""
            )
        },
        confirmButton = { Button(onClick = { confirmRemove = false; vm.remove(app) }) { Text("Retirer") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Annuler") } },
    )
}

// ---- add -------------------------------------------------------------------

@Composable
private fun AddPage(vm: VaultViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf<MainApp?>(null) }
    val inSpace = (vm.space as? SpaceState.Ready)?.snapshot?.apps?.map { it.packageName }?.toSet() ?: emptySet()
    val list = vm.mainApps.filter { it.packageName !in inSpace && it.label.contains(query, ignoreCase = true) }
    Column {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            placeholder = { Text("Rechercher") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (vm.mainApps.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(list, key = { it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().clickable { picked = app }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.icon)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.label)
                        if (app.system) Text(
                            "Application système : l'original ne pourra pas être désinstallé du profil principal",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    picked?.let { app ->
        var lockNow by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("Placer ${app.label} dans l'espace privé") },
            text = {
                Column {
                    Text(
                        "Invisible installe une copie de l'application dans l'espace privé (même version, données séparées). " +
                            "Les applications qui exigent Google Play Integrity ou un appareil « personnel » peuvent refuser de fonctionner dans un profil administré."
                    )
                    Row(Modifier.padding(top = 12.dp).clickable { lockNow = !lockNow }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = lockNow, onCheckedChange = { lockNow = it })
                        Text("Verrouiller immédiatement (invisible jusqu'à l'ouverture depuis le coffre)")
                    }
                }
            },
            confirmButton = { Button(onClick = { picked = null; vm.add(app, lockNow) }) { Text("Placer") } },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Annuler") } },
        )
    }
}

// ---- settings --------------------------------------------------------------

@Composable
private fun SettingsPage(vm: VaultViewModel) {
    val context = LocalContext.current
    val snapshot = (vm.space as? SpaceState.Ready)?.snapshot
    var changePin by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (snapshot != null) {
            SectionTitle("Espace privé")
            PolicySwitch("Bloquer les captures d'écran", "Aucune capture ni enregistrement d'écran des applications privées.",
                snapshot.policies[Policy.SCREEN_CAPTURE_BLOCKED] == true) { vm.setPolicy(Policy.SCREEN_CAPTURE_BLOCKED, it) }
            PolicySwitch("Masquer le contenu sur l'écran verrouillé", "Les notifications privées s'affichent sans leur contenu.",
                snapshot.policies[Policy.REDACT_LOCKSCREEN_NOTIFICATIONS] == true) { vm.setPolicy(Policy.REDACT_LOCKSCREEN_NOTIFICATIONS, it) }
            PolicySwitch("Masquer l'identité des appelants", "Les contacts de l'espace privé ne sont pas visibles depuis le profil principal.",
                snapshot.policies[Policy.CALLER_ID_HIDDEN] == true) { vm.setPolicy(Policy.CALLER_ID_HIDDEN, it) }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Verrou séparé de l'espace", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (snapshot.separateLock) "Actif : l'espace a son propre code, distinct de celui du téléphone."
                        else "Inactif : l'espace s'ouvre avec le code du téléphone. Un verrou séparé chiffre ses données avec une clé différente.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = vm::openSpaceLock) { Text(if (snapshot.separateLock) "Modifier" else "Définir un verrou séparé") }
                }
            }
        }

        SectionTitle("Coffre Invisible")
        OutlinedButton(onClick = { changePin = true }, modifier = Modifier.fillMaxWidth()) { Text("Changer le code secret") }

        SectionTitle("Espace privé d'Android 15+")
        Notice(
            Icons.Outlined.Info, "Private Space (Espace privé du système)",
            "Android 15 propose son propre « Espace privé », mais aucune API publique ne permet à une application tierce " +
                "d'y installer ou d'y déplacer des applications : seul l'utilisateur peut le faire, depuis les Paramètres. " +
                "Invisible utilise donc un profil administré, l'autre mécanisme officiel d'isolation. Les deux peuvent " +
                "coexister selon le constructeur.",
        )
        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Ouvrir Sécurité et confidentialité")
        }
        TextButton(onClick = { vm.page = Page.LIMITS }) { Text("Ce qu'Android permet et ne permet pas") }

        if (snapshot != null) {
            HorizontalDivider()
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Supprimer l'espace privé", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (changePin) ChangePinDialog(vm) { changePin = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Supprimer l'espace privé ?") },
        text = { Text("Toutes les applications privées et leurs données seront définitivement effacées.") },
        confirmButton = { Button(onClick = { confirmDelete = false; vm.deleteSpace() }) { Text("Supprimer") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
    )
}

@Composable
private fun ChangePinDialog(vm: VaultViewModel, close: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    @Composable
    fun field(label: String, value: String, set: (String) -> Unit) = OutlinedTextField(
        value, { v -> set(v.filter { it.isDigit() }.take(12)); vm.clearPinError() }, label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Changer le code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("Code actuel", old) { old = it }
                field("Nouveau code", new) { new = it }
                field("Confirmer", confirm) { confirm = it }
                vm.pinError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = { vm.changePin(old, new, confirm, close) }, enabled = !vm.busy) { Text("Valider") } },
        dismissButton = { TextButton(onClick = close) { Text("Annuler") } },
    )
}

// ---- limits ----------------------------------------------------------------

@Composable
private fun LimitsPage() {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(
            Icons.Outlined.Shield, "Ce qu'Invisible garantit",
            "• Une app placée dans l'espace et dont l'original est désinstallé n'apparaît plus dans Paramètres → Applications du profil principal, ni dans son lanceur.\n" +
                "• Verrouillée, elle est masquée par le propriétaire du profil : Android la traite comme non installée dans l'espace. Pas d'icône, pas d'exécution, pas de notification, ses tâches quittent les applications récentes.\n" +
                "• Ses données sont dans le stockage chiffré de l'espace, inaccessibles aux apps du profil principal.\n" +
                "• Les apps ouvertes depuis le coffre se reverrouillent à l'extinction de l'écran.\n" +
                "• Le coffre lui-même bloque les captures et n'affiche pas d'aperçu dans les récents.",
        )
        Notice(
            Icons.Outlined.Warning, "Ce qu'Android ne permet pas",
            "• Une invisibilité absolue : le profil lui-même reste visible (onglet « Travail » du lanceur, Paramètres → Comptes / Utilisateurs, icône de mallette sur les notifications).\n" +
                "• Quand une app privée est déverrouillée, elle apparaît dans l'onglet de l'espace et dans les récents, avec le badge de profil.\n" +
                "• Invisible ne peut pas désinstaller l'original du profil principal sans votre confirmation, ni retirer une application système.\n" +
                "• Placer une app dans Private Space (Android 15) : aucune API publique ne le permet aux applications tierces.\n" +
                "• Invisible reste lui-même visible dans le profil principal : c'est la porte d'entrée du coffre.\n" +
                "• Le code d'Invisible protège l'interface ; la protection cryptographique des données vient du verrou du téléphone ou du verrou séparé de l'espace.\n" +
                "• Une seule app de ce type (profil administré) par appareil : incompatible avec un profil professionnel existant.\n" +
                "• Certaines apps (banque, Play Integrity strict) refusent de fonctionner dans un profil administré.\n" +
                "• Un accès root, ADB ou un administrateur d'appareil voit tous les profils.",
            warn = true,
        )
    }
}

// ---- inside the space ------------------------------------------------------

@Composable
fun ProfileSideScreen(close: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Notice(
            Icons.Outlined.Shield, "Moteur de l'espace privé",
            "Cette copie d'Invisible gère l'espace privé en arrière-plan. Ouvrez Invisible depuis le profil principal pour accéder à vos applications.",
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = close) { Text("Fermer") }
    }
}

// ---- bits -------------------------------------------------------------------

@Composable
private fun AppIcon(bmp: Bitmap?) {
    val m = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
    if (bmp != null) Image(bmp.asImageBitmap(), null, m)
    else Surface(m, color = MaterialTheme.colorScheme.surfaceVariant) {}
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun PolicySwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Notice(icon: ImageVector, title: String, body: String, warn: Boolean = false) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
        ),
    ) {
        Row(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = if (warn) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
