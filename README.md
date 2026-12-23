# Jeux à 2

App Android de jeux à deux, un téléphone chacun, sur le même Wi-Fi ou en partage de connexion.
Sans compte, sans pub, sans serveur.

**Jeux disponibles :** gin rami.

## Jouer

1. Installer `JeuxA2.apk` depuis la [dernière version](../../releases/latest) sur les deux téléphones (Android 8 ou plus).
2. Premier téléphone : **Gin rami**, puis **Créer une partie**.
3. Second téléphone : **Gin rami**, puis **Rejoindre une partie**.

Pour s'entraîner seul : **Gin rami**, puis **Jouer contre le bot**.

Celui qui crée la partie la garde sur son téléphone : il peut la reprendre plus tard.

## Clé de signature (une seule fois)

Android n'accepte une mise à jour que si elle est signée avec la même clé que l'app installée.
**Sauvegarde le fichier `.p12` et son mot de passe** : sans eux, il faudrait désinstaller l'app pour la mettre à jour.
Ne les mets jamais dans le dépôt.

Dans PowerShell, avec un JDK installé (le mot de passe est demandé) :

```powershell
keytool -genkeypair -storetype PKCS12 -keystore jeuxa2.p12 -alias jeuxa2 -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Jeux a 2"
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\jeuxa2.p12")) | Set-Clipboard
```

Puis, dans GitHub, *Settings > Secrets and variables > Actions*, créer deux secrets :

| Nom | Valeur |
| --- | --- |
| `KEYSTORE_BASE64` | le contenu du presse-papiers |
| `KEYSTORE_PASSWORD` | le mot de passe choisi |

## Versions et mises à jour

- Un push sur une branche lance les tests et produit un APK de test, qui s'installe à côté de la vraie app.
- Un push sur `main` publie une version signée. Au lancement suivant, l'app se bloque jusqu'à son installation.
- Sans internet, la vérification est impossible : l'app laisse jouer. Deux téléphones en versions différentes ne peuvent pas jouer ensemble.

## Ajouter un jeu

| Dossier | Rôle |
| --- | --- |
| `core/` | contrat `TwoPlayerGame`, catalogue, sauvegarde |
| `net/` | découverte, connexion, reprise après coupure |
| `maj/` | mise à jour obligatoire |
| `ginrami/` | règles du gin rami (barème dans `GinRules.kt`) et bot |
| `ui/` | écrans |

Les étapes sont décrites dans `core/Catalogue.kt`.
