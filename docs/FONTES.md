# Fontes e atribuições

| Fonte | Uso verificado | Versão e licença ou atribuição |
| --- | --- | --- |
| [Android SDK](https://developer.android.com/tools/releases/platforms) | APIs nativas em `app/src/main`. | Compile SDK 35, target 34, mínimo 26. Termos do Android SDK. |
| [Gradle](https://gradle.org/releases/) e [Android Gradle Plugin](https://developer.android.com/build/releases/gradle-plugin) | Wrapper e build. | Gradle 8.14.3 e AGP 8.9.2. Apache-2.0. |
| [ZXing](https://github.com/zxing/zxing) | QR; JAR em `app/libs`. | Core 3.5.3, Apache-2.0. Aviso local incluído. |
| [Codec2](https://github.com/drowe67/codec2) | Codificação de voz em `Codec2` e `Codec2Clip`; código-fonte (modos 1300 e 700C) em `app/src/main/jni/codec2`, compilado pelo NDK. | 1.2.0, LGPL-2.1 (arquivo `COPYING` junto do código). Tabelas de quantização geradas dos arquivos originais. |
| [Lyra](https://github.com/google/lyra) | Modelos TFLite do Lyra v2 1.3.2 em `LyraModel`; pacote separado. | Apache 2.0; modelos sem alterações. |
| [Mimi](https://huggingface.co/kyutai/mimi) (Kyutai) | Codec de voz experimental em `MimiModel` e `MimiClip`, a partir da [conversão LiteRT da litert-community](https://huggingface.co/litert-community/Mimi); pacote separado `mimi.zip`, fora do APK. | CC-BY-4.0. Grafos sem alterações; `mimi_rvq.bin` cortado para as projeções e os 8 primeiros livros de código (1,1 kbps). |
| [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) | Ampliação 4× das imagens recebidas em `UpscaleModel` (modelo General x4v3 / SRVGGNetCompact, convertido para TFLite pelo [Qualcomm AI Hub](https://huggingface.co/qualcomm/Real-ESRGAN-General-x4v3)); arquivo importado pelo usuário, fora do APK. | BSD-3-Clause; modelo sem alterações. |
| [LiteRT](https://github.com/google-ai-edge/LiteRT) | Inferência do Lyra, do Mimi e do Real-ESRGAN no telefone. | `com.google.ai.edge.litert:litert:1.4.2`, Apache 2.0. |
| [Meshtastic protobufs](https://github.com/meshtastic/protobufs) | Referência de campos em `RadioSession` e `RadioPackets`. | Esquema implementado manualmente; revisão upstream exata a confirmar. |
| [MeshCore Companion](https://github.com/meshcore-dev/MeshCore/blob/main/docs/companion_protocol.md) | Protocolo implementado em `RadioSession`. | Companhia protocolo 14+ para voz em canais; revisão documental exata a confirmar. |
| [Voicetastic v3](https://github.com/voicetastic/voicetastic-core/wiki/Voice-Protocol) | Especificação de fragmentos em `Voice`. | v3; termos de código upstream a confirmar. |
| [OpenAndroMaps](https://www.openandromaps.org/en/downloads/general-maps) e [OpenStreetMap](https://www.openstreetmap.org/copyright) | Pacotes raster e atribuição em `OfflineMap`. Link compartilhável de posição em `MainActivity`. | Créditos aos provedores e contribuidores OSM. Dados OSM sob ODbL. |
| [IBGE BC250](https://www.ibge.gov.br/geociencias/todos-os-produtos-geociencias/15759-brasil.html) e [SGB OGC](https://opendata.sgb.gov.br/pages/servicos-ogc/) | Cartografia e geodiversidade consultadas em `BrazilMaps`. | BC250 2025, geodiversidade 1:1.000.000. Créditos IBGE e SGB conforme fonte. |
| Ícones e emblema | Recursos locais em `app/src/main/res`. | Origem externa a confirmar. A interface usa a tipografia do Android. |
| Capturas | Imagens do aplicativo executado. | Versões e dados descritos nas [legendas](screenshots/README.md). |

[MeshApp](https://github.com/smikme/meshapp), [Reticulous](https://github.com/reticulous), [MeshCore Open TAK](https://github.com/jade-on-mesh/meshcore-open-tak) e [Organic Maps](https://github.com/organicmaps/organicmaps) foram indicados como referências. A árvore atual não comprova que seus projetos tenham sido incorporados como dependências. O código Mesh Unity é GPL-3.0-only.
