# INVISIBLE APP

Masque des applications Android en les plaçant dans un **espace privé isolé** : un profil administré (*managed profile*) créé et possédé par Invisible, protégé par un code secret.

**APK prêt à installer :** [`release/Invisible-1.0.apk`](release/Invisible-1.0.apk) (Android 9+, ~2,5 Mo).

## Fonctionnement

```
Profil principal                          Espace privé (profil administré)
┌─────────────────────────┐   intent    ┌───────────────────────────────────┐
│ Invisible (coffre, code)│ ──────────► │ Invisible = PROPRIÉTAIRE DU PROFIL│
│  • liste / ajoute       │  + jeton    │  • installExistingPackage (copie) │
│  • ouvre / verrouille   │ ◄────────── │  • setApplicationHidden (verrou)  │
│  • retire l'original    │   résultat  │  • permissions, politiques        │
└─────────────────────────┘             └───────────────────────────────────┘
```

1. **Créer l'espace privé** : Invisible lance l'assistant officiel d'Android (`ACTION_PROVISION_MANAGED_PROFILE`) et devient propriétaire du nouveau profil.
2. **Ajouter une app** : la copie est installée dans l'espace (même APK, données séparées), puis Invisible propose de **désinstaller l'original du profil principal** ; c'est cette étape qui la fait disparaître de *Paramètres → Applications* et du lanceur principal.
3. **Verrouiller** = masquer l'app via le propriétaire du profil. Android la traite alors comme non installée : pas d'icône, pas d'exécution, pas de notification, ses tâches quittent les récents.
4. **Ouvrir** depuis le coffre : l'app est démasquée et lancée, puis **reverrouillée automatiquement à l'extinction de l'écran**.

Le coffre se referme dès qu'on le quitte, bloque les captures d'écran (`FLAG_SECURE`) et n'a pas d'aperçu dans les récents. Le code est haché avec PBKDF2 (120 000 itérations), avec un délai croissant après 5 erreurs.

## Réglages de confidentialité (propriétaire du profil)

| Réglage | API Android |
| --- | --- |
| Bloquer les notifications d'une app (Android 13+) | `setPermissionGrantState(POST_NOTIFICATIONS, DENIED)` |
| Masquer le contenu sur l'écran verrouillé | `KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS` |
| Bloquer captures et enregistrements d'écran | `setScreenCaptureDisabled` |
| Cacher l'identité des appelants / contacts | `setCrossProfileCallerIdDisabled`, `setCrossProfileContactsSearchDisabled` |
| Verrou séparé de l'espace (clé de chiffrement distincte) | `ACTION_SET_NEW_PASSWORD` lancé dans le profil |
| Installer une app directement dans l'espace | Play Store du profil (`enableSystemApp`) |
| Supprimer l'espace et tout son contenu | `wipeData` |

## Ce qui relève de quoi

| Fonction | App classique | Propriétaire de profil (Invisible) | Privilèges système / root |
| --- | :-: | :-: | :-: |
| Coffre à code, `FLAG_SECURE` | ✅ | | |
| Isoler une app (stockage, comptes, données) | | ✅ | |
| Masquer / démasquer une app de l'espace | | ✅ | |
| Bloquer ses notifications, politiques de l'espace | | ✅ | |
| Désinstaller l'original du profil principal | avec confirmation de l'utilisateur | | silencieusement |
| Ajouter des apps à **Private Space** (Android 15) | ❌ aucune API publique | ❌ | ✅ |
| Cacher l'existence du profil lui-même | ❌ | ❌ | ✅ |

## Limites (imposées par Android)

- **Pas d'invisibilité absolue.** Le profil reste visible : onglet « Travail » du lanceur, *Paramètres → Comptes/Utilisateurs*, badge de mallette sur ses notifications.
- Une app **déverrouillée** apparaît dans l'onglet du profil et dans les récents.
- Chaque échange entre le coffre et l'espace passe par le relais d'Android, qui peut afficher un bref message « profil professionnel ».
- **Private Space (Android 15)** : aucune API publique ne permet à une app tierce d'y placer des apps ; l'utilisateur le fait lui-même depuis les Paramètres.
- Un seul profil administré par appareil : incompatible avec un profil pro existant (employeur, Shelter, Island…).
- Les apps système ne peuvent pas être désinstallées du profil principal.
- Certaines apps (bancaires, Play Integrity strict) refusent de tourner dans un profil administré.
- Root, ADB ou un administrateur d'appareil voit tous les profils.

## Compiler

```bash
cd invisible-app
./gradlew testDebugUnitTest assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

Le build *release* est signé avec la clé de debug pour pouvoir s'installer directement ; remplacez-la par votre propre keystore avant toute distribution publique. La CI (`.github/workflows/invisible-app.yml`) teste, compile et publie l'APK sur la release `invisible-latest` à chaque push sur `master`.

### Tests

- `PinHasherTest`, `VaultTest` : hachage du code, délais anti-force brute.
- `PrivateSpaceTest` (Robolectric) : en tant que propriétaire de profil, configuration de l'espace, refus d'un jeton falsifié, verrou/déverrou, ouverture + reverrouillage auto, notifications, politiques.
- `UiRenderTest` : démarre le vrai `MainActivity`, crée un code, ouvre le coffre et vérifie qu'il se reverrouille quand l'app passe en arrière-plan.

Ces tests simulent le framework Android ; la création réelle d'un profil administré n'a été vérifiée sur aucun appareil physique.
