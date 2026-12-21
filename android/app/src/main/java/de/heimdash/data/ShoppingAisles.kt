package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.tr

import java.util.Locale

/**
 * Bereich im Laden, in der Reihenfolge eines typischen Supermarkts. Die Einkaufsliste gruppiert danach, damit man im
 * Laden nicht hin und her läuft. [words] sind Wortteile, die in einem Eintrag vorkommen; siehe [ShoppingAisles.of].
 */
enum class Aisle(@StringRes val labelRes: Int, val words: List<String>) {
    Produce(
        R.string.aisle_produce,
        listOf(
            "apfel", "äpfel", "banane", "birne", "orange", "mandarine", "clementine", "zitrone", "limette", "traube", "beere",
            "kiwi", "mango", "ananas", "melone", "pfirsich", "nektarine", "pflaume", "kirsche", "avocado", "granatapfel",
            "tomate", "gurke", "paprika", "zucchini", "aubergine", "möhre", "karotte", "kartoffel", "süßkartoffel", "zwiebel",
            "schalotte", "knoblauch", "ingwer", "lauch", "porree", "sellerie", "fenchel", "brokkoli", "blumenkohl", "kohl",
            "wirsing", "spinat", "mangold", "salat", "rucola", "feldsalat", "radieschen", "rettich", "rote bete", "kürbis",
            "pilz", "champignon", "spargel", "grüne bohnen", "zuckerschoten", "frühlingszwiebel", "chili",
            "petersilie", "basilikum", "koriander", "schnittlauch", "dill", "minze", "thymian frisch",
            "kräuter", "obst", "gemüse", "pastinake", "kohlrabi", "rhabarber",
        ),
    ),
    Bakery(R.string.aisle_bakery, listOf("brot", "brötchen", "semmel", "toast", "baguette", "ciabatta", "croissant", "brezel", "laugen", "wrap", "tortilla", "fladenbrot", "knäcke", "kuchen")),
    Dairy(
        R.string.aisle_dairy,
        listOf(
            "milch", "sahne", "schmand", "crème fraîche", "creme fraiche", "joghurt", "quark", "skyr", "butter", "margarine",
            "käse", "parmesan", "mozzarella", "feta", "gouda", "ricotta", "mascarpone", "frischkäse", "halloumi", "burrata",
            "ei", "eier", "tofu", "hefe", "pudding", "kefir", "buttermilch", "schlagsahne", "kochsahne", "blätterteig",
            "pizzateig", "gnocchi", "frische nudeln", "tortellini", "aufstrich", "hummus",
        ),
    ),
    MeatFish(
        R.string.aisle_meat,
        listOf(
            "fleisch", "hack", "rind", "schwein", "kalb", "lamm", "hähnchen", "hühnchen", "huhn", "hühner", "pute", "puten",
            "geflügel", "steak", "schnitzel", "filet", "brust", "keule", "wurst", "würstchen", "bratwurst", "schinken",
            "speck", "bacon", "salami", "chorizo", "aufschnitt", "lachs", "fisch", "garnele", "shrimp",
            "forelle", "kabeljau", "dorade", "muschel", "pancetta", "guanciale", "leberkäse",
        ),
    ),
    Pantry(
        R.string.aisle_pantry,
        listOf(
            "nudel", "spaghetti", "penne", "fusilli", "lasagne", "pasta", "reis", "risotto", "couscous", "bulgur", "quinoa",
            "linsen", "kichererbsen", "bohnen", "mehl", "zucker", "salz", "pfeffer", "gewürz", "paprikapulver", "curry",
            "zimt", "oregano", "thymian", "rosmarin", "muskat", "kreuzkümmel", "öl", "olivenöl", "essig", "balsamico",
            "senf", "ketchup", "mayo", "soße", "sauce", "sojasauce", "brühe", "fond", "tomatenmark", "passata",
            "dosentomaten", "gehackte tomaten", "dose", "konserve", "kokosmilch", "thunfisch", "mais", "oliven", "kapern",
            "pesto", "honig", "backpulver", "natron", "vanille", "stärke", "speisestärke", "paniermehl", "semmelbrösel",
            "nüsse", "mandeln", "walnüsse", "haselnüsse", "pinienkerne", "sesam", "rosinen", "brühwürfel", "instant",
        ),
    ),
    Breakfast(
        R.string.aisle_breakfast,
        listOf(
            "kaffee", "espresso", "tee", "pfefferminz", "kakao", "müsli", "haferflocken", "cornflakes", "granola", "marmelade", "konfitüre",
            "nutella", "schokolade", "schoko", "keks", "kekse", "gummibärchen", "bonbon", "chips", "flips", "cracker",
            "salzstangen", "riegel", "süßigkeiten", "popcorn",
        ),
    ),
    Drinks(
        R.string.aisle_drinks,
        listOf("wasser", "sprudel", "saft", "schorle", "limo", "cola", "bier", "wein", "sekt", "prosecco", "gin", "rum", "wodka", "whisky", "tonic", "eistee", "mate", "getränk", "hafermilch", "sojamilch", "mandelmilch"),
    ),
    Frozen(R.string.aisle_frozen, listOf("eis", "eiscreme", "speiseeis", "eiswürfel", "pizza", "pommes", "fischstäbchen", "rahmspinat", "erbsen", "beerenmix")),
    Household(
        R.string.aisle_household,
        listOf(
            "klopapier", "toilettenpapier", "küchenrolle", "küchenpapier", "taschentücher", "spülmittel", "spülmaschine", "tabs",
            "waschmittel", "weichspüler", "reiniger", "putzmittel", "schwamm", "müllbeutel", "mülltüten", "alufolie",
            "frischhaltefolie", "backpapier", "gefrierbeutel", "zahnpasta", "zahnbürste", "shampoo", "duschgel", "seife",
            "deo", "creme", "rasier", "windel", "batterie", "glühbirne", "kerze", "servietten", "katzenfutter", "hundefutter",
            "streu",
        ),
    ),
    Other(R.string.aisle_other, emptyList()),
    ;

    val label: String get() = tr(labelRes)
}

object ShoppingAisles {
    private val index: List<Pair<String, Aisle>> = Aisle.entries.flatMap { a -> a.words.map { it to a } }

    /**
     * Bereich für einen Eintrag wie „2 Liter Milch“ oder „Hähnchenbrust“. Es gewinnt der Wortteil, der am weitesten
     * hinten endet, weil im Deutschen das letzte Wortglied bestimmt, was es ist („Hühnerbrühe“ ist Brühe, „Milchreis“
     * ist Reis). Enden zwei gleich, gewinnt der längere: „Kokosmilch“ kommt zum Vorrat, „Tomatenmark“ nicht zum Gemüse.
     * Sehr kurze Wörter wie „ei“, „öl“ oder „eis“ zählen nur am Wortende („Rapsöl“, aber nicht „Ölsardinen“).
     * „TK“, „tiefgekühlt“ oder „gefroren“ im Eintrag heißt immer Tiefkühl.
     */
    fun of(item: String): Aisle {
        val text = " " + ShoppingList.plain(item).lowercase(Locale.GERMAN).replace(Regex("[^\\p{L}\\d ]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        if (FrozenMarkers.any { it in text }) return Aisle.Frozen
        var best: Aisle? = null
        var bestEnd = -1
        var bestLength = 0
        for ((word, aisle) in index) {
            val end = end(text, word) ?: continue
            if (end > bestEnd || (end == bestEnd && word.length > bestLength)) {
                best = aisle
                bestEnd = end
                bestLength = word.length
            }
        }
        return best ?: Aisle.Other
    }

    /** Wo [word] in [text] zuletzt endet; Wörter bis drei Buchstaben nur am Wortende. */
    private fun end(text: String, word: String): Int? {
        val needle = if (word.length <= 3) "$word " else word
        val at = text.lastIndexOf(needle)
        return if (at < 0) null else at + word.length
    }

    private val FrozenMarkers = listOf(" tk ", "tiefkühl", "tiefgekühlt", "gefroren")
}
