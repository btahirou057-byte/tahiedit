package com.tahiedit.app.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.tahiedit.app.data.ThemeMode
import com.tahiedit.app.ui.components.ChoiceChip

/** Optional TahiEdit account (Firebase) + app settings. The editor works without an account. */
@Composable
fun AccountScreen(themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit, onBack: () -> Unit) {
    val auth = remember { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
    var user by remember { mutableStateOf<FirebaseUser?>(auth?.currentUser) }
    DisposableEffect(auth) {
        val l = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth?.addAuthStateListener(l)
        onDispose { auth?.removeAuthStateListener(l) }
    }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
            Text("Compte et réglages", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(16.dp)) {
            Text("Apparence", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row { ThemeMode.entries.forEach { m -> ChoiceChip(m.label, themeMode == m) { onTheme(m) } } }
            Spacer(Modifier.height(24.dp))
            Text("Compte TahiEdit", style = MaterialTheme.typography.titleMedium)
            Text(
                "Facultatif : vos projets restent enregistrés sur ce téléphone avec ou sans compte.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (auth == null) {
                Text("Service de compte indisponible.", color = MaterialTheme.colorScheme.error)
            } else if (user != null) {
                Text("Connecté : ${user?.email}", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { auth.signOut() }) { Text("Se déconnecter") }
            } else {
                OutlinedTextField(
                    email, { email = it; error = null }, label = { Text("Adresse e-mail") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    password, { password = it; error = null }, label = { Text("Mot de passe") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        when {
                            email.isBlank() || password.isBlank() -> error = "Remplissez tous les champs."
                            password.length < 6 -> error = "Le mot de passe doit avoir au moins 6 caractères."
                            else -> {
                                loading = true
                                val task = if (register) auth.createUserWithEmailAndPassword(email.trim(), password)
                                else auth.signInWithEmailAndPassword(email.trim(), password)
                                task.addOnCompleteListener {
                                    loading = false
                                    if (!it.isSuccessful) error = it.exception?.localizedMessage ?: "Une erreur est survenue."
                                }
                            }
                        }
                    },
                ) { Text(if (loading) "Patientez…" else if (register) "Créer mon compte" else "Se connecter") }
                TextButton(onClick = { register = !register; error = null }) {
                    Text(if (register) "J'ai déjà un compte : me connecter" else "Créer un nouveau compte")
                }
                TextButton(onClick = {
                    if (email.isBlank()) error = "Saisissez votre e-mail pour recevoir le lien."
                    else auth.sendPasswordResetEmail(email.trim()).addOnCompleteListener {
                        if (it.isSuccessful) info = "E-mail de réinitialisation envoyé." else error = it.exception?.localizedMessage
                    }
                }) { Text("Mot de passe oublié ?") }
            }
            Spacer(Modifier.height(24.dp))
            Text("Confidentialité", style = MaterialTheme.typography.titleMedium)
            Text(
                "Le montage, les filtres, l'export et les outils IA (sous-titres, débruitage, détourage, scènes, rythme) fonctionnent sur le téléphone. " +
                    "Internet n'est utilisé que pour le compte et le téléchargement unique des modèles de reconnaissance vocale.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
}
