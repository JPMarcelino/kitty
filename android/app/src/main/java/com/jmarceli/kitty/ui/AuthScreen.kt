package com.jmarceli.kitty.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.jmarceli.kitty.BuildConfig
import com.jmarceli.kitty.data.Repo
import kotlinx.coroutines.tasks.await

@Composable
fun AuthScreen(onSignedIn: () -> Unit) {
    val actions = LocalActions.current
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }

    fun explain(e: Exception): Exception = when (e) {
        is FirebaseAuthUserCollisionException -> Exception("There's already an account with that email. Sign in instead.")
        is FirebaseAuthInvalidCredentialsException -> Exception("Wrong email or password.")
        else -> e
    }

    Scaffold { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(72.dp))
            Text("🐱", fontSize = 44.sp)
            Spacer(Modifier.height(16.dp))
            Text("Kitty", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(8.dp))
            Text("Share the subscriptions you pay for. Everyone sees what they owe, pays in a tap, and gets reminded.",
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(48.dp))

            if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
                Button({
                    actions.run(onOk = onSignedIn) {
                        val cm = CredentialManager.create(ctx)
                        val req = GetCredentialRequest.Builder()
                            .addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()).build()
                        val res = try { cm.getCredential(ctx as Activity, req) } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
                            throw Exception("Sign-in cancelled")
                        }
                        val c = res.credential
                        if (c !is CustomCredential || c.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) error("Google sign-in didn't return an account")
                        val token = GoogleIdTokenCredential.createFrom(c.data).idToken
                        Repo.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                        Repo.ensureProfile()
                    }
                }, Modifier.fillMaxWidth().height(52.dp), enabled = !actions.busy) { Text("Continue with Google") }
                Row(Modifier.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    Text("or use email", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            AnimatedVisibility(creating, enter = fadeIn(tween(220, 60, EmphasizedDecelerate)) + expandVertically(tween(300, easing = EmphasizedDecelerate)),
                exit = fadeOut(tween(90)) + shrinkVertically(tween(250, easing = EmphasizedAccelerate))) {
                OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
            }
            OutlinedTextField(email, { email = it.trim() }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show password") } },
                supportingText = { if (creating) Text("At least 6 characters") })
            Spacer(Modifier.height(16.dp))
            val ok = email.contains('@') && password.length >= 6 && (!creating || name.isNotBlank())
            FilledTonalButton({
                actions.run(onOk = onSignedIn) {
                    try {
                        if (creating) {
                            val r = Repo.auth.createUserWithEmailAndPassword(email, password).await()
                            r.user?.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build())?.await()
                            Repo.ensureProfile(name.trim())
                        } else {
                            Repo.auth.signInWithEmailAndPassword(email, password).await()
                            Repo.ensureProfile()
                        }
                    } catch (e: Exception) { throw explain(e) }
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = ok && !actions.busy) { Text(if (creating) "Create account" else "Sign in") }
            TextButton({ creating = !creating }) { Text(if (creating) "I already have an account" else "New here? Create an account") }
            if (!creating) TextButton({
                if (!email.contains('@')) actions.toast("Type your email first")
                else actions.run("Password reset email sent to $email") { Repo.auth.sendPasswordResetEmail(email).await() }
            }) { Text("Forgot password?") }
            Spacer(Modifier.height(24.dp))
        }
    }
}
