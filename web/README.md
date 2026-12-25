# Remotalis web (prototype PWA)

Version web de Remotalis pour Mac et iPhone, installable depuis Safari. Le code est dans `web/`, à part de l'appli Android.

## État

- Interface : liste de machines, édition, réglages, coquille hors ligne (service worker).
- Non branché : la connexion réelle. Un navigateur ne parle pas directement RDP, VNC ou SSH. Il faut une passerelle (WebSocket) sur le réseau local ou derrière un VPN.
- Testé : rien encore sur un vrai appareil. Ce prototype n'a été ni lancé dans un navigateur ni installé sur Mac ou iPhone.

## Points à vérifier avant de choisir la passerelle

- Guacamole : son suivi de bugs (GUACAMOLE-1133, rouvert) signale un échec de l'authentification macOS (type de sécurité 30) depuis la 1.2.0. Le compte Mac sur le partage d'écran pourrait donc ne pas marcher. Il faut tester sur le NAS avant de l'adopter.
- L'appli Android sait déjà se connecter à ce Mac avec un compte. Une passerelle maison qui réutilise cette logique est une option à comparer.
- Safari exige du HTTPS pour le service worker hors localhost. Une passerelle en `ws://` depuis une page en `https://` est bloquée (contenu mixte). Il faut donc du `wss://` ou une page servie en HTTP sur le réseau local.

## Ouvrir en local

Servir le dossier `web/` avec n'importe quel serveur statique, puis ouvrir la page. Pour l'iPhone, ajouter l'écran d'accueil depuis Safari (Partager, Sur l'écran d'accueil). Il manque encore une icône PNG 180 × 180 pour l'iPhone.
