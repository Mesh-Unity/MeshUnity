# Lista de alterações para a 0.4

Pedidos do proprietário de 05/12/2026, feitos depois de usar a 0.3.2 no celular. Cada item traz o que acontece hoje e como será resolvido. As quatro etapas foram entregues de 0.4.0-etapa1 a 0.4.0-etapa4 (05/12/2026) e ainda não foram testadas no aparelho.

## 1. Dados e mapa (o que impede o uso)

| # | Pedido | Situação na 0.3.2 | Abordagem |
|---|---|---|---|
| 1.1 | Não perder configurações, mensagens, grupos e rádios conectados entre versões | O manifesto tem `allowBackup="false"`, então desinstalar apaga tudo. Instalar uma versão nova por cima da anterior mantém os dados, porque todas as 0.3.x usam a mesma assinatura. A perda acontece quando o app é desinstalado antes de instalar a versão nova. | Pedir a permissão "Acesso a todos os arquivos" junto com as demais e manter uma cópia viva em `Armazenamento interno/MeshUnity/`. A cópia inclui o banco, as preferências, os rádios conhecidos e os codecs. Ela é atualizada a cada alteração, com atraso de alguns segundos. Se o app iniciar sem dados e a pasta existir, ele restaura tudo sozinho. Cada codec guarda a versão do formato: o que não for compatível é ignorado e apagado da pasta. |
| 1.2 | Mapa funcional, como o MeshCore Open, o TAK e o meshmap.net | As imagens vêm do CARTO, que agora devolve só "API KEY REQUIRED" (captura do celular). Os botões da barra flutuante aparecem sem ícone. | Trocar o mapa próprio pelo **MapLibre Android** com mapas vetoriais do **OpenFreeMap**, que não pedem chave. Desenhar os nós dos rádios com ícones e linhas de enlace roxas, como no MeshCore Open. Agrupar nós próximos em círculos numerados, como no meshmap.net. Manter os seletores Local, Online e Ambos. Os nós online vêm do meshmap.net (Meshtastic) e do mapa público do MeshCore. Refazer a barra de botões com os ícones visíveis. |
| 1.3 | Baixar áreas para uso off-line e gerenciá-las | Os mapas off-line foram retirados na 0.3.1 | Usar as regiões off-line do MapLibre: escolher a área na tela, escolher os níveis de zoom e ver a estimativa antes de baixar. Uma tela "Áreas salvas" lista cada área com nome, tamanho e data, e permite renomear, apagar, exportar e importar o arquivo da região. Também mostra o tamanho do cache. |
| 1.4 | Métricas do dispositivo com padrão de 20 minutos | O campo vem com o valor do rádio | Preencher 20 quando o rádio ainda não teve esse valor ajustado pelo app. O valor que o usuário escolher fica guardado por rádio e sobrevive à reinstalação, junto com os dados do item 1.1. |

## 2. Conversas, gestos e espaço na tela

| # | Pedido | Abordagem |
|---|---|---|
| 2.1 | Trocar entre "Grupos" e "Privadas" deslizando o dedo; renomear "Privadas" para "Mensagens Diretas" | Deslizar na lista troca a aba. Uma opção em Aplicativo liga ou desliga esse gesto. |
| 2.2 | O mesmo gesto para Meshtastic e MeshCore | O gesto sobre a faixa superior (seletor de rede e cabeçalho) troca de rádio. O gesto sobre a lista troca entre Grupos e Mensagens Diretas. |
| 2.3 | Remover "Adicionar contato" da aba Conversas | Removido. O botão continua existindo em Contatos. |
| 2.4 | Dentro da conversa, cabeçalho menor | Dentro da conversa, o cabeçalho do app (logotipo, "1 de 2 rádios", bateria) some. O seletor de rede e o nome do contato ou grupo viram uma única linha fina: voltar, nome, status, rede em ícone pequeno e menu. O botão de nível de áudio deixa de ficar por cima do seletor MeshCore (visto na captura). |
| 2.5 | Teclado sem espremer a conversa | Hoje, com o teclado aberto, continuam visíveis o cabeçalho do app, o seletor de rede, o cabeçalho do canal e a barra inferior de abas, e a conversa fica com uma faixa mínima (captura de 02:30). Com o teclado aberto, a barra inferior de abas e o cabeçalho do app ficam ocultos, e o cabeçalho da conversa fica numa linha só. A janela passa a ser redimensionada pelo teclado (`adjustResize` com insets), como no Telegram. Assim a conversa ocupa todo o espaço entre o topo e a caixa de texto. |
| 2.6 | Em Ajustes, arrastar da esquerda para a direita volta à tela anterior | O gesto vale em todas as telas e subtelas de Ajustes. Ele é ignorado quando começa sobre um seletor horizontal, como uma linha do tempo, uma barra de valores ou a faixa de bitrate. |
| 2.7 | Link de convite de grupo clicável dentro do chat | Os links `meshunity://group…` nas mensagens viram links que o próprio app abre. O toque mostra o grupo e o botão "Entrar". |
| 2.8 | Na aba Conexões, trocar "Revelar chave privada" pelo QR code da chave pública | A chave privada fica só em Ajustes → Segurança. Conexões mostra o QR code da chave pública, a chave escrita logo abaixo e um botão pequeno de compartilhar, nas cores da paleta do rádio. |

## 3. Áudio

| # | Pedido | Situação na 0.3.2 | Abordagem |
|---|---|---|---|
| 3.1 | Tocar de novo no microfone deve parar a gravação | O botão responde a "segurar para gravar", e um segundo toque não para a gravação. | O toque no microfone abre um menu horizontal acima da caixa de texto com os codecs. Após escolher o codec, um toque grava e outro toque para. |
| 3.2 | Codec não instalado | — | Abre o diálogo "Codec não instalado" com os botões Instalar e Cancelar. Cancelar volta para onde o usuário estava. Instalar abre a tela de instalação desse codec. |
| 3.3 | Bitrate e velocidade | — | Um codec com bitrate ajustável abre uma faixa acima do menu, ligada a ele, com os valores em ordem crescente. Uma linha de progressão vai de "mais lento" a "mais rápido". Cada codec mostra de ⚡ a ⚡⚡⚡ conforme o tempo de envio esperado. |
| 3.4 | Limite de 10 segundos | O limite depende do codec | O limite passa a ser de 10 s para todos os codecs, com contador regressivo. |
| 3.5 | Prévia antes de enviar e balões de áudio no modelo anexo | A prévia existe, mas com outro visual | A prévia e os balões enviados e recebidos usam o mesmo componente do modelo anexo: botão play/pausa, onda sonora, ponto de posição arrastável e tempo "01:14/02:30". |
| 3.6 | Tempo previsto durante o envio | — | Abaixo do balão aparece "Enviando · cerca de 40 s", calculado pelo número de fragmentos, pelo preset LoRa e pela fila. O tempo é atualizado a cada fragmento. |
| 3.7 | Ao cancelar um envio, só mostrar "Remover" | Hoje mostra a escolha da decodificação | Apenas "Remover". |
| 3.8 | Perfil Economia usa só o codec mais eficiente | — | No perfil Economia o menu de codecs mostra só o de menor bitrate instalado. Os outros codecs aparecem desabilitados, com o aviso "perfil Economia". No perfil Personalizado essa restrição passa a ser uma opção ligável. |
| 3.9 | Opção "Retransmitir áudios" na entrega posterior | A entrega posterior guarda e reenvia textos | Opção em cada aba de rádio, **desligada por padrão**. Ligada, a entrega posterior também guarda e reenvia áudios para destinatários ausentes. Desligada, só os textos são reenviados. |

## 4. Presença e grupos

| # | Pedido | Abordagem |
|---|---|---|
| 4.1 | Nos perfis Equilibrado e Desempenho, presença em tempo real com sinal | Contatos e chats mostram "● Online (−84 dBm)" para quem foi ouvido dentro da janela do perfil. Quem está fora da janela aparece como "Visto há 25 min". A atualização é contínua, com as varreduras já existentes da 0.3.2. No perfil Economia a lista mostra só o último valor conhecido, sem varreduras. |
| 4.2 | Revisar administradores de grupo | A 0.3.0-etapa4 já tem os papéis Dono, Admin e Membro. Falta conferir no aparelho se o Admin consegue adicionar e remover membros e se a interface deixa isso claro. Os problemas encontrados entram na própria etapa. |
| 4.3 | Saltos da mensagem no grupo e percurso no mapa | O rodapé de saltos e a rota guardada por mensagem já existem desde a 0.3.1. Tocar no rodapé passará a abrir o mapa novo (item 1.2) com o percurso e os nós que retransmitiram, como no Meshtastic (traceroute) e no MeshCore (caminho do pacote). Quando o rádio não informa os nós intermediários, o mapa mostra só a origem, o destino e o número de saltos. |

## Pontos a confirmar

- **Permissão de armazenamento na abertura** · O pedido de armazenamento é feito na abertura do app, junto com as demais permissões, e depende da versão do Android:
  - **Android 8 a 10:** o diálogo comum de "Armazenamento" (leitura e gravação) aparece na abertura.
  - **Android 11 ou mais novo:** o sistema não oferece mais esse diálogo. Na abertura, o app mostra uma explicação curta e leva o usuário direto à página do próprio Mesh Unity em "Acesso a todos os arquivos", onde ele liga a opção e volta. Se o usuário recusar, o app pergunta de novo só a partir de Aplicativo → Permissões.
  - A permissão é aceita num app instalado por APK, mas a Play Store a recusaria.
- **Arquivos dos mapas** · O OpenFreeMap permite uso sem chave, mas pede que downloads grandes sejam evitados. O app limitará o tamanho de cada área baixada e mostrará a estimativa antes do download.
- **Tamanho do app** · O MapLibre acrescenta cerca de 10 a 15 MB ao APK.
- **Retransmitir áudios** · Um áudio de 10 s ocupa vários pacotes. Retransmitir áudios de outros nós aumenta a ocupação do canal e o consumo de bateria, e por isso a opção vem desligada.

## Ordem proposta

1. **Etapa 1 · Dados e mapa:** itens 1.1 a 1.4. Entregue na 0.4.0-etapa1, ainda não testada no aparelho.
2. **Etapa 2 · Conversas e gestos:** itens 2.1 a 2.8. Entregue na 0.4.0-etapa2, ainda não testada no aparelho. O botão roxo da captura não é do app (sobreposição do teclado ou do sistema).
3. **Etapa 3 · Áudio:** itens 3.1 a 3.9. Entregue na 0.4.0-etapa3, ainda não testada no aparelho. Diferenças em relação ao plano:
   - O limite de 10 s aparece como "00:04/00:10", sem contagem regressiva.
   - Nos balões recebidos, a onda é um desenho fixo tirado dos bytes do áudio comprimido, e não o volume real. Só a prévia usa o volume real.
   - "Retransmitir áudios" vale para áudio direto: guarda o áudio por até 24 h e reenvia até 3 vezes quando o contato é ouvido de novo.
   - O tempo estimado conta os fragmentos que faltam na fila vezes o intervalo entre envios do rádio. Ele é recalculado a cada fragmento.
4. **Etapa 4 · Presença e grupos:** itens 4.1 a 4.3. Entregue na 0.4.0-etapa4, ainda não testada no aparelho.
   - Na presença, a janela de "online" é o dobro do intervalo de presença do perfil, com mínimo de 5 min.
   - A revisão dos administradores foi feita no código e não encontrou erro de permissão. A tela ganhou o cartão "Seu papel" com as regras.
   - O rodapé de saltos abre o percurso no mapa.
