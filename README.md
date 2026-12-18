# Jarvis pour Meta Quest 3S

Assistant vocal personnel en français pour Meta Quest 3S, sans interface VR et sans overlay.
Vous dites **« Jarvis »**, vous posez votre question, et Jarvis répond à voix haute grâce à Claude.
Il pilote aussi Spotify à la voix.

- Mot-clé et transcription **hors ligne** (Vosk, modèle français `vosk-model-small-fr-0.22`).
- Réponses par l'API Claude (modèle `claude-opus-5-5`), lues avec la synthèse vocale Android en français.
- Fonctionne en arrière-plan (service de premier plan de type « microphone », avec une notification permanente).
- **Tout se fait depuis un téléphone** : GitHub compile l'APK dans le cloud et vous l'installez depuis le casque.

---

## Sommaire

1. [Ce dont vous avez besoin](#1-ce-dont-vous-avez-besoin)
2. [Créer le dépôt GitHub depuis le téléphone](#2-créer-le-dépôt-github-depuis-le-téléphone)
3. [Ajouter la clé API dans les secrets GitHub](#3-ajouter-la-clé-api-dans-les-secrets-github)
4. [Lancer la compilation](#4-lancer-la-compilation)
5. [Activer le mode développeur du Quest](#5-activer-le-mode-développeur-du-quest)
6. [Télécharger et installer l'APK depuis le casque](#6-télécharger-et-installer-lapk-depuis-le-casque)
7. [Premier lancement](#7-premier-lancement)
8. [Utilisation](#8-utilisation)
9. [Limites du Quest et solutions](#9-limites-du-quest-et-solutions)
10. [Dépannage](#10-dépannage)
11. [Détails techniques](#11-détails-techniques)

---

## 1. Ce dont vous avez besoin

- Un téléphone avec un navigateur web et l'application **Meta Horizon** (celle qui sert à configurer le casque).
- Un compte **GitHub** gratuit : <https://github.com/signup>.
- Une **clé API Anthropic** : <https://platform.claude.com/settings/keys> (crédit prépayé requis).
  Une question coûte de l'ordre d'un demi-centime (estimation : question courte, réponse de deux phrases).
- Le fichier **`jarvis-quest.zip`** (le projet) et le fichier **`build-apk.yml`** (le workflow), enregistrés sur le téléphone.

> Pas de PC, pas d'Android Studio, pas de câble, pas de terminal.

---

## 2. Créer le dépôt GitHub depuis le téléphone

Utilisez le navigateur du téléphone (pas l'application GitHub, qui ne permet pas d'envoyer des fichiers).
Si la page s'affiche en version mobile simplifiée, activez « Version pour ordinateur » dans le menu du navigateur.

1. Ouvrez <https://github.com/new>.
2. **Repository name** : `jarvis-quest`.
3. Cochez **Private** (important : l'APK contiendra votre clé API).
4. Cochez **Add a README file** (cela crée la branche `main`).
5. Touchez **Create repository**.

### Envoyer le projet

6. Dans le dépôt, touchez **Add file** → **Upload files**.
7. Choisissez `jarvis-quest.zip` sur le téléphone. **N'extrayez pas le zip** : GitHub Actions s'en charge.
8. Touchez **Commit changes**.

### Ajouter le workflow de compilation

GitHub n'exécute un workflow que s'il est rangé dans le dossier `.github/workflows`. On le crée à la main :

9. Ouvrez le fichier `build-apk.yml` sur le téléphone, puis **sélectionnez tout** et **copiez**.
10. Dans le dépôt, touchez **Add file** → **Create new file**.
11. Dans le champ du nom, tapez exactement : `.github/workflows/build-apk.yml`
    (les `/` créent les dossiers automatiquement).
12. Collez le contenu dans la grande zone de texte.
13. Touchez **Commit changes…** puis à nouveau **Commit changes**.

---

## 3. Ajouter la clé API dans les secrets GitHub

La clé n'est **jamais** écrite dans le code : GitHub la donne au moment de la compilation.

1. Dans le dépôt : **Settings** (roue dentée ; sur mobile, elle peut être dans le menu `…`).
2. **Secrets and variables** → **Actions**.
3. **New repository secret**.
4. **Name** : `ANTHROPIC_API_KEY` (exactement).
5. **Secret** : collez votre clé (elle commence par `sk-ant-`).
6. **Add secret**.

> Sécurité intégrée : si le dépôt est **public**, le workflow refuse d'intégrer la clé à l'APK.
> Vous pourrez alors la saisir directement sur le casque au premier lancement.
> Sans secret, c'est pareil : la clé se saisit sur le casque.

---

## 4. Lancer la compilation

1. Onglet **Actions** du dépôt.
2. Si GitHub demande d'activer les workflows, acceptez.
3. À gauche, **Compiler l'APK Jarvis** → bouton **Run workflow** → **Run workflow**.
4. Attendez la coche verte (environ 5 minutes ; actualisez la page).

Le workflow :
- décompresse `jarvis-quest.zip` ;
- télécharge le modèle Vosk français et le place dans `app/src/main/assets/model-fr` ;
- compile l'APK debug avec la clé du secret ;
- publie l'APK **deux fois** :
  - en **artifact** (dans la page du workflow, section *Artifacts*, sous forme de `.zip` fourni par GitHub) ;
  - en **Release** (APK direct, plus pratique pour le casque) :
    `https://github.com/charlesmemmi1-creator/jarvis-assistant-quest/releases/latest/download/Jarvis.apk`

Chaque nouvelle compilation remplace la précédente et s'installe par-dessus l'ancienne version
(même signature, numéro de version croissant).

---

## 5. Activer le mode développeur du Quest

C'est obligatoire pour installer une application hors du Store. Tout se fait depuis le téléphone :

1. Créez une « organisation » développeur gratuite (un nom suffit) :
   <https://developers.meta.com/horizon/manage/organizations/create/>
   Meta peut demander de vérifier le compte (numéro de téléphone ou carte bancaire, sans débit).
2. Ouvrez l'application **Meta Horizon** sur le téléphone, casque allumé à proximité.
3. **Menu** → **Appareils** → votre Quest 3S → **Paramètres du casque** → **Mode développeur** → activez.
4. Redémarrez le casque.

---

## 6. Télécharger et installer l'APK depuis le casque

1. Dans le casque, ouvrez le **navigateur Meta Quest**.
2. Connectez-vous à GitHub (<https://github.com/login>) : le dépôt est privé.
3. Ouvrez l'adresse de l'APK :
   `https://github.com/charlesmemmi1-creator/jarvis-assistant-quest/releases/latest/download/Jarvis.apk`
   (ou : dépôt → **Releases** à droite → **Jarvis.apk**).
4. Le fichier arrive dans **Téléchargements**.
5. Ouvrez l'application **Fichiers** du casque (Bibliothèque → Fichiers) → **Téléchargements** →
   touchez **Jarvis.apk** → **Installer**.
   Si le casque demande d'autoriser les sources inconnues, acceptez.

**Si le casque ne propose pas d'installer l'APK** (cela dépend de la version d'Horizon OS) :
installez depuis le Meta Horizon Store une application de gestion de fichiers capable d'installer
des APK, puis ouvrez `Jarvis.apk` avec elle. Les noms et menus changent selon les versions
d'Horizon OS ; je n'ai pas pu les vérifier sur un casque.

L'application apparaît ensuite dans **Bibliothèque → Sources inconnues** (« Unknown Sources »).

---

## 7. Premier lancement

Ouvrez **Jarvis** depuis *Sources inconnues*. Un écran unique s'affiche :

1. **Autoriser le micro et les notifications** → acceptez les deux demandes.
2. **Clé API Claude** : si elle a été intégrée par GitHub, l'écran l'indique et il n'y a rien à saisir.
   Sinon, collez votre clé `sk-ant-…`.
3. **Optionnel : ouvrir Spotify pendant un jeu** : voir [Limites](#9-limites-du-quest-et-solutions).
4. **Enregistrer et démarrer Jarvis**.

En bas, la ligne **Synthèse vocale** indique si une voix française est disponible (voir [Dépannage](#10-dépannage)).

L'écran se ferme et **n'apparaît plus**. Une notification « Jarvis — À l'écoute » reste affichée.
Pour revenir aux réglages : touchez la notification, ou son bouton **Réglages**.
Rouvrir l'icône Jarvis relance simplement l'écoute, sans réafficher l'écran.

---

## 8. Utilisation

Dites **« Jarvis »**, attendez le petit bip, puis parlez. Jarvis attend la fin de votre phrase (un court silence).
Vous pouvez aussi enchaîner directement : « Jarvis, quelle heure est-il à Tokyo ? ».

| Vous dites | Effet |
|---|---|
| « joue de la musique » | Ouvre Spotify et lance la lecture |
| « pause » | Met en pause |
| « suivant » / « piste suivante » | Piste suivante |
| « précédent » / « piste précédente » | Piste précédente |
| « joue *titre ou artiste* » | Ouvre la recherche `spotify:search:titre` |
| « mets *titre* sur Spotify » | Pareil |
| n'importe quelle autre question | Réponse de Claude, lue à voix haute |

Jarvis garde en mémoire les 4 derniers échanges pendant 5 minutes : vous pouvez dire « donne-moi plus de détails ».

Pour arrêter Jarvis : bouton **Arrêter** de la notification. Pour le relancer : rouvrir l'application.

---

## 9. Limites du Quest et solutions

Ces limites viennent d'Android ou d'Horizon OS, pas de l'application. Voici ce qui se passe et ce que fait Jarvis.

**Micro pendant un jeu.** Android ne donne le micro qu'à une seule application à la fois quand plusieurs
l'utilisent : celle au premier plan est prioritaire. Si le jeu utilise le micro (chat vocal), Jarvis est
rendu muet par le système. Jarvis le détecte, affiche une notification discrète « Micro indisponible »
et réessaie automatiquement toutes les 10 secondes. Si le jeu n'utilise pas le micro, Jarvis continue d'écouter.
Désactivez aussi la commande vocale système de Meta si elle entre en conflit.

**Redémarrage du casque.** Depuis Android 11, une application lancée automatiquement au démarrage n'a pas le droit
d'utiliser le micro, et Android 14 refuse même de la lancer. Jarvis affiche donc, après un redémarrage
(ou une mise à jour), une notification **« Touchez pour réactiver l'écoute »** : un seul geste suffit,
sans repasser par l'écran de configuration. Sur un système plus ancien (Android 10), le redémarrage est automatique.

**Ouvrir Spotify pendant un jeu.** Android bloque l'ouverture d'une application depuis l'arrière-plan.
- Les commandes **pause / suivant / précédent** passent par les touches multimédia système et fonctionnent toujours.
- **« joue de la musique »** envoie aussi la touche « lecture » : si Spotify était le dernier lecteur utilisé,
  la musique reprend même sans ouvrir Spotify.
- Pour **ouvrir** Spotify (et la recherche « joue [titre] »), il faut l'autorisation optionnelle de l'écran
  de configuration (« Autoriser l'ouverture en arrière-plan »). Elle s'appelle « Afficher par-dessus les autres
  applications » dans Android, mais **Jarvis n'affiche jamais rien par-dessus vos jeux** : il l'utilise
  uniquement pour avoir le droit d'ouvrir Spotify.
  Si ce réglage n'existe pas sur votre casque, Jarvis publie une notification « Touchez pour ouvrir Spotify ».
- Ouvrir une application 2D pendant un jeu immersif peut faire sortir du jeu : c'est le comportement du Quest.

**Spotify sur le Quest.** Il faut l'application Android Spotify installée sur le casque.
Si elle est absente, Jarvis ouvre le lecteur web `open.spotify.com` dans le navigateur.

**Synthèse vocale.** Le Quest n'a pas toujours de moteur de synthèse vocale installé.
L'écran de configuration l'indique. Si besoin, installez un moteur Android gratuit (par exemple **RHVoice**
ou **eSpeak NG**, disponibles sur F-Droid) de la même façon que Jarvis, téléchargez sa voix française,
puis relancez Jarvis.

**Économie d'énergie.** Horizon OS peut fermer les applications en arrière-plan quand la mémoire manque.
Jarvis redémarre alors son service si le système le permet ; sinon, la notification « Touchez pour réactiver » apparaît.

---

## 10. Dépannage

| Problème | Solution |
|---|---|
| Le workflow échoue à l'étape « Décompresser » | Vérifiez que `jarvis-quest.zip` est à la racine du dépôt (pas dans un dossier). |
| Le workflow échoue au téléchargement du modèle | Relancez-le (serveur alphacephei.com temporairement indisponible). |
| Avertissement « Secret ANTHROPIC_API_KEY absent » | Refaites l'étape 3, puis relancez le workflow. Ou saisissez la clé sur le casque. |
| « La clé API Claude est invalide » | Recréez une clé sur platform.claude.com et mettez à jour le secret ou l'écran Réglages. |
| « Le crédit de votre compte Anthropic est épuisé » | Ajoutez du crédit sur platform.claude.com. |
| Jarvis ne répond pas à voix haute | Regardez la ligne « Synthèse vocale » dans Réglages ; installez un moteur (section 9). |
| Jarvis n'entend pas « Jarvis » | Parlez distinctement, près du casque. Vérifiez la notification « Micro indisponible » et le bouton micro du casque. |
| « Les signatures ne correspondent pas » à l'installation | Désinstallez l'ancienne version une fois, puis réinstallez (ne devrait arriver qu'une fois). |

---

## 11. Détails techniques

### Architecture

| Fichier | Rôle |
|---|---|
| `MainActivity.kt` | Écran de configuration (permissions, clé API, démarrage), affiché une seule fois |
| `AssistantService.kt` | Service de premier plan : boucle micro, mot-clé, question, Claude, synthèse vocale, Spotify |
| `ClaudeClient.kt` | Appel HTTPS direct à l'API Anthropic, erreurs, délais, nouvel essai |
| `SpotifyController.kt` | Intents Spotify et touches multimédia (`AudioManager.dispatchMediaKeyEvent`) |
| `CommandParser.kt` | Reconnaît les commandes musicales dans le texte transcrit |
| `Speaker.kt` | Synthèse vocale fr-FR et focus audio (le son du jeu est baissé, jamais coupé) |
| `Notifier.kt` | Notification permanente et alertes |
| `ModelInstaller.kt` | Copie du modèle Vosk depuis l'APK vers le stockage interne |
| `BootReceiver.kt` | Relance après redémarrage, selon ce qu'autorise Android |
| `Config.kt` | Constantes et réglages |

### Reconnaissance vocale
- Le micro est lu directement (`AudioRecord`, 16 kHz mono) et envoyé à deux reconnaisseurs Vosk :
  - mot-clé : grammaire limitée à `["jarvis", "[unk]"]` (très léger) ; « jarvis » fait bien partie du
    vocabulaire de `vosk-model-small-fr-0.22` (vérifié dans `graph/Gr.fst`) ;
  - question : vocabulaire français complet, arrêt au silence (détection de fin de phrase de Vosk),
    abandon après 7 s sans parole, maximum 15 s.
- Le micro est libéré pendant que Jarvis réfléchit et parle, pour ne pas s'entendre lui-même.
- Micro coupé par le système : détecté via `AudioRecordingConfiguration.isClientSilenced()`
  (et 15 s de silence numérique absolu) → notification discrète + nouvel essai toutes les 10 s.

### Appel à Claude
- `POST https://api.anthropic.com/v1/messages`, en-têtes `x-api-key`, `anthropic-version: 2023-06-01`,
  `content-type: application/json`.
- Modèle `claude-opus-5-5`, prompt système imposé, effort de réflexion `low` (réponses rapides pour la voix).
- **Repli automatique en cas de refus** : la requête active le repli côté serveur (`fallbacks: "default"`,
  en-tête `anthropic-beta: server-side-fallback-2026-07-01`). Si le modèle refuse une question, l'API la
  relance sur un modèle de repli dans le même appel. Si l'API rejette ce paramètre, l'application réessaie sans.
  Pour le désactiver : retirez `fallbacks` dans `ClaudeClient.kt`.
- Délais : connexion 15 s, réponse 60 s ; un nouvel essai automatique sur erreur réseau, 429 ou 5xx.

### Clé API
- Lue à la compilation depuis la variable d'environnement `ANTHROPIC_API_KEY` (secret GitHub)
  et injectée dans `BuildConfig.ANTHROPIC_API_KEY`. Jamais commitée.
- Une clé saisie sur le casque est prioritaire (stockée dans les préférences privées de l'application).

### Compilation
- Kotlin, Android Gradle Plugin 8.5.2, Gradle 8.9, Java 17, minSdk 29, targetSdk 34, ARM64 uniquement.
- Dépendances : `com.alphacephei:vosk-android:0.3.47` et `net.java.dev.jna:jna:5.13.0@aar`. Rien d'autre.
- `app/debug.keystore` est une clé de signature de **debug** (mot de passe public `android`), commitée
  volontairement pour que chaque APK s'installe par-dessus le précédent.
- Le modèle Vosk n'est pas dans le dépôt : le workflow le télécharge à chaque compilation (mis en cache).
