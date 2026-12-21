package de.heimdash.ui.settings

import de.heimdash.tr
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import de.heimdash.ui.components.LocalReducedMotion
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.heimdash.R
import de.heimdash.data.HaCredentials
import de.heimdash.data.HaDiscovery
import de.heimdash.data.HaLoginStep
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.normalizeHaUrl
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch
import de.heimdash.ui.theme.Inter

/**
 * Verbindung zu Home Assistant: Server im WLAN antippen oder Adresse eingeben, dann mit
 * Benutzername und Passwort anmelden – wie in der Home-Assistant-App. Wer lieber ein
 * langlebiges Token aus dem Profil nutzt, kann auf „Mit Token“ umschalten.
 */
/** Verbundenes Home Assistant: „Ortsname · verbunden · URL“ (ohne Ortsnamen nur Zustand und URL) und darunter „Trennen“, zentriert. */
@Composable
internal fun HomeAssistantStatus() {
    val creds = HomeAssistant.credentials ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            listOfNotNull(HomeAssistant.locationName, HomeAssistant.status.label, creds.url.removePrefix("https://").removePrefix("http://")).joinToString(" · "),
            fontSize = 16.sp, color = statusColor(HomeAssistant.status), textAlign = TextAlign.Center,
        )
        if (HomeAssistant.status == HaStatus.AuthFailed) Text(tr(R.string.ha_reauth), fontSize = 15.sp, color = HdColors.TextSecondary)
        PillButton(R.drawable.ic_close, tr(R.string.ha_disconnect), onClick = HomeAssistant::disconnect, destructive = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeAssistantConnect(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val creds = HomeAssistant.credentials

    if (creds != null) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(HomeAssistant.locationName ?: "Home Assistant", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("${HomeAssistant.status.label} · ${creds.url}", fontSize = 15.sp, color = statusColor(HomeAssistant.status))
            }
            PillButton(R.drawable.ic_close, tr(R.string.ha_disconnect), onClick = HomeAssistant::disconnect, destructive = true)
        }
        if (HomeAssistant.status == HaStatus.AuthFailed) {
            Text(tr(R.string.ha_reauth), fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        return
    }

    // Ab Android 17 braucht der Zugriff aufs Heimnetz eine eigene Freigabe; ohne sie fragt Android bei jeder Suche nach einem Gerät.
    // Gesucht wird erst auf Wunsch; erst dann fragt Android nach dem Zugriff aufs Heimnetz.
    var localNetwork by remember { mutableStateOf(hasLocalNetworkAccess(context)) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val requestLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        localNetwork = it
        if (!it) searching = false
    }
    fun search() {
        searching = true
        if (!localNetwork) requestLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
    val discovery = remember { HaDiscovery(context.applicationContext) }
    DisposableEffect(discovery, localNetwork, searching) {
        if (localNetwork && searching) discovery.start()
        onDispose { discovery.stop() }
    }

    var url by rememberSaveable { mutableStateOf("") }
    var useToken by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var mfaFlow by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy) return
        val base = normalizeHaUrl(url)
        if (base.isEmpty()) {
            error = tr(R.string.ha_enter_address)
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                error = if (useToken) {
                    HomeAssistant.connectWith(HaCredentials(base, token.trim()))
                } else {
                    val flow = mfaFlow
                    val step = runCatching {
                        if (flow != null) HomeAssistant.auth.submitCode(base, flow, code.trim())
                        else HomeAssistant.auth.login(base, username.trim(), password)
                    }.getOrElse { HaLoginStep.Failed(tr(R.string.ha_unreachable, base)) }
                    when (step) {
                        is HaLoginStep.Done -> HomeAssistant.connectWith(step.credentials)
                        is HaLoginStep.NeedsCode -> {
                            mfaFlow = step.flowId
                            null
                        }
                        is HaLoginStep.Failed -> {
                            mfaFlow = null
                            step.message
                        }
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!searching) {
            SearchButton(::search)
        } else if (discovery.servers.isEmpty()) {
            Text(if (localNetwork) tr(R.string.ha_searching) else tr(R.string.ha_allow_local), fontSize = 16.sp, color = HdColors.TextSecondary)
        }
        if (discovery.servers.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                discovery.servers.forEach { server ->
                    PillButton(R.drawable.ic_home, server.name, onClick = { url = server.url }, highlighted = normalizeHaUrl(url) == server.url)
                }
            }
        }
        Field(url, { url = it }, tr(R.string.ha_address_hint), KeyboardType.Uri)
        Segmented(listOf(tr(R.string.ha_user_password), tr(R.string.ha_with_token)), if (useToken) 1 else 0, onSelect = {
            useToken = it == 1
            error = null
        })
        when {
            useToken -> {
                Field(token, { token = it }, tr(R.string.ha_token_hint), KeyboardType.Password, secret = true, onDone = ::submit)
            }
            mfaFlow != null -> {
                Field(code, { code = it }, tr(R.string.ha_code_hint), KeyboardType.NumberPassword, onDone = ::submit)
            }
            else -> {
                Field(username, { username = it }, tr(R.string.ha_username), KeyboardType.Text)
                Field(password, { password = it }, tr(R.string.ha_password), KeyboardType.Password, secret = true, onDone = ::submit)
            }
        }
        error?.let { Text(it, fontSize = 15.sp, color = HdColors.Accent) }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            PrimaryButton(if (busy) tr(R.string.ha_connecting) else tr(R.string.set_connect), ::submit)
        }
    }
}

@Composable
internal fun Field(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    keyboard: KeyboardType,
    secret: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = 19.sp),
        cursorBrush = SolidColor(Color.White),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            autoCorrectEnabled = false,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, fontSize = 19.sp, color = HdColors.TextSecondary.copy(alpha = 0.6f))
                inner()
            }
        },
    )
}

private fun hasLocalNetworkAccess(context: Context) =
    Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

private fun statusColor(status: HaStatus) = when (status) {
    HaStatus.Connected -> HdColors.Lock
    HaStatus.Unreachable, HaStatus.AuthFailed -> HdColors.Accent
    else -> HdColors.TextSecondary
}


/**
 * Knopf für die Suche im WLAN. Er wippt zu Beginn zwei-, dreimal leicht und der Standortpfeil stupst nach vorn,
 * damit man sieht, dass man ihn antippen kann. Danach bleibt er ruhig.
 */
@Composable
private fun SearchButton(onClick: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val bounce = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(700)
        repeat(3) {
            bounce.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            bounce.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow))
            delay(650)
        }
    }
    Row(
        Modifier
            .graphicsLayer {
                val s = 1f + 0.05f * bounce.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f + 0.08f * bounce.value))
            .pressable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_near_me), contentDescription = null, tint = Color.White,
            modifier = Modifier.size(20.dp).graphicsLayer {
                // Der Pfeil zeigt nach rechts oben und stupst in diese Richtung.
                translationX = 4.dp.toPx() * bounce.value
                translationY = -4.dp.toPx() * bounce.value
                rotationZ = 8f * bounce.value
            },
        )
        Spacer(Modifier.width(8.dp))
        Text(tr(R.string.ha_auto_search), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}
