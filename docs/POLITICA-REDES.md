# Política de convivência com as redes Meshtastic e MeshCore

O Mesh Unity é um cliente das duas redes, não uma rede própria. Este documento fixa as regras que o app segue para não
quebrar compatibilidade, não poluir o canal compartilhado e não confundir quem usa os apps oficiais. Ele vale para
qualquer recurso novo: antes de enviar um pacote novo pelo rádio, o recurso precisa caber nestas regras.

## 1. Cada rede no seu formato

| O que é | Meshtastic | MeshCore |
|---|---|---|
| Texto, reação, posição, waypoint, telemetria, NodeInfo, traceroute | Portas oficiais: `TEXT_MESSAGE_APP` (1), `POSITION_APP` (3), `NODEINFO_APP` (4), `WAYPOINT_APP` (8), `TELEMETRY_APP` (67), `TRACEROUTE_APP` (70). Reação com os campos `emoji` e `reply_id` do próprio protocolo | Comandos do Companion: texto direto (2), texto de canal (3), anúncio (7), pedido de telemetria (39) |
| Recursos do Mesh Unity: recibos do app, grupos fechados, gateway, histórico, áudio | Porta `PRIVATE_APP` (256), envelope binário que começa com `MU` | Texto com prefixo `~MU1:` (controle) ou `~MU3:` (áudio direto) em base64url; datagrama de canal (cmd 62) com tipos `0xfffa`/`0xfffb` e cabeçalho `MU` |

Regras:
- **Mensagem comum nunca leva envelope.** Um texto digitado sai como texto padrão da rede e aparece igual no app oficial.
- **Tudo o que é do app é reconhecível e descartável.** O app oficial Meshtastic ignora a porta 256. No MeshCore, quem
  não usa o Mesh Unity vê um texto curto começando com `~MU`, nunca bytes soltos.
- **Nada de imitar identidade.** O gateway repassa com o autor e a rede de origem no texto (`↪ autor (Rede): …`), e só
  quando o celular está configurado como gateway.
- **Uma rede, um rádio.** O que é para o Meshtastic sai pelo rádio Meshtastic, e o mesmo vale para o MeshCore
  (`MeshService.startJob` recusa o cruzamento).

## 2. Tempo de ar

As duas malhas são compartilhadas: enquanto um rádio transmite, os vizinhos esperam. O app conta o tempo de ar de cada
envio (`AirtimeBudget`, fórmula LoRa da Semtech com os parâmetros do rádio conectado) e separa o que o usuário mandou do
que o app manda sozinho.

| Tráfego | Tratamento |
|---|---|
| Mensagens, áudios e ações do usuário | Nunca esperam; só são contados |
| Recibos, sondas de presença, novas tentativas, posição automática, gateway, controle e histórico de grupos | Limite de 3 % da hora por rede (ajustável de 1 % a 10 % em Ajustes → Aplicativo → Tempo de ar). Acima do limite, ou com o canal Meshtastic acima de 25 % de uso, esperam a vez (30 s) |
| Reparos de áudio (fragmentos que faltaram, sonda do último fragmento, reenvio ao contato que voltou) | Acima do limite, são descartados; o áudio fica "sem confirmação" |

Outras regras de tráfego, já no app:
- **Ritmo:** um pacote por vez, espaçado por `RadioSession.pacingMs()` de acordo com o preset.
- **Sondas de presença:** no máximo uma por contato a cada 2, 5 ou 15 min, conforme o perfil de energia, e só enquanto
  a conversa está aberta.
- **Recibos de canal:** no máximo um a cada 12 s por remetente.
- **Retransmissão de áudio:** desligada por padrão.
- **Novas tentativas:** 4 por mensagem, com 45 s de intervalo.

Faixa de frequência: em 915 MHz o firmware não impõe ciclo de trabalho como em 868 MHz (1 % a 10 % na Europa). A
regulamentação local (Anatel, no Brasil) define faixa e potência, e o limite do app é uma regra de convivência, não um
substituto dela.

## 3. Detectar, não supor

- **Versões:** recursos que dependem do firmware só aparecem quando o rádio informa uma versão que os tem. Exemplos:
  desligamento remoto no MeshCore a partir do código de firmware 14, datagramas de canal para áudio em grupo.
- **Hardware:** o estado da placa vem da configuração do próprio rádio (`gps_mode` no Meshtastic, variável `gps` no
  MeshCore). O app não oferece o que a placa não tem.
- **Sem suporte:** o recurso some ou vira texto explicativo. Nunca um comando às cegas.

## 4. Marca, licença e privacidade

- **Nome:** o app se chama Mesh Unity e se descreve como "compatível com Meshtastic e MeshCore". Não usa os logotipos
  nem se apresenta como app oficial. Antes de publicar em loja, confira as diretrizes de marca dos dois projetos.
- **Licença:** o código do Mesh Unity é GPL-3.0. O protocolo Meshtastic é implementado a partir dos protobufs
  públicos, e o MeshCore (MIT) a partir da documentação do protocolo Companion.
- **Privacidade:** chaves privadas e o PIN do Bluetooth não saem do celular. A posição só é enviada com uma fonte
  escolhida pelo usuário, e o rádio aplica a própria precisão.

## 5. Processo a cada versão

1. Rodar `tools/test-protocol` (inclui a suíte "airtime and network conformance").
2. Bancada com o app oficial: um celular com o app oficial de cada rede recebe texto, reação, posição e waypoint do
   Mesh Unity e mostra tudo normalmente. Recursos próprios aparecem como `~MU…` (MeshCore) ou não aparecem (Meshtastic).
3. A cada firmware novo das duas redes, ler as notas de mudança e conferir o handshake (MeshCore: comandos 1, 22, 43, 59).
4. Quando um recurso do app servir a todos, propor nos repositórios oficiais em vez de manter um formato paralelo.

## 6. Porta própria no Meshtastic (pendente)

A porta 256 é a `PRIVATE_APP`, reservada para uso privado: outro app privado pode usar o mesmo número. O caminho
definitivo é registrar uma porta no arquivo `meshtastic/portnums.proto` do repositório `meshtastic/protobufs`, por pull
request. Confira lá o procedimento e a faixa atual antes de enviar. Rascunho do pedido:

> **Título:** Add MESH_UNITY_APP port number
>
> Mesh Unity is an open-source (GPL-3.0) Android client for Meshtastic and MeshCore radios. It carries app-level
> envelopes (delivery receipts, closed-group control, gateway control and compact voice frames) that must not be shown
> as text by other clients. They are sent today on PRIVATE_APP (256). We ask for a registered port so they cannot
> collide with other private apps. Payload: binary envelope starting with the bytes `MU`, a version byte and a type,
> at most 231 bytes. Traffic is rate-limited by the app to a share of the hour (3 % by default).

Enquanto a porta não for registrada, o app continua na 256 e reconhece os próprios pacotes pelo cabeçalho `MU` (texto)
ou pelo primeiro byte 3 (áudio).
