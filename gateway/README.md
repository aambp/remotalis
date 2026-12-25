
## Tests

- `node test/fake-ard-server.mjs 5902 testuser testpass` : faux Mac avec authentification Apple (type 30). Test uniquement.
- `REMOTALIS_TOKEN=... node test/e2e-browser.cjs` : connexion réelle dans Chromium (Playwright) vers une cible VNC et une cible ARD, aux tailles Mac et iPhone.

## Certificat du HTTPS (Caddy interne)

Sans nom de domaine public, Caddy signe avec sa propre autorité. Safari refusera la page tant que le certificat racine n'est pas approuvé :

1. Récupérer `root.crt` dans le conteneur `caddy` : `/data/caddy/pki/authorities/local/root.crt` (par `docker cp` ou l'explorateur de fichiers du NAS).
2. Mac : ouvrir le fichier, l'ajouter au trousseau « Système », puis le passer en « Toujours approuver ».
3. iPhone : envoyer le fichier (AirDrop, mail), l'installer dans Réglages > Profil téléchargé, puis Réglages > Général > Informations > Réglages des certificats, et activer la confiance.
