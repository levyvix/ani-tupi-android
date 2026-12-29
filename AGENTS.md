# ani-tupi-android — notas para agentes

App Android nativo do ani-tupi. O repositório Python original (`../ani-tupi`) é a
referência de comportamento dos plugins e do fluxo AniList; não o modifique a partir daqui.

## Ambiente

Ambiente novo: tutorial completo em `CONTRIBUTING.md`. `./scripts/setup-env.sh` baixa JDK 17
Temurin, Android SDK e cria o AVD `AniTupi` sem `sudo`. O wrapper `./scripts/gradlew.sh`
preenche `JAVA_HOME`/`ANDROID_HOME` locais quando essas variáveis não estão definidas.

```bash
export JAVA_HOME=${JAVA_HOME:-$HOME/.local/share/jdk/jdk-17.0.21.1+2}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Emulador oficial: AVD `AniTupi` (API 36, `google_apis`, x86_64, KVM; outro AVD via `AVD=Nome`).
Use `scripts/run-emulator.sh` (sobe com `-memory 3072 -cores 3 -no-snapshot` e espera o boot)
e `scripts/build-install.sh` (instala `preview` assinado com a chave local em
`~/.local/share/ani-tupi-android/` quando presente; sem chave cai para `debug`). Screenshots
via `adb exec-out screencap -p > shot.png`.

### Redroid local (opcional, só para smoke tests)

Para instalar as ferramentas e construir a imagem local numa máquina nova, ver `CONTRIBUTING.md`.

Nesta máquina há um container redroid pronto (`anitupi-redroid-test`, imagem local
`anitupi-redroid-local:16`, Android 16 / API 36, `localhost:15555`). Ele usa ~1–1,4 GB de
RAM contra ~2,7 GB do QEMU e faz boot completo em ~35–38 s. Os dados do app ficam em
`/var/tmp/redroid-anitupi-data` (em disco) e sobrevivem a reboot.

- Subir/parar: `scripts/run-redroid.sh` (sobe e carrega os módulos `loop`/netfilter sem sudo)
  e `scripts/stop-redroid.sh` (para limpo). Se precisar subir na mão, carregue os módulos
  primeiro e use `docker start anitupi-redroid-test` (não recrie com a imagem oficial pura: a
  imagem `anitupi-redroid-local:16` já contém o ajuste de 2 bytes em
  `libcutils.so` necessário porque este kernel usa `rust_binder` e não tem `ASHMEM_GET_SIZE`
  em `memfd` nem `/dev/ashmem`).
- Instalar/abrir o app nele: `./scripts/build-install.sh` funciona inalterado quando só o
  redroid está conectado no `adb`. Com mais de um device, use `ANDROID_SERIAL=localhost:15555`.
- **Nunca rode `scripts/run-emulator.sh` com redroid ativo**: ele procura serial `emulator-*`,
  não reconhece `localhost:15555` e abriria o QEMU oficial junto (erro `more than one device`).
  Antes de voltar ao AVD oficial, rode `./scripts/stop-redroid.sh` e confira `adb devices`.
- **O que testar nele:** telas Compose, navegação, busca incremental, ficha e descoberta de
  fontes, permissão de notificação do Android 13+ e checagens rápidas de API 36.
- **O que NÃO testar nele (usar o AVD `AniTupi` oficial):** reprodução de vídeo (o decoder AAC
  `c2.android.aac.decoder` falha no `BufferPool` nesta imagem/kernel e o HAL gráfico já chegou
  a reiniciar o framework), login AniList via WebView (Turnstile ficou em "Verifying...") e
  **aprovação antes de PR** — a regra de aprovação do emulador oficial continua valendo.
- Waydroid e Tinydroid também foram avaliados e não substituem o AVD oficial: Waydroid exigiu
  ajustes pesados de binder/rede e re-freezava por `suspend_action = freeze`; Tinydroid roda
  Android 11 (API 30), não executa jobs/alarms com app fechado, não tem JDWP e travou no Turnstile.

## Fluxo de mudanças

- **Toda mudança que for subir precisa de aprovação no emulador antes da PR:**
  1. Compile e instale a mudança no emulador (`scripts/build-install.sh` ou build de
     preview assinado com a mesma chave para preservar os dados).
  2. Navegue até a tela/fluxo afetado, capture screenshots e mostre ao usuário o que mudou.
  3. Peça a opinião/aprovação dele. **Só abra a pull request se o usuário aprovar.**
- Depois da aprovação: nunca commitar direto em `main`; criar branch descritiva, abrir PR,
  aguardar o workflow **CI** (ktlintCheck + testes + lintDebug + assembleDebug) passar e então fazer
  **squash merge** da PR (commits de merge duplicam as notas do `release-please`).
- O merge em `main` atualiza a PR de release do `release-please`; ao mesclá-la, o workflow
  **Release** publica a tag/notas e anexa o APK assinado.
- Não fazer merge de PR sem a aprovação explícita do usuário sobre a mudança já vista no
  emulador.

## Qualidade

- Antes de commitar, os hooks do pre-commit rodam `:app:ktlintFormat`, `:app:ktlintCheck`
  e `:app:testDebugUnitTest`. Use `./scripts/check.sh` para rodar tudo de uma vez (inclui `:app:lintDebug`).
- `.editorconfig` é a fonte das regras do ktlint (inclusive nomes PascalCase em
  composables anotados com `@Composable`).
- Update in-app: `data/update/UpdateManager.kt` consulta `releases/latest` do GitHub e a regra
  pura de comparação fica em `domain/UpdateRules.kt`. O release-please publica tags `vX.Y.Z`
  (`include-v-in-tag: true`, sem sufixo `-build.N`, que só é tolerado para builds antigos) com
  asset `ani-tupi-android-vX.Y.Z.apk`. `VERSION` guarda a versão base local e o `versionCode`
  padrão é `major*10000 + minor*100 + patch` (mesma fórmula do CI; override por
  `APP_VERSION_NAME`/`APP_VERSION_CODE`).

## Regras

- Kotlin/Compose apenas; sem React Native/Flutter/KMP UI.
- ViewModels orquestram; plugins (`data/plugins/*Plugin.kt`) são adaptadores puros e
  síncronos, sem imports de `services`/UI. O contrato está em `ScraperPlugin.kt`.
- Regras de negócio compartilhadas ficam em `domain/` como objetos puros, reutilizados por
  ViewModels, telas, workers, repositórios e clientes. ViewModels/telas/workers apenas
  orquestram e chamam essas regras; não duplicar lógica ou constantes de negócio (ex.: grace
  period, status AniList, progresso, filtros, downloads, player, mangá e atualizações).
  Regras novas ou alteradas entram em `domain/` com teste unitário em `app/src/test`.
- Monitor de lançamentos: `airing/AiringWorker.kt` apenas orquestra; elegibilidade, grace
  period e episódios pendentes ficam em `domain/AiringRules.kt`, correspondência de
  títulos/temporadas em `domain/DetailRules.kt` e regras de download em
  `domain/DownloadRules.kt`.
- `AnimeRepository` é o único ponto que agrega plugins; `searchIncremental` entrega
  resultados parciais via callback conforme cada fonte responde (orçamento total de 25 s).
  Busca e descoberta de fontes na tela de detalhes devem ser sempre incrementais.
- Novos plugins: um arquivo por fonte em `data/plugins`, registrado em
  `PluginCatalog.create()` na ordem de prioridade do ani-tupi.
- Player: Media3 com `CacheDataSource` compartilhado com os downloads. Sempre passar
  `mimeType` quando detectado (CDNs servem HLS em URLs `.jpg`).
- Dependências centralizadas em `gradle/libs.versions.toml`.
- Testes unitários de lógica pura em `app/src/test`; não exigem emulador.
- Nunca commitar tokens do AniList, `local.properties`, APKs ou diretórios de build.
