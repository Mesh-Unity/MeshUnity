# Mesh Unity

Cliente Android experimental para quem usa rádios **Meshtastic** e **MeshCore Companion**. Permite operar os dois protocolos na mesma sessão, conversar, enviar voz, visualizar nós no mapa e consultar o estado dos contatos. O telefone se conecta aos rádios por BLE, USB ou TCP. Os rádios e seus firmwares fazem a transmissão LoRa.

**Versão do código** · Build 93 (`versionCode 93`, pacote `org.meshunity.app`). O APK disponível é uma compilação de depuração. A presença é estimada por atividade recente. O alcance, a entrega de voz e a recuperação após perdas ainda precisam ser confirmados em campo.

## Comece aqui

- **Instalar** · Baixe o APK original ou extraia-o do ZIP Android da entrega. Abra-o no Android e autorize o instalador da origem quando o sistema solicitar. Para atualizar uma instalação existente, o Android exige o mesmo identificador e certificado de assinatura.
- **Compilar** · Use Android Studio ou JDK 17+, Android SDK 35 e Build Tools 35.0.0. Na raiz, execute `./gradlew :app:assembleDebug`. No Windows, use `gradlew.bat :app:assembleDebug`. O APK fica em `app/build/outputs/apk/debug/`. O [guia de continuidade](docs/CONTINUIDADE.md) descreve também a compilação pelo SDK e os testes de protocolo.

## Requisitos e operação

- **Android 8.0 ou superior** (API 26). O SDK de destino é 34. O mapa e o histórico local podem ser abertos sem rádio.
- **Radiofrequência** · Rádio Meshtastic ou MeshCore com firmware Companion e configuração LoRa compatível com a rede. Voz em canal MeshCore requer Companion protocolo 14+. Os grupos fechados por convite dependem do rádio administrador para distribuir texto.
- **Conexão** · BLE com permissões de busca e conexão nas versões recentes do Android. Em versões até 30, a busca usa permissão de localização. USB requer Android Host/OTG e interface CDC-ACM ou CP210x. TCP exige um rádio ou ponte serial acessível com enquadramento compatível.
- **Permissões** · Microfone para voz, localização para a posição do telefone, acesso concedido pelo seletor Android para importar/exportar e notificações para indicar a sessão de rádio conforme a versão do sistema. Downloads de mapas exigem internet na preparação. Os codecs AudioDec e Lyra exigem o pacote do modelo importado nos aparelhos participantes.

## Telas

| Conversas privadas | Mapa e localização |
| --- | --- |
| <img src="docs/screenshots/0.2.2-conversas.png" alt="Conversas de demonstração" width="220"> | <img src="docs/screenshots/0.2.2-mapa.png" alt="Mapa com nó simulado" width="220"> |

Veja também as [capturas de rádios e ajustes](docs/screenshots/README.md).

## Estrutura do projeto

| Pasta | Função |
| --- | --- |
| `app/src/main/java/org/meshunity/app/` | Interface, serviço de rádio, protocolos, voz, mapas e armazenamento. |
| `app/src/main/res/` | Recursos Android, ícones e temas. |
| `app/libs/` e `app/src/main/resources/` | Biblioteca local ZXing e avisos de terceiros. |
| `gradle/wrapper/` | Gradle Wrapper para compilar a partir da raiz. |
| `tools/` | Compilação por SDK e testes JVM. |
| `tests/` | Testes de protocolo e simuladores de rádios TCP. |
| `docs/` | Guia de uso, arquitetura, procedência e transferência do projeto. |

[Guia de uso](docs/USO.md) · [Arquitetura](docs/ARQUITETURA.md) · [Fontes e licenças](docs/FONTES.md) · [Histórico](CHANGELOG.md) · [Roadmap](ROADMAP.md) · [Continuidade](docs/CONTINUIDADE.md)

O código está licenciado sob [GPL-3.0-only](LICENSE). O Codec2, compilado junto do app, segue LGPL-2.1; os modelos Lyra v2 são um arquivo separado sob Apache 2.0.
