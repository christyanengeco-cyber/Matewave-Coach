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
</p>

<p align="center">
  <img src="assets/promo/1000-downloads-lichess.jpg" width="420" alt="Matewave: 1,000 downloads and full Lichess integration">
</p>

<p align="center">
  <b>Multiplayer and Lichess are now available in Matewave!</b><br>
  <sub>We're actively looking for sponsors to help Matewave grow into a real alternative to Lichess.<br>
  Interested? Write to <a href="mailto:cuken107@proton.me">cuken107@proton.me</a>.</sub>
</p>

<p align="center">
  <img src="assets/screenshots/1-play-learn-solve-left.png" width="160" alt="Play, learn, solve"><img src="assets/screenshots/2-play-learn-solve-right.png" width="160" alt="Home screen">
  <img src="assets/screenshots/3-play-ai-or-a-friend.png" width="160" alt="Play AI or a friend">
  <img src="assets/screenshots/4-puzzles.png" width="160" alt="Puzzles for your rating">
</p>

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

[GPL-3.0-or-later](LICENSE). Stockfish 15.1 in `app/src/main/cpp/stockfish` is GPL-3.0 by the Stockfish developers; Matewave changes only its default for the "Use NNUE" option.

### Piece sets

The piece sets come from [Lichess](https://github.com/lichess-org/lila/tree/master/public/piece) and were converted to WebP:

| Set | Author | License |
|---|---|---|
| cburnett | Colin M.L. Burnett | GPLv2+ |
| Merida | Armando Hernandez Marroquin | GPLv2+ |
| Chessnut | Alexis Luengas | Apache 2.0 |
| MPChess | Maxime Chupin | GPLv3+ |
| Pixel | therealqtpi | AGPLv3+ |
| Fantasy, Spatial, Celtic | Maurizio Monge | MIT |
| RhosGFX | RhosGFX | CC0 1.0 |
| Papercut | Nikolay Anzarov | CC BY 4.0 |
| Firi | James Faure | CC BY 4.0 |
| Kiwen-suwi | neverRare | CC BY 4.0 |
| Totoy | Kosal Sen | CC BY 4.0 |
| Pirouetti | pirouetti | AGPLv3+ |
| Letter | usolando | AGPLv3+ |
| Shapes | flugsio | CC BY-SA 4.0 |
