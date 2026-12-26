# Radar das Ofertas

Aplicativo Android do Fabricio para acompanhar ofertas low ticket validadas
em monitoramento de continuidade. Este repositório guarda **tudo** do
projeto: os dados, o canal de atualização e o código-fonte completo, para
qualquer pessoa ou IA conseguir continuar daqui.

- `radar.json` — dados do monitoramento que o aplicativo sincroniza.
- `version.json` — versão mais recente do aplicativo e novidades.
- `radar-ofertas.apk.b64` — pacote do aplicativo em base64; o próprio app
  baixa, confere o SHA-256 de `version.json` e instala por cima, sem perder
  dados. Ele detecta a atualização sozinho e pergunta na tela se quer
  atualizar.
- `app/` — código-fonte completo (Java, sem bibliotecas externas).
- `build.sh` / `release.sh` — compilar sem Gradle e publicar uma versão.
- `docs/PROJETO.md` — documentação completa: arquitetura, formato dos
  dados, como compilar/publicar, regras de design e histórico de versões.
  **Comece por ela.**

A chave de assinatura (`radar-release.keystore`) e a senha dela ficam fora
do GitHub de propósito: são a identidade do aplicativo. Sem a mesma chave,
uma versão nova não instala por cima da instalada.
