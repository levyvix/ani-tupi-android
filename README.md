# ani-tupi para Android

<img src="docs/icon.png" alt="Ícone do ani-tupi" width="110" align="right">

App Android nativo do [ani-tupi](https://github.com/levyvix/ani-tupi):
busca em todas as fontes, episódios, player, downloads offline, monitor de lançamentos e integração com o AniList.

## Funcionalidades

- **Início** — animes em alta e em lançamento (AniList), "Continuar assistindo", "Novos episódios" atrasados e atalhos para histórico e mangás.
- **Busca** — 11 fontes em paralelo + catálogo AniList, resultados incrementais agrupados por título e buscas recentes.
- **Detalhes** — metadados, sinopse, relacionados e episódios de todas as fontes com prioridade e fallback automáticos, toggle legendado/dublado.
- **Player** — reprodução com troca automática de fonte, velocidade (1x–2,5x), pulo de abertura, timer de sono e progresso sincronizado com o AniList.
- **Biblioteca AniList** — login opcional via OAuth, listas, filtro, ordenação e edição de entradas.
- **Mangás** — leitor MangaDex com populares, busca, capítulos em pt-BR e "Continuar lendo".
- **Downloads offline** — fila com pausa/retomada, qualidade configurável, downloads só no Wi-Fi e backup/restauração.
- **Monitor de lançamentos** — baixa automaticamente episódios novos da lista "Assistindo" e notifica.
- **Atualizações no app** — checa releases do GitHub, baixa e instala a versão nova; checagem silenciosa a cada 24h.
- **Ajustes** — tema, fontes ativas, modo anônimo, downloads e conta AniList.

Plugins portados: `dattebayo`, `anitube`, `otakulogia`, `sushianimes`, `animesdigital`, `animefire`, `animesonlineio`, `goyabu`, `anroll`, `animesonlinecc`, `anibunker`.

## Capturas

| Início | Detalhes | Player |
| --- | --- | --- |
| ![Início](docs/screenshots/inicio.png) | ![Detalhes](docs/screenshots/detalhe.png) | ![Player](docs/screenshots/player.png) |

| Biblioteca AniList | Lançamentos | Downloads |
| --- | --- | --- |
| ![Biblioteca](docs/screenshots/biblioteca.png) | ![Lançamentos](docs/screenshots/lancamentos.png) | ![Downloads](docs/screenshots/downloads.png) |

## Desenvolvimento

Ambiente, emulador, redroid, build e fluxo de PR estão em [CONTRIBUTING.md](CONTRIBUTING.md).

Build rápido:

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## Licença

GPL-3.0, em linha com o projeto ani-tupi original.
