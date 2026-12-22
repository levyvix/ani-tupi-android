# ani-tupi-android — notas para agentes

App Android nativo do ani-tupi. O repositório Python original (`../ani-tupi`) é a
referência de comportamento dos plugins e do fluxo AniList; não o modifique a partir daqui.

## Ambiente

```bash
export JAVA_HOME=$HOME/.local/share/jdk/jdk-17.0.21.1+2
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Emulador: AVD `AniTupi` (API 36, x86_64, KVM). Use `scripts/run-emulator.sh` e
`scripts/build-install.sh`; screenshots via `adb exec-out screencap -p > shot.png`.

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
- A rotina de update in-app fica em `data/update/UpdateManager.kt` e usa as releases
  `v<versão>-build.<run>` publicadas pelo workflow.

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
