package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiOAuthCredentials
import com.yamibo.pocket300.data.BangumiAuthMode
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun BangumiAccountCard(session: BangumiSession) {
    val account by session.account.collectAsState()
    val active = account
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val oauthConfigured = BangumiOAuthCredentials.isConfigured
    var personalTokenExpanded by rememberSaveable { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(active?.user?.userId) {
        if (active != null) token = ""
    }

    fun launchAction(
        failureMessage: Int = R.string.bangumi_sign_in_failed,
        action: suspend () -> Unit,
    ) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.bangumi_account), style = MaterialTheme.typography.titleMedium)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (active != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    active.user.avatarUrl?.let { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Column {
                        Text(active.user.nickname, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.bangumi_account_username, active.user.username),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(
                                when (active.authMode) {
                                    BangumiAuthMode.OAUTH -> R.string.bangumi_auth_mode_oauth
                                    BangumiAuthMode.PERSONAL_TOKEN -> R.string.bangumi_auth_mode_personal_token
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                TextButton(
                    enabled = !busy,
                    onClick = { launchAction(R.string.bangumi_sign_out_failed) { session.signOut() } },
                ) {
                    Text(stringResource(R.string.bangumi_sign_out))
                }
            } else {
                if (oauthConfigured) {
                    Button(
                        enabled = !busy,
                        onClick = { launchAction { uriHandler.openUri(session.beginOAuth()) } },
                    ) {
                        Text(stringResource(R.string.bangumi_sign_in_oauth))
                    }
                    TextButton(enabled = !busy, onClick = { personalTokenExpanded = !personalTokenExpanded }) {
                        Text(stringResource(R.string.bangumi_sign_in_personal_token))
                    }
                } else {
                    Text(
                        stringResource(R.string.bangumi_oauth_unconfigured),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!oauthConfigured || personalTokenExpanded) {
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.bangumi_access_token)) },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    TextButton(
                        onClick = {
                            launchAction(R.string.bookshelf_open_bangumi_failed) {
                                uriHandler.openUri("https://next.bgm.tv/demo/access-token")
                            }
                        },
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.bangumi_create_access_token))
                    }
                    Button(
                        enabled = !busy && token.isNotBlank(),
                        onClick = {
                            launchAction {
                                session.signInWithPersonalToken(token)
                                Toast.makeText(context, R.string.bangumi_sign_in_success, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Text(stringResource(R.string.bangumi_verify_access_token))
                    }
                }
            }
        }
    }
}
