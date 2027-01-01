# Jeux à 2

App Android de jeux à deux, un téléphone chacun : gin rami, Ramicube, awalé, Othello, backgammon, Jaipur, Skip-Bo, Phase 10 et cribbage.

- **Avec quelqu'un** : on touche un joueur à l'accueil, puis un jeu. L'invitation passe par le serveur, avec une alerte si l'app de l'autre est fermée. Sur le même réseau local, la partie passe ensuite en direct d'un téléphone à l'autre ; sinon, ou si ce réseau lâche, elle passe par le serveur.
- **Sans serveur** : les téléphones du même Wi-Fi qui ont l'app ouverte se voient tout seuls. L'appel audio n'est alors pas disponible.
- **Contre Robi, le bot** : pour s'entraîner seul.

Le téléphone de celui qui invite tient la partie, et le serveur la garde après chaque coup : une seule par jeu et par couple de joueurs, dans `parties.json` sur le volume. Chacun des deux peut la reprendre. Les téléphones en ont une copie pour jouer sans serveur ; la version la plus avancée l'emporte à son retour. Les parties contre le bot restent sur le téléphone.

## 1. Installer le serveur

1. **Image** : après la première publication, la rendre publique (GitHub > *Packages* > `jeux-a2-server` > *Package settings* > *Change visibility*).
2. **Portainer** : *Stacks* > *Add stack* > *Web editor*, coller `docker-compose.yml`, puis renseigner les variables de `.env.example`.
3. **Nginx Proxy Manager** : `game.maisondrusch.duckdns.org` vers `http://IP:47310`, avec **Websockets Support** et un certificat SSL. Rien à rediriger de plus sur la box.
4. Vérifier : `https://game.maisondrusch.duckdns.org/health` répond `{"ok":true,…}`.

## 2. Alertes quand l'app est fermée (facultatif)

1. Console Firebase, projet d'App-visio : *Ajouter une application* Android, package **`com.kyzer.jeuxa2`**, puis télécharger `google-services.json`.
2. L'encoder en base64 et le mettre dans le secret GitHub `GOOGLE_SERVICES_JSON` (*Settings* > *Secrets and variables* > *Actions*).
   PowerShell : `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\google-services.json")) | Set-Clipboard`
3. Dans la stack, mettre dans `FIREBASE_CREDENTIALS_BASE64` la même clé de service que pour App-visio.
4. Publier à nouveau.

## 3. Appel audio pendant une partie à deux (facultatif)

Le jeu utilise le serveur LiveKit de one2one : rien à installer, aucun port à ouvrir. Dans la stack, renseigner
`LIVEKIT_URL` (l'adresse https de one2one), `LK_API_KEY` et `LK_API_SECRET` (les mêmes valeurs que dans sa stack).
`/health` répond alors `"voice":true`, et le micro placé près de l'adversaire n'est plus gris. Le son passe par `audio/LiveKitVoice.kt`.

## 4. Publier une version

Un push ne compile rien. Lancer le workflow **Publier**, puis *Update the stack* dans Portainer : le serveur et l'app sont à jour ensemble.
Au lancement suivant, l'app se bloque jusqu'à l'installation. Si le serveur est injoignable, elle laisse jouer.

Les APK sont signés avec `debug.keystore`, une clé fixe et publique : c'est ce qui permet d'installer par-dessus.
Elle ne prouve donc pas l'origine d'un APK : n'installer que ceux du serveur ou de ce dépôt.

## 5. Ajouter un jeu

| Dossier | Rôle |
| --- | --- |
| `core/` | contrat `TwoPlayerGame`, catalogue, chrono, sauvegarde |
| `net/` | réseau local, serveur, reprise après coupure |
| `audio/` | appel audio pendant une partie à deux |
| `maj/` | mise à jour obligatoire |
| `ginrami/` | règles (barème dans `GinRules.kt`) et bot |
| `ramicube/` | règles, arbitre, disposition de la table et bot |
| `awale/`, `othello/`, `backgammon/`, `jaipur/`, `skipbo/`, `phase10/`, `cribbage/` | règles, bot et description de la table de chaque jeu |
| `scene/` | vocabulaire commun pour décrire une table : objets, zones touchables, textes, perspective |
| `ui/` | écrans ; `SceneTable.kt` dessine toutes les tables décrites avec `scene/`, `CardHand.kt` la main du joueur, commune à tous les jeux de cartes, gin rami compris |
| `server/` | serveur Node : présence, invitations, relais, APK |
| `outils/` | génération des avatars, des sons et du décor 3D |

Les étapes sont décrites dans `core/Catalogue.kt`. Le serveur n'a rien à savoir du nouveau jeu.

Les plateaux et les pions viennent de `outils/decor/plateaux.py` (Blender), rangés dans l'app par `plateaux_webp.py` ; la table du gin rami vient de `table.py`.
Chaque jeu a son décor fixe (`fonds.py`), choisi dans `ui/GameBoard.kt`, qui fait aussi arriver le plateau de trois façons tirées au hasard (`scene/Arrival.kt`).
Le décor de l'accueil (`accueil.py`) existe en deux cadrages, un par sens du téléphone.

Othello, Jaipur, Skip-Bo et Phase 10 sont des marques de leurs éditeurs, sans lien avec ce projet. Les dessins sont originaux.
Pour changer le nom affiché d'un jeu : `name` dans sa fiche `GameDef`.

Polices Outfit et Oswald sous licence OFL (`licences/`).
