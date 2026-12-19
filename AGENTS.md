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

- Nunca commitar direto em `main`: criar branch descritiva, abrir PR, aguardar o workflow
  **CI** (ktlintCheck + testes + assembleDebug) passar e então fazer merge da PR.
- O merge em `main` dispara o workflow **Release APK**; as notas da release listam as
  PRs mescladas desde a release anterior (via `scripts/release_notes.py`).

## Qualidade

- Antes de commitar, os hooks do pre-commit rodam `:app:ktlintFormat`, `:app:ktlintCheck`
  e `:app:testDebugUnitTest`. Use `./scripts/check.sh` para rodar tudo de uma vez.
- `.editorconfig` é a fonte das regras do ktlint (inclusive nomes PascalCase em
  composables anotados com `@Composable`).
- A rotina de update in-app fica em `data/update/UpdateManager.kt` e usa as releases
  `v<versão>-build.<run>` publicadas pelo workflow.

## Regras

- Kotlin/Compose apenas; sem React Native/Flutter/KMP UI.
- ViewModels orquestram; plugins (`data/plugins/*Plugin.kt`) são adaptadores puros e
  síncronos, sem imports de `services`/UI. O contrato está em `ScraperPlugin.kt`.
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
