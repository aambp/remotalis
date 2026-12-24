# Remotalis V1 : conception

**Objectif** : toutes les fonctions de mRemoteDroid sur Android, corrigées et avec une interface nettement plus moderne. Usage personnel d'abord, clients ensuite.

**Inclus** : RDP, SSH, SFTP, VNC, tunnels, import/export, sauvegarde ; identité AMN ; corrections de sécurité ; nouvelle interface (maquette à valider).
**Exclu** : comptes, multi-clients, serveur central, iPhone.

**Décisions**
- Partir du code de mRemoteDroid 1.9.0 ; package interne conservé pour reprendre ses correctifs.
- VNC : TLS d'abord. Si le serveur ne propose que du TLS anonyme (absent d'Android), nouvelle connexion avec un autre mode.
- Bureau VNC limité à 7680 x 4320 pixels.
- Sessions masquées par défaut.
- Aucun changement de base de données.

**Vérification** : tests unitaires à chaque push, puis essai sur téléphone Android réel.
