# Análise do Mesh Unity 0.2.2 e plano para a 0.3

Este documento cruza o código da 0.2.2 com a lista em `implementações extras.docx`.

## Estado atual (o que o código faz hoje)

- **Projeto** · Java puro, sem bibliotecas de interface. São cerca de 600 KB de código. Só `MainActivity.java` tem 140 KB e monta todas as telas por código, sem XML de layout. Não há Git, ViewModel nem navegação por fragmentos.
- **Serviço em primeiro plano** · O `MeshService` existe, mas retorna `START_NOT_STICKY`, não pede isenção de otimização de bateria, não usa WakeLock e não reinicia com o aparelho. Se o Android encerrar o processo, a sessão não volta.
- **Queda após inatividade ("BLE desconectado (8)")** · O status 8 é `GATT_CONN_TIMEOUT`: o rádio ou o Android encerrou o enlace por tempo de supervisão. `RadioLink.Ble` usa `connectGatt(autoConnect=false)`. Quando o enlace cai, `RadioSession.closed()` apenas fecha a sessão. **Não há nenhuma tentativa de reconexão** em lugar algum do código. Essa é a causa direta do erro na captura.
- **Notificações de mensagens** · Não existem. A única notificação é a fixa da sessão de rádio.
- **Busca BLE** · Ela já descarta dispositivos sem nome e sem o UUID do protocolo, mas aceita qualquer dispositivo que tenha nome. Por isso aparecem fones, relógios etc. Falta um `ScanFilter` pelos UUIDs de serviço Meshtastic e MeshCore.
- **Duração do áudio** · A causa do corte precoce é a preferência `clip`, com padrão de **4 segundos** (`MainActivity.java:1412`). Ela limita tanto o Voicetastic quanto o AudioDec. Não existe prévia antes do envio: soltar o botão envia direto.
- **AudioDec com chiado** · O modelo AudioDec LibriTTS 24 kHz foi treinado com **8 estágios** de quantização residual (6,4 kbps). O pacote exportado mantém só 4 (3,2 kbps) para caber na LoRa. Como o AudioDec não foi treinado com descarte de estágios, o decoder recebe metade da informação esperada e gera o ruído/chiado relatado. A gravação curta vem do limite de 4 s citado acima. A licença do modelo (CC BY-NC 4.0) também impede uso comercial.
- **Grupos fechados** · Hoje um único administrador retransmite o texto por DMs que o firmware cifra. Os pacotes de controle têm assinatura com segredo do grupo. Não existem papéis de dono/administradores múltiplos, lista de membros visível aos membros nem revogação hierárquica.
- **Ponte entre protocolos** · Já existe `bridge()` no `MeshService`. Ela precisa ser revista conforme o último item do documento (ver "Pontos a confirmar").

## Itens do documento e como cada um será atendido

| # | Pedido | Situação na 0.2.2 | Abordagem proposta |
|---|---|---|---|
| 1 | App sempre ativo como WhatsApp/Telegram | Serviço não persistente | `START_STICKY`, pedido de isenção de bateria, reinício após boot, WakeLock parcial só durante transmissões |
| 2 | Notificações de novas mensagens (DM e grupo), ativáveis por contato/grupo | Inexistentes | Canal de notificação por tipo, resposta rápida na notificação, preferência por conversa salva no SQLite |
| 3 | Reconexão automática ao último rádio, com opção de cancelar | Inexistente | Guardar último transporte/endereço por protocolo; laço de reconexão com recuo exponencial; botão "Parar" na tela e na notificação |
| 4 | Corrigir queda por inatividade | Status 8 sem reconexão | Mesmo mecanismo do item 3, mais `autoConnect=true` em BLE e *heartbeat* periódico ao firmware |
| 5 | Busca mostra só dispositivos LoRa | Filtro parcial | `ScanFilter` por UUID de serviço Meshtastic/MeshCore |
| 6 | Aba Rádios vai para o fim e vira "Conexões", com ícones Bluetooth/Wi-Fi/USB e logotipos das plataformas | Abas fixas | Reordenar abas; seletor segmentado com ícones; logotipos como vetores |
| 7 | Conexão via Wi-Fi | Já existe TCP | Renomear e melhorar como "Wi-Fi/Rede", com descoberta mDNS (`_meshtastic._tcp`) |
| 8 | "Contatos descobertos" no topo de Contatos, busca sob demanda, sem o próprio nó | Lista na aba Rádios | Mover lista; botão "Buscar novos contatos"; filtrar o próprio ID |
| 9 | Contatos no estilo da referência (avatar com iniciais, "visto às…", agrupado por letra) | Lista simples | Nova lista com índice alfabético |
| 10 | Grupos privados: só membros aceitos recebem, conteúdo cifrado, verificação por ID + chave pública (+ MAC) | Parcial | Reforçar o modelo atual (DMs cifradas pelo firmware + HMAC do grupo); verificar a chave pública na admissão; MAC só quando o transporte expõe |
| 11 | Detalhes do grupo: dono, administradores, membros com "visto", botão de DM, hierarquia de remoção | Inexistente | Papéis dono > admin > membro no protocolo de controle; tela de detalhes como na referência |
| 12 | Gravação: 10 s Voicetastic, 20 s AudioDec, prévia com play/pausa, barra, tempo 00:05/00:20, excluir/continuar/enviar | 4 s e sem prévia | Novo gravador com prévia e "continuar gravação" |
| 13 | Voicetastic: remover "áudio original" e otimizar velocidade/energia | Opção existe | Remover a opção; reduzir fragmentos e paridade adaptativa |
| 14 | Corrigir AudioDec ou trocar por projeto melhor, entregar modelo para instalação manual | Chiado | Ver "Decisões" abaixo |
| 15 | Interface e transições como o MeshApp; tema escuro atual; atalho de emojis no chat | Interface própria | Nova barra inferior, transições animadas, painel de emojis |
| 16 | Configurações completas (Usuário, LoRa, Canais, Segurança, Dispositivo, Módulos, Administração, backup) | Ajustes básicos | Tela de ajustes em seções, como na referência |
| 17 | GPS do aparelho ou do rádio para enviar posição | Só leitura | Escolha da fonte e envio periódico de posição |
| 18 | Perfis de energia (economia, equilibrado, desempenho), tipo de bateria, limites de carga | Inexistente | Perfis que controlam BLE/Wi-Fi ociosos e reconexão; limites enviados ao firmware quando ele os suporta |
| 19 | Desconectar só se o perfil de energia mandar | — | Ligado ao item 18 |
| 20 | Mapa no estilo da referência (barra de botões flutuante, zoom) | Mapa raster próprio | Nova barra de controles sobre o `OfflineMap` |
| 21 | Grupos públicos padrão de cada plataforma na lista | Parcial | Mostrar `LongFast` (Meshtastic) e `Public` (MeshCore) por padrão |

## Limites que precisam ficar claros

- **Bateria e limites de carga** · Desligar o rádio LoRa num limite mínimo depende do firmware. O Meshtastic tem `power.on_battery_shutdown_after_secs` e ADC, mas não tem "limite de carga máxima": isso é do carregador de hardware. O app pode configurar o que o firmware expõe e avisar sobre o resto.
- **Desligar Bluetooth/Wi-Fi quando a rede está quieta e religar ao chegar mensagem** · Se o celular desliga o BLE, ele não fica sabendo que chegou mensagem. A forma viável é o rádio guardar as mensagens e o app reconectar periodicamente (o Meshtastic e o MeshCore já fazem fila no rádio). O perfil de economia definirá esse intervalo.
- **Endereço MAC** · O Android só expõe o MAC de dispositivos BLE pareados ou em varredura. Ele não identifica nós remotos da malha. A verificação forte deve ser por ID + chave pública.
- **Sem compilador nesta máquina** · Não há JDK 17 nem Android SDK instalados. Sem eles não consigo compilar nem testar as mudanças.

## Decisões do proprietário (04/12/2026)

- **Voz** · Manter o AudioDec, exportado agora com os **8 estágios** (6,4 kbps), para eliminar o chiado. Adicionar o **Lyra v2** (Google, Apache-2.0, 3,2 kbps) como codec extra. Os dois modelos serão entregues como pacotes para instalação manual pelo app.
- **Ponte entre protocolos** · Permitida. O app repassa mensagens entre Meshtastic e MeshCore quando os dois rádios estão conectados.
- **Compilação** · Instalar JDK 17 e Android SDK 35 nesta máquina, em `C:\Users\Jacson\AndroidDev`.

## Ordem proposta

1. **Estabilidade:** itens 1, 3, 4, 5, 2 (o que mais afeta o uso diário). Entregue na 0.3.0-etapa1.
2. **Voz:** itens 12, 13, 14. Entregue na 0.3.0-etapa2, com os pacotes AudioDec v2 e Lyra v2. Medição no PC (fala de 20 s): ruído nas pausas caiu de −39,9 dB (pacote v1) para −44,2 dB (AudioDec v2) e −46,4 dB (Lyra); decodificação de 20 s em 1,2 s no PC.
3. **Navegação e contatos:** itens 6, 7, 8, 9, 15, 21. Entregue na 0.3.0-etapa3. A ponte entre protocolos já existia e segue em Ajustes → Ponte entre redes (canal a canal, opcional).
4. **Grupos:** itens 10, 11. Entregue na 0.3.0-etapa4, com o protocolo de grupo fechado v2 (corpo cifrado, papéis Dono/Admin/Membro, lista de membros e chave pública fixada na entrada). O MAC do rádio não é verificado: o Android não expõe o endereço dos nós remotos, só o do rádio pareado.
5. **Ajustes, energia, GPS e mapa:** itens 16, 17, 18, 19, 20. Entregue na 0.3.0-etapa5.
   - O Android 13+ não deixa apps desligarem o Bluetooth/Wi-Fi do celular; o perfil Economia encerra a conexão com o rádio, que guarda as mensagens, e reconecta periodicamente.
   - O limite máximo de carga depende do carregador do rádio, por isso é só um aviso.
   - O desligamento no limite mínimo existe só no Meshtastic (o MeshCore não tem comando remoto de desligar).
   - Importar/exportar a configuração completa do rádio ficou fora; o backup cobre conversas e contatos.

Cada etapa termina com compilação, testes JVM e uma versão do APK para você testar nos rádios.
