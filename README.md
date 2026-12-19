# ani-tupi para Android

App Android nativo (Kotlin + Jetpack Compose + Material 3) do [ani-tupi](https://github.com/levyvix/ani-tupi):
busca em todas as fontes, episódios, player HLS, downloads offline, monitor de lançamentos e integração com o AniList — sem precisar abrir o laptop.

## Funcionalidades

- **Início** — animes em alta, temporada atual e em lançamento (AniList), "Continuar assistindo" com o histórico local e, quando logado, a seção **"Novos episódios"**: animes em lançamento da sua lista Assistindo em que você está atrasado ("Você viu EP X · já saiu EP Y", com selo de quantos episódios faltam), ordenados do mais atrasado para o menos atrasado — o mesmo conceito da aba de novos episódios do app CLI.
- **Busca** — consulta as 11 fontes em paralelo e o catálogo do AniList; os resultados aparecem **dinamicamente conforme cada fonte responde** (sem esperar a mais lenta), agrupados por título normalizado com um chip por fonte.
- **Detalhes** — banner, capa, título (romaji/inglês), nota, duração, fãs, gêneros, sinopse, relacionados e **lista de episódios de todas as fontes** no modo "Todas": cada fonte contribui com o que tem disponível (ex.: se uma só tem 8 episódios e outra já tem 11, aparecem os 11), atualizando conforme as fontes respondem. Cada episódio usa a URL da fonte mais prioritária que o possui, na **mesma ordem de prioridade do ani-tupi oficial** (dattebayo → anitube → otakulogia → sushianimes → animesdigital → animefire → animesonlineio → goyabu → anroll → animesonlinecc → anibunker), com fallback automático para as demais fontes que têm o episódio se a extração falhar. Os chips de fonte filtram a lista quando você quer ver só uma fonte. A página oferece **"Continuar EP N"** usando o maior progresso entre histórico local e AniList.
- **Player** — Media3/ExoPlayer com HLS (inclusive playlists servidas com URL `.jpg`), troca automática de fonte em caso de erro, próximo/anterior, seletor de episódios, **velocidade de reprodução de 1x a 2,5x (1x padrão)**, **botão "Pular intro +80s"**, tela cheia imersiva com controles que se ocultam sozinhos, atualização automática de histórico e progresso no AniList.
- **Biblioteca AniList (login opcional)** — OAuth implícito em WebView (com fallback para colar token/URL), perfil e estatísticas, listas Assistindo/Planejado/Concluído/Pausado/Dropado/Reassistindo, edição de status, progresso e nota, remoção de entradas.
- **Downloads offline** — fila com progresso, pausa/retomada, remoção, download em HLS via Media3 (`SimpleCache` + `HlsDownloader`), reprodução offline usando o cache e seletor de intervalo (`1-12`, `5-`, `-3`, `2,5`).
- **Monitor de lançamentos (airing download)** — verifica a lista "Assistindo" do AniList, detecta episódios já exibidos e não assistidos, escolhe automaticamente uma fonte compatível (ou usa a fonte marcada em "Monitorar"), baixa via WorkManager em intervalo configurável (15/30/60 min) e notifica.
- **Atualizações no app** — em **Ajustes → Atualizações** o app consulta a última release do GitHub, baixa o APK novo com progresso e abre o instalador do Android. Também faz uma checagem silenciosa a cada 24h ao abrir e mostra um banner "Nova versão disponível" na tela inicial. Para repositório privado, basta salvar um token do GitHub (com leitura de Releases/Contents) no próprio card; o token fica só no aparelho.
- **Ajustes** — tema escuro/claro/sistema, ativar/desativar fontes, downloads em paralelo, conta AniList, atualizações, limpeza do histórico.

### Plugins portados (1:1 do ani-tupi)

`dattebayo`, `anitube`, `otakulogia`, `sushianimes`, `animesdigital`, `animefire`, `animesonlineio`, `goyabu`, `anroll`, `animesonlinecc`, `anibunker`.

Limitações conhecidas do port:
- Caminhos que dependiam de Selenium/browser (ex.: player AniDrive do AnRoll, fallback de browser do AnimesDigital) não existem no app; nesses casos o plugin retorna erro ou tenta as alternativas HTTP.
- Busca do AnimesDigital usa similaridade Levenshtein local no lugar de `thefuzz`.
- Mangá/leitor PDF ainda não foi portado (próxima etapa).

## Stack

- Kotlin 2.4 · Jetpack Compose (BOM 2026.11) · Material 3 · Navigation Compose
- OkHttp 5 · kotlinx.serialization · Jsoup · Coil 3
- Media3 1.11 (ExoPlayer, HLS, download offline)
- WorkManager (monitor de lançamentos) · DataStore/SharedPreferences + JSON

## Estrutura

```
app/src/main/java/dev/levyvix/anitupi/
  MainActivity.kt          # navegação, tema, barra inferior
  AppContainer.kt          # injeção manual de dependências
  airing/AiringWorker.kt   # monitor de lançamentos + scheduler
  download/                # Media3 DownloadManager, DownloadService, downloader com headers
  data/anilist/            # cliente GraphQL e modelos do AniList
  data/plugins/            # contrato ScraperPlugin, PluginKit, BloggerResolver e 11 plugins
  data/repo/               # repositórios locais (histórico, ajustes, auth, airing, downloads)
  playback/                # sessão de reprodução entre detalhe e player
  ui/                      # ViewModels, telas Compose e tema
app/src/test/              # testes unitários da lógica pura
scripts/                   # setup do ambiente e emulador
```

## Ambiente de desenvolvimento

O ambiente já foi preparado nesta máquina:

- JDK 17 (Temurin): `~/.local/share/jdk/jdk-17.0.21.1+2`
- Android SDK: `~/Android/Sdk` (platform 37.1, build-tools 37, platform-tools)
- Emulador: AVD `AniTupi` (Android 16 / API 36, Google APIs, x86_64)

Para reabrir o emulador e o app:

```bash
./scripts/run-emulator.sh          # inicia o AVD e espera o boot
./scripts/build-install.sh         # compila o APK debug, instala e abre o app
```

Se o ambiente for recriado do zero, `./scripts/setup-env.sh` baixa JDK, SDK, emulador e a imagem do sistema em `~/Android/Sdk`.

## Build e testes

```bash
export JAVA_HOME=$HOME/.local/share/jdk/jdk-17.0.21.1+2
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Login AniList

O login usa o client público `38122` do ani-tupi via implicit grant (`response_type=token`).
O WebView interno captura o `access_token` do redirecionamento da página de pin; também é possível colar um token ou URL manualmente em **Biblioteca → Já tenho um token**. O token fica salvo apenas nas preferências locais do app.

## Licença

GPL-3.0, em linha com o projeto ani-tupi original.

## Fluxo de contribuição

Mudanças entram por **pull request** para `main`:

1. Crie uma branch descritiva (ex.: `feat/nome-da-feature`, `fix/nome-do-bug`).
2. Abra a PR; o workflow **CI** roda `ktlintCheck`, testes unitários e `assembleDebug`.
3. Espere os checks passarem e faça o merge da PR.
4. O merge em `main` dispara o workflow **Release APK**, que gera a release assinada seguinte e lista as PRs mescladas desde a versão anterior nas notas.

Os commits seguem o padrão convencional (`feat:`, `fix:`, `chore:`, `docs:`).

## Releases automáticas

Todo push em `main` — na prática, o merge de uma PR — (ou execução manual em **Actions → Release APK**) roda lint/testes, compila o APK release assinado e publica um GitHub Release com o arquivo `ani-tupi-android-v<versão>-build.<run>.apk` anexado. A versão base fica no arquivo `VERSION` e o número do build é o `run_number` do GitHub Actions.

As notas de cada release são geradas por `scripts/release_notes.py`: listam as **pull requests mescladas** desde a release anterior (título, número, autor e link), os commits diretos que não vieram de PR e o link de comparação entre as duas versões, para o usuário ver exatamente o que mudou antes de atualizar.

O APK também fica disponível como artefato do workflow. Para instalar no celular, baixe o APK da release mais recente e permita a instalação de fontes desconhecidas.

Os APKs de release são assinados com a mesma chave em todos os builds (secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` no GitHub). Por isso a atualização instala por cima da versão anterior preservando **conta AniList logada, histórico, ajustes e downloads**. Além disso, o app agenda backup do Android (`backup_rules.xml` / `data_extraction_rules.xml`) para restaurar a sessão e os dados locais numa reinstalação no mesmo aparelho.

## Lint, formatação e pre-commit

O projeto usa **ktlint** (plugin Gradle `org.jlleitschuh.gradle.ktlint`, regras em `.editorconfig`) e **pre-commit**:

```bash
uv tool install pre-commit   # uma vez por máquina
pre-commit install           # instala os hooks neste clone
./scripts/check.sh           # ktlintCheck + testes unitários + assembleDebug (o que o CI roda)
```

Hooks configurados em `.pre-commit-config.yaml`:

- `ktlint-format` — formata os arquivos Kotlin (`:app:ktlintFormat`)
- `ktlint-check` — lint de estilo Kotlin (`:app:ktlintCheck`)
- `unit-tests` — testes unitários (`:app:testDebugUnitTest`)
- hooks básicos de higiene: espaços no fim da linha, newline final, YAML válido, conflitos de merge, arquivos grandes

Se o `ktlint-format` alterar algum arquivo, o commit é interrompido para você revisar e adicionar as mudanças (`git add` + novo `git commit`). O workflow de release também roda `ktlintCheck` antes de gerar o APK.

## Capturas

| Início | Detalhes | Player |
| --- | --- | --- |
| ![Início](docs/screenshots/inicio.png) | ![Detalhes](docs/screenshots/detalhe.png) | ![Player](docs/screenshots/player.png) |

| Biblioteca AniList | Lançamentos | Downloads |
| --- | --- | --- |
| ![Biblioteca](docs/screenshots/biblioteca.png) | ![Lançamentos](docs/screenshots/lancamentos.png) | ![Downloads](docs/screenshots/downloads.png) |
