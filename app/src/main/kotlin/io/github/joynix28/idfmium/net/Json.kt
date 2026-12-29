// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

val Jx = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false; encodeDefaults = false }

// Les réponses des services se lisent champ par champ : un champ absent ou d'une forme inattendue ne fait
// jamais perdre le reste. PRIM envoie la même valeur tantôt « x », tantôt {"value": x}, tantôt [{"value": x}].

operator fun JsonElement?.get(k: String): JsonElement? = (this as? JsonObject)?.get(k)?.takeIf { it !is JsonNull }
fun JsonElement?.all(k: String): List<JsonElement> = when (val e = this[k]) { is JsonArray -> e.filter { it !is JsonNull }; null -> emptyList(); is JsonObject -> listOf(e); else -> listOf(e) }
fun JsonElement?.text(): String? = when (this) { is JsonPrimitive -> content.trim().takeIf { it.isNotEmpty() && this !is JsonNull }; is JsonObject -> this["value"].text(); is JsonArray -> firstOrNull().text(); else -> null }
fun JsonElement?.str(k: String): String? = this[k].text()
fun JsonElement?.num(k: String): Double? = str(k)?.toDoubleOrNull()
fun JsonElement?.int(k: String): Int? = num(k)?.toInt()
fun JsonElement?.yes(k: String): Boolean = str(k) == "true"
fun JsonElement?.at(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)

fun parse(s: String): JsonElement = runCatching { Jx.parseToJsonElement(s) }.getOrElse { throw Fault(Fault.Kind.SERVER, 0, "réponse illisible") }
