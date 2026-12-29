// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.Lang
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** L'assistant face à des services qui répondent, saturent, traînent ou refusent. Aucune vraie connexion. */
class AiTest {
    private val groq = Key("g1", "GROQ", "gsk_essai"); private val groq2 = Key("g2", "GROQ", "gsk_essai2"); private val gemini = Key("m1", "GEMINI", "AIza_essai")
    private val asked = ArrayList<Pair<String, String>>()
    private fun serve(f: suspend (url: String, key: String, body: String) -> Pair<Int, String>) { Http.carrier = { u, h, b -> val k = h["Authorization"]?.removePrefix("Bearer ") ?: h["x-goog-api-key"].orEmpty(); synchronized(asked) { asked += u to b.orEmpty() }; f(u, k, b.orEmpty()) } }
    @Before fun french() { Lang.forced = "fr" }
    @After fun rest() { Http.carrier = null; Lang.forced = null }

    private fun say(t: String) = """{"choices":[{"message":{"role":"assistant","content":"$t"}}]}"""
    private fun call(name: String, args: String) = """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"x","type":"function","function":{"name":"$name","arguments":${kotlinx.serialization.json.JsonPrimitive(args)}}}]}}]}"""
    private fun google(t: String) = """{"candidates":[{"content":{"role":"model","parts":[{"text":"$t"}]}}]}"""
    private fun ask(ai: Ai, q: String, t: Ai.Talk = Ai.Talk(), news: (Ai.News) -> Unit = {}, run: suspend (Ai.Call) -> String = { "ok" }) = runBlocking { ai.talk(t, q, news, run) }

    /** Un service saturé laisse sa place. */
    @Test fun serviceSature() { serve { u, _, _ -> if ("groq" in u) 503 to """{"error":{"message":"model is over capacity"}}""" else 200 to google("Bonjour") }
        val seen = ArrayList<String>(); assertEquals("Bonjour", ask(Ai({ listOf(groq, gemini) }), "salut", news = { if (it is Ai.News.Miss) seen += it.service })); assertEquals(listOf("Groq"), seen) }

    /** Un service lent n'est pas attendu. */
    @Test fun serviceLent() { serve { u, _, _ -> if ("groq" in u) { delay(9_000); 200 to say("tard") } else 200 to google("vite") }
        val t = System.nanoTime(); assertEquals("vite", ask(Ai({ listOf(groq, gemini) }), "salut")); assertTrue((System.nanoTime() - t) / 1e9 < 4) }

    /** Une clé refusée n'est plus essayée. */
    @Test fun cleRefusee() { val keys = ArrayList<String>(); serve { _, k, _ -> synchronized(keys) { keys += k }; if (k == "gsk_essai") 401 to "{}" else 200 to say("oui") }
        val ai = Ai({ listOf(groq, groq2) }); assertEquals("oui", ask(ai, "un")); assertEquals("oui", ask(ai, "deux")); assertEquals(1, keys.count { it == "gsk_essai" }) }

    /** La limite d'un modèle fait passer au suivant. */
    @Test fun limiteAtteinte() { serve { _, _, b -> if ("gpt-oss-120b" in b) 429 to """{"error":{"message":"Rate limit reached"}}""" else 200 to say("petit modèle") }; assertEquals("petit modèle", ask(Ai({ listOf(groq) }), "salut")) }

    /** Les outils tournent puis l'assistant conclut. */
    @Test fun outils() { serve { _, _, b -> if ("\"role\":\"tool\"" in b) 200 to say("Partez à 9 h.") else 200 to call("plan_trip", """{"to":"Nation"}""") }
        val done = ArrayList<String>(); val r = ask(Ai({ listOf(groq) }), "à Nation") { c -> done += c.name + " " + c.args.str("to"); "leave 09:00" }; assertEquals("Partez à 9 h.", r); assertEquals(listOf("plan_trip Nation"), done)
        val m = (parse(asked.last().second)["messages"] as JsonArray); assertEquals(listOf("system", "user", "assistant", "tool"), m.map { it.str("role") }); assertEquals(m[2].all("tool_calls")[0].str("id"), m[3].str("tool_call_id")); assertEquals(9, m[3].str("tool_call_id")!!.length) }

    /** Google reprend une question commencée par un autre. */
    @Test fun relaisVersGoogle() { serve { u, _, b -> if ("groq" in u) { if ("\"role\":\"tool\"" in b) 503 to "" else 200 to call("line_status", "{}") } else 200 to google("Tout roule.") }
        assertEquals("Tout roule.", ask(Ai({ listOf(groq, gemini) }), "le trafic ?")); val c = parse(asked.last { "googleapis" in it.first }.second)["contents"] as JsonArray
        assertEquals(listOf("user", "model", "user"), c.map { it.str("role") }); assertEquals("skip_thought_signature_validator", c[1].all("parts")[0].str("thoughtSignature")); assertEquals("line_status", c[2].all("parts")[0]["functionResponse"].str("name")) }

    /** La réponse de Google lui revient mot pour mot. */
    @Test fun signatureGardee() { val raw = """{"role":"model","parts":[{"functionCall":{"name":"line_status","args":{}},"thoughtSignature":"abc"}]}"""
        serve { _, _, b -> if ("functionResponse" in b) 200 to google("Normal.") else 200 to """{"candidates":[{"content":$raw}]}""" }; assertEquals("Normal.", ask(Ai({ listOf(gemini) }), "le trafic ?")); assertTrue("\"thoughtSignature\":\"abc\"" in asked.last().second) }

    /** Un modèle qui refuse le réglage de réflexion répond quand même. */
    @Test fun reglageRefuse() { serve { _, _, b -> if ("reasoning_effort" in b) 400 to """{"error":{"message":"reasoning_effort is not supported"}}""" else 200 to say("oui") }; assertEquals("oui", ask(Ai({ listOf(groq) }), "salut")) }

    /** Un échec complet n'abîme pas la conversation. */
    @Test fun echecComplet() { var down = true; serve { _, _, _ -> if (down) 500 to "" else 200 to say("revenu") }; val ai = Ai({ listOf(groq) }); val t = Ai.Talk()
        assertThrows(Fault::class.java) { ask(ai, "un", t) }; down = false; assertEquals("revenu", ask(ai, "deux", t)); assertEquals(1, (parse(asked.last().second)["messages"] as JsonArray).count { it.str("role") == "user" }) }

    /** Des résultats trouvés ne sont pas perdus si l'IA tombe ensuite. */
    @Test fun resultatsGardes() { serve { _, _, b -> if ("\"role\":\"tool\"" in b) 503 to "" else 200 to call("line_status", "{}") }; assertEquals("Voici ce que j'ai trouvé.", ask(Ai({ listOf(groq) }), "le trafic ?")) }

    /** La réflexion d'un modèle ne se voit pas. */
    @Test fun reflexionCachee() { serve { _, _, _ -> 200 to say("<think>hmm</think>**Bonjour**") }; assertEquals("Bonjour", ask(Ai({ listOf(groq) }), "salut")) }

    /** Les modèles se choisissent dans la liste du service. */
    @Test fun choixDesModeles() {
        assertEquals(listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b"), Ai.rank(Services.GROQ, listOf("whisper-large-v3", "openai/gpt-oss-safeguard-20b", "openai/gpt-oss-20b", "groq/compound", "qwen/qwen3.8-27b", "openai/gpt-oss-120b", "canopylabs/orpheus-v1").map { it to 0.0 }))
        assertEquals(listOf("gemini-flash-lite-latest", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-latest"), Ai.rank(Services.GEMINI, listOf("gemini-3.8-flash", "gemini-3.1-flash-lite", "gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-flash-latest", "gemini-flash-lite-latest", "gemini-3.8-flash-tts", "gemini-3.8-live").map { it to 0.0 }))
        assertEquals("openrouter/free", Ai.rank(Services.OPENROUTER, listOf("openrouter/free" to 1.0, "z-ai/glm-5.3:free" to 5.0, "openai/gpt-6-luna" to 9.0)).first()); assertEquals("gpt-6-luna", Ai.rank(Services.OPENAI, listOf("gpt-6.2-astra-pro" to 9.0, "gpt-6-luna" to 5.0, "gpt-4o-mini" to 1.0, "gpt-6-luna-pro" to 6.0)).first())
        assertEquals("claude-haiku-5-5", Ai.rank(Services.ANTHROPIC, listOf("claude-opus-5-6" to 0.0, "claude-haiku-4-5" to 0.0, "claude-haiku-5-5" to 0.0, "claude-sonnet-5-6" to 0.0)).first()) }

    /** Un texte collé rend toutes ses clés. */
    @Test fun clesReconnues() {
        val a = "Zx9".padEnd(32, '7'); val b = "Qm4".padEnd(32, 'k'); val t = "clé prim idfm : $a\nSNCF 12345678-1234-1234-1234-123456789abc\nma clé mistral\n$b\ngroq=gsk_${"a1".repeat(20)}, gemini \"AIza${"b2".repeat(18)}\"\nhttps://exemple.fr/une-page-tres-longue-sans-cle"
        assertEquals(listOf("PRIM", "SNCF", "MISTRAL", "GROQ", "GEMINI"), Services.find(t).map { it.service.id }); assertTrue(Services.find("bonjour, on se voit demain à la gare Saint-Lazare ?").isEmpty()) }

    /** Une clé de transport épuisée passe la main. */
    @Test fun relaisDesCles() = runBlocking { val used = ArrayList<String>(); val ring = Ring { listOf("un", "deux") }
        suspend fun go() = ring.use("passages") { k -> used += k; if (k == "un") throw Fault(Fault.Kind.QUOTA, 429) else k }
        assertEquals("deux", go()); assertEquals("deux", go()); assertEquals(listOf("un", "deux", "deux"), used) }
}
