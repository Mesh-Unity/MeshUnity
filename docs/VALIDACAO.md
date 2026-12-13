# Validação da entrega 0.2.2

A distribuição contém o APK debug existente, o mesmo APK dentro do ZIP Android e o código-fonte em arquivo separado. O pacote é `org.meshunity.app`, com `versionName 0.2.2` e `versionCode 6`. O keystore de depuração foi excluído do código exportado. Uma compilação com chave gerada em uma instalação limpa terá outra assinatura.

## Verificação da cópia extraída

Da raiz extraída, execute os comandos documentados no [guia de continuidade](CONTINUIDADE.md). A preparação usou `./tools/test-protocol.sh` e `./tools/build-debug.sh` com o SDK 35, Build Tools 35.0.0, o ECJ e o AAR do ONNX Runtime 1.23.2 fornecidos pelas variáveis de ambiente. A íntegra do APK original foi conferida usando `apksigner verify --print-certs` e a igualdade com o membro do ZIP Android usando `cmp`.

Resultado na pasta extraída: 10 suítes JVM passaram e o script do SDK gerou um APK com assinatura v2/v3 verificada. O Gradle Wrapper é uma segunda opção de build.

## Execução Android

O APK existente foi executado em emulador. As [capturas](screenshots/README.md) registram as quatro abas. Testes instrumentados anteriores da mesma versão cobriram identidade, presença, GPS simulado, cópia e compartilhamento de coordenadas e as ações CoT. Os testes JVM simulam o fluxo de sessões. O ensaio de transmissão em rádio físico, os resultados em campo e o download pelo Android do proprietário permanecem pendentes.
