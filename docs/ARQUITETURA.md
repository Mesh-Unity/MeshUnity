# Arquitetura

Há um módulo Android `app`, escrito em Java. `MainActivity` constrói a interface Android nativa e se vincula ao `MeshService`, que mantém uma sessão por protocolo. `RadioSession` negocia com o firmware e traduz suas mensagens. `RadioLink`, `BleProfile`, `RadioPackets` e `Wire` implementam transporte, perfis GATT e enquadramento TCP/serial. O firmware configura a interface LoRa e executa transmissão e roteamento RF.

```mermaid
sequenceDiagram
    participant U as Usuário
    participant A as MainActivity
    participant S as MeshService
    participant D as Store
    participant R as RadioSession e RadioLink
    participant F as Firmware
    U->>A: Envia mensagem
    A->>S: Solicita envio ao contato
    S->>D: Persiste mensagem e fila
    S->>R: Despacha quando a sessão permite
    R->>F: Envia comando por BLE, USB ou TCP
    F-->>R: Confirma aceite ou retorna ACK
    R-->>S: Entrega evento com identificador
    S->>D: Atualiza recibo ou agenda nova tentativa
    S-->>A: Notifica mudança de estado
    A-->>U: Atualiza conversa e tiques
```

- **Mensagens** · `Reliable` implementa recibos opcionais no privado e em grupos cadastrados. `ManagedGroups`, `GroupPacket` e `GroupInvite` implementam convites de uso único, credenciais individuais e revogação. O administrador retransmite o texto por DMs autenticadas pelo rádio. Os tiques distinguem aceitação local de confirmação conforme o modo. Falhas podem gerar nova tentativa na fila; entrega em campo depende da rede e do destinatário.
- **Voz** · `VoiceCapture` e `VoiceAudio` tratam captura e conversão. `Voice` implementa fragmentos Voicetastic v3 e usa `ReedSolomon`. `Pcm` faz reamostragem, corte de silêncio e normalização. `VoiceCodec` lista os codecs do gravador e seus limites. `AudioDecModel` e `AudioDecClip` implementam o AudioDec em ONNX (8 estágios, 6,4 kbps; clipes v1 de 4 estágios continuam aceitos). `LyraModel` e `LyraClip` implementam o Lyra v2 em LiteRT a 3,2 kbps. Meshtastic usa PRIVATE_APP; MeshCore usa transporte privado ou datagramas de canal no Companion 14+. Grupos fechados por convite operam com texto.
- **Contatos e identidade** · `Store` mantém nós, contatos, mensagens, fila, recibos e membros em SQLite. Preferências e configurações de conexão ficam em SharedPreferences. `ContactLink` e `QrCodes` implementam cartões e QR. `MainActivity` combina atividade recente com o estado da sessão para estimar presença. O último RSSI ou SNR pode refletir o último salto. `RadioSession` obtém as chaves que o firmware expõe; o arquivo privado só é salvo pelo seletor do Android, após ação do usuário. `BackupJson` importa histórico e contatos, preservando mensagens existentes.
- **Mapas e GPS** · `OfflineMap` renderiza imagens raster locais e marcadores. `BrazilMaps` consulta WMS de IBGE e SGB e monta pacotes MBTiles por região. A posição do telefone vem do LocationManager com permissão em primeiro plano. O usuário copia ou compartilha coordenadas via Android. `Cot` exporta posição em XML ou envia por multicast na LAN.
- **Falhas** · Configuração incompleta pode disparar nova negociação; os fluxos de descoberta e arquivo informam ausência de dados ou permissões. A fila de mensagens conserva estado de entrega e limita tentativas. Downloads regionais são instalados após validação raster. Sem medições, a interface indica presença ou sinal desconhecidos.

Consulte [permissões e requisitos](../README.md) e [instruções de build](CONTINUIDADE.md).
