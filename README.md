<p align="center">
  <img src="assets/icon-rounded.png" width="104" alt="Matewave icon">
</p>

<h1 align="center">Matewave: Offline Chess &amp; AI</h1>

<p align="center">
  <b>Play the AI, solve puzzles, learn openings and challenge friends nearby</b><br>
  <sub>A friendly, open-source chess app for Android — no account, no ads.</sub>
</p>

<p align="center">
  <a href="https://github.com/kalarina-bit/Matewave/releases/latest"><img src="assets/badges/release.svg" alt="Latest release"></a>
  <a href="https://f-droid.org/packages/cc.skysparkle.matewave/"><img src="assets/badges/fdroid.svg" alt="F-Droid version"></a>
  <a href="LICENSE"><img src="assets/badges/license.svg" alt="License: GPL-3.0-or-later"></a>
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=cc.skysparkle.matewave"><img src="assets/badge_google_play.png" height="52" alt="Get it on Google Play"></a>
  <a href="https://f-droid.org/packages/cc.skysparkle.matewave/"><img src="assets/badge_fdroid.png" height="52" alt="Get it on F-Droid"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/kalarina-bit/Matewave"><img src="assets/badge_obtainium.png" height="52" alt="Get it on Obtainium"></a>
  <a href="https://github.com/kalarina-bit/Matewave/releases/latest"><img src="assets/badge_github.png" height="52" alt="Get it on GitHub"></a>
  <a href="https://alata.skysparkle.cc/g/matewave"><img src="assets/badge_alata.png" height="52" alt="Get it on Alata"></a>
</p>

<p align="center">
  <img src="assets/screenshots/1-play-learn-solve-left.png" width="160" alt="Play, learn, solve"><img src="assets/screenshots/2-play-learn-solve-right.png" width="160" alt="Home screen">
  <img src="assets/screenshots/3-play-ai-or-a-friend.png" width="160" alt="Play AI or a friend">
  <img src="assets/screenshots/4-puzzles.png" width="160" alt="Puzzles for your rating">
</p>

## Personal fork: Matewave Coach

**Download:** [latest release](https://github.com/christyanengeco-cyber/Matewave-Coach/releases/latest)

This repository is a personal fork of [kalarina-bit/Matewave](https://github.com/kalarina-bit/Matewave) (GPL-3.0-or-later,
same license and credits) that adds a chess coach, a training arena, a human-like bot, a Brazilian Portuguese
(pt-BR) translation and an in-app guide of every feature (Settings > Features guide). All the original features
(bot, two players, nearby play, Lichess, puzzles, openings, e-boards, backup) are kept.
Signing keys are local only (`matewave-fork.jks` / `keystore.properties`, both ignored by git).

### The Coach

- **Analyze a game**: from the Coach card on the home screen, paste a PGN (chess.com, Lichess, any app) or open a
  PGN file. Stockfish checks every move on the phone and you get the accuracy of both sides, a short summary and a
  plain-words comment for each move, with its mark (`?!`, `?`, `??`, `!`, `!!`) and the better move when there was one.
- **Ask about a move**: select a move and type a question ("why is this a mistake?"). The answer is built only from
  facts the engine already calculated (marks, winning-chance loss, best move, hanging pieces, engine reply), never
  from the model calculating moves.
- **Coach panel in the review**: the same comment and chat appear right under the board while you step through a
  finished game with the previous/next arrows, so you do not have to leave the board to read or ask.
- **Training arena**: "Train my mistakes" turns the errors of the analyzed game into exercises (find the best move)
  with spaced repetition: solved ones come back later, missed ones come back sooner.
- **Vs Coach game**: a normal game against the computer with a short tip after each of your moves; the marks of the
  moves can be switched on/off during any game from the top bar.
- **Offline by default**: comments come from a small on-device phrase model (`assets/coach_model.json`, plus
  `coach_model_pt.json` for Portuguese). The AI is optional and only rewrites/extends them.

### Configuring the AI (optional)

1. Open the Coach and tap the gear at the top right, or go to Settings > Coach.
2. Turn on **Use AI for comments and chat**. Nothing is sent to the endpoint before this is on.
3. **Base URL**: any OpenAI-compatible endpoint (default `https://tokenharbor.ai/v1`).
4. **Model**: default `deepseek-v4.1-flash:free` (TokenHarbor's free tier). The paid `deepseek-v4.1-flash` needs an
   active plan or wallet balance on the account.
5. Paste your **API key**, tap **Save key**, then **Save**. **Test connection** checks the endpoint, model and key.

The key is encrypted with AES/GCM using a key from the Android KeyStore: it stays on the device, is never written to
the repository, logs or backups. Without a key everything still works offline: comments, marks, summary, review
panel and the arena.

The computer opponent can also be the human-like [Maia-2](https://github.com/CSSLab/maia2) neural net (MIT,
CSSLab / University of Toronto, NeurIPS 2024) next to the classic engine levels, on one rating scale from 200 to
2000: Maia plays from 1100 up, and below that the classic engine is weakened to the chosen rating. A response
delay of 0-30 s makes the computer think like a person. The
model (`app/src/main/assets/maia2-rapid-fp16.onnx`, 42.5 MB, fp16 export of the official rapid weights via
[maia2-onnx](https://huggingface.co/gyeongsu11/maia2-rapid-onnx)) runs on-device with ONNX Runtime; the move
vocabulary is `app/src/main/assets/maia2-moves.txt`. Maia only proposes moves: the rules, clocks and review
stay with the app's own engine and Stockfish.

## Features

- **AI opponent** with adjustable difficulty, and premoves.
- **Two players on one phone**, face to face, with the game saved to continue later.
- **About 5,000 Lichess puzzles** picked for your rating, plus three paths of 100 levels each; solved puzzles count on Lichess.
- **Opening trainer** — learn lines and their variations step by step.
- **Play nearby** over Bluetooth or Wi-Fi/LAN, with up to 20 spectators.
- **Lichess** (optional): sign in to play friends or players worldwide, see who is online, bring your Lichess games into My games and count puzzles for your Lichess rating.
- **My games**: every finished game in one list, from this phone and from Lichess, each one open to review, share as PGN or upload to Lichess.
- **Electronic boards** over Bluetooth: Chessnut, Millennium (ChessLink) and DGT Pegasus. Play on the real board; its lights show the other side's move.
- **Stockfish analysis** marks every move (brilliant, best, mistake, blunder…) while you play.
- **Game review** after every game: accuracy for both sides, an advantage graph and the better move where one was missed.
- **Backups** of your profile, progress and settings to a file on the device.
- **Share the app** with a friend via QR code.
- **Optional jazz radio**, dark colour styles, 16 piece sets from Lichess and no ads.
- **Seven languages** — English, Russian, German, Japanese, Lithuanian, Chinese and Spanish.

## Verify the APK

Every official APK is signed with the same key:

```sh
apksigner verify --print-certs Matewave-v<version>.apk
```

```
1C:3E:54:54:9D:09:9A:9D:3D:5B:BE:ED:C5:63:F5:7F:60:12:56:3C:88:85:99:B1:88:B4:FB:17:E3:46:46:A9
```

`apksigner` prints it in lowercase without colons. On Android, use [AppVerifier](https://github.com/soupslurpr/AppVerifier) with app ID `cc.skysparkle.matewave`.

## Build

JDK 17+ and Android Studio with AGP 9.2 support. Stockfish is built from source in `app/src/main/cpp`, so the Android NDK and CMake 3.22.1 are needed too (Android Studio installs them on first build):

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Nearby play needs two real devices — emulators have no Bluetooth and often block mDNS.

## Contributing

Ideas, bug reports, translation fixes and pull requests are welcome in the [issue tracker](https://github.com/kalarina-bit/Matewave/issues) or at [cuken107@proton.me](mailto:cuken107@proton.me). Please read [CONTRIBUTING.md](CONTRIBUTING.md) before sending code.

## Support

Matewave is free and ad-free. If you'd like to, you can [support the project](https://buy.stripe.com/00wcN48ak8ZHgdIghof7i00).

## License

[GPL-3.0-or-later](LICENSE). 
