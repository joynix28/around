# Sources et licences · Sources and licences

Le code d'IDFMium est sous licence [MIT](LICENSE), © 2026 joynix28. Ce qui suit vient d'ailleurs.
IDFMium's code is under the [MIT](LICENSE) licence, © 2026 joynix28. What follows comes from elsewhere.

## Services interrogés par le téléphone · Services the phone talks to

| Service | Usage | Conditions |
|---|---|---|
| [Île-de-France Mobilités, PRIM](https://prim.iledefrance-mobilites.fr) | Passages, itinéraires, trafic, véhicules · Departures, trips, traffic, vehicles | Conditions d'utilisation de PRIM, clé personnelle |
| [Transitous](https://transitous.org) ([MOTIS](https://github.com/motis-project/motis)) | Trajets, passages et fiches horaires, en France et ailleurs · Trips, departures and timetables, in France and beyond | Service libre ; [sources](https://transitous.org/sources/) |
| Temps réel des réseaux eux-mêmes, d'après [transport.data.gouv.fr](https://transport.data.gouv.fr) : [liste complète](app/src/main/assets/donnees/direct.tsv) · Live times from the networks themselves, full list there | Retards et suppressions quand Transitous ne les a pas · Delays and cancellations when Transitous does not have them | Licence de chaque jeu : Licence Ouverte 2.0 ou ODbL · Licence of each dataset |
| Fiches horaires lues par le téléphone, faites par [`carnets.py`](tools/donnees/carnets.py) : [liste complète](app/src/main/assets/donnees/carnets.tsv) · Timetables read by the phone itself, full list there | Réseaux absents de Transitous : petites villes, stations, Porto, Coimbra, Aveiro, Leiria, Guimarães, Barcelos, Bragance, Castelo Branco · Networks Transitous does not have | Licence de chaque jeu : Licence Ouverte 2.0 ou ODbL en France ; CC0 pour [STCP, Câmara Municipal do Porto](https://dadosabertos.cm-porto.pt/dataset/horarios-paragens-e-rotas-stcp) ; [SMTUC](https://gtfs.smtuc.pt) ; CC BY 4.0 pour le [Minho Access Point](https://minhoaccesspoint.eu), la [CIM Região de Leiria](https://nap-portugal.imt-ip.pt/nap/multimodalsupplydetail/10230) et le [Município de Castelo Branco](https://dados.gov.pt/pt/datasets/68e63fcf3f28a3d218514095/) ; [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) pour la [CIM Terras de Trás-os-Montes](https://nap-portugal.imt-ip.pt/nap/multimodalsupplydetail/10231), et donc pour `donnees/carnets/tras-os-montes.gz`, sa version compactée |
| [GO Hub](https://go.tmlmobilidade.pt), Transportes Metropolitanos de Lisboa | Temps réel de Cascais, Madère, Chaves, des trains CP et Fertagus (le retard de ces derniers est calculé d'après leur position) ; fiches horaires de Coimbra, Aveiro et Tâmega e Sousa, compactées. Les heures estimées trop en avance sont écartées · Live times and timetables in Portugal, compacted; estimates far too early are set aside | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [CRTM](http://www.crtm.es/) et [EMT de Madrid](https://www.emtmadrid.es) · Powered by CRTM · Powered by EMT de Madrid | Fiches horaires des bus de Madrid et du métro léger, compactées · Timetables of Madrid's buses and light metro, compacted | [Licence du CRTM](https://www.crtm.es/licencia-de-uso/), [conditions d'EMT](https://mobilitylabs.emtmadrid.es/sip/terms-of-use) |
| [SMTUC](https://gtfs.smtuc.pt), Coimbra | Position des bus, lue au moment où l'on regarde ; leur retard en est déduit · Bus positions, read on the spot; delays are worked out from them | Service public ouvert du réseau · Open public service of the network |
| [GTFS.be](https://gtfs.be) | Temps réel des trains belges (SNCB), des métros, trams et bus de Bruxelles (STIB) et des bus et trams flamands (De Lijn) ; le dernier retard connu y tient pour les arrêts suivants · Live times of Belgian trains, of Brussels' metros, trams and buses (STIB) and of Flemish buses and trams; the last known delay carries on to the next stops | [Libre pour renseigner les voyageurs](https://data.gtfs.be/LICENSE.txt) · Free to use for passenger information |
| [LETEC – Open Data](https://data.belgianmobility.io), Belgian Mobility | Position des bus en Wallonie, lue au moment où l'on regarde ; les retards sont calculés d'après elle · Bus positions in Wallonia, read on the spot; delays are worked out from them | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Open Data Euskadi](https://opendata.euskadi.eus), Moveuskadi | Temps réel des bus et trams de Vitoria, du métro et du tram de Bilbao · Live times of buses and trams in Vitoria, metro and tram in Bilbao | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| AUCORSA (Cordoue · Córdoba), [ACTV](https://actv.avmspa.it) (Venise · Venice) | Temps réel des bus, d'après leurs flux GTFS-RT publics. À Venise, un bus se reconnaît à son arrêt et à son terminus · Live bus times from their public GTFS-RT feeds; in Venice a bus is matched by its stop and terminus | Données ouvertes de ces réseaux · Open data from these networks |
| [M réso, Grenoble](https://data.mobilites-m.fr) | Passages en direct à Grenoble · Live departures in Grenoble | Licence de Mobilités M |
| [API Mobilité RTM](https://www.data.gouv.fr/reuses/api-mobilite-rtm) | Passages en direct à Marseille, d'après le SIRI de la Métropole · Live departures in Marseille | Service bénévole, ouvert · Volunteer service, open |
| [Train Nomade](https://trainnomade.fr) | Tableaux des gares en direct : voies, retards, suppressions · Live station boards: platforms, delays, cancellations | ODbL ; tirés des données ouvertes de la SNCF sur [transport.data.gouv.fr](https://transport.data.gouv.fr/datasets/horaires-sncf) |
| [API SNCF](https://numerique.sncf.com/startup/api/) | Calculateur de secours, facultatif · Backup planner, optional | Clé personnelle |
| [Géoplateforme de l'IGN](https://geoservices.ign.fr) | Adresses, lieux publics, chemins à pied, Plan IGN, photos aériennes d'aujourd'hui et de 1950, carte d'état-major · Addresses, public places, walking routes, map, aerial photos of today and of 1950, 19th-century army map | Licence Ouverte 2.0 |
| [Recherche d'entreprises](https://recherche-entreprises.api.gouv.fr) | Commerces, écoles · Shops, schools | Licence Ouverte 2.0 |
| [Vélib' Métropole](https://opendata.paris.fr) | Vélos disponibles · Bikes available | Licence Ouverte |
| [OpenFreeMap](https://openfreemap.org), [LFMaps](https://lfmaps.fr) | Tuiles de la carte · Map tiles | Données © contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright), ODbL ; schéma © [OpenMapTiles](https://www.openmaptiles.org), CC BY 4.0 |
| [CARTO](https://carto.com/basemaps/) | Deux cartes au choix · Two maps to choose from | © CARTO, données © contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright), ODbL ; [conditions](https://carto.com/legal/basemap-terms/) |
| [swisstopo](https://www.swisstopo.admin.ch), [basemap.de](https://basemap.de) (BKG), [IGN/NGI Belgique](https://www.ngi.be), [PDOK](https://www.pdok.nl) (Kadaster), [IGN España](https://www.ign.es) (SCNE), [basemap.at](https://basemap.at) | Carte officielle de chaque pays voisin, et ses photos aériennes · Official map of each neighbouring country, and its aerial photos | Données ouvertes ; mention affichée sur la carte · Open data; credit shown on the map (basemap.de, PDOK, IGN España, basemap.at : CC BY 4.0) |
| [Sentinel-2 cloudless 2016](https://s2maps.eu), EOX | Vue du ciel ailleurs · Aerial view elsewhere | CC BY 4.0, contient des données Copernicus Sentinel modifiées · contains modified Copernicus Sentinel data |
| [routing.openstreetmap.de](https://routing.openstreetmap.de) | Chemins à pied, en secours · Walking routes, fallback | ODbL |
| [Google Gemini et Google Maps](https://ai.google.dev/gemini-api/terms), [Groq](https://console.groq.com/docs/legal), [OpenRouter](https://openrouter.ai/terms), [Cerebras](https://www.cerebras.ai/terms-of-service), [Mistral](https://mistral.ai/terms), [OpenAI](https://openai.com/policies), [Anthropic](https://www.anthropic.com/legal/commercial-terms), [xAI](https://x.ai/legal), [DeepSeek](https://platform.deepseek.com) | Assistant, facultatif, celui que vous choisissez · Assistant, optional, whichever you choose | Clé personnelle, conditions de chaque service · Personal key, each service's terms |

## Données embarquées dans l'application · Data shipped in the app

Refaites par `tools/donnees/construire.py`, `tools/donnees/monde.py` et `tools/donnees/portes.py` · Rebuilt by `tools/donnees/construire.py`, `tools/donnees/monde.py` and `tools/donnees/portes.py`.

| Jeu de données · Dataset | Producteur · Publisher | Licence |
|---|---|---|
| Référentiel des lignes ; Arrêts et lignes associées | Île-de-France Mobilités | ODbL |
| Référentiel des arrêts : arrêts, zones d'arrêts, zones de correspondance, accès | Île-de-France Mobilités | Licence Ouverte 2.0 |
| Tracés du réseau ferré d'Île-de-France | Île-de-France Mobilités | Licence Ouverte 2.0 |
| Validations sur le réseau ferré : profils horaires, 1er trimestre 2026 | Île-de-France Mobilités | ODbL |
| Fontaines à proximité des arrêts ; Fiches horaires et plans (liens) | Île-de-France Mobilités | Licence Ouverte 2.0 |
| Positionnement dans la rame | RATP | Licence Ouverte 2.0 |
| Toilettes publiques dans le réseau RATP | RATP | ODbL |
| [Gares européennes](https://github.com/trainline-eu/stations) | Trainline | ODbL |
| Quais de train : place des escaliers, des ascenseurs et des sorties le long de chacun, d'après les [extraits d'OpenStreetMap France](https://download.openstreetmap.fr) · Train platforms: where stairs, lifts and ways out stand along each, from the OpenStreetMap France extracts | Contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright) | ODbL |
| [Catalogue des réseaux de transport](https://transport.data.gouv.fr) : noms, territoires, dates de validité · names, areas, validity dates | Point d'accès national | Licence Ouverte 2.0 |
| Contours des régions · Region outlines, Admin Express | IGN | Licence Ouverte 2.0 |
| [Communes et départements](https://geo.api.gouv.fr) · French towns and departments | geo.api.gouv.fr (INSEE, IGN) | Licence Ouverte 2.0 |
| [Contours des pays](https://www.naturalearthdata.com) · Country outlines | Natural Earth | Domaine public · Public domain |
| [Villes](https://www.geonames.org) · Towns | GeoNames | CC BY 4.0 |

Les fichiers de `app/src/main/assets/donnees` qui viennent de jeux sous ODbL restent sous [ODbL](https://opendatacommons.org/licenses/odbl/1-0/). · The files in `app/src/main/assets/donnees` that come from ODbL datasets stay under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/).

## Bibliothèques et dessins · Libraries and art

| Nom · Name | Licence |
|---|---|
| [MapLibre Native](https://github.com/maplibre/maplibre-native) | BSD 2 clauses, [texte](LICENCES/MapLibre-BSD2.txt) |
| [Jetpack Compose et AndroidX](https://developer.android.com/jetpack) | Apache 2.0 |
| [Kotlin, coroutines, serialization](https://kotlinlang.org) | Apache 2.0 |
| [Archivo](https://github.com/Omnibus-Type/Archivo), les caractères · the typeface | SIL Open Font License 1.1, [texte](LICENCES/Archivo-OFL.txt) |
| [Phosphor Icons](https://phosphoricons.com), les icônes · the icons | MIT, [texte](LICENCES/Phosphor-MIT.txt) |

Les véhicules, le ruban de trajet et l'icône ont été dessinés pour IDFMium. · The vehicles, the trip strip and the icon were drawn for IDFMium.

Les noms et les couleurs de lignes appartiennent à Île-de-France Mobilités et aux exploitants, et ne servent qu'à désigner leurs lignes. · Line names and colours belong to Île-de-France Mobilités and the operators, and are only used to refer to their lines.
