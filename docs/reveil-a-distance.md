# Réveiller le PC à distance (Wake-on-LAN)

Ce guide sert pour un PC portable sous Windows 11 Famille. Il n'a pas encore été testé sur le vrai PC : à valider pas à pas.

## Ce que fait déjà l'appli

- Dans la fiche d'une connexion, le champ « Adresse MAC » active l'action « Réveiller » du menu de la machine.
- L'appli envoie un « paquet magique » vers les adresses de diffusion de chaque réseau local, vers 255.255.255.255, et vers le nom ou l'adresse de la machine, sur les ports 9 et 7.
- Après 30 secondes, elle vérifie à nouveau si la machine répond.

## Les limites actuelles

- **Hors de la maison** (par exemple via le VPN de la Freebox) : le paquet part vers le réseau du téléphone, pas vers celui du PC. Il faut une diffusion dirigée vers le réseau du PC, par exemple `192.168.1.255`. L'appli ne permet pas encore de la régler : ce serait un champ « Adresse de diffusion » par connexion, avec une mise à jour de la base de données.
- **Wi-Fi** : la plupart des cartes Wi-Fi ne se réveillent pas quand le PC est éteint. Le réveil est fiable en filaire.

## Réglages à faire sur le PC

1. **Brancher le PC en Ethernet** (adaptateur USB-C ou RJ45, ou station d'accueil). Garder ce câble pour le réveil.
2. **Noter l'adresse MAC de la carte filaire.** Dans un terminal : `ipconfig /all`, puis la ligne « Adresse physique » de la carte Ethernet. C'est cette adresse qu'il faut saisir dans l'appli, et non celle du Wi-Fi.
3. **Gestionnaire de périphériques** > « Cartes réseau » > carte Ethernet > Propriétés :
   - Onglet « Gestion de l'énergie » : cocher « Autoriser ce périphérique à réactiver l'ordinateur » et « Autoriser uniquement les paquets magiques ».
   - Onglet « Avancé » : « Wake on Magic Packet » sur « Activé » (le nom dépend du pilote).
4. **Désactiver le démarrage rapide** : Panneau de configuration > Options d'alimentation > « Choisir l'action des boutons d'alimentation » > décocher « Activer le démarrage rapide ». Sans cela, un PC « éteint » ne se réveille pas toujours.
5. **BIOS / UEFI** (touche à l'allumage, souvent F2, F10 ou Suppr) : activer « Wake on LAN », « Power On by LAN » ou « PCIe wake ». Si l'option « Wake on LAN from S5 » existe, la mettre sur Enabled. Désactiver « Deep Sleep » si le BIOS le propose, car il coupe la carte réseau à l'arrêt.

## Vérifier

- Éteindre le PC, attendre une minute, puis appuyer sur « Réveiller » dans l'appli depuis le Wi-Fi de la maison.
- Si cela ne marche pas, tester depuis la veille, puis hors du réseau local.
- Dans un terminal administrateur, `powercfg /devicequery wake_armed` liste les périphériques capables de réveiller le PC.
