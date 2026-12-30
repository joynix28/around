// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.tr
import kotlinx.serialization.Serializable

/**
 * Un service qui demande une clé : à quoi elle sert, où l'obtenir, à quoi elle ressemble.
 *
 * Aucun modèle d'IA n'est choisi ici : chaque service donne lui-même la liste de ceux qu'il propose, et
 * [likes] dit seulement lesquels essayer d'abord. [first] ne sert que tant que cette liste n'est pas connue.
 */
class Service(
    val id: String, val name: String, val ai: Boolean, val cost: Cost, /** La page qui donne la clé. */ val page: String, val shape: Regex? = null,
    val base: String = "", val likes: List<Regex> = emptyList(), val first: List<String> = emptyList(), /** Temps de réponse supposé, en millisecondes, avant la première mesure. */ val pace: Int = 2_000,
    private val words: () -> String, private val how: () -> List<String>,
) {
    enum class Cost { FREE, TRIAL, PAID; fun label() = when (this) { FREE -> tr("Gratuit", "Free"); TRIAL -> tr("Essai offert, puis payant", "Free trial, then paid"); PAID -> tr("Payant", "Paid") } }
    val what get() = words()
    val steps get() = how()
}

private fun rx(vararg s: String) = s.map { Regex(it) }

object Services {
    val PRIM = Service("PRIM", "Île-de-France Mobilités", false, Service.Cost.FREE, "https://prim.iledefrance-mobilites.fr/fr/mes-jetons-authentification", words = { tr("La source officielle d'Île-de-France : plus de passages en direct, plus de voies, les messages des lignes et les itinéraires de la région. Sans elle, le temps réel marche déjà, par un relais tenu par des bénévoles.", "The official source for Île-de-France: more live departures, more platforms, line messages and the region's own trips. Without it, live times already work, through a relay run by volunteers.") }) { listOf(
        tr("Créez un compte gratuit sur prim.iledefrance-mobilites.fr et confirmez votre adresse e-mail.", "Create a free account on prim.iledefrance-mobilites.fr and confirm your e-mail address."),
        tr("Dans votre compte, ouvrez « Mes jetons d'authentification », puis « Générer un jeton ».", "In your account, open “Mes jetons d'authentification”, then “Générer un jeton”."),
        tr("Copiez le jeton tout de suite : le site ne le montre qu'une fois. Un nouveau jeton peut annuler l'ancien.", "Copy the token at once: the site shows it only once. A new token may cancel the old one.")) }
    val SNCF = Service("SNCF", "SNCF", false, Service.Cost.FREE, "https://numerique.sncf.com/startup/api/token-developpeur/", Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"), words = { tr("Facultative. Les trains de toute la France, leurs voies et leurs retards s'affichent déjà sans clé. Celle-ci ajoute seulement le calculateur de la SNCF en secours.", "Optional. Trains all over France, their platforms and delays already show without a key. This one only adds SNCF's own planner as a backup.") }) { listOf(
        tr("Le site de la SNCF qui donne les clés tombe souvent en panne. S'il ne s'ouvre pas, passez : rien ne vous manquera.", "The SNCF site that hands out keys is often down. If it does not open, skip it: you will miss nothing."), tr("S'il s'ouvre, remplissez le formulaire avec votre adresse e-mail : la clé arrive par e-mail.", "If it opens, fill in the form with your e-mail address: the key comes by e-mail.")) }
    val CARTO = Service("CARTO", "Carto", false, Service.Cost.FREE, "https://carto.com/basemaps/apikey", words = { tr("Facultative. La carte Carto s'affiche déjà sans clé. Si elle demande un jour la sienne, elle est gratuite et ne demande aucun compte.", "Optional. The Carto map already shows without a key. Should it ask for one some day, it is free and needs no account.") }) { listOf(
        tr("Ouvrez carto.com/basemaps/apikey et donnez votre adresse e-mail.", "Open carto.com/basemaps/apikey and give your e-mail address."), tr("La clé arrive par e-mail en une minute : collez-la ici.", "The key comes by e-mail within a minute: paste it here.")) }

    // --- IA. Toutes facultatives.

    val GROQ = Service("GROQ", "Groq", true, Service.Cost.FREE, "https://console.groq.com/keys", Regex("gsk_[A-Za-z0-9]{20,}"), "https://api.groq.com/openai/v1", rx("gpt-oss-120b", "qwen", "gpt-oss-20b", "llama.*70b", "llama"), listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b"), 700,
        { tr("La plus rapide : la réponse arrive souvent en une seconde. La partie gratuite est limitée chaque jour, modèle par modèle.", "The fastest: answers often come within a second. The free part is limited each day, model by model.") }) { listOf(
            tr("Ouvrez console.groq.com et connectez-vous, avec un compte Google, GitHub ou une adresse e-mail.", "Open console.groq.com and sign in with Google, GitHub or an e-mail address."), tr("Dans « API Keys », touchez « Create API Key » et donnez-lui un nom.", "In “API Keys”, touch “Create API Key” and give it a name."), tr("Copiez la clé, qui commence par gsk_. Le site ne la montre qu'une fois.", "Copy the key, which starts with gsk_. The site shows it only once.")) }
    val GEMINI = Service("GEMINI", "Google Gemini", true, Service.Cost.FREE, "https://aistudio.google.com/apikey", Regex("AIza[0-9A-Za-z_-]{30,}|AQ\\.[0-9A-Za-z_-]{20,}"), "https://generativelanguage.googleapis.com/v1beta", rx("^gemini-flash-lite-latest$", "^gemini-[0-9.]+-flash-lite$", "^gemini-flash-latest$", "^gemini-[0-9.]+-flash$"), listOf("gemini-flash-lite-latest", "gemini-flash-latest"), 1_900,
        { tr("Sait aussi chercher un commerce dans Google Maps. Avec un compte gratuit, Google peut lire vos questions pour améliorer ses services.", "Can also look for a shop in Google Maps. With a free account, Google may read your questions to improve its services.") }) { listOf(
            tr("Ouvrez Google AI Studio et connectez-vous avec votre compte Google.", "Open Google AI Studio and sign in with your Google account."), tr("Touchez « Créer une clé API », puis copiez-la.", "Touch “Create API key”, then copy it.")) }
    val OPENROUTER = Service("OPENROUTER", "OpenRouter", true, Service.Cost.FREE, "https://openrouter.ai/settings/keys", Regex("sk-or-[A-Za-z0-9_-]{20,}"), "https://openrouter.ai/api/v1", rx("^openrouter/free$", ":free$"), listOf("openrouter/free"), 3_500,
        { tr("Une seule clé pour les modèles gratuits de plusieurs entreprises, quelques dizaines de demandes par jour. Un bon secours.", "One key for the free models of several companies, a few dozen requests a day. A good backup.") }) { listOf(
            tr("Ouvrez openrouter.ai et connectez-vous.", "Open openrouter.ai and sign in."), tr("Dans « Keys », touchez « Create Key », puis copiez la clé, qui commence par sk-or-.", "In “Keys”, touch “Create Key”, then copy the key, which starts with sk-or-.")) }
    val CEREBRAS = Service("CEREBRAS", "Cerebras", true, Service.Cost.TRIAL, "https://cloud.cerebras.ai", Regex("csk-[A-Za-z0-9]{20,}"), "https://api.cerebras.ai/v1", rx("gpt-oss-120b", "qwen", "glm", "llama"), listOf("gpt-oss-120b"), 600,
        { tr("Très rapide aussi. Le crédit de départ dure un mois.", "Very fast too. The starting credit lasts one month.") }) { listOf(tr("Créez un compte sur cloud.cerebras.ai.", "Create an account on cloud.cerebras.ai."), tr("Ouvrez « API Keys » et copiez la clé, qui commence par csk-.", "Open “API Keys” and copy the key, which starts with csk-.")) }
    val MISTRAL = Service("MISTRAL", "Mistral", true, Service.Cost.PAID, "https://console.mistral.ai/api-keys", null, "https://api.mistral.ai/v1", rx("flash", "^mistral-small-latest$", "^mistral-medium-latest$"), listOf("mistral-small-latest", "mistral-medium-latest"), 1_600,
        { tr("L'IA française. Il faut un abonnement ou du crédit : la clé d'un compte gratuit est refusée.", "The French AI. It needs a subscription or credit: a free account's key is refused.") }) { listOf(tr("Créez un compte sur console.mistral.ai, puis activez le paiement à l'usage ou un abonnement.", "Create an account on console.mistral.ai, then turn on pay-as-you-go or a plan."), tr("Dans « API Keys », créez une clé et copiez-la.", "In “API Keys”, create a key and copy it.")) }
    val OPENAI = Service("OPENAI", "OpenAI", true, Service.Cost.PAID, "https://platform.openai.com/api-keys", Regex("sk-(proj|svcacct|None)-[A-Za-z0-9_-]{20,}|sk-[A-Za-z0-9]{40,}"), "https://api.openai.com/v1", rx("luna$", "mini$", "nano$"), emptyList(), 2_400,
        { tr("Les modèles de ChatGPT. L'abonnement ChatGPT ne suffit pas : l'accès se paie à part.", "The ChatGPT models. A ChatGPT subscription is not enough: access is paid separately.") }) { listOf(tr("Ouvrez platform.openai.com et ajoutez du crédit.", "Open platform.openai.com and add credit."), tr("Dans « API keys », créez une clé et copiez-la.", "In “API keys”, create a key and copy it.")) }
    val ANTHROPIC = Service("ANTHROPIC", "Anthropic Claude", true, Service.Cost.PAID, "https://platform.claude.com/settings/keys", Regex("sk-ant-[A-Za-z0-9_-]{20,}"), "https://api.anthropic.com/v1", rx("haiku", "sonnet"), emptyList(), 2_200,
        { tr("Les modèles Claude. L'abonnement Claude ne suffit pas : l'accès se paie à part.", "The Claude models. A Claude subscription is not enough: access is paid separately.") }) { listOf(tr("Ouvrez platform.claude.com et ajoutez du crédit.", "Open platform.claude.com and add credit."), tr("Dans « API keys », créez une clé et copiez-la.", "In “API keys”, create a key and copy it.")) }
    val XAI = Service("XAI", "xAI Grok", true, Service.Cost.PAID, "https://console.x.ai", Regex("xai-[A-Za-z0-9]{20,}"), "https://api.x.ai/v1", rx("fast", "mini"), emptyList(), 2_400,
        { tr("Les modèles Grok. À ne pas confondre avec Groq.", "The Grok models. Not to be confused with Groq.") }) { listOf(tr("Ouvrez console.x.ai et ajoutez du crédit.", "Open console.x.ai and add credit."), tr("Créez une clé d'API et copiez-la.", "Create an API key and copy it.")) }
    val DEEPSEEK = Service("DEEPSEEK", "DeepSeek", true, Service.Cost.PAID, "https://platform.deepseek.com/api_keys", Regex("sk-[0-9a-f]{32}"), "https://api.deepseek.com", rx("flash", "chat"), listOf("deepseek-chat"), 2_600,
        { tr("Peu cher. Vos questions sont traitées en Chine.", "Cheap. Your questions are processed in China.") }) { listOf(tr("Ouvrez platform.deepseek.com et ajoutez du crédit.", "Open platform.deepseek.com and add credit."), tr("Dans « API keys », créez une clé et copiez-la.", "In “API keys”, create a key and copy it.")) }
    /** N'importe quel autre service qui parle comme celui d'OpenAI : la personne donne son adresse et, si besoin, son modèle. */
    val OTHER = Service("OTHER", tr("Autre service", "Another service"), true, Service.Cost.PAID, "", null, "", rx("mini", "flash", "small", "fast"), emptyList(), 2_500,
        { tr("Tout service compatible avec OpenAI : donnez son adresse, qui finit souvent par /v1.", "Any OpenAI-compatible service: give its address, which often ends in /v1.") }) { emptyList() }

    val all = listOf(PRIM, SNCF, CARTO, GROQ, GEMINI, OPENROUTER, CEREBRAS, MISTRAL, OPENAI, ANTHROPIC, XAI, DEEPSEEK, OTHER)
    val transit get() = all.filter { !it.ai }
    val ai get() = all.filter { it.ai }
    operator fun get(id: String): Service? = all.firstOrNull { it.id == id }

    // --- Reconnaître des clés dans un texte collé

    class Hit(val service: Service, val secret: String)
    private val names = listOf("prim" to PRIM, "idfm" to PRIM, "mobilit" to PRIM, "ile de france" to PRIM, "île-de-france" to PRIM, "ile-de-france" to PRIM, "sncf" to SNCF, "mistral" to MISTRAL, "groq" to GROQ, "gemini" to GEMINI, "openrouter" to OPENROUTER, "cerebras" to CEREBRAS, "deepseek" to DEEPSEEK, "anthropic" to ANTHROPIC, "claude" to ANTHROPIC, "openai" to OPENAI, "grok" to XAI)
    // Une clé sans marque de fabrique : trente-deux lettres et chiffres, chez Île-de-France Mobilités comme chez Mistral.
    private val plain = Regex("[A-Za-z0-9]{32}")

    /** Toutes les clés d'un texte, quel qu'il soit : un message, une note, un fichier. Le nom écrit à côté départage celles qui se ressemblent. */
    fun find(text: String): List<Hit> {
        val out = ArrayList<Hit>(); var near: Service? = null
        for (l in text.lines()) {
            val low = l.lowercase(); names.filter { it.first in low }.maxByOrNull { low.lastIndexOf(it.first) }?.let { near = it.second }
            for (t in Regex("[A-Za-z0-9_.\\-]{20,}").findAll(l).map { it.value.trim('.', '-', '_') }) {
                val s = all.firstOrNull { it.shape?.matches(t) == true } ?: if (plain.matches(t) && t.any(Char::isDigit) && t.any(Char::isLetter)) (if (near == MISTRAL) MISTRAL else PRIM) else null
                if (s != null && out.none { it.secret == t }) out += Hit(s, t)
            }
        }
        return out
    }
}

/** Une clé enregistrée. @param url pour un « autre service ». @param model imposé par la personne ; vide, le meilleur du moment. */
@Serializable
data class Key(val id: String, val of: String, val secret: String, val url: String = "", val model: String = "", val on: Boolean = true) {
    val service get() = Services[of]
    /** De quoi la reconnaître sans la montrer. */
    val hint get() = if (secret.length < 12) "…" else secret.take(4) + "…" + secret.takeLast(4)
}

/** Plusieurs clés pour un même service : quand l'une est refusée ou épuisée, la suivante prend le relais aussitôt. */
class Ring(private val all: () -> List<String>) {
    private val rest = HashMap<String, Long>()
    val ready get() = all().isNotEmpty()

    /** @param what l'usage : une clé épuisée pour l'un peut encore servir pour un autre. */
    suspend fun <T> use(what: String, f: suspend (String) -> T): T {
        val now = System.currentTimeMillis(); var last: Fault = Fault(Fault.Kind.NOKEY)
        for (k in all().sortedBy { synchronized(rest) { maxOf(rest[k0(what, it)] ?: 0, rest[k0("", it)] ?: 0) } > now }) try { return f(k) } catch (e: Fault) {
            last = e; when (e.kind) { Fault.Kind.KEY -> synchronized(rest) { rest[k0("", k)] = now + 900_000 }; Fault.Kind.QUOTA -> synchronized(rest) { rest[k0(what, k)] = now + maxOf(e.wait * 1000L, 600_000L) }; else -> throw e }
        }
        throw last
    }
    private fun k0(what: String, key: String) = what + "|" + key
}
