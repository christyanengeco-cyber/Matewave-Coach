# Arquitetura do Matewave (fork pessoal com Coach)

Base: [kalarina-bit/Matewave](https://github.com/kalarina-bit/Matewave) @ `45d814e`, versão 2.0.0 (`versionCode` 15), licença GPL-3.0-or-later.
Este fork mantém o `applicationId` `cc.skysparkle.matewave` para preservar o login do Lichess, e adiciona uma camada de
coach (comentário em linguagem natural, importação de PGN e arena de treino).

```
app/src/main/java/cc/skysparkle/matewave/
  engine/     regras puras de xadrez (Board, Move, Notation, ChessEngine, Material)
  ai/         oponente de computador (ChessAI, AiDifficulty)
  analysis/   Stockfish nativo + classificação de lances + review da partida
  viewmodel/  estado das telas (Game, Review, Lichess, Lessons, OpeningStudy, Spectator)
  ui/         tema, componentes e telas em Jetpack Compose
  data/       persistência (perfil, histórico, jogos salvos, backup)
  lichess/    OAuth, API, jogos ao vivo, puzzles, cloud eval
  network/    transporte Bluetooth LE e Wi-Fi/LAN
  spectate/   espectadores de partidas
  presence/   presença de amigos e serviço em segundo plano
  eboard/     tabuleiros eletrônicos (Chessnut, Millennium, DGT Pegasus)
  openings/   livro de aberturas, cursos e repetição espaçada
  puzzles/    puzzles do Lichess e trilhas por nível
  lessons/    lições e progresso
  settings/   aparência, peças, sons, links
  clock/      relógio de partida
  security/   chaves do dispositivo, autenticação das sessões LAN/BT
  share/      compartilhar o APK por QR code
  stats/      estatísticas do jogador
```

## Stack e build

- Kotlin 2.4.20, Jetpack Compose (BOM 2026.09.00), Material 3, Navigation Compose, coroutines; sem DI, sem Room.
- AGP 9.2.0, Gradle wrapper; `compileSdk 37`, `minSdk 26`, `targetSdk 36`; Java 17.
- Stockfish 15.1 compilado do fonte em `app/src/main/cpp` (CMake 3.22.1, NDK). Avaliação clássica, NNUE desligada, `MultiPV 2`, `Hash 32`.
- Persistência com `SharedPreferences` + JSON (`org.json`), arquivos em `filesDir` (`game_history.json` etc.).
- Testes unitários JUnit 4 em `app/src/test`.

## Navegação

Um único `NavHost` em `MainActivity.kt` (`AppNavHost`). Rotas: `onboarding`, `guide`, `menu`, `lichessLogin`, `lichess`,
`lichessGame/{id}`, `eboard`, `history`, `watch`, `broadcast`, `settings`, `shareApk`, `licenses`, `permissions`,
`appearance`, `account`, `friends`, `spectate`, `vsAiSetup`, `game`, `review`, `learn`, `lesson/{id}`, `openingStudy`,
`openingTrainer`, `puzzles`, `puzzleSolve`, `connectionNearby`.

`NavRequests` permite navegar de fora do Compose (ex.: retorno do OAuth do Lichess). Telas principais usam
`AppBottomBar` (HOME, FRIENDS, SETTINGS, ACCOUNT).

## Modos de jogo

`GameViewModel.GameMode`: `VS_AI`, `PUZZLE`, `VS_PLAYER_NETWORK`, `LOCAL`. Jogos online do Lichess usam
`LichessGameViewModel` + `LichessGameScreen`. O `GameScreen` cobre IA, dois jogadores no mesmo aparelho, rede e puzzles.

## Pipeline de análise (o que já existe)

```
GameViewModel / LichessGameViewModel / HistoryScreen
        │  ReviewSource(startBoard, sans, resultado, nomes, knownScores)
        ▼
ReviewViewModel.open(source)
        ▼
ReviewAnalyzer  ── Stockfish.evaluate(fen, depth=18, 1500 ms)  ── LichessCloud (opcional)
        │            (MultiPV 2: melhor lance + segundo melhor)
        ▼
MoveClassifier  ── win% pela curva do Lichess ── BRILLIANT/GREAT/BEST/EXCELLENT/GOOD/BOOK/
        │                                        INACCURACY/MISTAKE/MISS/BLUNDER
        ▼
GameReview (boards, moves, marks, whiteWin, bestMoves, acurácia por lado)
        ▼
ReviewScreen (tabuleiro, veredito, gráfico, lista de lances, tabela de marcas)
```

`ReviewSource` já é o ponto de entrada comum para partidas atuais, do histórico e do Lichess. `HistoryScreen.reviewSourceOf`
converte uma entrada do histórico. A classificação roda também em segundo plano durante o jogo (`AnalysisSettings`).

## Dados e segurança

- Preferências nomeadas: `chess_stats_prefs`, `board_appearance`, `lichess_auth`, `lichess_sync`, `lichess_puzzles`,
  `lichess_profile`, `device_keys`, `device_identity`, `eboard`, `profile`, `friends`, `rate_prompt` etc.
- Token do Lichess: AES/GCM com chave do AndroidKeyStore (`LichessAuth`), nunca sai do aparelho e não entra no backup.
- `Backup.kt` exporta preferências + imagens de amigos; `DEVICE_ONLY` exclui o que pertence ao aparelho.
- `allowBackup=false`; sessões LAN/BT autenticadas (`SessionAuth`, `KnownPeers`).

## Testes existentes

`ChessEngineTest`, `ChessAITest`, `NotationTest`, `MaterialTest`, `PuzzleDataTest`, `PuzzlePathsTest`, `OpeningCoursesTest`,
`OpeningSrsTest`, `LessonsTest`, `PeerLimitsTest`, `SessionAuthTest`, `PresenceSignatureTest`, `EBoardProtocolTest`,
`EBoardSyncTest`, `SpectatorProtocolTest`, `SpectatorHubTest`, `SpectatorGameTest`, `FriendStatusTest`, `GameMessageTest`.

## O que o fork acrescenta

```
PGN (arquivo, colar ou share) ─┐
Review já calculado ───────────┼─> PgnImport / ReviewSource ─> ReviewAnalyzer (Stockfish)
JSON de revisão do coach ──────┘                                   │
                                                                   ▼
                                                          CoachDossier (compacto:
                                                          posição, lance, melhor lance,
                                                          marca, perda em %, fase,
                                                          tema tático, erro provável)
                                                                   │
                        ┌──────────────────────────────────────────┼──────────────────────────┐
                        ▼                                          ▼                          ▼
             CoachClient (TokenHarbor,                    CoachTemplates             ArenaGenerator
             OpenAI-compatible, DeepSeek)                  (offline)                 (posições dos erros)
                        │                                          │                          │
                        ▼                                          ▼                          ▼
              comentário por lance / chat                  comentário básico          ArenaStore (SRS)
                        │
                        ▼
                  CoachScreen / ArenaScreen
```

Princípios:

1. **O motor decide, o LLM narra.** DeepSeek nunca calcula lance nem avalia posição; recebe fatos já calculados.
2. **Offline primeiro.** Review e templates funcionam sem chave; a chave só habilita o texto melhor e o chat.
3. **Chave do usuário no Keystore.** Preferências guardam apenas o texto cifrado; excluído do backup.
4. **Nada do Matewave original muda de comportamento.** Coach é um pacote novo + rotas + botões.
5. **Sem modelo de xadrez embutido no LLM.** Para sparring/estilo humano, o oponente é Maia-2 (MIT) rodando localmente em ONNX Runtime; Stockfish continua analisando as partidas.

## Riscos conhecidos

- Mesmo `applicationId` com assinatura diferente: é preciso desinstalar o Matewave original (fazer backup antes).
- OAuth do Lichess depende de `client_id=matewave` e `cc.skysparkle.matewave://lichess-auth`: o pacote e o esquema não podem mudar.
- Build nativo do Stockfish exige NDK + CMake 3.22.1.
- GPL-3.0: distribuir o fork exige publicar o código.
- O LLM tem custo/latência; só o dossiê compacto é enviado, e apenas quando o usuário pede.
