# 📥 Baixador: app Android para baixar MP4 e MP3

App Android para baixar **vídeos em MP4** e **áudios em MP3** do **YouTube** e do **Instagram**
(e de centenas de outros sites suportados pelo [yt-dlp](https://github.com/yt-dlp/yt-dlp)),
na melhor qualidade disponível. Tudo roda no próprio celular, sem servidor e sem anúncios.

## Funcionalidades

- **Vídeo MP4** até 4K/8K (o que o vídeo oferecer). O app junta automaticamente o melhor vídeo
  com o melhor áudio. Escolha a resolução: Melhor, 2160p, 1440p, 1080p, 720p…
  - Por padrão já vem marcado **até 1080p**, que gera um arquivo menor e abre em qualquer aparelho.
  - Opção **"Preferir H.264"** (ligada por padrão): o vídeo abre em qualquer galeria, player e no WhatsApp.
- **Áudio MP3** em 320 / 256 / 192 / 128 kbps, com **capa** (miniatura do vídeo, recortada em
  quadrado) e **título/artista** preenchidos.
- **Instagram**: reels, vídeos, posts com vários vídeos (carrossel) e IGTV. Para posts que exigem
  login, entre na sua conta pelo menu ⋮ → *Entrar no Instagram*. O login acontece na página
  oficial do Instagram e o app só guarda o cookie de sessão, no próprio celular.
- **Compartilhar → Baixador**: no app do YouTube/Instagram, toque em *Compartilhar* e escolha o
  Baixador. O link já chega pronto.
- **Downloads em segundo plano**, com notificação de progresso e botão de cancelar. Continuam
  mesmo se você sair do app.
- Arquivos salvos em **`Download/Baixador`**, visíveis na galeria e no player de música.
- **Atualização automática do yt-dlp** (1x por dia) e manual pelo menu. Quando o YouTube muda
  alguma coisa, normalmente basta atualizar.
- Tema claro/escuro e cores dinâmicas (Material You).

## Instalar no celular

1. Baixe o APK:
   - **`app-arm64-v8a-release.apk`** serve para praticamente todos os celulares dos últimos ~8 anos.
   - `app-armeabi-v7a-release.apk` é para celulares muito antigos (32 bits).
   - `app-universal-release.apk` funciona em qualquer um, mas é bem maior.
2. Abra o arquivo no celular. Se o Android pedir, permita **"Instalar apps desconhecidos"** para o
   navegador ou gerenciador de arquivos.
3. Na primeira vez que abrir, o app prepara o motor de download (alguns segundos) e baixa a
   versão mais recente do yt-dlp.

Requer Android 7.0 ou superior.

### Gerar o APK pelo GitHub

O workflow [`baixador-android.yml`](../.github/workflows/baixador-android.yml) compila o app
a cada push que mexe nesta pasta. Também dá para rodar manualmente em **Actions → 📱 Baixador
(APK Android) → Run workflow**. Os APKs ficam em **Artifacts** no final da execução.

## Como usar

1. Copie o link do vídeo ou post (ou use *Compartilhar → Baixador*).
2. Toque em **Colar** e depois em **Buscar**. Aparecem a miniatura, o título e as qualidades disponíveis.
3. Escolha **Vídeo MP4** ou **Áudio MP3** e a qualidade.
4. Toque em **Baixar**. Quando terminar, toque em **Abrir** ou **Compartilhar**.

## Problemas comuns

| Mensagem | O que fazer |
|---|---|
| "O YouTube limitou os pedidos temporariamente" | Menu ⋮ → **Atualizar yt-dlp** e tente de novo em alguns minutos. Trocar de rede (Wi-Fi ↔ dados) também costuma resolver. |
| "O Instagram pediu login para esse conteúdo" | Menu ⋮ → **Entrar no Instagram** e tente de novo. |
| "Esse post não tem vídeo" | O post do Instagram só tem fotos. |
| O vídeo em 4K/2K não abre | Acima de 1080p o YouTube só oferece VP9/AV1. Baixe em 1080p ou use um player como o VLC. |

## Compilar

Requisitos: JDK 17 ou mais recente e Android SDK (platform 36). Com o Android Studio, basta abrir a pasta `baixador-android`.

```bash
cd baixador-android
./gradlew testReleaseUnitTest   # testes
./gradlew assembleRelease       # APKs em app/build/outputs/apk/release/
```

### Assinatura

Sem configuração, o APK de release é assinado com a **chave de debug** da máquina que compilou.
Isso basta para instalar, mas cada máquina tem uma chave diferente: se você instalar um APK
compilado em outro lugar, o Android pede para desinstalar a versão anterior antes.

Para ter sempre a mesma assinatura, crie uma chave e um `keystore.properties` (já está no `.gitignore`):

```bash
keytool -genkeypair -v -keystore baixador.jks -alias baixador -keyalg RSA -keysize 4096 -validity 36500
```

```properties
# baixador-android/keystore.properties
storeFile=/caminho/para/baixador.jks
storePassword=...
keyAlias=baixador
keyPassword=...
```

No GitHub Actions, cadastre os secrets `BAIXADOR_KEYSTORE_BASE64` (saída de `base64 -w0 baixador.jks`),
`BAIXADOR_KEYSTORE_PASSWORD`, `BAIXADOR_KEY_ALIAS` e `BAIXADOR_KEY_PASSWORD`.

## Como funciona

- **Kotlin + Jetpack Compose** (Material 3).
- **[youtubedl-android](https://github.com/JunkFood02/youtubedl-android)** embute no APK um Python,
  o **yt-dlp**, o **ffmpeg** e o **QuickJS**, que o yt-dlp usa para resolver os desafios em
  JavaScript do YouTube.
- **WorkManager** roda os downloads como serviço em primeiro plano.
- **MediaStore** salva os arquivos em `Download/Baixador` sem precisar de permissão de armazenamento (Android 10+).

```
app/src/main/java/com/dzps/baixador/
├── BaixadorApp.kt            inicializa o motor e as notificações
├── engine/
│   ├── YtDlpEngine.kt        init, buscar informações, executar, atualizar o yt-dlp
│   ├── YtDlpArgs.kt          argumentos do yt-dlp para MP4/MP3 (formato, qualidade, capa)
│   ├── MediaInfo.kt          lê o JSON do yt-dlp (título, miniatura, resoluções…)
│   ├── ErrorMessages.kt      traduz erros do yt-dlp para mensagens claras
│   ├── CookieStore.kt        cookies do Instagram (formato cookies.txt)
│   ├── UrlUtils.kt / Settings.kt
├── download/
│   ├── DownloadWorker.kt     download em segundo plano + progresso
│   ├── Downloads.kt          fila (WorkManager) e estado dos downloads
│   ├── MediaSaver.kt         copia para Download/Baixador
│   └── Notifications.kt
└── ui/                       telas em Compose (principal e login do Instagram)
```

## Aviso

Use o app apenas para baixar conteúdo que você tem direito de baixar: seus próprios vídeos,
conteúdo em domínio público ou com licença livre, ou com permissão do autor. Baixar conteúdo de
terceiros pode violar direitos autorais e os termos de uso do YouTube e do Instagram.
