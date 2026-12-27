# Radar das Ofertas — documentação do projeto

Este documento existe para qualquer pessoa ou IA conseguir continuar o projeto
só com este repositório, sem depender da memória de quem construiu.

## O que é

Aplicativo Android nativo (Java, sem bibliotecas externas) do Fabricio para
acompanhar ofertas low ticket validadas em monitoramento de continuidade
(anúncios do mesmo produto contados dia a dia na Biblioteca de Anúncios da
Meta). O app sincroniza os dados e se atualiza sozinho a partir deste
repositório público no GitHub.

- Pacote: `com.fabricio.radar`
- minSdk 26, targetSdk 34, compileSdk 34
- Versão mais recente publicada: ver `version.json` na raiz (3.3, código 7,
  em 26/12/2026)
- Aparelho de referência do dono: Redmi Note 14 4G com fonte grande do
  sistema. Todo layout precisa caber com fonte grande, sem corte nem
  sobreposição.

## Estrutura deste repositório

- `radar.json` — dados do monitoramento que o app sincroniza (ver formato
  abaixo). É atualizado a cada conferência diária do monitoramento.
- `version.json` — versão mais recente do app: `versionCode`, `versionName`,
  `apkUrl`, `sha256` do APK, `sizeBytes` do download e `notes` (novidades,
  uma por item).
- `radar-ofertas.apk.b64` — o APK da versão atual em base64 (texto), porque
  a publicação automatizada só aceita texto UTF-8. O app baixa, decodifica,
  confere o SHA-256 contra `version.json`, confere pacote e versão maior, e
  instala via PackageInstaller.
- `app/src/main/java/com/fabricio/radar/` — código-fonte completo:
  - `MainActivity.java` — toda a interface (construída em código, sem XML de
    layout): tela inicial, cartões de oferta, busca, ordenação, filtros,
    detalhes, configurações e personalização.
  - `Updater.java` — verificação, download e instalação de atualizações,
    alarme de 6 horas, notificação silenciosa, registro de diagnóstico.
  - `UpdateReceiver.java` — recebe o alarme periódico de verificação.
  - `BootReceiver.java` — reagenda a verificação ao ligar o celular.
- `app/src/main/AndroidManifest.xml`, `app/src/main/res/` — manifesto, ícone
  e estilos.
- `app/src/main/assets/radar.json` — dados do dia 0 embutidos, usados na
  primeira abertura e como reserva sem rede.
- `build.sh` — compila e assina o APK sem Gradle (aapt2 + javac + d8 +
  zipalign + apksigner).
- `release.sh` — compila uma versão e prepara os arquivos de publicação.
- `notas-3.x.txt` — novidades de cada versão, uma por linha.
- `docs/PROJETO.md` — este documento.

## A chave de assinatura (IMPORTANTE)

O arquivo `radar-release.keystore` **não está neste repositório de
propósito**: ele é a identidade do aplicativo. Quem tiver a chave pode
assinar versões que o Android aceita como atualização do app instalado.

- Para uma versão nova instalar **por cima** da instalada, preservando
  personalização, favoritas, anotações e cache, ela precisa ser assinada
  com a **mesma chave** e ter `versionCode` maior.
- A senha da chave é passada por variável de ambiente `KEYSTORE_PASS` ao
  `build.sh`; ela também não fica neste repositório.
- Se a chave se perder, o código continua aqui e dá para compilar, mas a
  versão nova só instala desinstalando a antiga (perde os dados locais).
  Por isso o dono mantém cópia privada da chave fora do GitHub.

## Como compilar

Pré-requisitos: JDK 17 e Android SDK com `build-tools/35.0.0` e
`platforms/android-34` em `$HOME/Android/sdk` (ajuste `SDK`/`BT`/`JAR` no
`build.sh` se o caminho for outro).

```bash
KEYSTORE_PASS=<senha-da-chave> VERSION_CODE=8 VERSION_NAME=3.4 bash build.sh
```

Gera `radar-ofertas.apk` assinado na raiz do projeto.

## Como publicar uma versão nova

```bash
KEYSTORE_PASS=<senha-da-chave> VERSION_CODE=8 VERSION_NAME=3.4 \
  NOTES_FILE=notas-3.4.txt bash release.sh
```

Isso compila, gera `repo/` com `radar.json`, `version.json`,
`radar-ofertas.apk.b64` e `README.md`, e copia o APK para entrega manual se
precisar. Depois publique esses arquivos na branch `main` deste repositório
**junto com o código-fonte atualizado** (`app/`, `build.sh`, `release.sh`,
`notas-*.txt`, `docs/`). Publicar é o que faz os celulares receberem a
versão: o app verifica ao abrir/voltar para a tela e a cada 6 horas, mostra
na tela a pergunta "Nova versão disponível — Atualizar agora / Agora não"
(uma vez por versão; se adiar, só pergunta de novo no dia seguinte), mantém
banner na tela inicial e selo na engrenagem, e manda notificação silenciosa
(importância baixa, sem som, sem interromper outro app ou jogo).

Regras do canal de atualização:

- Nunca publicar `version.json` com `versionCode` menor ou igual ao já
  publicado.
- O app só aceita `apkUrl` dentro deste repositório
  (`https://raw.githubusercontent.com/fabriciobomfin/radar-ofertas/main/`).
- Fora da Play Store, o Android pode pedir uma vez a permissão de o app
  instalar as próprias atualizações e uma confirmação na tela. Não prometer
  instalação 100% silenciosa.

## Formato do `radar.json`

```json
{
  "diaAtual": 0,
  "totalDias": 5,
  "periodo": "25 a 30/12/2026",
  "proximaConferencia": "26/12 às 11h20",
  "resumoDoDia": "texto curto do dia",
  "veredito": "",
  "diario": [{"dia": 0, "data": "2026-12-25", "resumo": "..."}],
  "ofertas": [{
    "id": "identificador-estavel",
    "nome": "Nome da oferta",
    "detalhe": "anunciante · nicho",
    "nota": 88,
    "anunciosProduto": 17,
    "anunciosAnunciante": "texto livre",
    "videos": 17,
    "precoEntrada": "R$9,90",
    "precoCompleto": "R$26,90",
    "checkout": "Cakto",
    "maisAntigo": "34 dias",
    "status": "base | escalando | estavel | caindo | zerou",
    "biblioteca": "https://www.facebook.com/ads/library/...",
    "pagina": "https://...",
    "modelagens": ["..."],
    "riscos": "texto livre",
    "snapshots": [{"dia": 0, "data": "2026-12-25", "anuncios": 17}]
  }]
}
```

Contagem de anúncios é sempre **do mesmo produto**, contada card a card na
Biblioteca — nunca a contagem do anunciante inteiro. A nota considera a
idade do anúncio mais antigo. Sem rede, o app usa o último dado bom em cache
e avisa; nunca inventa sincronização.

## Regras de design e comportamento (pedidos do dono)

- Visual profissional e clean, legível com fonte grande; nada cortado,
  sobreposto ou "fantasma" ao rolar. Opção visual igual às outras é defeito.
- Engrenagem no canto superior direito abre Configurações (personalização
  com prévia ao vivo: tema, cor de destaque, tamanho do texto, densidade,
  cantos, resumo/diário/animações).
- Personalização, favoritas, anotações, marcas pessoais e cache sobrevivem
  a sair/voltar e a atualizar por cima.
- Atualização se detecta sozinha e pergunta na tela; nunca obrigar a entrar
  nas configurações para verificar manualmente.
- Notificação de atualização e de dados novos é silenciosa: nunca espia no
  meio da tela nem interrompe jogo/outro aplicativo.
- Animações e transições suaves, respeitando o interruptor de animações.
- Função que não funciona se conserta ou sai; não anunciar correção como
  fato sem evidência do aparelho.

## Histórico de versões

- 1.x — primeira versão; visual rejeitado pelo dono (poluído, engessado).
- 2.0 (código 3) — visual refeito para fonte grande, cartões enxutos.
- 3.0 (código 4) — visual profissional/clean, engrenagem com configurações e
  personalização com prévia, busca/ordenação/favoritas/anotações e
  atualização dentro do app pelo GitHub.
- 3.1 (código 5) — nota em anel, selo Destaque, filtro por status, dias
  marcados no progresso, notificação de atualização silenciosa.
- 3.2 (código 6) — verificação a cada abertura + diálogo de atualização na
  tela uma vez por versão; refinos de encaixe com fonte grande; animações
  (transição de tela, detalhes, anel da nota, progresso, estrela, ripple).
- 3.4 (código 8) — lotes da mineração diária entram no app: cada oferta
  carrega o campo `lote` (data da mineração) e a lista agrupa por lote,
  mais recente primeiro, sem limite de 10 ofertas. Lote de 26/12/2026
  (10 validadas) incluído junto ao lote original de 25/12 em monitoramento.
- 3.3 (código 7) — 30 melhorias: 10 visuais, 10 de ferramentas (comparar
  duas ofertas, marca pessoal, filtro por nota mínima, ordenar por preço,
  melhor oferta no topo, relatório completo, copiar links, busca ampla,
  aviso de dia novo, expandir/recolher todas) e 10 ajustes (toque longo
  favorita, posição da lista preservada, alvos de toque maiores, tamanho do
  download no diálogo, contraste, copiar diagnóstico, idade dos dados,
  tentar de novo na sincronização, data/hora da anotação, limpar busca sem
  fechar o teclado).

## Regra permanente

Toda versão nova grava neste repositório, na mesma publicação: os arquivos do
canal (`radar.json`, `version.json`, `radar-ofertas.apk.b64`, `README.md`)
**e o código-fonte completo atualizado** (`app/`, `build.sh`, `release.sh`,
`notas-*.txt`, `docs/PROJETO.md`). Assim outra IA, ou o próprio assistente
sem memória do projeto, consegue retomar daqui. A única coisa que nunca vai
para o GitHub é a chave de assinatura e a senha dela.

## Lotes da mineração diária

Cada lote diário de ofertas validadas entra no `radar.json` com `lote` =
 data da mineração, snapshot inicial do dia e status `base`, sem apagar os
lotes anteriores nem os dados de monitoramento. O app lista todas as
ofertas agrupadas por lote (mais recente primeiro).
