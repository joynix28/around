<div align="center">
  <img src="docs/images/icone.png" width="104" alt="Icône d'Idfmium">
  <h1>Idfmium</h1>
  <p><b>Les transports de toute l'Île-de-France, en direct, dans une application Android libre.</b><br>Bus, métro, RER, train, tram, câble, Noctilien. Et le reste de la France aussi.</p>
  <p><a href="https://github.com/joynix28/idfmium/releases/latest"><b>Télécharger l'APK</b></a> · <a href="#la-clé-à-ajouter">Ajouter sa clé</a> · <a href="README.en.md">English</a> · <a href="NOTICE.md">Sources et licences</a></p>
</div>

> [!IMPORTANT]
> **Il faut ajouter votre clé Île-de-France Mobilités, sinon presque rien ne marche.** Elle est gratuite, et l'application vous guide à la première ouverture. Sans elle, il n'y a ni horaires officiels en direct, ni itinéraires officiels, ni état du trafic : il ne reste qu'un service de secours. Le bouton « Plus tard » permet de regarder l'application d'abord.

## Ce qu'elle fait

**Y aller.** De porte à porte, depuis une adresse, un arrêt, un commerce, une école ou un point de la carte. Chaque trajet est dessiné comme un plan de ligne : le bus, le train ou le métro à la couleur de sa ligne, les minutes à pied, la voie, la bonne voiture, la sortie à prendre.

**Être guidé.** Le guidage démarre toujours : avec ou sans position, avec ou sans réseau, et sous terre. Il parle, vibre, montre les prochains arrêts, vous dit quand descendre, et prévient d'un retard ou d'une suppression. L'étape en cours reste visible écran verrouillé.

**Attendre moins.** Tous les passages d'un arrêt, et l'écran de votre gare en plein écran : heure, voie, retard, arrêts desservis.

**Voir le réseau.** L'état de chaque ligne, les travaux à venir, les ascenseurs en panne, les plans et fiches horaires. Une carte faite pour les transports, avec toutes les lignes et les véhicules qui avancent.

**Ne plus y penser.** Idfmium vérifie vos trajets à votre place, chaque matin ou toutes les deux heures, et vous dit quand partir et ce qui a changé.


### Des widgets

Huit familles (trajet, compte à rebours, passages, écran de gare, une ligne, trafic, recherche, lieux) et onze habillages : quatre-vingt-huit widgets. Posez-en autant que vous voulez, chacun avec son trajet, son arrêt, sa ligne ou sa direction. Un bouton les actualise sans ouvrir l'application.


### Pour tout le monde

- **Mode simple** : grand texte, contraste fort, l'essentiel seulement. Le texte va jusqu'à 175 %, en plus du réglage du téléphone.
- **Fauteuil roulant** : trajets accessibles et ascenseurs en panne signalés.
- **Recherche qui comprend** : « mureau », « chatlet » ou « bone nouvelle » trouvent le bon arrêt, même sans réseau.
- **Assistant facultatif** : « je dois être à Nation demain à 9 h, sans bus ». Il comprend la phrase ; les horaires viennent toujours des transports, jamais de l'IA.
- Thème clair, sombre ou noir, couleurs de votre fond d'écran, français et anglais.

## La clé à ajouter

Idfmium n'a pas de serveur. Votre téléphone parle directement aux services de transport, avec votre clé personnelle.

1. Créez un compte gratuit sur [prim.iledefrance-mobilites.fr](https://prim.iledefrance-mobilites.fr).
2. Dans votre compte, ouvrez **Mes jetons d'authentification**, puis générez un jeton.
3. Collez-le dans l'application, à la première ouverture ou dans **Plus, Clés d'accès**. Elle le vérifie aussitôt.

| Clé | Ce qu'elle apporte | |
|---|---|---|
| [Île-de-France Mobilités](https://prim.iledefrance-mobilites.fr) | Horaires en direct, itinéraires, trafic, véhicules | **Nécessaire** |
| [SNCF](https://numerique.sncf.com/startup/api/token-developpeur/) | Trains du reste de la France, quand Transitous ne trouve rien | Facultative |
| [Gemini](https://aistudio.google.com/apikey) | L'assistant et la recherche avec Google Maps | Facultative |

Les clés sont chiffrées par le téléphone et ne vont qu'au service concerné. L'APK publié ici n'en contient aucune : la compilation automatique le vérifie avant chaque publication.

## Installer

Prenez l'APK dans [Releases](https://github.com/joynix28/idfmium/releases/latest) et ouvrez-le sur votre téléphone. Android 9 ou plus récent. Chaque version est ouverte sur des téléphones simulés, d'Android 9 à Android 17, avant d'être publiée.

## Ce qu'il faut savoir

- **Les heures disent d'où elles viennent.** Les ondes vertes marquent un passage annoncé en direct. Un horaire théorique reste gris, et un horaire gardé hors connexion affiche son âge.
- **La place des véhicules est estimée** d'après leurs horaires en direct : les transports ne publient pas leur position GPS.
- **La voiture où monter** est connue pour le métro et une partie du RER, pas pour les bus ni la plupart des trains.
- **Hors d'Île-de-France**, la qualité dépend de ce que publie chaque réseau.
- **Une clé permet 1 000 demandes par jour** à chacun des services d'Île-de-France Mobilités. L'application compte et ralentit d'elle-même quand il en reste peu.

## Vie privée

Pas de compte, pas de publicité, pas de mesure d'audience. Vos lieux, vos trajets et vos réglages restent sur le téléphone. Votre position ne part que vers le service qui calcule un trajet, quand vous en demandez un. Rien ne va chez Google tant que vous n'activez pas l'IA.

## Compiler

Il faut un JDK 21 et le SDK Android.

```sh
./gradlew :app:assembleRelease
```

Pour vous faire une version avec vos clés déjà dedans, gardez-les dans un fichier **hors du dépôt** :

```json
{ "PRIM_KEY": "…", "SNCF_KEY": "…", "GEMINI_KEY": "…" }
```

```sh
./gradlew :app:assembleRelease -Pprive=/chemin/hors/du/depot/cles.json
```

Elle s'installe à côté de la version publique, sous le nom « Idfmium privé ». Ne la partagez pas : n'importe qui peut lire les clés d'un APK.

<details>
<summary>Comment c'est fait</summary>

Kotlin et Jetpack Compose, MapLibre pour la carte, et rien d'autre à l'exécution que les bibliothèques d'Android et de Kotlin.

| Dossier | Contenu |
|---|---|
| `app/src/main/kotlin/…/core` | Modèles, géographie, recherche d'arrêts, guidage. Sans Android, et testé. |
| `…/net`, `…/data` | Les services interrogés, le classement des trajets, les données embarquées |
| `…/ui/kit`, `…/ui/view` | Le dessin : ruban de trajet, véhicules, plaques de lignes, écrans |
| `…/ui/screen`, `…/ui/map` | Ce qui relie les écrans au téléphone, et la carte |
| `…/guide`, `…/notify`, `…/widget` | Guidage en arrière-plan, trajets surveillés, widgets |
| `tools/apercu` | Dessine les écrans en images sur un ordinateur, sans téléphone |
| `tools/donnees`, `tools/carte` | Refont les données embarquées et les fonds de carte |
| `tools/appareil` | Ouvre et visite l'application sur un téléphone simulé |

</details>

## Licence

[MIT](LICENSE) : utilisez, modifiez, partagez, vendez, à condition de citer **joynix28** et de garder le texte de la licence. Les données et les bibliothèques ont leurs propres licences, toutes listées dans [NOTICE.md](NOTICE.md).

Idfmium n'est affiliée ni à Île-de-France Mobilités, ni à la RATP, ni à la SNCF, ni à Citymapper.
