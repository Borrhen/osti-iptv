# Osti IPTV

Lecteur IPTV pour Android TV (comptes Xtream). Licence GPL-3.0, dérivé en partie d'IPVIO Stream (voir `NOTICE`).

L'application ne contient **aucune chaîne, aucun film, aucune série ni aucun abonnement**. C'est seulement un lecteur :
chacun ajoute son propre compte. N'utilisez que des sources que vous avez le droit d'utiliser.

## Installer sur la télé

1. Installer **Downloader** (AFTVnews) depuis le Play Store de la télé.
2. Autoriser Downloader à installer des applications inconnues (Réglages de la télé).
3. Télécharger `Osti-IPTV-1.0.0.apk` depuis la page [Releases](../../releases/latest).

## Vérifier que l'APK est l'original

- SHA-256 du fichier : `3cb86e519771318ee304c3e0cfcb4868b03fe21ddab7e2e00a93c00dead02b60`
- Empreinte SHA-256 du certificat de signature : `d2c1906c332a59401a26824ddcf24b6b852632dbfbff3bf28591b63a6c07bdfb`

Une version modifiée aura une autre signature et ne pourra pas remplacer celle-ci par mise à jour.

## Vie privée

L'app parle à votre fournisseur IPTV et, pour le classement de l'accueil, télécharge la liste publique Top 10 de Netflix.
La recherche de sous-titres OpenSubtitles n'est utilisée que si vous saisissez votre propre clé.

## Construire

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease   # sans clé de signature, l'APK sort non signé
```
