# Tomate Display Lab 0.1 — experimental

**Projeto fonte, não APK compilado.** Não foi possível executar a compilação no ambiente de criação (SDK e Gradle ausentes; rede indisponível). Não foi testado em Android nem na MTM-1118. Não é driver oficial.

O instalador Windows enviado é um executável PE32 chamado AicUsbDisplay Setup. O relatório PnP indica ArtInChip 33C3:0E02, interface 00. O protocolo usado é uma implementação em Java baseada nas especificações públicas de outro monitor com o mesmo VID/PID; isso não garante compatibilidade com o firmware da Tomate. A resolução é consultada no dispositivo em vez de fixada em 1280×800. Apenas modo JPEG está implementado. Nenhuma alteração de firmware é feita.

## Gerar o APK

**Android Studio:** extraia o ZIP, abra esta pasta (a que contém settings.gradle), instale o SDK API 35 quando solicitado, sincronize Gradle e use Build > Generate App Bundles or APKs > Generate APKs (o nome pode variar). Se necessário configure Gradle 8.9 e JDK 17. O projeto não inclui wrapper Gradle; também pode ser compilado via `gradle :app:assembleDebug` com Gradle 8.9 instalado. Saída: `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub Actions (sem Android Studio):** crie um repositório vazio, extraia o ZIP e envie seu conteúdo inteiro, incluindo a pasta oculta `.github/workflows/build.yml`, para a raiz do repositório. Vá em Actions > Gerar APK experimental > Run workflow. Depois de uma execução bem-sucedida, baixe o artefato Tomate-Display-Lab-APK e extraia o APK. O workflow usa o SDK e Gradle oficiais para compilar uma versão debug assinada automaticamente. Se o repositório for criado com outra branch, execute manualmente. Não envie seus instaladores originais nem seu diagnóstico pessoal: eles não são necessários.

## Testar

1. Conecte a mesa ao celular com USB OTG/cabo de dados. Se precisar, use hub OTG alimentado apropriado. Se o Android não enumerar o controlador, o app não poderá transmitir nada.
2. Abra o app. Clique em Listar USB. O ID esperado é 33C3:0E02 (0ED1:7821 é caneta, não vídeo).
3. Leia os parâmetros. Autorize acesso USB. Se o formato não for JPEG 0x10, pare e copie o diagnóstico.
4. Envie uma imagem de teste. Confirme visualmente as barras coloridas. Se travar, desconecte e reconecte a mesa; não instale firmware.
5. Espelhe a tela. Autorize a captura do Android, preferencialmente tela inteira. Comece com qualidade 60 e limite de 12 FPS, reduza se necessário. O serviço mantém uma notificação. Volte ao app para parar. O áudio, toque e caneta não são transmitidos; apps com conteúdo protegido podem aparecer pretos.

O código não declara permissão de internet e não grava capturas. A imagem é processada localmente e enviada pela interface USB de vídeo. O limite de FPS não é garantia de desempenho. O diagnóstico de leitura não envia dados de vídeo; a autenticação ocorre somente ao testar a imagem ou espelhar.

Referências técnicas:
- https://github.com/xormal/eM3499-Monitor/blob/test/docs/en/protocol.md
- https://github.com/xormal/eM3499-Monitor/blob/test/src/em3499_monitor/display.py (chave pública RSA do fabricante e protocolo de autenticação)
- https://github.com/hevnsnt/artinchip-linux
