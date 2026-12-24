# Remotalis

Accès à distance depuis Android : bureau Windows (RDP), terminal et fichiers (SSH, SFTP), partage d'écran (VNC). Par AMN CONSEIL.

Remotalis est une version modifiée de [mRemoteDroid 1.9.0](https://github.com/stepanovmaxim/mRemoteDroid) de Maxim Stepanov (Apache 2.0). Projet indépendant, sans lien avec son auteur ni avec mRemoteNG.

## Différences avec l'original

- VNC : TLS choisi en premier quand le serveur le propose, taille d'écran et données décompressées plafonnées, tests du client
- Sessions masquées dans les captures d'écran et les applis récentes (réglable)
- Export `confCons.xml` : mot de passe demandé, l'export sans protection doit être coché
- Demande d'avis Google Play retirée
- Nom, logo et couleurs

## Compiler

JDK 17, Android SDK 36, NDK `27.2.12479018`, CMake `3.22.1` :

```bash
./gradlew testDebugUnitTest assembleDebug
```

À chaque push sur `main`, GitHub Actions lance les tests et produit l'APK. Il est signé si les secrets `KEYSTORE_B64` (alias `remotalis`) et `KEYSTORE_PASS` existent, sinon c'est un APK d'essai.

Le package interne reste `com.mremotedroid.app` pour pouvoir reprendre les correctifs de l'original. L'identifiant de l'appli est `fr.amnconseil.remotalis`.

## Licences

[Apache 2.0](LICENSE), sauf les parties tierces, dont `freeRDPCore/` en MPL 2.0, modifications comprises. Détail : [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
