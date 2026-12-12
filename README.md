# Mr White

A party game for one phone, passed around the table. Everybody gets a secret word, but not
everybody gets the same one. Describe your word without giving it away, then vote out the impostors.

Native Android app (Kotlin, Jetpack Compose). Available in **English, Portuguese and Spanish**,
each with its own list of over 400 word pairs: simple, single words a child knows. No network, no permissions, no ads.

## How it plays

- **Civilians** all get the same word. **Undercover** players get a similar but different word and do not
  know it. **Mr White** gets no word and has to bluff.
- The phone shows **one card at a time**, face down, with the player's name under it. Only that player
  flips it (chime), memorizes the word, hides it and passes the phone on. Flipping a card that was
  already flipped plays a harsh buzz, so peeking is audible to the whole table.
- Players take turns describing their word, then vote. The app only tells you whether the player voted
  out was Mr White. Mr White then gets one guess at the Civilians' word.
- **Roles:** the recommended number of impostors (Undercover + Mr White) follows the table of the
  Intruso game in [joguinhos](https://github.com/zepinto/joguinhos): 3 players 1+0, 4-6 players 1+1,
  7-8 players 2+1, 9 or more 2+2. The counts can be changed on the first screen as long as Civilians
  stay the majority. The player who opens the discussion is never Mr White and changes every game.
- **Winning:** Civilians win when every impostor has been voted out. The impostors win when only 2 players
  are left. Mr White wins straight away by guessing the Civilians' word.

The full rules are also inside the app (the **?** button).

## Sound and music

The sound effects and the music were generated with [ElevenLabs](https://elevenlabs.io) from the prompts in
`tools/audio.json`. `tools/audio.py` regenerates them into `app/src/main/res/raw/` (it needs an ElevenLabs API key in
`$ELEVENLABS_API_KEY` or `~/.config/elevenlabs/api_key`; paid generations are cached in `tools/audio-cache/`, which is
not in git, so only changed prompts are generated again). Effects are trimmed and levelled; music is made into a
seamless loop.

Music follows the game: a playful tune while setting up and dealing, a curious one for the discussion, a tense one
for the vote and its result, and a party tune after the winner's sting. The flip chime and the peek buzz are joined
by sounds for buttons, adding and removing players, the shuffle, a card passed on or hidden, picking who to vote out,
the drum roll before the result, Mr White caught, his guess, each side's win, and a rising note for every role shown
at the end. A card makes the same sounds whatever is on it.

The 🎵 button on the first screen turns the music off. The sound effects stay on: they are part of the game.

## Look

- **The ghost** is a real 3D model on Android 13 and later: a signed distance field ray-marched in an AGSL shader
  (`Ghost.kt`). It bobs, blinks, waves its hem and turns when the phone is tilted. Older phones get a shaded 2D ghost.
- **Cards** flip in perspective on top of the deck still to be dealt, lean with the phone (accelerometer, no
  permission needed) and carry a moving sheen. The result of a vote is a card that trembles through a drum roll and
  then turns over.
- **The discussion** shows a round table seen from above, with every player's token around it.
- Buttons are chunky and sink when pressed; the results rain confetti.
- The font is [Fredoka](https://fonts.google.com/specimen/Fredoka), under the SIL Open Font License
  (`licenses/OFL-Fredoka.txt`).

## Build

Requirements: JDK 17 or newer and the Android SDK (platform 35).

```sh
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # path to your Android SDK
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The app blocks screenshots and the recents thumbnail so that nobody can capture a card.
For emulator test builds where you need screenshots, build with `-PallowScreenshots`:

```sh
./gradlew assembleDebug -PallowScreenshots
```

`./gradlew assembleRelease` makes the APK attached to the GitHub releases. It is signed with the Android debug key,
so each new APK installs over the last one.

## Google Play

Google Play takes an App Bundle signed with the upload key:

```sh
./gradlew bundleRelease -Pplay    # → app/build/outputs/bundle/release/app-release.aab
```

`-Pplay` reads the key from these entries in `~/.gradle/gradle.properties`, which is outside the repo:

```properties
mrwhite.upload.storeFile=/home/you/.android/mrwhite-upload.jks
mrwhite.upload.storePassword=...
mrwhite.upload.keyAlias=upload
mrwhite.upload.keyPassword=...
```

Google re-signs the app for the store (Play App Signing). If the upload key is lost, it can be reset in the Play
Console. The Play version and the sideloaded APK have different signatures, so switching from one to the other means
uninstalling first. Raise `versionCode` in `app/build.gradle.kts` for every upload.

The privacy policy for the store listing is [PRIVACY.md](PRIVACY.md).

## Layout

| Path | What |
|---|---|
| `app/src/main/java/com/zepinto/mrwhite/Game.kt` | Roles, dealing, voting and win rules (plain Kotlin, unit tested) |
| `.../GameViewModel.kt` | Game state machine |
| `.../Screens.kt` | The screens |
| `.../Theme.kt`, `Fx.kt`, `Ghost.kt` | Colours, font, backdrop and tokens; 3D buttons, tilt and confetti; the 3D ghost |
| `.../Strings.kt` | All texts in the three languages, including the rules page |
| `.../Sfx.kt` | Sound effects and music player |
| `app/src/main/assets/word_pairs_{en,pt,es}.txt` | 427–432 word pairs per language, one `word|similar word` per line |
