# Osti IPTV

Lecteur IPTV pour Android TV (comptes Xtream). Licence GPL-3.0, dérivé en partie d'IPVIO Stream (voir `NOTICE`).

L'application ne contient **aucune chaîne, aucun film, aucune série ni aucun abonnement**. C'est seulement un lecteur :
chacun ajoute son propre compte. N'utilisez que des sources que vous avez le droit d'utiliser.

## Captures

Les titres, affiches et chaînes montrés ici sont **inventés** : ils viennent d'un faux serveur de test.

### Accueil : Top 20 des films, style « Top Netflix »

![Accueil : Top 20 des films, style « Top Netflix »](captures/01-accueil-top-films.jpg)

### Accueil : Top 20 des séries, style « Éventail »

![Accueil : Top 20 des séries, style « Éventail »](captures/04-accueil-top-series.jpg)

### Films par catégorie

![Films par catégorie](captures/02-films.jpg)

### Fiche d'une série

![Fiche d'une série](captures/03-fiche-serie.jpg)

### TV en direct

![TV en direct](captures/06-direct.jpg)

### Réglages

![Réglages](captures/05-reglages.jpg)

## Installer sur la télé

1. Installer **Downloader** (AFTVnews) depuis le Play Store de la télé.
2. Autoriser Downloader à installer des applications inconnues (Réglages de la télé).
3. Télécharger `osti.apk` depuis la page [Releases](../../releases/latest), ou saisir le code Downloader **1439169**.

## Vérifier que l'APK est l'original

- SHA-256 du fichier : `5a2df4173bc96015dbf004251c56f869c2c2024a1713f40146d738f52b35c1ed`
- Empreinte SHA-256 du certificat de signature : `d2c1906c332a59401a26824ddcf24b6b852632dbfbff3bf28591b63a6c07bdfb`

Une version modifiée aura une autre signature et ne pourra pas remplacer celle-ci par mise à jour.

## Vie privée

L'app parle à votre fournisseur IPTV. Le classement de l'accueil est calculé sur la télé, à partir de votre propre liste.
La recherche de sous-titres OpenSubtitles n'est utilisée que si vous saisissez votre propre clé.

## Construire

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease   # sans clé de signature, l'APK sort non signé
```
