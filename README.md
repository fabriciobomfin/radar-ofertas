# Radar das Ofertas

Dados públicos do monitoramento de ofertas e canal de atualização do aplicativo
Radar das Ofertas (Android).

- `radar.json` — dados do monitoramento que o aplicativo sincroniza.
- `version.json` — versão mais recente do aplicativo e novidades.
- `radar-ofertas.apk.b64` — pacote do aplicativo em base64; o próprio app baixa,
  confere o SHA-256 de `version.json` e instala por cima, sem perder dados.
