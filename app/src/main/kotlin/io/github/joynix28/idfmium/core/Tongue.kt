// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Une phrase écrite dans une autre langue : ses petits mots (« from », « nach », « mañana ») deviennent les
 * mots français, puis [Phrase] et [Want] la lisent comme une phrase française. Les noms de lieux ne bougent pas.
 *
 * Une règle par ligne : ce que l'on cherche, sans accents, puis « → » et ce que l'on met à la place. « ␣ » est
 * une espace au bord. L'ordre compte : « demain matin » se lit avant « demain ».
 */
internal object Tongue {
    private class Rule(val find: Regex, val put: String)
    private val books = ConcurrentHashMap<String, List<Rule>>()

    fun french(text: String, code: String = Lang.code): String = books.getOrPut(code) { ((rules[code] ?: "") + if (code in rules) ALL else "").lines().mapNotNull { l -> l.trim().split(" → ").takeIf { it.size == 2 }?.let { (a, b) -> Rule(Regex(a, RegexOption.IGNORE_CASE), b.replace('␣', ' ')) } } }
        .fold(text.replace('’', '\'')) { t, r -> val f = flat(t); buildString { var last = 0; for (m in r.find.findAll(f)) { append(t, last, m.range.first); append(HOLE.replace(r.put) { h -> m.groups[h.groupValues[1].toInt()]?.range?.let { t.substring(it) }.orEmpty() }); last = m.range.last + 1 }; append(t, last, t.length) } }
        .replace(Regex("\\s+"), " ").trim()

    private val HOLE = Regex("\\$(\\d)")
    /** Sans accents, et de la même longueur : ce que l'on y trouve se remplace au même endroit de la vraie phrase. */
    private fun flat(s: String): String = String(CharArray(s.length) { i -> val c = s[i]; if (c.code < 128) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0] })

    /** Ce qui vaut pour toutes : « demain à 9 » est une heure, « 9.30 » aussi ; « vers 12 rue de la Paix » est une adresse. */
    private const val ALL = """
        \b([01]?\d|2[0-3])\.([0-5]\d)\b → $1:$2
        \b((?:at|by|a|avant|vers) (?:[01]?\d|2[0-3]))(?=\s*(?:$|[,;?!]|\.(?!\d)|(?:a|pour|sans|no|without|ce|du|en|demain|apres|aujourd|tomorrow|today|tonight|lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|s'il|svp|please)\b)) → $1 h
    """

    private val rules = mapOf(
        "fr" to "",
        "en" to """
            (?<![:.\d])(\d{1,2})\s?([ap])\.?m\b\.? → $1 h $2m
            \b(\d{1,2})[:.](\d{2})\s?([ap])\.?m\b\.? → $1 h $2 $3m
            \b(?:the )?day after tomorrow\b → après-demain
            \btomorrow morning\b → demain matin
            \btomorrow (?:evening|night)\b → demain soir
            \bthis evening\b → ce soir
            \bthis morning\b → ce matin
            \b(?:on |next )?monday\b → lundi
            \b(?:on |next )?tuesday\b → mardi
            \b(?:on |next )?wednesday\b → mercredi
            \b(?:on |next )?thursday\b → jeudi
            \b(?:on |next )?friday\b → vendredi
            \b(?:on |next )?saturday\b → samedi
            \b(?:on |next )?sunday\b → dimanche
            \bbefore (?=\d) → avant␣
            \b(?:around|after) (?=\d) → at␣
        """,
        "es" to """
            [¿¡] → ␣
            \bpasado manana\b → après-demain
            \bmanana por la manana\b → demain matin
            \bmanana por la (?:tarde|noche)\b → demain soir
            \besta (?:tarde|noche)\b → ce soir
            \besta manana\b → ce matin
            \bde la (?:tarde|noche)\b → du soir
            \bde la manana\b → du matin
            \bmanana\b → demain
            \bhoy\b → aujourd'hui
            \bahora(?: mismo)?\b → maintenant
            \b(?:el )?lunes\b → lundi
            \b(?:el )?martes\b → mardi
            \b(?:el )?miercoles\b → mercredi
            \b(?:el )?jueves\b → jeudi
            \b(?:el )?viernes\b → vendredi
            \b(?:el )?sabado\b → samedi
            \b(?:el )?domingo\b → dimanche
            \b(?:llegar|llegando|llegada) (?:antes de|a) las? (?=\d) → arriver à␣
            \b(?:antes de|para) las? (?=\d) → avant␣
            \b(?:a|hacia|sobre) las? (?=\d) → à␣
            ^(?:tengo que|debo|necesito|quiero) (?:estar|llegar) (?:en|a|al)\s+ → je dois être à␣
            ^(?:(?:tengo que|debo|necesito|quiero) ir|voy|vamos|ir|llevame) (?:a|al|hasta|hacia)\s+ → aller à␣
            ^(?:(?:quiero ir|voy|ir|trayecto|ruta|viaje)\s+)?(?:de|del|desde) (.+?) (?:a|al|hasta|hacia|para)\s+ → de $1 vers␣
            \s+(?:hasta|hacia)\s+ → ␣vers␣
            \bsin\b → sans
            \b(?:autobus(?:es)?|buses)\b → bus
            \btren(?:es)?\b → train
            \btranvias?\b → tram
            \b(?:caminar|andar) menos\b → moins de marche
            \b(?:el |la |los |las )?proxim[oa]s?\b → prochain
            \bcuando (?:pasa|sale|llega|viene)\b → quand passe
            \b(?:va|funciona|circula|anda) bien (?:el |la )?(.+?)\s*\?*$ → $1 roule bien
            \b(?:va|funciona|circula|anda) bien\b → roule bien
            \blinea\b → ligne
            ^(.*\bprochain\b.*?) (?:en|de|desde) (.+)$ → $1 à $2
        """,
        "it" to """
            \bdopodomani\b → après-demain
            \b(?:domani mattina|domattina)\b → demain matin
            \bdomani (?:sera|pomeriggio)\b → demain soir
            \b(?:stasera|questa sera)\b → ce soir
            \b(?:stamattina|questa mattina)\b → ce matin
            \bdi sera\b → du soir
            \bdi mattina\b → du matin
            \bdomani\b → demain
            \boggi\b → aujourd'hui
            \badesso\b → maintenant
            \blunedi\b → lundi
            \bmartedi\b → mardi
            \bmercoledi\b → mercredi
            \bgiovedi\b → jeudi
            \bvenerdi\b → vendredi
            \bsabato\b → samedi
            \bdomenica\b → dimanche
            \b(?:arrivare|arrivo) (?:entro le|entro|alle|prima delle) (?=\d) → arriver à␣
            \b(?:entro le|entro|prima delle) (?=\d) → avant␣
            \b(?:alle|verso le|dalle) (?=\d) → à␣
            ^(?:devo|voglio) (?:essere|arrivare) (?:a|ad|in|al|alla)\s+ → je dois être à␣
            ^(?:(?:voglio|devo) andare|vado|andare|portami) (?:a|ad|al|alla|in|fino a)\s+ → aller à␣
            ^(?:(?:vado|andare|percorso|viaggio)\s+)?(?:da|dal|dalla) (.+?) (?:a|ad|al|alla|fino a|verso|per)\s+ → de $1 vers␣
            \s+(?:verso|fino a)\s+ → ␣vers␣
            \bsenza\b → sans
            \b(?:autobus|pullman)\b → bus
            \btren[oi]\b → train
            \b(?:meno a piedi|camminare meno)\b → moins de marche
            \b(?:il |la |i |le )?prossim[oaie]\b → prochain
            \bquando (?:passa|parte|arriva)\b → quand passe
            \b(?:va|funziona|circola) bene\b → roule bien
            \blinea\b → ligne
            ^(?:il|la|lo) → le
            ^(.*\bprochain\b.*?) (?:a|ad|da|al|alla|in) (.+)$ → $1 à $2
        """,
        "de" to """
            \b(\d{1,2}[:.]\d{2})\s*uhr\b → $1
            \b(\d{1,2})\s*uhr\s*(\d{2})\b → $1:$2
            \b(\d{1,2})\s*uhr\b → $1 h
            ^ich (?:muss|will|mochte|soll|sollte)\s+(.*?)\s*\b(?:in|an|am|bei|beim|auf|zum|zur|nach) (.+?) (?:sein|ankommen|fahren|gehen|hin)\b → je dois être à $2 $1
            \bubermorgen\b → après-demain
            \bmorgen (?:fruh|vormittag)\b → demain matin
            \bmorgen (?:abend|nachmittag)\b → demain soir
            \bheute (?:abend|nacht)\b → ce soir
            \bheute (?:fruh|morgen|vormittag)\b → ce matin
            \bmorgen\b → demain
            \bheute\b → aujourd'hui
            \bjetzt\b → maintenant
            \b(?:am )?montag\b → lundi
            \b(?:am )?dienstag\b → mardi
            \b(?:am )?mittwoch\b → mercredi
            \b(?:am )?donnerstag\b → jeudi
            \b(?:am )?freitag\b → vendredi
            \b(?:am )?(?:samstag|sonnabend)\b → samedi
            \b(?:am )?sonntag\b → dimanche
            \b(?:ankunft|ankommen|an) (?:um|vor|bis) (?=\d) → arriver à␣
            \b(?:vor|bis) (?=\d) → avant␣
            \b(?:um|gegen|ab) (?=\d) → à␣
            ^(?:(?:ich (?:fahre|gehe|will|mochte)|fahrt|route|weg|reise)\s+)?(?:von|vom|ab) (.+?) (?:nach|zu|zum|zur|bis|in)\s+ → de $1 vers␣
            ^(?:ich (?:fahre|gehe|will|mochte)|fahrt|route|weg|reise) (?:nach|zu|zum|zur)\s+ → vers␣
            ^nach\s+ → vers␣
            \s+(?:nach|bis nach|bis zu|bis zum|bis zur|bis)\s+ → ␣vers␣
            \bohne\b → sans
            \bbusse[n]?\b → bus
            \bzuge?n?\b → train
            \b(?:stra(?:ß|ss)enbahn(?:en)?|trams)\b → tram
            \bu-?bahn(?:en)?\b → metro
            \b(?:weniger|wenig) (?:laufen|zu fu(?:ß|ss)|gehen)\b → moins de marche
            \b(?:der |die |das |den )?nachste[rsnm]?\b → prochain
            \bwann (?:fahrt|kommt|geht)\b → quand passe
            \b(?:fahrt|lauft|geht) (?:der |die |das )?(.+?) (?:normal|gut)\b → $1 roule bien
            \blinie\b → ligne
            ^(.*\bprochain\b.*?) (?:in|an|am|ab|von|vom|bei) (.+)$ → $1 à $2
        """,
        "nl" to """
            \b(\d{1,2}[:.]\d{2})\s*uur\b → $1
            \b(\d{1,2})\s*uur\b → $1 h
            ^ik (?:moet|wil)\s+(.*?)\s*\b(?:in|bij|op|aan|naar) (.+?) (?:zijn|aankomen|gaan)\b → je dois être à $2 $1
            \bovermorgen\b → après-demain
            \b(?:morgenochtend|morgenvroeg|morgen vroeg)\b → demain matin
            \b(?:morgenavond|morgenmiddag)\b → demain soir
            \b(?:vanavond|vanmiddag)\b → ce soir
            \bvanochtend\b → ce matin
            \bmorgen\b → demain
            \bvandaag\b → aujourd'hui
            \bnu\b → maintenant
            \b(?:op )?maandag\b → lundi
            \b(?:op )?dinsdag\b → mardi
            \b(?:op )?woensdag\b → mercredi
            \b(?:op )?donderdag\b → jeudi
            \b(?:op )?vrijdag\b → vendredi
            \b(?:op )?zaterdag\b → samedi
            \b(?:op )?zondag\b → dimanche
            \b(?:aankomst|aankomen) (?:om|voor) (?=\d) → arriver à␣
            \bvoor (?=\d) → avant␣
            \b(?:om|rond|vanaf) (?=\d) → à␣
            ^(?:(?:ik (?:ga|wil|moet)|reis|route)\s+)?(?:van|vanaf|vanuit) (.+?) (?:naar|tot)\s+ → de $1 vers␣
            ^(?:(?:ik (?:ga|wil|moet)|reis|route)\s+)?naar\s+ → vers␣
            \s+naar\s+ → ␣vers␣
            \bzonder\b → sans
            \bbussen\b → bus
            \btrein(?:en)?\b → train
            \bminder (?:lopen|te voet)\b → moins de marche
            \b(?:de |het )?volgende\b → prochain
            \bwanneer (?:komt|vertrekt|gaat|rijdt)\b → quand passe
            \brijdt (?:de |het )?(.+?) (?:goed|normaal)\b → $1 roule bien
            \blijn\b → ligne
            ^(.*\bprochain\b.*?) (?:in|bij|op|aan|vanaf|van) (.+)$ → $1 à $2
        """,
        "pt" to """
            \bdepois de amanha\b → après-demain
            \bamanha de manha\b → demain matin
            \bamanha a (?:noite|tarde)\b → demain soir
            \b(?:esta noite|hoje a noite)\b → ce soir
            \besta manha\b → ce matin
            \bda (?:noite|tarde)\b → du soir
            \bda manha\b → du matin
            \bamanha\b → demain
            \bhoje\b → aujourd'hui
            \bagora\b → maintenant
            \bsegunda(?:-feira)?\b → lundi
            \bterca(?:-feira)?\b → mardi
            \bquarta(?:-feira)?\b → mercredi
            \bquinta(?:-feira)?\b → jeudi
            \bsexta(?:-feira)?\b → vendredi
            \bsabado\b → samedi
            \bdomingo\b → dimanche
            \bchegar (?:antes das|ate as|as) (?=\d) → arriver à␣
            \b(?:antes das|ate as) (?=\d) → avant␣
            \b(?:as|pelas|por volta das) (?=\d) → à␣
            ^(?:tenho de|tenho que|preciso de|quero) (?:estar|chegar) (?:em|a|ao|no|na)\s+ → je dois être à␣
            ^(?:(?:tenho de|tenho que|preciso de|quero) ir|vou|ir|leva-me) (?:a|ao|para o|para a|para|ate)\s+ → aller à␣
            ^(?:(?:vou|ir|viagem|trajeto)\s+)?(?:de|do|da|desde) (.+?) (?:para|ate|a|ao)\s+ → de $1 vers␣
            \s+(?:para|ate)\s+ → ␣vers␣
            \bsem\b → sans
            \b(?:autocarros?|onibus)\b → bus
            \b(?:comboios?|trens?|trem)\b → train
            \beletricos?\b → tram
            \bandar menos\b → moins de marche
            \b(?:o |a |os |as )?proxim[oa]s?\b → prochain
            \bquando (?:passa|parte|chega)\b → quand passe
            \b(?:esta a andar|funciona|circula|anda) bem\b → roule bien
            \blinha\b → ligne
            ^o\s+ → le␣
            ^(.*\bprochain\b.*?) (?:em|no|na|de) (.+)$ → $1 à $2
        """,
    )
}
