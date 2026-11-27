# PhotoUnbackup 0.1.1-beta

Prototype Android 11+ (Kotlin / Compose). Interface francaise. Cette version copie et verifie les medias de DCIM/Camera, mais ne supprime aucun original ni aucune copie cloud. Elle ne modifie pas les parametres Google Photos. Aucun acces au compte Google.

## GitHub
Creer un depot vide, puis depuis ce dossier :

```sh
git init -b main
git add .
git commit -m 'Initial beta'
git remote add origin https://github.com/USER/PhotoUnbackup.git
git push -u origin main
```

Dans Actions > Build Android APK > execution > Artifacts, telecharger PhotoUnbackup-beta.zip et extraire app-debug.apk. Autoriser l'installation depuis la source choisie sur le telephone. L'APK debug est signe par une cle ephemere du runner : les mises a jour entre builds ne sont pas garanties. Mettre en place une signature persistante avant de distribuer les releases.

## Test
1. Ouvrir l application, Scanner, autoriser les medias.
2. Choisir ou creer un dossier : dans le selecteur Android, ouvrir Movies, utiliser Nouveau dossier (Local), puis Utiliser ce dossier. Exclure Movies/Local dans Google Photos. Le choix est memorise.
3. Selectionner quelques fichiers de test, Copier et verifier.
4. Verifier le rapport et lire les fichiers de destination.
5. Garder une copie externe avant toute experimentation de suppression distante. Google Photos peut supprimer aussi les doublons locaux.

Le choix est limite aux dossiers du stockage local hors DCIM; l'application ne peut pas verifier les reglages de sauvegarde Google Photos. Ne pas choisir DCIM ni le dossier source. Les collisions de noms sont refusees. Les fichiers d'origine ne sont jamais supprimes. Les dates de modification du systeme de fichiers ne sont pas preservees; les metadonnees incorporees le sont par copie octet pour octet.

## Suite
Tester l'identification exacte du media cloud, l'authentification et la mise a la corbeille via une integration non officielle Google Photos Toolkit. Ne pas ajouter de suppression automatique avant validation sur appareils de test. API officielle Google Photos insuffisante pour cette operation.

## Etat de validation
Projet source non compile dans l'environnement de generation (SDK Android et Gradle absents). Premier build via GitHub Actions. Aucun test physique effectue.
