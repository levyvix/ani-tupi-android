# Contribuindo com o ani-tupi para Android

Este guia explica como preparar as ferramentas para compilar, rodar testes e testar o app
localmente. Para as regras de arquitetura e o fluxo de aprovação de mudanças, leia também
o [AGENTS.md](AGENTS.md).

Resumo do fluxo de PR:

- Branch descritiva (`feat/nome`, `fix/nome`, `docs/nome`) e commits convencionais (`feat:`, `fix:`, `chore:`, `docs:`).
- Antes de commitar: `./scripts/check.sh` (ktlint, testes unitários, Android Lint e build debug).
- **Aprovação no AVD oficial `AniTupi` antes de abrir PR** (regra do `AGENTS.md`). Nunca commitar direto em `main`.
- Squash merge após o CI passar e o usuário aprovar a mudança já vista no emulador.

## 1. Ferramentas básicas

O projeto exige **JDK 17**, **Android SDK** (`platforms;android-37.1`, `build-tools;37.0.0`,
`platforms;android-36`, `build-tools;36.0.0` e `platform-tools`), `python3` e ferramentas de
download/descompressão (`curl`, `unzip`, `xz`). O CI usa JDK **Temurin 17**.

Instale os pacotes do sistema pelo gerenciador da sua distro:

| Distro | Comando |
| --- | --- |
| Arch / CachyOS | `sudo pacman -S git python python-pip pipx curl unzip xz` |
| Debian / Ubuntu | `sudo apt install git python3 python3-pip pipx curl unzip xz-utils` |
| Fedora | `sudo dnf install git python3 python3-pip pipx curl unzip xz` |

Não é obrigatório instalar JDK nem Android SDK pelo sistema: o script abaixo baixa JDK 17
Temurin e o Android SDK completo **sem `sudo`** (caso prefira instalar JDK pelo pacman/apt,
garanta que seja JDK 17).

### Preparação automática sem `sudo` (recomendada)

```bash
./scripts/setup-env.sh

export JAVA_HOME="$HOME/.local/share/jdk/jdk-17.0.21.1+2"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"

# Se ainda não existir local.properties (arquivo local, nunca commitado):
[ -f local.properties ] || echo "sdk.dir=$ANDROID_HOME" > local.properties
```

Coloque os `export` de `JAVA_HOME` e `ANDROID_HOME` no seu `~/.bashrc` / `~/.zshrc` para não
precisar repetir em cada terminal. Se `scripts/gradlew.sh` for usado no lugar de `./gradlew`,
ele já encontra esse JDK e esse SDK automaticamente.

Verifique se o ambiente está pronto rodando os mesmos checks do CI:

```bash
./scripts/check.sh
```

### Git hooks (pre-commit)

Os hooks do repositório rodam `ktlintFormat`, `ktlintCheck` e testes unitários antes de cada commit.
Para instalá-los (usamos `pipx` para não conflitar com o Python gerenciado pela distro):

```bash
pipx install pre-commit
export PATH="$HOME/.local/bin:$PATH"   # se pre-commit não aparecer no PATH
pre-commit install
```

### Emulador oficial e KVM

O AVD `AniTupi` (Android 16 / API 36, `google_apis`, x86_64) usa KVM. Verifique acesso a
`/dev/kvm` (`ls -l /dev/kvm`): em Arch/CachyOS o usuário costuma precisar estar no grupo
`kvm` (`sudo usermod -aG kvm "$USER"`, depois feche e reabra a sessão). Também é preciso
virtualização VT-x/AMD-V ativa na BIOS/UEFI.

```bash
./scripts/run-emulator.sh    # sobe o AVD e espera sys.boot_completed
./scripts/build-install.sh   # instala e abre o app no device conectado
```

`build-install.sh` usa o build `preview` assinado com a chave local quando encontra
`~/.local/share/ani-tupi-android/release.jks` e `release-password.txt` (preserva os dados
do app instalado). Sem esses arquivos, ele avisa e instala `assembleDebug` (que não atualiza
por cima de um build de release). **Nunca** coloque chaves, senhas ou tokens dentro do repositório.

## 2. Redroid local (opcional — smoke tests com menos RAM)

O redroid roda Android 16 (API 36) em container Docker (sem QEMU/KVM), consumindo cerca de
1–1,4 GB de RAM contra ~2,7 GB do emulador oficial. Ele serve para testar telas Compose,
navegação, busca incremental, fontes e comportamento de API 36. **Não substitui o AVD oficial**
para player de vídeo, login OAuth nem aprovação antes de PR (detalhes no `AGENTS.md`).

### Ferramentas do redroid

Além do `adb` do Android SDK (`platform-tools`, instalado pelo `setup-env.sh`), você precisa de:

| Ferramenta | Para que serve | Instalação |
| --- | --- | --- |
| Docker Engine + CLI | Rodar o container do redroid e o helper de módulos | Arch/CachyOS: `sudo pacman -S docker`; Ubuntu: `sudo apt install docker.io` |
| Permissão de acesso ao Docker | Rodar `scripts/run-redroid.sh` sem `sudo` | `sudo usermod -aG docker "$USER"` e **feche/reabra a sessão** (grupo `docker` equivale a root na máquina — só use em ambiente de desenvolvimento confiável) |
| Imagem helper `alpine:3.20` | Carregar módulos do kernel host sem senha | `docker pull alpine:3.20` |
| `binutils` (`nm`, `objdump`) e `python3` | Construir a imagem local com ajuste de `libcutils` | Arch/CachyOS: `sudo pacman -S binutils python`; Ubuntu: `sudo apt install binutils python3` |

Após instalar o Docker, habilite e inicie o serviço:

```bash
sudo systemctl enable --now docker
docker pull alpine:3.20
docker info >/dev/null && echo "Docker OK"
```

Requisitos do kernel host:
- **Binder:** kernel com binderfs (módulo `binder_linux` comum em Ubuntu ou `rust_binder`/binderfs
  em kernels Arch/CachyOS recentes). O redroid monta binderfs dentro do container privilegiado.
- **Módulos `loop` (com pelo menos 64 dispositivos) e netfilter:** o `scripts/run-redroid.sh` já
  tenta carregá-los automaticamente via container helper após reboots. Se estiver em Ubuntu e
  faltarem módulos no kernel, instale antes `sudo apt install linux-modules-extra-$(uname -r)`.

### Imagem local `anitupi-redroid-local:16`

`scripts/run-redroid.sh` usa a imagem Docker local **`anitupi-redroid-local:16`**, que **não**
existe no Docker Hub — é preciso construí-la uma vez na máquina. Ela parte de
`redroid/redroid:16.0.0_64only-latest` e ajusta 2 bytes em `libcutils.so` (`/system` e `/vendor`)
para que o Android use `memfd` mesmo quando o kernel não implementa o ioctl legado
`ASHMEM_GET_SIZE` (necessário em kernels mainline/CachyOS recentes sem `ashmem_linux`).
Em kernels Ubuntu com suporte nativo a `ashmem`/`binder_linux` esse ajuste normalmente não
seria necessário, mas usar a imagem derivada funciona igualmente nos dois casos.

A construção usa `nm`/`objdump` para localizar a checagem dentro de `has_memfd_support` e
inverter apenas o salto condicional da chamada `ioctl` (sem mexer nas checagens de `memfd`):

<details>
<summary>Construir anitupi-redroid-local:16 localmente (clique para expandir)</summary>

Rode numa pasta vazia fora do repositório (ex.: `mkdir -p ~/redroid-build && cd ~/redroid-build`):

```bash
set -euo pipefail

# 1. Extrai as duas libcutils originais da imagem base (sem iniciar o container)
docker pull redroid/redroid:16.0.0_64only-latest
cid="$(docker create redroid/redroid:16.0.0_64only-latest)"
docker cp "$cid:/system/lib64/libcutils.so" ./orig-system.so
docker cp "$cid:/vendor/lib64/libcutils.so" ./orig-vendor.so
docker rm "$cid" >/dev/null

# 2. Gera as versões com o salto de verificação do ioctl alterado de JE (0x74) para JMP (0xEB)
python3 - <<'PY'
import re, struct, subprocess

def patch_so(src, dst):
    data = bytearray(open(src, "rb").read())
    e_phoff = struct.unpack_from("<Q", data, 0x20)[0]
    e_phentsize, e_phnum = struct.unpack_from("<HH", data, 0x36)
    segs = []
    for i in range(e_phnum):
        p_type, p_flags, p_offset, p_vaddr, _, p_filesz = struct.unpack_from(
            "<IIQQQQ", data, e_phoff + i * e_phentsize
        )
        if p_type == 1 and (p_flags & 1):  # segmento PT_LOAD executável
            segs.append((p_vaddr, p_offset, p_filesz))

    def v2o(va):
        for v, o, sz in segs:
            if v <= va < v + sz:
                return o + (va - v)
        raise ValueError(hex(va))

    plt = subprocess.run(["objdump", "-d", src], capture_output=True, text=True, check=True).stdout
    ioctl_plt = int(re.search(r"^\s*([0-9a-f]+)\s+<ioctl@plt>:", plt, re.M).group(1), 16)
    nm = subprocess.run(["nm", "-D", "-C", src], capture_output=True, text=True, check=True).stdout
    sym = int(re.search(r"^\s*([0-9a-f]+)\s+T\s+has_memfd_support\(\)", nm, re.M).group(1), 16)

    o_start = v2o(sym)
    for p in range(o_start, o_start + 0x300 - 5):
        if data[p] == 0xE8:  # call rel32
            rel = struct.unpack_from("<i", data, p + 1)[0]
            va_ret = (p - o_start) + sym + 5
            if va_ret + rel == ioctl_plt:
                cm = bytes(data[p + 5:p + 60]).find(bytes.fromhex("4539fc74"))  # cmp r12d,r15d ; je
                if cm != -1:
                    off = p + 5 + cm + 3
                    data[off] = 0xEB  # jmp incondicional para o caminho de memfd
                    open(dst, "wb").write(data)
                    print(f"{dst}: patch aplicado no offset {hex(off)}")
                    return
    raise SystemExit(f"Padrão não encontrado em {src}; versão da imagem mudou?")

patch_so("orig-system.so", "libcutils-system.so")
patch_so("orig-vendor.so", "libcutils-vendor.so")
PY

# 3. Empacota a imagem derivada com o nome esperado por scripts/run-redroid.sh
cat > Dockerfile <<'EOF'
FROM redroid/redroid:16.0.0_64only-latest
COPY libcutils-system.so /system/lib64/libcutils.so
COPY libcutils-vendor.so /vendor/lib64/libcutils.so
EOF

docker build -t anitupi-redroid-local:16 .
```

</details>

Se o patch falhar com `Padrão não encontrado` após uma atualização futura da tag
`16.0.0_64only-latest`, isso indica que a base mudou — nesse caso use uma tag fixa conhecida
(ex.: `redroid/redroid:16.0.0_64only-250627`) no lugar de `latest` nos dois passos.

### Usar o redroid

```bash
./scripts/run-redroid.sh                           # sobe e espera boot (~35–40 s)
ANDROID_SERIAL=localhost:15555 ./scripts/build-install.sh  # instala preview e abre o app no redroid
./scripts/stop-redroid.sh                          # para limpo e preserva os dados
```

- Os dados do app ficam em `/var/tmp/redroid-anitupi-data` (disco, sobrevive a reboot). Remover
  esse diretório ou usar `docker rm -f anitupi-redroid-test` apaga esse estado.
- **Não rode `scripts/run-emulator.sh` com o redroid ativo** e não deixe AVD oficial e redroid
  conectados ao mesmo tempo sem definir `ANDROID_SERIAL` (`adb` puro daria `more than one device`).
- Waydroid e Tinydroid foram avaliados e **não** fazem parte do ambiente recomendado; não é
  preciso instalar nenhum dos dois.

## 3. Abrir pull request

1. Faça a mudança e rode `./scripts/check.sh` localmente.
2. Valide o fluxo afetado no **AVD oficial `AniTupi`** (`scripts/run-emulator.sh` e
   `scripts/build-install.sh`) e mostre screenshots ao usuário. Só abra PR depois da aprovação.
3. Crie uma branch (`feat/...`, `fix/...`, `docs/...`), commit com mensagem convencional e abra a PR.
4. Aguarde o workflow **CI** (`ktlintCheck` + testes + `lintDebug` + `assembleDebug`) e faça
   **squash merge** após aprovação. Detalhes de release estão no `README.md`.
