# TahiEdit

Application Android de montage vidéo (Kotlin, Jetpack Compose, Media3) : timeline multipiste, filtres
et effets GPU, textes animés, musique et voix, outils IA sur l'appareil, modèles et export MP4 jusqu'en 4K.

## Fonctionnalités

| Domaine | Ce qui est réellement fait |
|---|---|
| Accueil | Nouveau projet (sélecteur photos/vidéos), « Modifier une vidéo », projet vide, projets récents (ouvrir, renommer, dupliquer, supprimer), galerie du téléphone (MediaStore, sélection multiple), modèles, thème clair/sombre, « Partager vers TahiEdit » depuis la galerie |
| Montage | Import multiple, timeline avec vignettes, rognage par poignées, diviser à la tête de lecture, fusionner deux parties d'une même vidéo, réordonner (appui long + glisser), supprimer, dupliquer, remplacer, vitesse 0,1×–8× (son inclus), durée des photos, zoom de timeline (pincement), annuler/rétablir, sauvegarde automatique |
| Aperçu | Lecture temps réel via Media3 `CompositionPlayer` avec les mêmes effets que l'export ; textes, autocollants, transitions et animations dessinés en direct et manipulables (glisser, pincer, tourner) |
| Outils | Textes et titres animés (9 polices, couleur, fond, contour, ombre, 8 animations, machine à écrire), sous-titres, emojis et images en autocollants, 16 filtres, luminosité/contraste/saturation/température/teinte, netteté, vignette, grain, flou, pixelisation, négatif, recadrage/zoom, rotation 90°, miroir H/V, ajuster/remplir, animations de clip (Ken Burns, panoramique, pop…), 8 transitions, formats 9:16, 16:9, 1:1, 4:5 |
| Audio | Musique du téléphone, son extrait d'une vidéo, voix off au micro (synchronisée avec la lecture), 12 effets sonores et 4 boucles musicales générés sur l'appareil (libres de droits), volume, fondus, couper/déplacer, pistes multiples, détection du rythme et calage des coupes sur les temps |
| IA (sur l'appareil) | Sous-titres automatiques (Vosk hors ligne, FR/EN/ES/PT/DE, modèle téléchargé une fois), texte → voix (moteur TTS du téléphone), suppression du bruit (filtrage spectral), amélioration auto (analyse exposition/contraste/couleurs), suppression d'arrière-plan des photos (ML Kit) et fond vert pour les vidéos, détection de scènes, montage automatique, effets sur le rythme |
| Modèles | 16 modèles : TikTok, YouTube, Instagram, Facebook, anniversaire, mariage, publicité, professionnel |
| Export | MP4 H.264/AAC, 480p/720p/1080p/4K (4K proposé seulement si l'encodeur du téléphone le permet), 24/30/60 i/s, 3 niveaux de qualité, taille estimée, progression, annulation, enregistrement dans la galerie (`Movies/TahiEdit`), partage direct TikTok/Instagram/YouTube/Facebook/WhatsApp/Snapchat |

Limites connues : la suppression d'arrière-plan par IA s'applique aux photos ; pour les vidéos c'est
l'incrustation fond vert/bleu. Le 60 i/s n'invente pas d'images : une vidéo filmée à 30 i/s reste à
30 images réelles. Les sous-titres nécessitent internet une seule fois (téléchargement du modèle de langue).

## Architecture

```
app/src/main/java/com/tahiedit/app/
├── model/        Project, Clip, TextOverlay, StickerOverlay, AudioClip… (JSON, kotlinx.serialization)
├── data/         ProjectRepository (sauvegarde des projets, vignettes, nettoyage), réglages
├── media/        Lecture des fichiers du téléphone, décodage audio, WAV, sons générés, enregistreur
├── engine/       CompositionFactory (projet → Media3 Composition), PreviewEngine, ExportManager,
│                 TimelineFx (transitions/animations), OverlayRenderer (textes), Filters, StylizeEffect (shader GLSL)
├── ai/           SpeechToText, TextToSpeechGen, NoiseReducer, BeatDetector, SceneDetector,
│                 AutoEnhance, BackgroundRemover, AutoMontage
├── templates/    Modèles vidéo
└── ui/           Compose : accueil, éditeur (aperçu, timeline, panneaux), export, compte
```

Le même `CompositionFactory` sert à l'aperçu et à l'export ; les effets dépendant du temps (transitions,
textes) utilisent les mêmes fonctions (`TimelineFx`, `OverlayRenderer`) des deux côtés, ce qui garantit
que l'export correspond à l'aperçu. Pour ajouter un outil : un champ dans `model/`, son effet dans
`CompositionFactory.clipVideoEffects`, un panneau dans `ui/editor/`.

Optimisations mémoire : aperçu en 480p sur les téléphones à faible mémoire (720p sinon), photos
importées redimensionnées, décodage audio en flux continu (WAV) pour l'IA, cache de vignettes limité.

## Générer l'APK

GitHub Actions (`.github/workflows/main.yml`) construit à chaque push sur `main` ou manuellement
(onglet Actions → « Build TAHIEDIT Android » → Run workflow) :

- `app-debug.apk` et `app-release.apk` (minifié) dans l'artefact **TAHIEDIT-APK-AAB**, plus l'AAB pour le Play Store ;
- un second job lance l'application sur un émulateur Android : tests du moteur (exports réels, aperçu,
  IA audio/scènes, modèles, sauvegarde) et captures d'écran (artefact **TAHIEDIT-device-tests**).

En local : `gradle assembleRelease` (JDK 17, SDK Android 35).

Signature : sans configuration, l'APK release est signé avec la clé de debug (installable directement).
Pour publier, définissez `TAHIEDIT_KEYSTORE`, `TAHIEDIT_STORE_PASSWORD`, `TAHIEDIT_KEY_ALIAS` et
`TAHIEDIT_KEY_PASSWORD`.

Android 8.0 (API 26) minimum.
