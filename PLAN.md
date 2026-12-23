# PLAN

Fork pessoal do Matewave com Coach de xadrez, importação de PGN e arena de treino. Mantém todas as funções originais
(bot, dois jogadores, amigos por BT/LAN, Lichess online, puzzles, aberturas, tabuleiros eletrônicos, backup).

Decisões fixas: mesmo `applicationId` `cc.skysparkle.matewave`; chave de LLM do usuário (TokenHarbor, compatível OpenAI,
modelo DeepSeek) guardada no AndroidKeyStore; o LLM só narra fatos calculados por Stockfish.

---

## Fase 0 - Base do fork

### Criar
| Arquivo | Para quê |
|---|---|
| `keystore.properties` (ignorado pelo git) | caminho/senhas da keystore local de assinatura |
| `matewave-fork.jks` (ignorado pelo git) | chave de assinatura do fork (nunca comitar) |

### Alterar
| Arquivo | Mudança |
|---|---|
| `app/build.gradle.kts` | `versionCode = 16`, `versionName = "2.1.0-coach"`; `signingConfigs` lendo `keystore.properties` (fallback para debug se ausente) |
| `.gitignore` | ignorar `keystore.properties` |
| `README.md` | nota curta do fork (base, licença GPL, o que adiciona) |

### Verificação
- `.\gradlew.bat :app:assembleDebug` compila.
- `adb install -r app\build\outputs\apk\debug\app-debug.apk` no Galaxy A36, após backup e desinstalação do Matewave original.
- Login Lichess, partida contra bot, partida local e puzzle funcionam.

---

## Fase 1 - Importar e Coach

### Criar
| Arquivo | Para quê |
|---|---|
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachModels.kt` | `CoachMove`, `CoachDossier`, `CoachReply`, `CoachGameMeta` |
| `app/src/main/java/cc/skysparkle/matewave/coach/PgnImport.kt` | ler PGN (cabeçalhos, lances SAN, NAGs, comentários, resultado; ignora variações), validar no `ChessEngine` |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachDossier.kt` | converter `GameReview` (+ PGN) no dossiê compacto por lance: posição, lance, melhor lance, marca, perda em %, fase, tema, erro provável |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachPrompts.kt` | prompts de sistema/usuário, limite de tamanho, formato de resposta |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachClient.kt` | POST `chat/completions` (OpenAI-compatible) via `HttpsURLConnection`; base URL/modelo configuráveis; erros e timeout |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachSecrets.kt` | cifrar/decifrar a API key com AES/GCM + AndroidKeyStore (padrão de `LichessAuth`) |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachSettings.kt` | preferências não secretas: base URL, modelo, consentimento, habilitado |
| `app/src/main/java/cc/skysparkle/matewave/coach/CoachTemplates.kt` | comentário offline por templates a partir do dossiê |
| `app/src/main/java/cc/skysparkle/matewave/viewmodel/CoachViewModel.kt` | estado da tela, importar PGN, gerar review, gerar comentários, chat por lance |
| `app/src/main/java/cc/skysparkle/matewave/ui/screens/CoachScreen.kt` | colar/abrir PGN, resumo, lista de lances com comentário, chat, botão "treinar meus erros" |
| `app/src/main/java/cc/skysparkle/matewave/ui/screens/CoachSettingsScreen.kt` | base URL, modelo, API key (campo mascarado), testar conexão |
| `app/src/test/java/cc/skysparkle/matewave/PgnImportTest.kt` | PGN simples, anotado, inválido, com variações |
| `app/src/test/java/cc/skysparkle/matewave/CoachDossierTest.kt` | dossiê de um `GameReview` conhecido, tamanho e campos |

### Alterar
| Arquivo | Mudança |
|---|---|
| `MainActivity.kt` | rotas `coach` e `coachSettings`; instanciar `CoachViewModel`; callback do Review para o Coach |
| `ui/screens/ReviewScreen.kt` | botão "Coach" que envia o `GameReview` atual para o `CoachViewModel` e navega |
| `ui/screens/MainMenuScreen.kt` | card de entrada do Coach (e da Arena na fase 2) |
| `ui/screens/SettingsScreen.kt` | linha "Coach" abrindo `coachSettings` |
| `res/values/strings.xml` | textos `coach_*` (inglês; traduções depois) |
| `data/Backup.kt` | adicionar `coach_secrets` a `DEVICE_ONLY` (texto cifrado não serve em outro aparelho) |

### Fora desta fase
- Histórico já chega ao Coach via Review; não mexo em `HistoryScreen` nesta fase.
- Share de `.pgn` para o app (intent) fica para depois, se você quiser.

### Verificação
- `.\gradlew.bat :app:testDebugUnitTest --tests "cc.skysparkle.matewave.PgnImportTest" --tests "cc.skysparkle.matewave.CoachDossierTest"`
- No aparelho: importar um PGN do chess.com/Lichess, abrir o review, gerar comentários com DeepSeek via TokenHarbor; desligar a rede e ver o fallback por templates.

---

## Fase 2 - Arena de treino

### Criar
| Arquivo | Para quê |
|---|---|
| `coach/ArenaGenerator.kt` | a partir do `GameReview`, escolher posições de erro (blunder/mistake/miss/oportunidade perdida) e montar exercícios validados pelo Stockfish |
| `coach/ArenaStore.kt` | persistir cards, acertos/erros e repetição espaçada (prefs `coach_training`) |
| `viewmodel/ArenaViewModel.kt` | fila de treino, resolução, dica, repetição |
| `ui/screens/ArenaScreen.kt` | tabuleiro (`ChessBoardView`), "ache o melhor lance", feedback e progresso |
| `app/src/test/java/cc/skysparkle/matewave/ArenaGeneratorTest.kt` | seleção de posições e solução correta |

### Alterar
| Arquivo | Mudança |
|---|---|
| `MainActivity.kt` | rota `arena` |
| `ui/screens/MainMenuScreen.kt` | card da Arena |
| `ui/screens/CoachScreen.kt` | botão "treinar meus erros" abrindo a Arena |
| `res/values/strings.xml` | textos `arena_*` |

### Verificação
- `.\gradlew.bat :app:testDebugUnitTest --tests "cc.skysparkle.matewave.ArenaGeneratorTest"`
- No aparelho: resolver 5 exercícios gerados de uma partida real; progresso persiste após fechar o app.

---

## Fase 3 - Opcional (só se você pedir): visual, modos de jogo e bots

Nada disso está no escopo aprovado; fica registrado para depois.

| Área | Arquivos prováveis |
|---|---|
| Novo visual | `ui/theme/AppPalette.kt`, `ui/theme/Palette.kt`, `ui/theme/Theme.kt`, `ui/components/GlassUi.kt`, `ui/components/AppBackground.kt` |
| Novo modo de jogo | `viewmodel/GameViewModel.kt` (`GameMode`), `MainMenuScreen.kt`, `VsAiSetupScreen.kt`, `GameScreen.kt`, `MainActivity.kt` |
| Bot estilo humano (Maia-2) | modelo `.onnx`/`.tflite` em `assets/` ou `jniLibs/`, runtime novo em `gradle/libs.versions.toml`, `ai/ChessAI.kt` ou `ai/MaiaAI.kt`, `VsAiSetupScreen.kt` |
| Coach local (sem API) | modelo pequeno de comentário em `assets/`, runtime de inferência no Android |

Maia-2 é MIT e serve para sparring estilo humano; Stockfish continua sendo quem valida lances e dá a nota.

---

## Critérios de aceite

- As funções originais continuam funcionando: bot, amigo BT/LAN, online Lichess, puzzles, aberturas, tabuleiros, backup.
- PGN do chess.com/Lichess/Matewave importa e gera o mesmo conjunto de marcas do ReviewScreen.
- Coach gera comentários por lance e chat usando DeepSeek via TokenHarbor; sem chave/rede usa templates.
- Nenhuma chave de API aparece em log, backup, preferência em texto puro ou no repositório.
- Arena gera exercícios dos erros reais e persiste progresso.
- Testes unitários novos passam e a suíte existente continua verde.

## Comandos

```
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
