#!/usr/bin/env bash
# Compila uma versão, prepara os arquivos do repositório público e entrega o APK.
# Uso: VERSION_CODE=5 VERSION_NAME=3.1 NOTES_FILE=notas.txt bash release.sh
# notas.txt: uma novidade por linha (sem o marcador).
set -euo pipefail
cd "$(dirname "$0")"
: "${VERSION_CODE:?defina VERSION_CODE}"
: "${VERSION_NAME:?defina VERSION_NAME}"
bash build.sh
mkdir -p repo
cp radar.json repo/radar.json
cp radar.json app/src/main/assets/radar.json
base64 -w 76 radar-ofertas.apk > repo/radar-ofertas.apk.b64
SHA=$(sha256sum radar-ofertas.apk | cut -d' ' -f1)
python3 - "$VERSION_CODE" "$VERSION_NAME" "$SHA" "${NOTES_FILE:-}" <<'PY'
import json, sys, pathlib
code, name, sha, notes_file = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
notes = []
if notes_file and pathlib.Path(notes_file).exists():
    notes = [l.strip().lstrip("•- ").strip() for l in pathlib.Path(notes_file).read_text().splitlines() if l.strip()]
data = {
    "versionCode": int(code),
    "versionName": name,
    "apkUrl": "https://raw.githubusercontent.com/fabriciobomfin/radar-ofertas/main/radar-ofertas.apk.b64",
    "sha256": sha,
    "sizeBytes": pathlib.Path("repo/radar-ofertas.apk.b64").stat().st_size,
    "notes": notes,
}
pathlib.Path("repo/version.json").write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")
print("version.json:", data)
PY
cat > repo/README.md <<'EOF'
# Radar das Ofertas

Dados públicos do monitoramento de ofertas e canal de atualização do aplicativo
Radar das Ofertas (Android).

- `radar.json` — dados do monitoramento que o aplicativo sincroniza.
- `version.json` — versão mais recente do aplicativo e novidades.
- `radar-ofertas.apk.b64` — pacote do aplicativo em base64; o próprio app baixa,
  confere o SHA-256 de `version.json` e instala por cima, sem perder dados.
EOF
cp radar-ofertas.apk "$HOME/workspace/your_files/radar-ofertas-$VERSION_NAME.apk"
cp radar-ofertas.apk "$HOME/workspace/your_files/radar-ofertas.apk"
ls -la repo/ "$HOME/workspace/your_files/radar-ofertas-$VERSION_NAME.apk"
