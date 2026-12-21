package de.heimdash.ui.recipes

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeImages
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.SelectionCheck
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.launch
import java.time.LocalDate
import de.heimdash.ui.theme.Inter

// region Abschluss

/** Nach dem Kochen: Wie war’s? Foto, Notiz, speichern. */
@Composable
fun FinishPage() {
    val hub = RecipeHub
    val session = hub.finished ?: return run { hub.screen = RecipeScreen.Library }
    val recipe = session.recipe
    val known = hub.recipe(recipe.id) != null
    var rating by remember { mutableStateOf(recipe.rating ?: 0) }
    var notes by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<String?>(null) }
    var keep by remember { mutableStateOf(true) }
    var camera by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        AppHeader(stringResource(R.string.rec_enjoy))
        Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 96.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(0.45f)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.3f).clip(SquircleShape(28.dp))) {
                    FoodPicture(ImageRequest(recipe.title, photo ?: recipe.imageFile, recipe.imageUrl, recipe.source.url), Modifier.fillMaxSize())
                    PillButton(if (photo == null) stringResource(R.string.rec_food_photo) else stringResource(R.string.rec_new_photo), Modifier.align(Alignment.BottomEnd).padding(14.dp), icon = R.drawable.ic_photo_camera) { camera = true }
                }
                Spacer(Modifier.height(14.dp))
                Text(recipe.title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Column(Modifier.weight(0.55f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionHeading(stringResource(R.string.rec_how_was_it))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    (1..5).forEach { n ->
                        Icon(
                            painterResource(R.drawable.ic_star), stringResource(R.string.rec_stars, n), tint = if (n <= rating) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.size(58.dp).pressable(pressedScale = 0.85f) { rating = n },
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                SectionHeading(stringResource(R.string.rec_note_next))
                Box(Modifier.fillMaxWidth().height(110.dp).glass(SquircleShape(20.dp)).padding(16.dp)) {
                    if (notes.isEmpty()) Text(stringResource(R.string.rec_note_hint), fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
                    BasicTextField(notes, { notes = it.take(300) }, textStyle = TextStyle(fontFamily = Inter, fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(18.dp))
                if (!known) ToggleRow(stringResource(R.string.rec_save_to_mine), keep) { keep = it }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(stringResource(R.string.rec_ready), icon = R.drawable.ic_check, color = CookGreen, big = true) {
                        hub.completeFinish(rating.takeIf { it > 0 }, notes, photo, keep)
                        hub.notice = if (keep || known) AppText.get(R.string.rec_saved) else AppText.get(R.string.rec_done)
                    }
                    PillButton(stringResource(R.string.rec_skip), filled = false, color = Color.White, big = true) {
                        hub.completeFinish(null, null, null, keep = false)
                    }
                }
            }
        }
        if (camera) CameraCapture(stringResource(R.string.rec_food_photo), stringResource(R.string.rec_photo_will_be), onPhoto = { bitmap ->
            camera = false
            scope.launch { photo = RecipeImages.savePhoto(bitmap, recipe.title) }
        }, onCancel = { camera = false })
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(18.dp)).pressable(pressedScale = 0.99f) { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionCheck(checked)
        Spacer(Modifier.width(14.dp))
        Text(label, fontSize = 18.sp, color = Color.White)
    }
}

// endregion

// region Einstellungen

@Composable
fun RecipeSettings(onClose: () -> Unit) {
    val hub = RecipeHub
    var likes by remember { mutableStateOf(hub.prefs.likes) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f) { hub.updatePrefs(hub.prefs.copy(likes = likes)); onClose() }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(640.dp).glass(SquircleShape(32.dp)).pressable(pressedScale = 1f) {}.padding(28.dp)) {
            Text(stringResource(R.string.rec_settings_title), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.rec_default_servings), fontSize = 18.sp, color = SoftWhite)
            Spacer(Modifier.height(8.dp))
            ServingsStepper(hub.prefs.servings, { hub.updatePrefs(hub.prefs.copy(servings = it)); hub.shownServings = it })
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.rec_likes_title), fontSize = 18.sp, color = SoftWhite)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(110.dp).clip(SquircleShape(20.dp)).background(Color.White.copy(alpha = 0.08f)).padding(16.dp)) {
                if (likes.isEmpty()) Text(stringResource(R.string.rec_likes_hint), fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
                BasicTextField(likes, { likes = it.take(300) }, textStyle = TextStyle(fontFamily = Inter, fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(20.dp))
            PillButton(stringResource(R.string.rec_ready), Modifier.align(Alignment.End), color = CookGreen) {
                hub.updatePrefs(hub.prefs.copy(likes = likes))
                onClose()
            }
        }
    }
}

// endregion
