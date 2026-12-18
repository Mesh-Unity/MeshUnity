<p align="center"><img src="docs/images/banner.png" alt="Mesh Unity: Meshtastic + MeshCore in one Android app" width="860"></p>

<p align="center">
  <a href="https://github.com/Mesh-Unity/MeshUnity/releases/latest"><b>Download the APK / Baixar o APK</b></a> ·
  <a href="#english">English</a> ·
  <a href="#português">Português</a> ·
  <a href="#support--apoie-o-mesh-unity">Support / Apoie</a>
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.meshunity.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FMesh-Unity%2FMeshUnity%22%2C%22author%22%3A%22Mesh-Unity%22%2C%22name%22%3A%22Mesh%20Unity%22%7D"><img src="docs/images/badge-obtainium.png" alt="Get it on Obtainium" height="48"></a>
</p>

<p align="center"><b>Watch the app in action / Veja o app funcionando</b> (2:27, narração em português)</p>

https://github.com/user-attachments/assets/01c8e15f-7dbc-4bf8-8b4c-75059d610044

---

## English

**Mesh Unity** is a free, open-source Android app for people who use **LoRa** mesh radios. It talks to **Meshtastic** and **MeshCore** radios **at the same time**, in one session, with both networks side by side: text, voice, pictures, groups, contacts, map and settings, all without internet, SIM card or cell towers.

### Why Mesh Unity

**LoRa** is a long-range, low-power radio technology. With a small radio, a simple antenna and a little battery, a message can travel for kilometres, with no internet and no carrier. On top of LoRa two big mesh networks grew:

- **Meshtastic**, the most popular one, where every radio repeats messages to its neighbours.
- **MeshCore**, which uses dedicated repeaters and routes to reach farther with less traffic.

The two networks do not talk to each other, and each one has its own app. Mesh Unity connects a Meshtastic radio and a MeshCore radio at the same time and brings both networks into a single screen. It can even bridge messages between them.

### What makes it different

| | |
| --- | --- |
| **Two networks, one app** | A Meshtastic radio and a MeshCore radio connected together. The header shows a card for each radio, with battery, voltage and activity. |
| **Hybrid tab** | Direct messages and groups from both networks in one list, besides one tab per network. |
| **Voice over LoRa** | Hold to record, review, send. **Codec2** (1300 and 700C, built in) and optional **Lyra v2**. Voice travels in Voicetastic v3 fragments with parity and selective resend, and is confirmed only after the whole clip arrives. Works on both networks. |
| **Pictures over LoRa** | Photos are shrunk to 1–3.4 KB (WebP, grayscale by default), sent in fragments with a blurred preview first, and **enlarged 4× on the receiving phone by on-device AI** (Real-ESRGAN, no internet). |
| **Delivery you can see** | Every message shows signal (RSSI/SNR), hops and delivery receipts. Voice and pictures show a progress bar with steps, time left and retries. Tap a message to see its path on the map. |
| **Closed groups by invite** | One-time link or QR code (valid for 24 h), owner, admins and members, and each message encrypted for each member (AES-CTR + HMAC). |
| **Map with 40,000+ nodes** | Your radios' nodes plus the public Meshtastic (meshmap.net) and MeshCore (map.meshcore.dev) maps, clustered. Five styles, filters, routes, and **offline areas** you can download, export and import. |
| **Location sharing** | Send your location in any chat, or let the radio announce your position to the mesh (phone GPS or radio GPS). |
| **Network bridge** | Optional: links a Meshtastic channel to a MeshCore channel, both ways, with loop protection. |
| **Contacts** | Nodes heard on the mesh show up on their own. Add people by public key, link or QR code, keep favourites, see estimated presence and last signal. |
| **Settings per radio** | One tab per radio and one for the app: LoRa, power profiles, radio and phone battery, LED/buzzer alerts, security, detected hardware. One search finds any option in all tabs. |
| **Connect your way** | Each radio by Bluetooth (BLE), USB (OTG) or Wi-Fi/TCP, independently. |
| **Support by Pix** | Settings → About shows the project's Pix QR code, copies the key and opens the bank app you choose. |
| **More** | ATAK (CoT XML and UDP multicast), backup and restore, light and dark themes, notifications per radio. |

### Screenshots

| Hybrid chats | Voice and AI-enlarged picture | Hybrid groups |
| :---: | :---: | :---: |
| <img src="docs/images/hybrid-chats-dark.png" width="240" alt="Hybrid chat list, dark theme"> | <img src="docs/images/voice-and-image-dark.png" width="240" alt="Codec2 and Lyra voice messages and a picture enlarged by AI"> | <img src="docs/images/hybrid-groups.png" width="240" alt="Groups from both networks in one list"> |
| **Message actions** | **Closed group** | **Contacts** |
| <img src="docs/images/message-menu.png" width="240" alt="Reactions, reply, pin, forward"> | <img src="docs/images/closed-group.png" width="240" alt="Closed group details with invite link and roles"> | <img src="docs/images/contacts.png" width="240" alt="Discovered contacts and add contact"> |
| **Map** | **Share location** | **Connections** |
| <img src="docs/images/map.png" width="240" alt="Map with local and online nodes"> | <img src="docs/images/share-location-dark.png" width="240" alt="Share location dialog"> | <img src="docs/images/connections.png" width="240" alt="Bluetooth, Wi-Fi or USB for each radio"> |
| **Settings** | **Network bridge** | **About** |
| <img src="docs/images/settings.png" width="240" alt="Settings per radio"> | <img src="docs/images/bridge.png" width="240" alt="Bridge between a Meshtastic and a MeshCore channel"> | <img src="docs/images/about.png" width="240" alt="About screen"> |

The app is in Brazilian Portuguese. Radio names in the screenshots are blurred.

### Install

1. Download the latest APK from [Releases](https://github.com/Mesh-Unity/MeshUnity/releases/latest).
2. Open it on the phone and allow installing from that source when Android asks.
3. From Build 111 on, every APK is signed with the project's own key. To update, install the new APK over the old one, or use the update notice inside the app: it checks the file's SHA-256 against the `.apk.sha256` published with it and refuses an APK signed with another key.
4. **Coming from Build 110 or older** (signed with a debug key): export a backup in the app, uninstall the old version, install Build 111 and restore the backup. This is needed once.

Signing certificate SHA-256 (check with `apksigner verify --print-certs`):
`1B:AA:82:74:BC:27:67:E8:3F:81:1C:40:0F:F4:94:F6:17:6C:DF:84:C6:5B:6D:BF:E4:B6:9F:0B:1C:E1:B9:F0`

#### Automatic updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from GitHub Releases and warns you when a new build comes out. Every new build of Mesh Unity is published as a release with the APK, so Obtainium always finds it.

- **One tap:** on the phone, with Obtainium installed, tap the **Get it on Obtainium** badge at the top of this page and confirm.
- **By hand:** in Obtainium, tap **Add App**, paste `https://github.com/Mesh-Unity/MeshUnity` and tap **Add**.

Obtainium reads the version from the release tag (`build-93`) and matches it with the version shown by the app (`Build 93`), so it knows when you are up to date. If you already installed Mesh Unity by hand, Obtainium detects it and only offers newer builds.

The APK is signed with this certificate (SHA-256), the same on every build: `ED:24:EE:77:E4:CA:A1:7B:2C:82:F0:86:2A:A6:65:EA:DB:A9:86:7E:86:40:5B:D5:12:61:C7:53:8C:D2:09:04`

### Requirements

- **Android 8.0 or newer** (API 26). The map and local history work without a radio.
- **Radios:** a Meshtastic radio and/or a MeshCore radio with **Companion** firmware, with LoRa settings that match your local network. Voice in MeshCore channels needs Companion protocol 14+.
- **Permissions:** Bluetooth, microphone (voice), location (your position and, on old Android, BLE scanning), notifications.
- **Optional models**, imported in Settings: Lyra v2 (voice at 3.2 kbps) and Real-ESRGAN General x4v3 (AI picture enlargement). Both files come attached to every [release](https://github.com/Mesh-Unity/MeshUnity/releases/latest), next to the APK, with a `LEIA-ME.txt` on how to install them. See also the [usage guide](docs/USO.md) (Portuguese).

### Build from source

Use Android Studio, or JDK 17+, Android SDK 35 and Build Tools 35.0.0. From the project root run `./gradlew :app:assembleDebug` (Windows: `gradlew.bat :app:assembleDebug`). The APK is written to `app/build/outputs/apk/debug/`. Protocol tests: `tools/test-protocol.sh` or `tools/test-protocol.ps1`. Translation check: `python tools/check-strings.py`.

### Status

Mesh Unity is experimental and under active development, tested with real Meshtastic and MeshCore radios. Range, voice delivery and recovery after losses still need more field testing. See the [changelog](CHANGELOG.md) and the [roadmap](ROADMAP.md).

---

## Português

O **Mesh Unity** é um app Android gratuito e de código aberto para quem usa rádios mesh **LoRa**. Ele fala com rádios **Meshtastic** e **MeshCore** **ao mesmo tempo**, numa sessão só, com as duas redes lado a lado: texto, voz, fotos, grupos, contatos, mapa e ajustes, tudo sem internet, sem chip e sem torre de celular.

### Por que o Mesh Unity

O **LoRa** é uma tecnologia de rádio de longo alcance e baixíssimo consumo. Com um rádio pequeno, uma antena simples e uma bateria pequena, a mensagem viaja quilômetros, sem internet e sem operadora. Sobre o LoRa nasceram duas grandes redes mesh:

- O **Meshtastic**, a mais popular, onde cada rádio repete as mensagens para os vizinhos.
- O **MeshCore**, que usa repetidores dedicados e rotas para ir mais longe com menos tráfego.

As duas redes não se falam, e cada uma tem o seu próprio aplicativo. O Mesh Unity conecta um rádio Meshtastic e um rádio MeshCore ao mesmo tempo e junta as duas redes numa tela só. Ele ainda pode fazer a ponte de mensagens entre elas.

### O que ele tem de único

| | |
| --- | --- |
| **Duas redes, um app** | Um rádio Meshtastic e um rádio MeshCore conectados juntos. O topo mostra um cartão por rádio, com bateria, tensão e atividade. |
| **Aba Híbrido** | Mensagens diretas e grupos das duas redes numa lista só, além de uma aba para cada rede. |
| **Voz pelo LoRa** | Segure para gravar, revise e envie. **Codec2** (1300 e 700C, embutido) e **Lyra v2** opcional. A voz vai em fragmentos Voicetastic v3 com paridade e reenvio seletivo, e só é confirmada quando o áudio inteiro chega. Funciona nas duas redes. |
| **Fotos pelo LoRa** | A foto é reduzida para 1 a 3,4 KB (WebP, tons de cinza por padrão), vai em fragmentos com uma prévia borrada primeiro e é **ampliada 4 vezes no celular que recebe, por IA no próprio aparelho** (Real-ESRGAN, sem internet). |
| **Entrega à vista** | Toda mensagem mostra sinal (RSSI/SNR), saltos e confirmação de entrega. Voz e fotos têm barra de progresso com etapas, tempo restante e tentativas. Toque na mensagem para ver o trajeto no mapa. |
| **Grupos fechados por convite** | Link ou QR code de uso único (válido por 24 h), dono, administradores e membros, e cada mensagem cifrada para cada membro (AES-CTR + HMAC). |
| **Mapa com mais de 40 mil nós** | Os nós dos seus rádios junto com os mapas públicos do Meshtastic (meshmap.net) e do MeshCore (map.meshcore.dev), agrupados. Cinco estilos, filtros, rotas e **áreas off-line** para baixar, exportar e importar. |
| **Compartilhar localização** | Envie sua localização em qualquer conversa, ou deixe o rádio anunciar sua posição na malha (GPS do celular ou do rádio). |
| **Ponte entre redes** | Opcional: liga um canal Meshtastic a um canal MeshCore, nos dois sentidos, sem criar ciclos. |
| **Contatos** | Os nós ouvidos na malha aparecem sozinhos. Adicione alguém por chave pública, link ou QR code, guarde favoritos e veja a presença estimada e o último sinal. |
| **Ajustes por rádio** | Uma aba para cada rádio e uma para o app: LoRa, perfis de energia, bateria do rádio e do celular, avisos por LED e buzzer, segurança, hardware detectado. Uma busca encontra qualquer opção nas três abas. |
| **Conexão do seu jeito** | Cada rádio por Bluetooth (BLE), USB (OTG) ou Wi-Fi/TCP, de forma independente. |
| **Apoio por Pix** | Em Ajustes → Sobre, o QR Code Pix do projeto, a chave para copiar e a abertura do app do banco que você escolher. |
| **E mais** | ATAK (XML CoT e multicast UDP), backup e restauração, temas claro e escuro, notificações por rádio. |

### Telas

As capturas estão na [seção em inglês](#screenshots). O app é em português do Brasil, e os nomes dos rádios estão desfocados.

### Instalar

1. Baixe o APK mais recente em [Releases](https://github.com/Mesh-Unity/MeshUnity/releases/latest).
2. Abra no celular e autorize a instalação dessa origem quando o Android pedir.
3. Desde a Build 111, cada APK é assinado com a chave própria do projeto. Para atualizar, instale o APK novo por cima do antigo ou use o aviso de nova versão no app: ele confere o SHA-256 do arquivo com o `.apk.sha256` publicado junto e recusa um APK assinado com outra chave.
4. **Vindo da Build 110 ou anterior** (assinadas com chave de depuração): exporte um backup no app, desinstale a versão antiga, instale a Build 111 e restaure o backup. Isso é preciso uma única vez.

SHA-256 do certificado de assinatura (confira com `apksigner verify --print-certs`):
`1B:AA:82:74:BC:27:67:E8:3F:81:1C:40:0F:F4:94:F6:17:6C:DF:84:C6:5B:6D:BF:E4:B6:9F:0B:1C:E1:B9:F0`

#### Atualização automática com o Obtainium

O [Obtainium](https://github.com/ImranR98/Obtainium) instala apps direto dos Releases do GitHub e avisa quando sai uma build nova. Cada nova build do Mesh Unity é publicada como release com o APK, então o Obtainium sempre a encontra.

- **Com um toque:** no celular, com o Obtainium instalado, toque no selo **Get it on Obtainium** no topo desta página e confirme.
- **Manualmente:** no Obtainium, toque em **Adicionar**, cole `https://github.com/Mesh-Unity/MeshUnity` e confirme.

O Obtainium lê a versão na tag do release (`build-93`) e a compara com a versão mostrada pelo app (`Build 93`), então sabe quando você está em dia. Se você já instalou o Mesh Unity à mão, o Obtainium o reconhece e só oferece builds mais novas.

O APK é assinado com este certificado (SHA-256), o mesmo em todas as builds: `ED:24:EE:77:E4:CA:A1:7B:2C:82:F0:86:2A:A6:65:EA:DB:A9:86:7E:86:40:5B:D5:12:61:C7:53:8C:D2:09:04`

### Requisitos

- **Android 8.0 ou superior** (API 26). O mapa e o histórico local funcionam sem rádio.
- **Rádios:** um rádio Meshtastic e/ou um rádio MeshCore com firmware **Companion**, com a configuração LoRa da sua rede. Voz em canal MeshCore exige Companion protocolo 14+.
- **Permissões:** Bluetooth, microfone (voz), localização (sua posição e, em Androids antigos, a busca BLE) e notificações.
- **Modelos opcionais**, importados em Ajustes: Lyra v2 (voz a 3,2 kbps) e Real-ESRGAN General x4v3 (ampliação de imagens por IA). Os dois arquivos vêm anexados a todo [release](https://github.com/Mesh-Unity/MeshUnity/releases/latest), junto do APK, com um `LEIA-ME.txt` explicando a instalação. Veja também o [guia de uso](docs/USO.md).

### Compilar

Use o Android Studio, ou JDK 17+, Android SDK 35 e Build Tools 35.0.0. Na raiz, execute `./gradlew :app:assembleDebug` (no Windows, `gradlew.bat :app:assembleDebug`). O APK fica em `app/build/outputs/apk/debug/`. Testes de protocolo: `tools/test-protocol.sh` ou `tools/test-protocol.ps1`. Verificação da tradução: `python tools/check-strings.py`.

### Situação

O Mesh Unity é experimental e está em desenvolvimento ativo, testado com rádios Meshtastic e MeshCore reais. O alcance, a entrega de voz e a recuperação após perdas ainda precisam de mais testes em campo. Veja o [histórico de mudanças](CHANGELOG.md) e o [roadmap](ROADMAP.md).

---

## Support / Apoie o Mesh Unity

<p align="center"><img src="docs/images/pix-qrcode.png" alt="Pix QR code for Mesh Unity" width="300"></p>

**English.** Mesh Unity is free, open source and has no ads. It is built in spare time and tested with real radios, which cost money to buy, power and take to the field. If the app is useful to you, a donation helps pay for test radios, antennas and the time to keep improving it. Donations are made by **Pix**, Brazil's instant payment system: scan the QR code with your bank app, or use the random key or the copy-and-paste code below.

**Português.** O Mesh Unity é gratuito, de código aberto e sem anúncios. Ele é feito nas horas vagas e testado com rádios de verdade, que custam para comprar, alimentar e levar a campo. Se o app é útil para você, qualquer valor ajuda a pagar rádios de teste, antenas e o tempo para continuar melhorando. O apoio é por **Pix**: aponte a câmera do app do seu banco para o QR Code, ou use a chave aleatória ou o código copia e cola abaixo.

**Pix · chave aleatória / random key**

```
1e12f9e1-2c4e-4159-be29-d1bbf3fe6166
```

**Pix copia e cola / copy and paste**

```
00020126580014br.gov.bcb.pix01361e12f9e1-2c4e-4159-be29-d1bbf3fe61665204000053039865802BR5910MESH UNITY6006BRASIL62070503***63046173
```

**In the app (Build 94 or newer):** Settings → App → About → **Support Mesh Unity** shows the same QR code, a **Copy Pix key** button and **Pay in my bank app**, which copies the Pix code and opens the bank you pick among those installed. / **No app (Build 94 ou mais nova):** Ajustes → Aplicativo → Sobre → **Apoie o Mesh Unity** mostra o mesmo QR Code, o botão **Copiar chave Pix** e **Pagar no app do meu banco**, que copia o código Pix e abre o banco que você escolher entre os instalados.

You choose the amount in your bank app. Before confirming, check the recipient's name shown by your bank. / Você escolhe o valor no app do banco. Antes de confirmar, confira o nome do recebedor que o banco mostra.

Thank you! / Obrigado!

---

## Project structure / Estrutura do projeto

| Folder / Pasta | Content / Conteúdo |
| --- | --- |
| `app/src/main/java/org/meshunity/app/` | UI, radio service, protocols, voice, pictures, maps and storage / Interface, serviço de rádio, protocolos, voz, imagens, mapas e armazenamento. |
| `app/src/main/jni/codec2/` | Codec2 source, built by the NDK / Código do Codec2, compilado pelo NDK. |
| `app/src/main/res/` | Android resources, icons and themes / Recursos Android, ícones e temas. |
| `tests/`, `tools/` | Protocol tests, radio simulators and build scripts / Testes de protocolo, simuladores de rádio e scripts de compilação. |
| `docs/` | Usage guide, architecture, sources and licenses / Guia de uso, arquitetura, fontes e licenças. |

[Usage guide / Guia de uso](docs/USO.md) · [Architecture / Arquitetura](docs/ARQUITETURA.md) · [Sources and licenses / Fontes e licenças](docs/FONTES.md) · [Changelog / Histórico](CHANGELOG.md) · [Roadmap](ROADMAP.md)

## License / Licença

Mesh Unity is licensed under [GPL-3.0-only](LICENSE). Codec2, built with the app, is LGPL-2.1. The Lyra v2, Mimi (experimental, by Kyutai) and Real-ESRGAN models are separate files under their own licenses (Apache 2.0, CC-BY 4.0 and BSD-3-Clause). Meshtastic and MeshCore are projects of their own authors; Mesh Unity is an independent client.

O Mesh Unity está licenciado sob [GPL-3.0-only](LICENSE). O Codec2, compilado junto do app, segue LGPL-2.1. Os modelos Lyra v2, Mimi (experimental, da Kyutai) e Real-ESRGAN são arquivos separados, sob as próprias licenças (Apache 2.0, CC-BY 4.0 e BSD-3-Clause). Meshtastic e MeshCore são projetos dos seus autores; o Mesh Unity é um cliente independente.
