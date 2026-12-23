# Nouveautés

Modifier ce fichier sur `main` ou `gin-rami` lance la publication (voir `.github/workflows/publish.yml`).

## Corrections

- Déplacer ou rejeter une carte ne renvoie plus les autres sur le talon : elles glissent pour combler le trou
- Contour électrique fiable, y compris juste après la distribution
- La carte rejetée va droit sur la défausse
- Frappe annoncée en grand, et score inchangé jusqu'à l'arrivée des points
- À la frappe, la main glisse en bas en gardant l'ordre choisi
- Page d'accueil du serveur, avec le téléchargement de l'app

## Animations et prise en main

- Cartes distribuées une par une à l'arrivée sur la table ; le chrono attend la fin
- Fin de manche jouée sur la table : cartes posées dans leurs cases, points comptés un à un, puis envoyés vers le score
- Partie en 50, 100, 150 ou 200 points, avec une barre de progression par joueur
- Tirer la carte de la défausse ou du talon jusqu'à sa main, à la place voulue
- Déplacement des cartes plus tolérant quand on vise à côté
- Contour électrique autour des combinaisons, seulement quand les cartes sont rangées ensemble
- « Frapper » apparaît dès que c'est possible et rejette la plus grosse carte morte

## Première version

- Gin rami à deux : en local, en ligne ou contre le bot
- Personnage : prénom et avatar, modifiables
- Table en 3D devant un paysage, partie à l'horizontale
- Chrono réglable : 30 s, 60 s ou sans limite
- Mise à jour obligatoire au lancement, servie par le serveur
