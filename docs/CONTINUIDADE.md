# Continuidade do Mesh Unity 0.2.2

Comece pelo [README](../README.md), pela [arquitetura](ARQUITETURA.md) e pela [validação](VALIDACAO.md). Veja o [roadmap](../ROADMAP.md) antes de planejar alterações. O aplicativo Android usa rádios externos Meshtastic e MeshCore para texto, voz, contatos e posição. Esta entrega inclui a cópia integral do código disponível e a documentação de transferência. A pasta recebida não tinha repositório Git, branch, tags ou commits disponíveis. Por isso, todo o conteúdo exportado, inclusive a documentação e as capturas acrescentadas na preparação, está disponível como uma cópia direta da árvore. Não foram encontrados submódulos ou ponteiros LFS.

## Ambiente e comandos

Abra a pasta que contém `settings.gradle` no Android Studio. Use JDK 17+, Gradle Wrapper 8.14.3, Android Gradle Plugin 8.9.2, SDK 35 e Build Tools 35.0.0. Configure o SDK pelo Android Studio ou por `ANDROID_HOME`. O Gradle baixa o plugin e o ONNX Runtime 1.23.2. O ZXing 3.5.3 já está em `app/libs`.

```sh
./gradlew :app:assembleDebug
./tools/test-protocol.sh
```

O primeiro comando gera `app/build/outputs/apk/debug/app-debug.apk`. Os testes JVM cobrem protocolo e sessões simuladas. As opções `MESH_UNITY_ECJ_JAR` e `MESH_UNITY_ORT_AAR` permitem fornecer o compilador e o runtime previamente baixados ao compilar pelo SDK com `./tools/build-debug.sh`. Esse script usa `ANDROID_SDK_ROOT` e grava em `dist/`. O modelo opcional de voz é distribuído separadamente e deve ser importado conforme o [guia de uso](USO.md).

## Pontos de entrada

Todos os arquivos Java a seguir estão em `app/src/main/java/org/meshunity/app/`.

- Interface, contatos, mapa e ajustes: `MainActivity.java`, `Store.java`, `OfflineMap.java` e `BrazilMaps.java`.
- BLE, USB, TCP e sincronização: `RadioLink.java`, `BleProfile.java`, `RadioSession.java` e `MeshService.java`.
- Mensagens e grupos: `Reliable.java`, `ManagedGroups.java`, `GroupInvite.java` e `GroupPacket.java`.
- Voz: `VoiceCapture.java`, `VoiceAudio.java`, `Voice.java`, `Pcm.java`, `VoiceCodec.java`, `AudioDecModel.java`, `AudioDecClip.java`, `LyraModel.java` e `LyraClip.java`.

O serviço mantém as sessões de rádio separadas. Os rádios e seus firmwares fazem o encaminhamento LoRa. Os recibos de aplicativo e a retransmissão gerenciada dependem de suporte nos participantes. O README e a arquitetura descrevem o comportamento observado. Causas de eventuais falhas de RF precisam ser confirmadas com logs e equipamentos reais.

## Próxima versão

1. Crie o repositório privado e registre esta árvore como primeiro commit. O README deve aparecer na raiz.
2. Rode os testes e compile a partir de um checkout vazio. Confirme texto, voz, identidade e mapas no emulador.
3. Execute em bancada os cenários do roadmap com dois rádios de cada protocolo. Registre firmware, transporte, perda e resultados de entrega. Faça os testes de campo depois.
4. Atualize versão e código de versão em `app/build.gradle` e `tools/build-debug.sh`, registre as mudanças e gere o APK. Preserve o pacote e use a mesma chave quando precisar atualizar uma instalação existente. O proprietário deve manter o keystore original e as senhas por canal seguro, fora do Git e de conversas. Forneça certificado público para comparação via `apksigner verify --print-certs`. O APK histórico usa assinatura de depuração. Para distribuição futura, defina e guarde uma chave de lançamento.

## Prompt inicial

> Este é o Mesh Unity Android 0.2.2. Leia README.md, docs/CONTINUIDADE.md, docs/ARQUITETURA.md, docs/VALIDACAO.md e ROADMAP.md. Confira a árvore, execute os testes e compile antes de alterar o comportamento. Preserve a interoperabilidade com ambos os rádios. Distinga testes de protocolo, execução no Android e testes com rádio físico. Planeje a próxima mudança com um critério de conclusão verificável.
