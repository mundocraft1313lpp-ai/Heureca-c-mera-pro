# Heureca Camera Pro 1.0.0-alpha01

Câmera Android nativa independente, em Java 17 / Camera2. Perfil inicial para Redmi Note 9 merlinnfc (M2003J15SC, Android 12). Não usa código proprietário da Google ou Apple.

## Build
O workflow Build Heureca Camera Pro roda em push para main/master ou manualmente em Actions. Baixe o artifact Heureca-Camera-Pro-debug e extraia app-debug.apk. O workflow instala Gradle 8.7 diretamente, sem depender de um wrapper JAR ausente. Não há chave de assinatura release; o APK é de teste (debug).

## Foto normal
- Captura JPEG Camera2: traseira 4000 × 2992; frontal 4096 × 3072; ultrawide 3264 × 2448 se ID 21 acessível. Seleção valida tamanhos disponíveis na API; não depende de wm size, densidade ou resolução da tela.
- Preview separado e menor; bitmap final sem redimensionamento, qualidade JPEG 100 (compressão com perdas ainda existe).
- XML `app/src/main/assets/heureca_merlinnfc.xml` lido ao abrir cada lente; curva tonal, saturação, nitidez adaptativa e redução leve de ruído em uma única foto. Não é calibração medida nem HDR multiquadro. Sem filtros de embelezamento.
- Fotos em DCIM/Heureca via MediaStore; preserva orientação EXIF e alguns dados da captura. Se processamento falhar, salva JPEG original.
- Sem root, Shizuku, internet ou permissões de armazenamento.

## Limites e testes
Não compilado nem executado neste ambiente. CI deve confirmar assembleDebug/lintDebug. Testar abertura, captura, orientação e retorno após suspensão, cada lente, memória e comparação com câmera original. Perfil inicial sujeito a ajuste com amostras reais. HDR multiquadro, RAW/DNG, 48 MP proprietário e vídeo não implementados. O sensor principal anuncia 48 MP via extensão privada, mas JPEG padrão de 12 MP. Não garante resultado idêntico ao iPhone. A lente ultrawide pode ser bloqueada para apps externos.
