# ani-tupi para Android

<img src="docs/icon.png" alt="Ícone do ani-tupi" width="110" align="right">

App Android nativo (Kotlin + Jetpack Compose + Material 3) do [ani-tupi](https://github.com/levyvix/ani-tupi):
busca em todas as fontes, episódios, player HLS, downloads offline, monitor de lançamentos e integração com o AniList — sem precisar abrir o laptop.

## Funcionalidades

- **Início** — animes em alta, temporada atual e em lançamento (AniList), "Continuar assistindo" com o histórico local e, quando logado, a seção **"Novos episódios"** com apenas os animes **atrasados**: os da lista Assistindo com próximo episódio agendado nos próximos 90 dias que têm episódio já exibido não assistido ("Você viu EP X · já saiu EP Y" + selo de atraso) e os finalizados há menos de 60 dias ainda não completados, seguindo as regras da aba de novos episódios do CLI e ordenados do mais atrasado para o menos atrasado. Animes em dia ficam de fora. O atalho **"Histórico"** abre a lista completa de animes assistidos, com status (Concluído ou continuar no EP N), contagem de episódios, remoção individual e limpeza com confirmação. Também há um atalho para o **leitor de mangás**.
- **Busca** — consulta as 11 fontes em paralelo e o catálogo do AniList; os resultados aparecem **dinamicamente conforme cada fonte responde** (sem esperar a mais lenta), agrupados por título normalizado com um chip por fonte. As últimas 8 buscas ficam salvas em **"Buscas recentes"** (repetir, remover uma ou limpar todas) e a aba "Fontes" pode ser filtrada por uma fonte específica.
- **Detalhes** — banner, capa, título (romaji/inglês), nota, duração, fãs, gêneros, sinopse, relacionados e **lista de episódios de todas as fontes** no modo "Todas": cada fonte contribui com o que tem disponível (ex.: se uma só tem 8 episódios e outra já tem 11, aparecem os 11), atualizando conforme as fontes respondem. Cada episódio usa a URL da fonte mais prioritária que o possui, na **mesma ordem de prioridade do ani-tupi oficial** (dattebayo → anitube → otakulogia → sushianimes → animesdigital → animefire → animesonlineio → goyabu → anroll → animesonlinecc → anibunker), com fallback automático para as demais fontes que têm o episódio se a extração falhar. Os chips de fonte filtram a lista quando você quer ver só uma fonte. Quando há episódios em **dublado e legendado**, aparece um toggle **Legendado | Dublado** na lista de episódios (que some quando só um áudio está disponível) e reprodução/download usam o áudio escolhido. A página oferece **"Continuar EP N"** usando o maior progresso entre histórico local e AniList.
- **Player** — Media3/ExoPlayer com HLS (inclusive playlists servidas com URL `.jpg`), troca automática de fonte em caso de erro, próximo/anterior, seletor de episódios, **velocidade de reprodução de 1x a 2,5x (1x padrão)**, **pulo de abertura configurável (60s/80s/90s/120s, padrão 80s)**, **timer de sono** (15/30/45/60 min com contagem regressiva e pausa automática), tela cheia imersiva com controles que se ocultam sozinhos, atualização automática de histórico e progresso no AniList.
- **Biblioteca AniList (login opcional)** — OAuth implícito em WebView (com fallback para colar token/URL), perfil e estatísticas, listas Assistindo/Planejado/Concluído/Pausado/Dropado/Reassistindo, **filtro por título** (sem diferenciar maiúsculas/acentos) e **ordenação** (Padrão, A-Z, Progresso, Nota, Recentes) inclusive nas seções de Planejados, edição de status, progresso e nota, remoção de entradas.
- **Mangás (MangaDex)** — card "Mangás" na Home abre o leitor online com populares, busca por título, detalhes com descrição higienizada/colapsável, capítulos traduzidos para pt-BR, leitor vertical de páginas com indicador de página e seção **"Continuar lendo"** salva localmente (até 30 mangás).
- **Downloads offline** — fila agrupada por anime com progresso, pausa/retomada, remoção, **tentar novamente downloads que falharam**, download em HLS via Media3 (`SimpleCache` + `HlsDownloader`), reprodução offline usando o cache e seletor de intervalo (`1-12`, `5-`, `-3`, `2,5`). A opção **"Baixar só no Wi-Fi"** faz a fila aguardar uma rede unmetered. Em **Ajustes**, a qualidade dos downloads HLS pode ser limitada a `Menor`, `480p`, `720p` ou `Melhor` (MP4 mantém o arquivo original). Cada episódio concluído pode ganhar um backup em `Downloads/ani-tupi/downloads/ani-tupi-<id>.zip`; por padrão o backup automático vem desligado em **Ajustes**, e os backups podem ser executados sob demanda pelo botão **Salvar backups** em **Downloads**. Depois de reinstalar o app, use **Downloads → Restaurar downloads do backup** e selecione essa pasta para recuperar os episódios sem baixar de novo.
- **Monitor de lançamentos (airing download)** — verifica a lista "Assistindo" do AniList, detecta episódios já exibidos e não assistidos, escolhe automaticamente uma fonte compatível (ou usa a fonte marcada em "Monitorar"), baixa via WorkManager em intervalo configurável (15/30/60 min) e notifica.
- **Atualizações no app** — em **Ajustes → Atualizações** o app consulta a última release do GitHub, baixa o APK novo com progresso e abre o instalador do Android. Também faz uma checagem silenciosa a cada 24h ao abrir e mostra um banner "Nova versão disponível" na tela inicial. Para repositório privado, basta salvar um token do GitHub (com leitura de Releases/Contents) no próprio card; o token fica só no aparelho.
- **Ajustes** — tema escuro/claro/sistema, ativar/desativar fontes, downloads em paralelo, baixar só no Wi-Fi, **modo anônimo** (não salva histórico/posição nem sincroniza progresso no AniList), pulo de abertura, conta AniList, atualizações, limpeza do histórico.

### Plugins portados (1:1 do ani-tupi)

`dattebayo`, `anitube`, `otakulogia`, `sushianimes`, `animesdigital`, `animefire`, `animesonlineio`, `goyabu`, `anroll`, `animesonlinecc`, `anibunker`.

Limitações conhecidas do port:
- Caminhos que dependiam de Selenium/browser (ex.: player AniDrive do AnRoll, fallback de browser do AnimesDigital) não existem no app; nesses casos o plugin retorna erro ou tenta as alternativas HTTP.
- Busca do AnimesDigital usa similaridade Levenshtein local no lugar de `thefuzz`.
- Mangá: o leitor online via MangaDex cobre busca, populares, capítulos em pt-BR (até 100 por obra) e leitura de páginas; downloads offline/PDF e as demais fontes de mangá do CLI (MangaLivre/Mugiwaras) ainda não foram portados.

## Stack

- Kotlin 2.4.21 (AGP 9.4.1) · Jetpack Compose (BOM 2026.11.01) · Material 3 · Navigation Compose
- OkHttp 5.5 · kotlinx.serialization · Jsoup · Coil 3.6
- Media3 1.11.1 (ExoPlayer, HLS, download offline)
- WorkManager 2.12 (monitor de lançamentos) · DataStore/SharedPreferences + JSON

## Estrutura

```
app/src/main/java/dev/levyvix/anitupi/
  MainActivity.kt          # navegação, tema, barra inferior
  AppContainer.kt          # injeção manual de dependências
  domain/                  # regras de negócio puras compartilhadas por todas as telas/fluxos
  airing/AiringWorker.kt   # monitor de lançamentos + scheduler
  download/                # Media3 DownloadManager, DownloadService, downloader com headers
  data/anilist/            # cliente GraphQL e modelos do AniList
  data/manga/              # cliente, modelos e formatação do MangaDex
  data/plugins/            # contrato ScraperPlugin, PluginKit, PluginCatalog e 11 plugins
  data/repo/               # repositórios locais (histórico, ajustes, auth, airing, downloads, mangás)
  data/update/             # checagem e instalação de updates do GitHub (UpdateManager)
  playback/                # sessão de reprodução, progresso, timer de sono e política de rastreamento
  ui/                      # ViewModels, telas Compose e tema
app/src/test/              # testes unitários JVM da lógica pura (não exigem emulador)
scripts/                   # setup-env, check, gradlew, build-install, AVD oficial e redroid
```

## Ambiente de desenvolvimento

Tutorial completo de instalação de ferramentas em máquina nova: [CONTRIBUTING.md](CONTRIBUTING.md).

Para montar JDK, SDK e AVD do zero sem `sudo`, rode `./scripts/setup-env.sh`. Ele baixa em
`~/Android/Sdk` e `~/.local/share/jdk/`:

- JDK 17 Temurin (`~/.local/share/jdk/jdk-17.0.21.1+2`);
- `cmdline-tools`, `platform-tools` (`adb`), `emulator`;
- `platforms;android-37.1` e `platforms;android-36` (compileSdk 37.1, minSdk 26, targetSdk 36);
- `build-tools;37.0.0` e `build-tools;36.0.0`;
- imagem `system-images;android-36;google_apis;x86_64` e cria o AVD `AniTupi`.

Depois defina `JAVA_HOME` e `ANDROID_HOME` (ou use `./scripts/gradlew.sh`, que já localiza esse
JDK e SDK automaticamente quando as variáveis não estão definidas). Para o emulador oficial:

```bash
./scripts/run-emulator.sh          # sobe o AVD AniTupi (3072 MB, 3 cores, sem snapshot) e espera o boot
./scripts/build-install.sh         # instala preview assinado com a chave local (ou debug) e abre o app
adb exec-out screencap -p > shot.png
```

Outro AVD pode ser passado via `AVD=NomeDoAvd ./scripts/run-emulator.sh`. Detalhes da chave
local de preview estão em `CONTRIBUTING.md`.

### Redroid via Docker (opcional para smoke tests)

O repositório também tem scripts para um container redroid leve (Android 16 / API 36, Docker sem
QEMU/KVM, ~1–1,4 GB de RAM contra ~2,7 GB do QEMU, boot em ~35–38 s). Serve para iterar rápido
em telas Compose, busca incremental, ficha e fontes:

```bash
./scripts/run-redroid.sh                            # sobe o container e espera boot (localhost:15555)
ANDROID_SERIAL=localhost:15555 ./scripts/build-install.sh
./scripts/stop-redroid.sh                           # para limpo e preserva /var/tmp/redroid-anitupi-data
```

Exige preparo prévio da imagem local `anitupi-redroid-local:16` e Docker — passo a passo em
`CONTRIBUTING.md` e limitações em `AGENTS.md`. **Não substitui o AVD oficial para player, login
AniList ou aprovação antes de PR**, e não deve rodar junto do `run-emulator.sh`. Tinydroid e
Waydroid também foram avaliados e não fazem parte do fluxo recomendado.

## Build e testes

```bash
export JAVA_HOME=$HOME/.local/share/jdk/jdk-17.0.21.1+2
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

Os testes unitários são JVM puros e não precisam de emulador. Para rodar a mesma verificação do
CI de uma vez (`ktlintCheck`, testes, `lintDebug` e `assembleDebug`), use `./scripts/check.sh`.

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

## Login AniList

O login usa o client público `38122` do ani-tupi via implicit grant (`response_type=token`).
O WebView interno captura o `access_token` do redirecionamento da página de pin; também é possível colar um token ou URL manualmente em **Biblioteca → Já tenho um token**. O token fica salvo apenas nas preferências locais do app.

## Licença

GPL-3.0, em linha com o projeto ani-tupi original.

## Fluxo de contribuição

Tutorial completo de instalação de ferramentas e preparação do ambiente: [CONTRIBUTING.md](CONTRIBUTING.md).

Mudanças entram por **pull request** para `main`:

1. Crie uma branch descritiva (ex.: `feat/nome-da-feature`, `fix/nome-do-bug`).
2. Abra a PR; o workflow **CI** roda `ktlintCheck`, testes unitários, `lintDebug` e `assembleDebug`.
3. Espere os checks passarem e faça o **squash merge** da PR (o repositório só permite squash merge; commits de merge duplicam as notas do `release-please`).
4. O merge em `main` atualiza a PR de release do `release-please`; ao mesclá-la, o workflow **Release** publica a versão seguinte e anexa o APK assinado.

Os commits seguem o padrão convencional (`feat:`, `fix:`, `chore:`, `docs:`).

## Versão e releases (release-please)

O versionamento é feito pelo **[release-please](https://github.com/googleapis/release-please)** a partir dos commits convencionais das PRs mescladas em `main` (`release-please-config.json` + `.release-please-manifest.json`):

1. Cada PR mesclada atualiza/abre uma PR de release (`chore(main): release X.Y.Z`) que agrega as mudanças no `CHANGELOG.md` e atualiza o arquivo `VERSION`.
2. O número da versão segue SemVer: `feat:` sobe minor, `fix:` sobe patch, `BREAKING CHANGE` sobe major (ex.: após `feat` a partir de `0.1.0` → `0.2.0`).
3. Ao fazer merge da PR de release, o workflow **Release** cria a tag e o GitHub Release `vX.Y.Z` (com `v`, sem sufixo `-build.N`) com as notas agrupadas por PR (Features, Bug Fixes, etc.), compila o APK release assinado com `versionName` = `X.Y.Z` e anexa `ani-tupi-android-vX.Y.Z.apk` à release. O `versionCode` é calculado como `major * 10000 + minor * 100 + patch` (ex.: `0.15.0` → `1500`).

O app instalado usa o mesmo esquema: **Ajustes → Atualizações** consulta `releases/latest` do GitHub, pega o asset `.apk` da release e compara a tag via a regra pura `domain/UpdateRules.kt` (`isNewer`, que também tolera o formato legado `vX.Y.Z-build.N`), baixando e instalando por cima preservando a conta AniList, o histórico e os downloads. Builds locais usam `VERSION` e a mesma fórmula de `versionCode` (ou `APP_VERSION_NAME`/`APP_VERSION_CODE` quando definidos), e o preview assinado com a chave local usa a mesma assinatura do release oficial — por isso atualiza por cima preservando dados.

O APK também fica disponível como artefato do workflow.

Os APKs de release são assinados com a mesma chave em todos os builds (secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` no GitHub). Por isso a atualização instala por cima da versão anterior preservando **conta AniList logada, histórico, ajustes e downloads**. Além disso, o app agenda backup do Android (`backup_rules.xml` / `data_extraction_rules.xml`) para restaurar a sessão e os dados locais numa reinstalação no mesmo aparelho.

A sessão AniList também é salva em um backup explícito em **Downloads/ani-tupi/ani-tupi-anilist-account.json** (via MediaStore, sem permissão no Android 10+). Ao reinstalar o app (mesmo após desinstalar), se não houver token local o app restaura a conta automaticamente desse arquivo; fazer logout remove o arquivo.

> O workflow de release precisa da permissão **Settings → Actions → General → Allow GitHub Actions to create and approve pull requests** habilitada para o `release-please` abrir a PR de release com o `GITHUB_TOKEN`.

## Capturas

| Início | Detalhes | Player |
| --- | --- | --- |
| ![Início](docs/screenshots/inicio.png) | ![Detalhes](docs/screenshots/detalhe.png) | ![Player](docs/screenshots/player.png) |

| Biblioteca AniList | Lançamentos | Downloads |
| --- | --- | --- |
| ![Biblioteca](docs/screenshots/biblioteca.png) | ![Lançamentos](docs/screenshots/lancamentos.png) | ![Downloads](docs/screenshots/downloads.png) |
