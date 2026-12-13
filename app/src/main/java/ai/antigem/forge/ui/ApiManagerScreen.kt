package ai.antigem.forge.ui

import ai.antigem.forge.ForgeNav
import ai.antigem.forge.api.ApiClient
import ai.antigem.forge.api.ApiFormat
import ai.antigem.forge.api.ChatTurn
import ai.antigem.forge.api.PRESETS
import ai.antigem.forge.api.ProviderConfig
import ai.antigem.forge.api.ProviderStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.launch
import java.util.UUID

/** Add, edit, test and try third-party AI providers. Works without any Linux environment. */
@Composable
fun ApiManagerScreen() {
    val context = LocalContext.current
    val store = remember { ProviderStore(context) }
    val loaded = remember { store.load() }
    var providers by remember { mutableStateOf(loaded.getOrDefault(emptyList())) }
    var broken by remember { mutableStateOf(loaded.isFailure) }
    var editing by remember { mutableStateOf<ProviderConfig?>(null) }
    var trying by remember { mutableStateOf<ProviderConfig?>(null) }
    var deleting by remember { mutableStateOf<ProviderConfig?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun persist(next: List<ProviderConfig>) {
        store.save(next).fold({ providers = next; error = null }, { error = "Could not save: ${it.message}" })
    }

    val back: () -> Unit = {
        when {
            editing != null -> editing = null
            trying != null -> trying = null
            else -> ForgeNav.open()
        }
    }
    BackHandler(onBack = back)

    val edit = editing
    val chat = trying
    when {
        edit != null -> ProviderForm(edit, back) { saved ->
            persist(providers.filterNot { it.id == saved.id } + saved)
            if (error == null) editing = null
        }
        chat != null -> TryModel(chat, back)
        else -> ForgePage("Models & APIs", back) {
            Note("Keys are encrypted with a key held by Android Keystore. Requests go straight from the app to the provider.")
            Note("These entries are used by “Try” here. Coding agents keep their own provider settings (Settings → the agent).")
            error?.let { Note(it) }
            if (broken) ForgeCard("Saved providers cannot be read") {
                Note("The encryption key no longer matches the file. Reset to start again; the old entries are lost.")
                OutlinedButton(onClick = { store.reset(); broken = false }) { Text("Reset") }
            } else {
                providers.forEach { p ->
                    ForgeCard(p.name) {
                        Note("${p.format.label} · ${p.model.ifBlank { "no model chosen" }}\n${p.baseUrl}")
                        Buttons {
                            Button(onClick = { trying = p }) { Text("Try") }
                            OutlinedButton(onClick = { editing = p }) { Text("Edit") }
                            TextButton(onClick = { deleting = p }) { Text("Delete") }
                        }
                    }
                }
                ForgeCard("Add a provider") {
                    Buttons {
                        PRESETS.forEach { preset ->
                            OutlinedButton(onClick = {
                                editing = ProviderConfig(
                                    id = UUID.randomUUID().toString(),
                                    name = preset.name.takeIf { it != "Custom" }.orEmpty(),
                                    baseUrl = preset.baseUrl,
                                    endpoint = preset.format.defaultEndpoint,
                                    format = preset.format
                                )
                            }) { Text(preset.name) }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { p ->
        Confirm("Delete ${p.name}?", "The provider and its API key are removed from this phone.", "Delete",
            onConfirm = { persist(providers.filterNot { it.id == p.id }) }, onDismiss = { deleting = null })
    }
}

@Composable
private fun ProviderForm(initial: ProviderConfig, onBack: () -> Unit, onSave: (ProviderConfig) -> Unit) {
    var p by remember(initial.id) { mutableStateOf(initial) }
    var showKey by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    fun cleaned() = p.copy(name = p.name.trim(), baseUrl = p.baseUrl.trim(), endpoint = p.endpoint.trim(), apiKey = p.apiKey.trim(), model = p.model.trim())

    ForgePage("Provider", onBack) {
        Field("Provider name", p.name) { p = p.copy(name = it) }
        Note("API format")
        Buttons {
            ApiFormat.entries.forEach { f ->
                FilterChip(selected = p.format == f, onClick = { p = p.copy(format = f, endpoint = f.defaultEndpoint) }, label = { Text(f.label) })
            }
        }
        Field("API base URL", p.baseUrl, KeyboardType.Uri) { p = p.copy(baseUrl = it) }
        Field("API endpoint", p.endpoint, KeyboardType.Uri) { p = p.copy(endpoint = it) }
        OutlinedTextField(
            value = p.apiKey, onValueChange = { p = p.copy(apiKey = it) }, label = { Text("API key") }, singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth()
        )
        TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide key" else "Show key") }
        Field("Model ID", p.model) { p = p.copy(model = it) }
        OutlinedButton(enabled = !busy, onClick = {
            busy = true; result = "Asking for the model list…"
            scope.launch {
                ApiClient.models(cleaned()).fold({ models = it; result = "${it.size} models. Tap one to use it." }, { result = it.message })
                busy = false
            }
        }) { Text("Fetch models") }
        if (models.isNotEmpty()) {
            val wanted = models.filter { it.contains(p.model, ignoreCase = true) }.ifEmpty { models }
            Buttons { wanted.take(30).forEach { id -> FilterChip(selected = id == p.model, onClick = { p = p.copy(model = id) }, label = { Text(id) }) } }
            if (wanted.size > 30) Note("Type part of a name in Model ID to narrow the list.")
        }
        OutlinedTextField(
            value = p.headers, onValueChange = { p = p.copy(headers = it) }, label = { Text("Custom headers (Name: value, one per line)") },
            minLines = 2, modifier = Modifier.fillMaxWidth()
        )
        result?.let { SelectionContainer { Note(it) } }
        Buttons {
            OutlinedButton(enabled = !busy, onClick = {
                busy = true; result = "Testing…"
                scope.launch {
                    ApiClient.chat(cleaned(), listOf(ChatTurn(true, "Reply with the word OK.")))
                        .fold({ result = "Connected. The model answered: ${it.take(200)}" }, { result = it.message })
                    busy = false
                }
            }) { Text("Test connection") }
            Button(enabled = p.name.isNotBlank() && p.baseUrl.isNotBlank(), onClick = { onSave(cleaned()) }) { Text("Save") }
        }
    }
}

@Composable
private fun TryModel(provider: ProviderConfig, onBack: () -> Unit) {
    var turns by remember { mutableStateOf<List<ChatTurn>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    ForgePage(provider.name, onBack) {
        Note("${provider.model.ifBlank { "No model chosen: edit the provider first." }} · this conversation is not saved")
        turns.forEach { turn ->
            ForgeCard(if (turn.fromUser) "You" else "Model") { SelectionContainer { Text(turn.text) } }
        }
        error?.let { Note(it) }
        OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && input.isNotBlank(), onClick = {
            val sent = turns + ChatTurn(true, input.trim())
            busy = true; error = null
            scope.launch {
                ApiClient.chat(provider, sent).fold(
                    { turns = sent + ChatTurn(false, it); input = "" },
                    { error = it.message }
                )
                busy = false
            }
        }) { Text(if (busy) "Waiting…" else "Send") }
    }
}

@Composable
private fun Field(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth()
    )
}
