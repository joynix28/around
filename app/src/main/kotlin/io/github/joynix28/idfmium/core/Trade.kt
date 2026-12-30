// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/**
 * Un genre de lieu que l'on cherche autour de soi : « pharmacie », « supermarché ».
 * @param codes ses activités au registre national des entreprises (NAF). @param words comment on le dit, dans les langues de l'application.
 * @param strict sans enseigne au registre, on n'y lit que le nom de quelqu'un : le genre du lieu en dit plus.
 */
enum class Trade(val codes: String, val strict: Boolean, private vararg val words: String) {
    SHOP("47.11D,47.11F,47.11C,47.11B", false, "supermarché", "supermarchés", "hypermarché", "supérette", "épicerie", "courses", "supermarket", "grocery", "supermercado", "supermercato", "alimentari", "supermarkt"),
    PHARMACY("47.73Z", true, "pharmacie", "pharmacies", "pharmacy", "chemist", "farmacia", "apotheke", "apotheek", "farmácia"),
    BAKERY("10.71C,10.71D,47.24Z", true, "boulangerie", "boulangeries", "boulanger", "pâtisserie", "bakery", "panadería", "panetteria", "panificio", "bäckerei", "bakker", "bakkerij", "padaria"),
    FOOD("56.10A,56.10C", false, "restaurant", "restaurants", "resto", "manger", "restaurante", "ristorante"),
    CAFE("56.30Z", false, "café", "bar", "bars", "bistrot", "coffee"),
    HOSPITAL("86.10Z", false, "hôpital", "hôpitaux", "clinique", "urgences", "hospital", "ospedale", "krankenhaus", "ziekenhuis"),
    DOCTOR("86.21Z", true, "médecin", "docteur", "généraliste", "doctor", "médico", "medico", "arzt", "huisarts", "dokter"),
    DENTIST("86.23Z", true, "dentiste", "dentist", "dentista", "zahnarzt", "tandarts"),
    BANK("64.19Z", false, "banque", "distributeur", "bank", "atm", "banco", "cajero", "banca", "bancomat", "geldautomat", "geldautomaat", "multibanco"),
    POST("53.10Z", false, "poste", "la poste", "bureau de poste", "post office", "correos", "posta", "postamt", "postkantoor", "correios"),
    HOTEL("55.10Z", false, "hôtel", "hôtels", "hotel", "hotels", "albergo"),
    CINEMA("59.14Z", false, "cinéma", "cinémas", "ciné", "cinema", "cine", "kino", "bioscoop"),
    FUEL("47.30Z", false, "station service", "essence", "petrol station", "gas station", "gasolinera", "benzinaio", "tankstelle", "tankstation", "bomba de gasolina"),
    LIBRARY("91.01Z", false, "bibliothèque", "médiathèque", "library", "biblioteca", "bibliothek", "bibliotheek"),
    BOOKS("47.61Z", true, "librairie", "bookshop", "librería", "libreria", "buchhandlung", "boekhandel", "livraria"),
    HAIR("96.02A", true, "coiffeur", "salon de coiffure", "hairdresser", "peluquería", "parrucchiere", "friseur", "kapper", "cabeleireiro"),
    GYM("93.13Z", false, "salle de sport", "gym", "gimnasio", "palestra", "fitnessstudio", "sportschool", "ginásio");

    private val plain by lazy { words.mapTo(HashSet(), Words::plain) }
    fun label() = when (this) { SHOP -> tr("Supermarché", "Supermarket"); PHARMACY -> tr("Pharmacie", "Pharmacy"); BAKERY -> tr("Boulangerie", "Bakery"); FOOD -> tr("Restaurant", "Restaurant"); CAFE -> tr("Café", "Café"); HOSPITAL -> tr("Hôpital", "Hospital"); DOCTOR -> tr("Médecin", "Doctor"); DENTIST -> tr("Dentiste", "Dentist"); BANK -> tr("Banque", "Bank"); POST -> tr("La Poste", "Post office"); HOTEL -> tr("Hôtel", "Hotel"); CINEMA -> tr("Cinéma", "Cinema"); FUEL -> tr("Station-service", "Petrol station"); LIBRARY -> tr("Bibliothèque", "Library"); BOOKS -> tr("Librairie", "Bookshop"); HAIR -> tr("Coiffeur", "Hairdresser"); GYM -> tr("Salle de sport", "Gym") }
    /** Ce nom dit-il déjà ce que c'est ? « Pharmacie du Marché » oui, « Durand Marie » non. */
    fun told(name: String) = Words.list(name).any { w -> plain.any { it == w || it.length > 5 && w.startsWith(it.dropLast(2)) } }

    companion object {
        /** Ce que l'on demande, quand c'est un genre de lieu et rien d'autre : « pharmacie », « une boulangerie », « supermarché le plus proche ». */
        fun of(text: String): Trade? { val q = Words.plain(text).replace(extra, " ").trim().replace(Regex("\\s+"), " "); return if (q.isEmpty()) null else entries.firstOrNull { q in it.plain } }
        private val extra = Regex("\\b(une?|la|le|les|des|du|plus|proches?|pres|d ici|ici|autour|de moi|moi|ouverte?s?|nearest|near|me|closest|a|an|open)\\b")
    }
}
