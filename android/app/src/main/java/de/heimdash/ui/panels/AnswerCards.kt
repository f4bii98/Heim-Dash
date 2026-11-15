package de.heimdash.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.assistant.AnswerApp
import de.heimdash.assistant.ai.AnswerCard
import de.heimdash.assistant.ai.facts
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.recipes.FoodPicture
import de.heimdash.ui.theme.HdColors

/** Karten aus Tool-Ergebnissen unter der Antwort in der Sprachblase. [onOpen]: Karte angetippt. */
@Composable
internal fun AnswerCards(cards: List<AnswerCard>, fill: Color, onOpen: (AnswerCard) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Mehrfach dasselbe Rezept (geändert erneut gezeigt): nur die neueste Fassung.
        cards.asReversed().distinctBy { (it as? AnswerCard.Recipe)?.recipeId ?: it }.asReversed().forEach { card ->
            when (card) {
                is AnswerCard.Recipe -> RecipeCard(card, fill) { onOpen(card) }
                is AnswerCard.App -> AppCard(card.app, fill) { onOpen(card) }
            }
        }
    }
}

/** Das geöffnete Rezept: Bild, Titel, Dauer, Zutaten; antippen holt die Rezepte-App nach vorn. */
@Composable
private fun RecipeCard(card: AnswerCard.Recipe, fill: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .widthIn(max = 620.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val request = remember(card) { ImageRequest(card.title, card.imageFile, card.imageUrl, card.sourceUrl) }
        FoodPicture(request, Modifier.size(92.dp).clip(RoundedCornerShape(18.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(card.title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = card.facts()
            if (facts.isNotEmpty()) Text(facts, fontSize = 16.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            card.sourceName?.let { Text(it, fontSize = 14.sp, color = HdColors.TextSecondary.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Rezept öffnen", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(end = 6.dp).size(26.dp))
    }
}

/** App zum Thema der Antwort, schlicht als Kapsel: Symbol, „Wetter öffnen“, Pfeil. */
@Composable
private fun AppCard(app: AnswerApp, fill: Color, onClick: () -> Unit) {
    val id = app.appId()
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(fill)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Brush.verticalGradient(listOf(id.top, id.bottom))),
            contentAlignment = Alignment.Center,
        ) {
            // Helle App-Kacheln (Kalender) brauchen ein dunkles Symbol.
            val light = id.top.luminance() > 0.7f
            Icon(painterResource(id.icon), contentDescription = null, tint = if (light) Color(0xFF1C1C1E) else Color.White, modifier = Modifier.size(20.dp))
        }
        Text("${app.label} öffnen", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
    }
}

/** Die App der Oberfläche zu einer [AnswerApp]. */
internal fun AnswerApp.appId(): AppId = when (this) {
    AnswerApp.Weather -> AppId.Weather
    AnswerApp.Calendar -> AppId.Calendar
    AnswerApp.Timer -> AppId.Timer
    AnswerApp.Music -> AppId.Music
    AnswerApp.Recipes -> AppId.Recipes
    // Die Liste lebt in der Rezepte-App.
    AnswerApp.Shopping -> AppId.Recipes
}

/** Wie [appId], stellt aber vorher die richtige Seite ein: bei der Einkaufsliste deren Reiter, außer beim Kochen. */
internal fun AnswerApp.prepare(): AppId {
    if (this == AnswerApp.Shopping) de.heimdash.data.recipes.RecipeHub.focusShopping()
    return appId()
}
