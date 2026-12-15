# Guia de uso

## Instalar e atualizar

Cada build sai como release em [github.com/Mesh-Unity/MeshUnity/releases](https://github.com/Mesh-Unity/MeshUnity/releases), com o APK anexado. Para receber as builds novas sem procurar, use o [Obtainium](https://github.com/ImranR98/Obtainium): toque em **Adicionar**, cole `https://github.com/Mesh-Unity/MeshUnity` e confirme. Ele avisa quando sai uma build e instala por cima da atual. O README tem um selo que faz isso com um toque.

## Conectar e conversar

1. Em **Rádios**, escolha **BLE**, **USB** ou **TCP** em cada cartão. Os rádios podem usar enlaces diferentes. USB usa Android Host/OTG com CDC-ACM ou CP210x. Em TCP, use um rádio com a interface habilitada ou um adaptador que preserve o enquadramento serial do protocolo. O rádio Meshtastic normalmente usa a porta 4403. A porta MeshCore depende do firmware ou da ponte.
2. Em **Conversas**, escolha a rede e abra **Mensagens Diretas** ou **Grupos**. Deslize o dedo no topo para trocar entre Meshtastic e MeshCore, e na lista para trocar entre Mensagens Diretas e Grupos (pode ser desligado em Ajustes → Aplicativo → Trocar abas deslizando). Dentro da conversa, o cabeçalho vira uma linha só e, com o teclado aberto, a barra de abas some para a conversa ocupar a tela. Convites de grupo fechado recebidos no chat têm o botão **Entrar no grupo**. Use a busca, ou **Adicionar contato** na aba Contatos, para importar uma chave, um QR code ou um nó ouvido pela rede. O MeshCore Companion precisa conhecer a chave do contato para enviar uma mensagem privada. Para converter uma chave Meshtastic avulsa em contato, informe também o número do nó. O topo do app mostra a bateria, a tensão e a atividade do rádio. Com os dois rádios conectados, mostra um cartão por rádio, lado a lado, cada um com o ícone da rede.
3. O texto privado usa o protocolo nativo por padrão. O recibo do aplicativo é opcional em **Ajustes → Entrega privada**. Grupos com recibos configurados usam a camada Mesh Unity. Um tique indica aceitação pelo rádio local. Dois indicam ACK da unidade de destino ou recibo do app conforme o tipo da mensagem. Em grupos, os dois tiques aparecem quando todos os membros cadastrados no envio confirmam. Sem uma lista de destinatários, o canal exibe apenas o aceite local. As tentativas ficam associadas à identidade do rádio que iniciou o envio.
4. A ponte bidirecional em **Ajustes** encaminha texto nativo e localizações entre os dois canais indicados, sempre pelo rádio da rede de destino. Ela começa desativada e marca as mensagens encaminhadas para impedir ciclos. Ambas as conexões devem estar ativas. O limite do protocolo de destino vale também para o texto encaminhado.
   - O que você escreve no celular da ponte, num canal ligado, também vai para a outra rede.
   - Nos apps oficiais, a mensagem da ponte aparece como `↪ Ana (Meshtastic): texto`. No Mesh Unity, aparece com Ana como autora, na cor da rede dela, seguida de "↪ ponte" e do rádio que fez a ponte.
   - A ponte usa o nome que cada rádio anuncia na malha, não o apelido salvo neste celular.
   - Se você tem os dois rádios e a sua mensagem volta pela ponte de outro celular, ela não aparece de novo: a sua mensagem ganha a marca "↪ MeshCore via B8C2" no rodapé.
   - Com duas pontes na mesma região, cada uma espera de 3 a 7 segundos antes de repassar o que recebeu e não repete o que a outra já repassou. Uma localização também não vai e volta: a ponte a reconhece pelo lugar, mesmo com outro nome.

Pressione uma mensagem para abrir o menu ao lado dela: reações rápidas no topo (👍 ❤️ 😂 😮 😢 🙏 e **+**), depois **Dados da mensagem**, **Responder**, **Reagir**, **Selecionar mensagem**, **Copiar**, **Baixar**, **Encaminhar**, **Fixar**, **Favoritar** e **Apagar**. A reação vai para a conversa: no Meshtastic, no formato dos apps oficiais; no MeshCore e nos grupos fechados, pelo protocolo do Mesh Unity. Fixar e favoritar ficam só neste aparelho; a mensagem fixada aparece no topo da conversa. **Selecionar mensagem** liga a seleção múltipla: toque nas mensagens e use a barra de baixo para copiar, encaminhar ou apagar todas de uma vez. Embaixo de cada mensagem aparece o horário, os saltos e o sinal, por exemplo `14:28 • Direta • 📶 -54dBm` ou `14:30 • 2 saltos • 📶 -112dBm`. O MeshCore só informa o RSSI quando o rádio envia o pacote bruto junto (firmware Companion recente); sem ele, aparece o SNR.

Toda mensagem mostra esse rodapé, por exemplo `17:58 · Direta · ▮ −48 dBm · SNR 9,5 · 🗺`. Quando o dado não existe aparece "—". O ícone de sinal fica verde com sinal bom, laranja com sinal fraco e vermelho perto do ruído. O ícone de mapa azul abre o trajeto.

O estado do envio fica no rodapé, não dentro do balão:

- **na fila do rádio**, com um relógio (claro no tema escuro, escuro no tema claro), enquanto a mensagem espera ou é reenviada;
- **enviada ao rádio · aguardando confirmação ✓** depois que o rádio local aceitou;
- **✓✓ em azul** com a entrega confirmada. Nas mensagens enviadas, o sinal e a rota mostrados são os da confirmação;
- **Canal N · repetida pela malha ✓✓** numa mensagem de canal que a malha retransmitiu. O protocolo não informa quantos nós a repetiram;
- as falhas aparecem em vermelho, e o botão **Tentar novamente** fica no balão.

Toque no rodapé de uma mensagem recebida ou confirmada para abrir o **trajeto** numa folha na parte de baixo da tela: mapa com a linha tracejada do remetente ao destinatário, cada repetidor como uma escala numerada, a lista das paradas e os detalhes (envio e tentativa, confirmação, sinal do ACK, saltos, rede e distância total). No Meshtastic o ACK só traz a contagem de saltos; para ver os repetidores toque **Descobrir trajeto (traceroute)**, e depois alterne entre **Ida** e **Volta**. O trajeto de ida fica salvo com a mensagem; a volta vale até fechar o app. Toque numa parada (no mapa ou na lista) para ver as coordenadas em decimal e em graus/minutos/segundos, quando o nó informou posição, e **Copiar**, **Abrir em app de mapas**, **Ver no mapa do Mesh Unity**, **Enviar numa conversa do Mesh Unity** ou **Compartilhar…** (mensageiros e outros apps).

**Dados da mensagem → Ver percurso no mapa** desenha o caminho com setas, o nome de cada nó e o destino com círculos azuis. O cartão no topo mostra os saltos e quantos bytes cada salto acrescenta (1 byte no MeshCore, que grava o hash de cada repetidor; o Meshtastic tem cabeçalho fixo e só informa o último repetidor). Se a origem não tem posição, aparece "Origem sem posição informada". No Meshtastic, **Traçar rota agora** faz um traceroute para obter os repetidores. O menu da conversa permite limpar o histórico inteiro. **Ajustes → Histórico e contatos** exporta JSON com textos e áudios AMR-NB em Base64.

O perfil do contato mostra nome e apelido locais, favorito, chave pública, dispositivo, posição e telemetria quando informados pelo protocolo. A ligação a grupos é baseada nos membros cadastrados localmente. A conversa privada, o perfil e as listas mostram a presença estimada e o último sinal recebido em linhas separadas. Um contato é considerado online quando o rádio da rede está conectado e registrou atividade do contato nos últimos cinco minutos. A tela mostra a última atividade conhecida após esse intervalo ou quando o rádio está desconectado. O sinal usa RSSI em dBm quando disponível e SNR em dB quando essa é a medição fornecida, como no MeshCore Companion. Em recepções com retransmissão, o sinal medido pode ser o do último salto. Quando o firmware informa saltos de recepção ou do ACK, eles são mostrados ao lado da mensagem. O topo indica tráfego recente e bateria do rádio selecionado. O MeshCore Companion informa tensão sem necessariamente informar porcentagem.

Em **Conexões → Identidade e QR code**, veja o QR code da chave pública, a chave escrita com o botão de compartilhar, e altere o nome anunciado pelo rádio. A mesma tela fica em **Ajustes → Aparência e dispositivos**, com tema claro, escuro ou do sistema. Mudanças de identidade dependem da confirmação e das permissões do firmware conectado.

## Voz nas duas redes

O botão ao lado do campo de conversa é um microfone enquanto o campo estiver vazio. Segure-o para gravar e solte para revisar. Digitar qualquer caractere troca o microfone pelo botão de envio de texto. O padrão é o **Codec2** a 1,3 kbps, que roda em qualquer celular sem modelo. O limite de gravação é de 10 s, menor em enlaces de pacotes pequenos. É possível configurar a espera por fragmentos, a reprodução parcial e a supressão de ruído do Android.

O áudio usa fragmentos **Voicetastic v3**, paridade e reenvio seletivo. O destinatário compatível confirma depois de remontar o áudio integral. Em grupos cadastrados, respostas individuais seguem pela camada lógica Mesh Unity para evitar resposta generalizada em canais abertos. Se a confirmação faltar, o app sonda novamente dentro dos limites da fila. **Cancelar envio** para os próximos fragmentos. Mensagens que esgotarem as tentativas têm **Tentar novamente**, que reenvia o mesmo áudio. A entrega depende de alcance, disponibilidade do rádio e resposta dos destinatários. Áudios AMR-NB recebidos de apps Voicetastic continuam tocando; o Mesh Unity não envia mais nesse formato.

| Destino | Transporte de voz |
| --- | --- |
| Meshtastic | PRIVATE_APP (256). O tamanho do fragmento depende do preset e, no privado, reserva espaço para a criptografia do firmware. |
| MeshCore, canal | Datagrama binário do **Companion protocolo 14+**. O envelope inclui o prefixo da chave do remetente e preserva o quadro v3 internamente. |
| MeshCore, privado | O app envolve o mesmo quadro v3 em Base64 URL-safe e usa uma mensagem direta nativa do Companion. Use Mesh Unity nas duas pontas. |

Os clientes MeshCore comuns podem exibir o envelope de uma voz privada como texto. O canal MeshCore usa o tipo experimental **0xFFFB**, reservado upstream para desenvolvimento. Antes de distribuir o app publicamente, solicite um identificador permanente ao projeto MeshCore. Para voz de grupo confidencial, configure um canal de rádio privado nos aparelhos participantes.

### Gravar, revisar e enviar

Com o campo de mensagem vazio, um toque rápido no **microfone** abre acima do campo a fileira de codecs. Cada codec mostra o bitrate; quanto menor, mais rápido no rádio. Toque num codec para torná-lo o padrão.

- **Gravar:** segure o microfone; ao soltar, a gravação vira prévia.
- **Codec sem modelo:** mostra **Codec não instalado**. **Instalar** abre a instalação daquele codec.
- **Parar:** toque em **■**. A lixeira à esquerda descarta a gravação.
- **Limite:** a gravação vai até 10 s.

Ao parar, aparece a prévia:

- **Play/pausa**, a onda sonora com um ponto na posição e o tempo, por exemplo `00:05/00:10` (a duração diante do limite). Toque ou arraste na onda para ir a outro ponto.
- Embaixo ficam **excluir**, **Continuar** (grava mais um trecho na mesma mensagem) e **enviar**.
- A linha acima da prévia mostra o codec, a taxa, os pacotes e o tempo estimado de envio. Toque nela para trocar o codec dessa gravação.

Os balões de áudio enviados e recebidos usam a mesma onda, com play/pausa, posição, tempo e o codec usado. Enquanto o áudio é enviado, o balão mostra "cerca de N s". **Cancelar envio** para o envio e oferece só **Remover** a mensagem.

No perfil de energia **Economia**, o menu libera só o codec mais eficiente, o **Codec2 700**. No perfil Personalizado, isso é a opção **Áudio só com o codec mais eficiente**.

**Retransmitir áudios** fica em Ajustes → Aplicativo → Mensagens, com uma opção para cada rede, e vem desligada. Ligada, um áudio direto que esgotou as tentativas sem confirmação fica guardado por até 24 h. Quando o rádio volta a ouvir o contato, o áudio é reenviado, até 3 vezes.

Antes de codificar, o app remove o silêncio do início e do fim e encurta pausas longas para 0,3 s. O áudio ocupa menos pacotes e o rádio transmite por menos tempo.

| Codec | Taxa | Limite | Quem ouve |
|---|---|---|---|
| Codec2 | 1,3 kbps | 10 s | Mesh Unity 0.4.0-etapa7.59 ou posterior |
| Codec2 700 | 0,7 kbps | 10 s | Mesh Unity 0.4.0-etapa7.59 ou posterior |
| Lyra v2 | 3,2 kbps | 10 s | Mesh Unity com o pacote Lyra |
| Voicetastic (AMR-NB) | 4,75 a 12,2 kbps | só recepção | Toca áudios de apps Voicetastic v3 |

O codec padrão fica em **Ajustes → Áudio LoRa**. Em enlaces com pacotes pequenos, o limite pode ser menor, porque cada áudio cabe em até 255 fragmentos. Um áudio de 10 s ocupa cerca de 9 pacotes LongFast no Codec2, 5 no Codec2 700 e 19 no Lyra.

O receptor confirma a entrega após receber e validar o clipe inteiro.

### Codec2

O [Codec2 1.2.0](https://github.com/drowe67/codec2) (LGPL-2.1) é compilado junto com o app a partir do código-fonte, só com os modos 1300 e 700C. Trabalha a 8 kHz em quadros de 40 ms: 7 bytes por quadro no 1300 e 4 no 700C. A voz soa "de rádio", mas é bem inteligível. Não há pacote para importar.

Áudios **AudioDec** de versões anteriores continuam no histórico e no backup, marcados como "AudioDec · antigo", mas não tocam mais: o suporte foi retirado na 0.4.0-etapa7.60.

### Lyra v2

O **Lyra v2** do Google codifica a voz a 16 kHz em quadros de 20 ms com 16 quantizadores de 4 bits: **3,2 kbps**. Ele roda no LiteRT (TensorFlow Lite) incluído no APK.

Pacote: **Mesh-Unity-Lyra-v2-3.2kbps.zip**, com os três modelos `soundstream_encoder.tflite`, `quantizer.tflite` e `lyragan.tflite` do [Lyra 1.3.2](https://github.com/google/lyra), sem alterações, sob Apache 2.0. Importe em **Ajustes → Áudio LoRa → Lyra v2 → Importar modelo**. Para montar o pacote por conta própria, compacte esses três arquivos da pasta `lyra/model_coeffs` do repositório.

## Imagens pelo LoRa

Com o campo de mensagem vazio, toque no botão de **imagem** ao lado da localização e escolha **Tirar foto** ou **Escolher da galeria**. O app reduz a imagem e a comprime em WebP. Depois mostra três tamanhos, cada um com os KB, os pacotes e o tempo estimado no enlace atual: **Leve** (120 px, cerca de 1 KB), **Normal** (160 px, cerca de 1,8 KB) e **Detalhada** (240 px, cerca de 3,4 KB). No perfil Economia, só a Leve.

A imagem viaja como o áudio: em fragmentos Voicetastic v3 com o código 7, com paridade nos canais, pedido de reenvio dos pedaços que faltam e recibo de entrega. O primeiro fragmento leva uma prévia de cores de cerca de 36 bytes. Quem recebe vê a imagem borrada até chegar o resto. Toque na imagem para abri-la na tela inteira; **Baixar** salva o arquivo .webp. Só o Mesh Unity 0.4.0-etapa7.61 ou posterior mostra a imagem. A ponte entre redes não a repassa.

### Imagens enviadas (LoRa 0.4-mod) e tons de cinza

O app testa vários tamanhos dentro do limite de bytes de cada opção (Leve, Normal, Detalhada) e envia o mais fiel à foto. No diálogo `Enviar imagem`, a chave Colorida / Tons de cinza mostra tamanho, pacotes e tempo de cada opção. Tons de cinza usam cerca de 30% menos pacotes; uma imagem que ficaria pequena demais com esse limite mantém o limite cheio.

O padrão do app é **Tons de cinza**. Ele pode ser trocado em Ajustes → Áudio e imagens LoRa → `Imagens enviadas`, que descreve cada opção: Colorida, Tons de cinza ou Perguntar a cada envio.

Em `Imagens recebidas`, `IA fiel` (o padrão) mistura a IA com uma ampliação clássica e inventa menos; `IA máxima` mostra o resultado puro da IA.

### Progresso da entrega

Logo depois de confirmar o envio de um áudio ou imagem, aparece a notificação curta "Processando o envio, aguarde...". O balão de um áudio ou imagem enviado mostra uma barra, as etapas (Na fila › Enviando › Confirmando › Entregue), o tempo restante e a contagem até a próxima tentativa. Quem recebe vê a voz chegando, com barra e tempo restante, antes de ela ficar completa.
### Ampliação por IA

As imagens chegam pequenas. Com o modelo **Real-ESRGAN General x4v3** instalado, o celular que recebe amplia cada imagem 4 vezes, sem internet: 160×120 vira 640×480, com bordas e texto mais nítidos. Para instalar, baixe o modelo TFLite float no Qualcomm AI Hub (`real_esrgan_general_x4v3-tflite-float.zip`, cerca de 4,5 MB) e importe em **Ajustes → Áudio e imagens LoRa → Imagens recebidas**. O `.zip` ou o `.tflite` de dentro dele servem.

A imagem ampliada aparece no balão com o selo **✨ Melhorada por IA**. A IA refaz detalhes de forma plausível, mas eles podem não estar na foto original: na tela inteira, **Ver original** mostra a imagem como chegou pelo rádio. Desmarque **Melhorar imagens recebidas com IA** para ver sempre a original.

## Grupos com recibos

Configure **Opções do grupo** no canal e informe o mesmo código nos participantes. Use os IDs dos rádios que devem constar no painel de recibos. Um segredo compartilhado ativa o grupo fechado e protege o conteúdo com AES-GCM. Use o gerador de segredo da tela e distribua o valor aos membros pelo seu meio de confiança. Cada participante pode escolher emitir recibos, responder a pedidos de histórico e buscar histórico ao reconectar.

Em **Ver confirmações**, a lista **Sem confirmação** inclui quem ainda não enviou recibo. Em canal aberto, o painel cobre os membros registrados. Para buscar histórico, escolha um membro explicitamente ou habilite a busca automática ao reconectar. Cada solicitação informa IDs que o cliente já conhece e pode recuperar até seis mensagens de texto. O app pesquisa as últimas 48 horas no relógio do membro que guarda a cópia. O retransmissor precisa estar com o serviço e o rádio acessíveis.

A recuperação posterior de histórico de grupo cobre texto. Mensagens nativas têm os limites definidos pelo protocolo. O modo com recibo limita o texto a 95 bytes UTF-8 no privado, 40 em grupo aberto e 32 em grupo fechado.

## Grupos fechados por convite

Na aba **Conversas**, toque em **Grupos** ou deslize a lista lateralmente. Escolha **Novo grupo** para criar uma conversa fechada com o rádio selecionado. Esse rádio é o **Dono** do grupo. Abra **Configuração do grupo** para ver a tela de detalhes: foto com iniciais, nome, total de membros e quantos estão online, e os botões **Mensagem**, **Silenciar/Ativar som** e **Sair** (este não aparece para o dono).

**Link de Convite** mostra um QR code e um link de uso único, válidos por 24 horas. **Adicionar Membros** gera um convite e abre o compartilhamento do Android. Quem recebe abre o link ou cola em **Grupos → Entrar por link de convite**. O link leva a chave pública do dono para cadastrá-lo no rádio do novo membro.

O rádio do dono valida o convite e emite uma credencial individual. Ele também registra a chave pública que o rádio conhece para o novo membro. Cada mensagem é cifrada com a credencial do membro (AES-CTR + HMAC) e vai em DM autenticada pelo rádio, só para quem foi aceito. O dono precisa estar alcançável para aprovar entradas e distribuir mensagens. Use até 12 membros e textos de até 52 bytes UTF-8. Todos os membros precisam da versão 0.3; o protocolo v2 não conversa com a 0.2.x.

As reações seguem o mesmo caminho: o rádio do membro envia a reação cifrada ao rádio do dono, que confirma e a repassa aos outros membros. Trocar ou remover a reação também chega a todos. Quem ainda está numa build anterior à 95 não vê as reações dos outros.

A lista de membros mostra o dono (selo roxo **Dono**), os administradores (selo verde **Admin**) e os membros, com "● Online (−84 dBm)" ou "Visto há…". O cartão **Seu papel** explica o que o seu rádio pode fazer no grupo. O rádio do dono envia a lista aos membros sempre que ela muda; o radar no topo pede de novo. Toque em um membro para abrir o perfil. O botão de conversa abre uma DM (não aparece na sua própria linha). Para o dono e os administradores, o cartão abaixo do papel traz **Link de Convite**, **Adicionar membro** (convite enviado numa conversa do app), **Remover membro** e **Tornar administrador**; os dois últimos abrem a lista de quem o seu papel alcança. Toque e segure um membro para as mesmas ações e as demais permitidas ao seu papel:

- O **dono** remove qualquer membro, torna ou deixa de tornar administrador e aceita uma chave pública nova.
- Um **administrador** gera convites, remove membros comuns e torna membros comuns administradores. O pedido vai ao rádio do dono, que confere a hierarquia. Só o dono rebaixa um administrador.
- Um **membro** não remove ninguém. Ninguém remove o dono, e um administrador não remove outro administrador.

Se o rádio de um membro passar a anunciar outra chave pública, a linha mostra "Chave pública mudou" e o dono para de entregar mensagens a esse nó até tocar em **Aceitar nova chave pública**. Confirme a troca com a pessoa antes. O MAC do rádio não entra na verificação, porque o Android não informa o endereço dos nós remotos.

Um membro removido deixa de receber mensagens novas e suas solicitações passam a ser recusadas. O dono pode gerar um novo convite individual para autorizá-lo de novo. Mensagens já enviadas podem ficar no histórico de quem as recebeu.

## Ajustes: uma aba por rádio e a aba Aplicativo

**Ajustes** tem três abas: **Meshtastic**, **MeshCore** e **Aplicativo**. Cada aba de rádio usa as cores do site do protocolo (verde do meshtastic.org, azul do meshcore.io). Ao entrar abre a aba do rádio conectado; com os dois conectados, a última usada. Deslize para o lado para trocar de aba. A busca no topo procura nas três abas e mostra de qual aba é cada resultado.

O topo de cada aba de rádio mostra nome, modelo, firmware, estado da conexão e bateria, com o botão Conectar, Reconectar agora ou Desconectar. Com o rádio desconectado aparece a **última configuração conhecida** (somente leitura). Perfil de energia, bateria e posição continuam editáveis.

As abas **Meshtastic** e **MeshCore** têm só o que é gravado no rádio, muda o que ele transmite na malha ou descreve o hardware dele. O comportamento do app com cada rádio (reconexão, retransmissão de áudios, lista de nós no celular) fica na aba **Aplicativo**.

Seções de cada aba de rádio:

- **Identidade:** Usuário e Segurança.
- **Rádio e malha:**
  - LoRa e Canais;
  - Saltos por mensagem e Função na malha, no Meshtastic;
  - Anúncios e contatos, no MeshCore.
- **Dispositivo:**
  - Perfil de energia e Bateria do rádio;
  - Economia do rádio (Meshtastic): modo de economia e desligamento na bateria;
  - Avisos no dispositivo: LED, buzzer e vibração do rádio;
  - Posição e GPS. No MeshCore, compartilhar a posição liga no rádio "Incluir a localização nos anúncios". Sem isso, o firmware tira as coordenadas do anúncio e os outros nós não veem o rádio no mapa. Com "Não enviar posição", a opção volta a ficar desligada (se foi o app que a ligou).
- **Módulos** (Meshtastic): Telemetria, Store & Forward e vizinhos.
- **Manutenção:**
  - Hardware detectado e Administração;
  - Limpar a base de nós do rádio (Meshtastic).

**Administração**, nas duas redes:

- **Reiniciar o rádio.**
- **Desligar o rádio:** só volta pelo botão, pelo reset ou ao religar a energia. Depois de desligar, o app para de tentar reconectar; depois de ligar o rádio, toque em **Reconectar** na aba Conexões.
  - No Meshtastic, aparece só nas placas que informam que desligam por comando.
  - No MeshCore, precisa do firmware 1.19 ou mais novo. Se a placa não tiver desligamento no firmware, o app avisa que ela continuou ligada.
- **Limpar a base de nós do rádio:**
  - No Meshtastic, o rádio apaga a base dele e reinicia.
  - No MeshCore, os contatos gravados no rádio são removidos um por vez e continuam no app. A opção **Manter favoritos e membros de grupos fechados** vem marcada. Sem o contato gravado, o rádio não troca mensagens diretas com aquela pessoa até o contato voltar.
- **Restaurar configurações de fábrica:**
  - No Meshtastic, a chave e os nós conhecidos são mantidos.
  - No MeshCore, tudo é apagado, inclusive o par de chaves, e o rádio volta com uma identidade nova. Por isso há dupla confirmação, a segunda digitando RESTAURAR.

Mudanças de LoRa, dispositivo, posição, avisos e módulos fazem o rádio Meshtastic reiniciar; o app reconecta sozinho.

Cada tela de ajuste tem um único botão, **Salvar e aplicar**, que salva no app e grava no rádio quando for o caso. Ele fica inativo enquanto a tela mostra exatamente o que está gravado: no rádio (a cópia da configuração que o app lê dele) ou nas preferências do app. Mude um valor na tela e ele acende. Enquanto o rádio responde aparece **Aplicando…**; com a gravação confirmada aparece **✓ Salvo e aplicado** e o botão se apaga. Se o rádio não responder, o botão volta a ficar ativo e se apaga sozinho quando a conferência ler os valores certos do rádio. Se a configuração do rádio mudar por outro meio (outro app, a tela do rádio), o botão acende de novo.

Toda subtela de Ajustes, os detalhes do grupo e a conversa aberta voltam ao arrastar o dedo da esquerda para a direita: a página acompanha o dedo e sai ao passar de um terço da largura (ou com um gesto rápido). Controles que se movem para o lado, como a onda de um áudio e os controles deslizantes, continuam com o próprio gesto.

### Confirmação e conferência das alterações (Meshtastic)

Cada alteração espera até 30 s pela resposta do rádio. A chave de sessão do rádio é reaproveitada por até 4 min, então uma gravação em várias etapas não pede a chave a cada passo.

- **Rádio reiniciou antes de confirmar:** acontece muito no passo final, que salva tudo. O app trata isso como "gravado, conferindo".
- **Sem resposta nenhuma:** a tela mostra "Sem resposta do rádio" em vez de "não confirmou".

Depois de gravar, o app confere o que o rádio guardou:

- **Se o rádio reiniciou:** a conferência é feita quando ele reconecta.
- **Se não reiniciou:** o app pede as seções de volta depois de 20 s.

O resultado é um aviso de "conferida" ou a lista do que ficou diferente, com o valor enviado e o valor no rádio. A diferença também vira uma notificação do tipo Bateria e conexão. Se o rádio não voltar em 5 min, o app avisa que não conseguiu conferir.

### Avisos no dispositivo (LED e buzzer)

**Meshtastic:**

- **LED:**
  - pulsação (o LED que pisca para mostrar que o rádio está ligado);
  - piscar ao receber mensagem ou alerta (sino).
- **Buzzer:**
  - modo do buzzer, a partir do firmware 2.6: todos os sons, desligado, só notificações, só sons do sistema ou só mensagens diretas;
  - tocar ao receber mensagem ou alerta;
  - buzzer passivo (PWM).
- **Vibração**, quando a placa tem vibra-motor.
- **Avançado:** duração de cada sinal e repetição até a mensagem ser lida.

Os avisos de mensagem usam o módulo Notificação Externa, que o app liga sozinho quando alguma opção está marcada. Buzzer e vibra são detectados pela configuração do rádio ou pelo modelo da placa.

**MeshCore:** o protocolo não tem um comando padrão para LED ou buzzer. O app mostra as variáveis do firmware com esses nomes, quando existem, e grava sem reiniciar. Sem elas, a tela informa "Não suportado por este firmware".

### Hardware detectado

O app mostra ou esconde ajustes conforme o que o rádio tem:

- **Meshtastic:**
  - Bluetooth, Wi-Fi e desligamento remoto vêm dos metadados do firmware.
  - O GPS vem da configuração de posição.
  - Buzzer e vibra vêm da configuração do rádio ou do modelo da placa.
  - A tela é estimada pelo modelo da placa.
- **MeshCore:**
  - GPS, LED e buzzer vêm das variáveis do firmware.
  - Bluetooth, Wi-Fi e USB vêm da forma de conexão.

Em **Hardware detectado → Liberar todos os ajustes** você força a exibição de tudo, mesmo sem o módulo; isso serve para preparar a configuração antes de instalar um GPS ou uma tela. **Detectar novamente** reconecta e lê o hardware outra vez.

### Perfis de energia

Cada rádio tem o seu perfil: **Economia**, **Equilibrado**, **Desempenho** ou **Personalizado**. O perfil tem duas partes.

**No aplicativo** (vale na hora ao tocar em **Salvar e aplicar**):

- desconectar com a malha quieta, os minutos sem tráfego e o intervalo para voltar a buscar mensagens;
- a espera máxima entre tentativas de reconexão;
- a prioridade da conexão Bluetooth (baixo consumo, equilibrada ou alta);
- a verificação de presença nas conversas abertas.

**No rádio** (gravado pelo mesmo **Salvar e aplicar**, com o rádio conectado):

- modo de economia do rádio, tela, intervalos do GPS, telemetria e Wi-Fi;
- potência de transmissão, com potência adaptativa opcional entre um mínimo e um máximo.

| | Economia | Equilibrado | Desempenho |
|---|---|---|---|
| Desconecta com a malha quieta | sim, após 10 min; volta a cada 15 min | não | não |
| Reconexão (espera máxima) | 2 min | 1 min | 10 s |
| Bluetooth | baixo consumo | equilibrado | alta prioridade |
| Presença nas conversas | a cada 15 min | a cada 5 min | a cada 2 min |
| Economia do rádio (Meshtastic) | ligada (BLE 60 s, sono leve 300 s) | desligada | desligada |
| Tela | 15 s | 60 s | 300 s |
| GPS do rádio: envio / leitura | 30 min / 15 min | 15 min / 5 min | 5 min / 1 min |
| Telemetria | 60 min | 30 min | 15 min |
| Wi-Fi do rádio | desligado | mantido | mantido |
| Potência | 17 dBm, adaptativa de 10 a 20 | 20 dBm | máxima da região |

**Personalizado** começa com os valores do perfil que estava escolhido; depois você muda o que quiser.

**Salvar e aplicar** salva o perfil no app e, com o rádio conectado, mostra a lista do que muda nele (valor atual → novo), guarda a configuração atual e grava tudo numa transação. Cancelando essa lista, só o app muda. Com o rádio desconectado, só o app muda; o botão volta a acender quando o rádio conectar com valores diferentes dos do perfil. **Restaurar a configuração anterior do rádio** volta aos valores guardados. O Wi-Fi nunca é desligado quando o app está conectado ao rádio por Wi-Fi.

A potência pesa pouco na bateria de um cliente, porque o rádio transmite pouco tempo. Ela pesa num roteador movimentado ou numa placa de 1 W. A potência adaptativa usa o vizinho mais fraco ouvido diretamente nos últimos 30 minutos:

- sobe 3 dB quando o SNR dele fica abaixo de −7 dB;
- desce 2 dB quando o SNR fica acima de +5 dB.

No MeshCore ela muda a cada 10 minutos, sem reiniciar o rádio. No Meshtastic muda no máximo a cada 6 horas, porque gravar LoRa pode reiniciar o rádio.

**Bateria do rádio:** a tecnologia da bateria serve para estimar a carga pela tensão. As opções são Li-ion cilíndrica, LiPo, LiFePO4, NiMH e chumbo-ácido. O ajuste é guardado **por rádio**: cada rádio conectado mantém o seu, e um rádio novo começa com a última tecnologia escolhida na rede.

- **Faixa de tensão:** "Padrão da tecnologia" usa a curva completa da célula, por exemplo LiPo de 3,00 V a 4,20 V. "Personalizada" permite definir a tensão de 0 %, como o ponto em que o rádio desliga, e a de 100 %, a carga completa:
  - **Curva da tecnologia (recomendado):** a descarga real da célula, reescalada para a sua faixa. Exemplo: LiPo com 3,35–4,20 V e o rádio em 3,74 V dá ≈17 %.
  - **Linear:** uma reta entre os dois valores. Na LiPo ela mostra carga demais no meio da descarga; no mesmo exemplo daria ≈46 %.
  - A faixa precisa ter pelo menos 0,3 V e ficar dentro dos limites da tecnologia: de 2,5 a 4,4 V para uma célula de lítio, de 2,7 a 4,8 V para NiMH e de 10,5 a 14,8 V para chumbo-ácido.
  - Ao trocar a tecnologia com uma faixa personalizada, o app pergunta se você quer usar a faixa padrão da nova tecnologia.
- **Origem do percentual (só Meshtastic):** "Informado pelo firmware" mostra o número que o rádio calcula, com uma curva fixa da placa. "Calculado pelo app" ignora esse número e usa a sua faixa e a correção. O MeshCore só informa a tensão, então nele o app sempre calcula, e o valor aparece com "≈".
- **Correção da leitura:** soma um valor a toda tensão informada pelo rádio, para compensar uma placa que lê baixo ou alto. **Calibrar** calcula a correção pela tensão de 100 %: use-o com a bateria recém-carregada e o rádio fora do carregador há alguns minutos.
- **Prévia ao vivo:** a tela mostra a faixa em uso, a leitura atual com o percentual resultante e o limite mínimo convertido em volts.
- **Leitura estável:** a carga usa a média das leituras dos últimos 15 minutos, para que a queda de tensão durante uma transmissão não mude o número.
- **Rádio na tomada:** quando um rádio Meshtastic informa alimentação externa, o topo mostra "Na tomada", e os avisos de mínimo ficam suspensos.
- **Tecnologia que não combina:** se o rádio informar uma tensão impossível para a tecnologia escolhida, a linha Bateria do rádio fica vermelha e o app avisa uma vez por notificação. Exemplos: mais de 3,8 V com LiFePO4, ou menos de 2,85 V com LiPo.
- **Limite mínimo:** avisa e, se marcado, desliga o rádio Meshtastic.
- **Limite máximo:** avisa para tirar o carregador.

### Reconexão (Ajustes → Aplicativo → Conexão com os rádios)

Quem conecta é sempre o app: o rádio não consegue chamar o celular.

- **Reconectar ao chegar mensagem:** enquanto o rádio está desconectado pela economia ou fora de alcance, o app escuta o Bluetooth dele em baixo consumo.
  - No modo de economia, o Meshtastic religa o Bluetooth quando chega uma mensagem para o celular. Quando esse anúncio volta depois de 30 s de silêncio, o app reconecta.
  - Um rádio que volta ao alcance é reconectado no primeiro anúncio.
  - O MeshCore anuncia sempre, sem indicar mensagem nova. Por isso, desconectado pela economia, ele é consultado no intervalo do perfil.
- **Reconectar ao abrir conversas ou ajustes:** abrir Conversas, uma conversa ou os Ajustes do rádio reconecta na hora. Enviar uma mensagem também reconecta.

### Saltos por mensagem (Meshtastic)

Cada mensagem leva um limite de saltos: um a mais do que a distância conhecida até o destino, dentro do mínimo e do máximo escolhidos (padrão 1 a 3). Destinos sem rota conhecida e canais usam o máximo.

### Presença nas conversas

Com uma conversa aberta, um contato que não foi ouvido dentro do intervalo do perfil recebe um pedido de telemetria. A resposta atualiza a presença.

Contatos, Mensagens Diretas e o cabeçalho da conversa mostram "● Online (−84 dBm)" para quem foi ouvido dentro do dobro do intervalo do perfil, com mínimo de 5 min. Os demais aparecem como "Visto há 25 min (−97 dBm)". No perfil Economia não há varreduras, e a presença mostra só o último valor conhecido. Nos grupos o app consulta um membro calado por vez, no máximo uma vez por minuto. O cabeçalho do grupo mostra quantos membros estão online e a faixa de sinal (RSSI). O pedido não é feito enquanto o rádio está enviando.

### Aba Aplicativo

Só o que muda o funcionamento do app no celular e os ajustes globais:

- **Geral:**
  - Aparência e Trocar abas deslizando;
  - **Idioma do app:** Automático (segue o idioma do celular), Português, English ou Español. No Android 13 ou mais novo a escolha também aparece em Configurações do Android › Apps › Mesh Unity › Idioma. Num celular em outro idioma, o Automático mostra o app em inglês;
  - **Permissões**, com a situação de cada permissão e um botão para pedir de novo.
- **Notificações:** notificações e segundo plano (veja abaixo).
- **Mensagens:**
  - Entrega privada, Áudio LoRa e Ponte entre redes;
  - **Retransmitir áudios**, com uma opção para cada rede.
- **Conexão com os rádios:**
  - Reconexão do Meshtastic e Reconexão do MeshCore;
  - Troca automática pela bateria do celular;
  - Encerrar sessões de rádio.
- **Dados:**
  - Dados no celular, Fazer backup e Restaurar backup;
  - Limpar nós de cada rede, só no celular: o rádio não é alterado.
- **Sobre:** **Sobre o Mesh Unity** abre o ícone, o nome e a versão do app, o botão **Página do Projeto** (github.com/Mesh-Unity/MeshUnity) e o cartão **Apoie o Mesh Unity**, com o Pix do projeto: o QR Code (toque para ampliar e mostrar a outra pessoa), **Copiar chave Pix** e **Pagar no app do meu banco**. Este último copia o código Pix copia e cola e mostra os bancos instalados no celular; escolha um, abra a área Pix, cole o código e escolha o valor. **Outro app** compartilha o código. Nenhuma função do app depende de doação.
- **Lembrete de apoio:** depois de 7 dias de uso e 10 mensagens entregues (✓✓), uma faixa fina aparece no topo da tela inicial ao abrir o app, com **Apoie com Pix**, que abre o cartão Pix. Ela some sozinha em 15 segundos ou no ✕, volta só depois de 60 dias e aparece no máximo 2 vezes. **Lembrete de apoio**, logo abaixo de Sobre o Mesh Unity, desliga a faixa.
- **Atualizações:** o app confere no GitHub, no máximo a cada 12 horas e só com internet, se saiu uma build nova. Quando sai, aparece no topo da tela inicial a faixa **Nova versão: Build N · Atualizar**. Ela mostra o que mudou e o tamanho, e oferece **Atualizar**, **Agora não** ou **Pular esta**. **Atualizar** baixa o APK com barra de progresso e entrega a instalação ao Android, que pede para confirmar. Na primeira vez, o Android pede para permitir que o Mesh Unity instale apps. Em Ajustes › Aplicativo › Sobre, **Atualizações** procura na hora e **Aviso de nova versão** liga ou desliga a faixa.

**Troca automática pela bateria do celular:** abaixo do limite e fora do carregador, os dois rádios usam o perfil Economia no lado do app. Cada um volta ao seu perfil ao carregar ou 10 pontos acima do limite.

### Tempo de ar (Ajustes → Aplicativo → Mensagens)

A malha é dividida com todos os nós ao alcance. O app conta o tempo que cada envio ocupa no ar e mostra, por rede, o total da última hora e quanto foi de cada tipo de tráfego.

- **O que é limitado:** só o que o app manda por conta própria (recibos, sondas de presença, novas tentativas, posição automática, gateway e controle de grupos). O limite padrão é 3 % da hora (108 s) e pode ir de 1 % a 10 %.
- **O que nunca espera:** suas mensagens e áudios.
- **Canal cheio:** quando o rádio Meshtastic informa o canal acima de 25 % de uso, o tráfego automático também espera.

As regras completas estão em [POLITICA-REDES.md](POLITICA-REDES.md).
### Notificações

Cada tipo tem os próprios ajustes: **Mensagens privadas**, **Mensagens de grupos** e **Bateria e conexão**.

- **Som:**
  - silencioso, padrão do sistema ou qualquer som de notificação do Android;
  - tocar num som toca uma prévia.
- **Vibração:** sem vibração, padrão do sistema, curta, dupla, longa, pulsante, batimento ou SOS, com prévia.
- **Prioridade alta:** a notificação aparece no topo da tela.
- **Luz de notificação do celular**, se o aparelho tiver.
- **Ajustes do Android para este tipo:** abre os ajustes do sistema para esse tipo de notificação.

O Android só deixa mudar som e vibração recriando o canal de notificação. Por isso, mudar algo aqui substitui o que tiver sido ajustado para aquele tipo nos ajustes do Android. O modo Não perturbe continua valendo, e silenciar uma conversa ou grupo continua acima de tudo isso.

Na primeira abertura o app explica e pede de uma vez Bluetooth, localização, microfone e notificações. Em seguida pede o acesso ao armazenamento e, por fim, a execução contínua.

### Dados guardados no celular

O app mantém uma cópia viva dos dados em **Armazenamento interno/MeshUnity**: o banco (conversas, contatos, nós, grupos), todos os ajustes, inclusive os rádios conectados, e os codecs de voz instalados. A cópia é atualizada alguns segundos depois de cada alteração e quando o app vai para o segundo plano. Ela não é apagada na desinstalação.

- **Android 11 ou mais novo:** o app abre a página "Acesso a todos os arquivos" do Mesh Unity. Ligue a opção e volte.
- **Android 8 a 10:** o pedido comum de armazenamento aparece junto com os demais.

Ao reinstalar, com o acesso liberado, o app encontra a cópia, restaura tudo e reinicia sozinho. Se a instalação atual já tiver dados, ele pergunta antes de substituir. Uma cópia feita por uma versão mais nova do app não é aberta. Codecs que a versão instalada não consegue carregar são descartados da cópia.
## Importação e chaves do rádio

Em **Ajustes → Aplicativo → Fazer backup**, escolha o que entra no arquivo:

- **Configurações do app.**
- **Preset de cada rádio** (Meshtastic e MeshCore separados): perfil e Personalizado, bateria, posição, saltos, reconexão e a configuração anterior guardada. Só aparecem os rádios já usados neste celular; com os dois, você marca um ou ambos.
- **Lista de contatos.**
- **Conversas armazenadas.**
- **Grupos vinculados:** grupos fechados com funções, membros e chaves de acesso. Guarde esse arquivo em local seguro.

Endereços de rádios pareados e chaves privadas dos rádios nunca entram no backup.

**Restaurar backup** mostra só as categorias que o arquivo tem e restaura as que você marcar. A importação mescla os dados, ignora conversas duplicadas e preserva os detalhes de contato que já estavam preenchidos. Um grupo que já existe no celular mantém o número de canal local. Os arquivos antigos, só de contatos ou só de conversas, continuam aceitos.

Em **Conexões → Identidade e QR code**, copie ou compartilhe a chave pública e use o QR code. A chave privada fica só em **Ajustes → aba do rádio → Segurança**: **Revelar chave privada** pede confirmação para exibir a chave do próprio dispositivo. No Meshtastic, ela precisa estar disponível na configuração de segurança enviada pelo firmware. No MeshCore, o firmware Companion precisa permitir a exportação da chave. Depois de revelar, escolha **Copiar chave privada**, **Compartilhar chave privada** ou **Salvar chave privada**. A opção de salvar usa o seletor de arquivos do Android e grava a chave hexadecimal em um arquivo de texto sem criptografia no destino escolhido.

## Mapas e ATAK

O mapa usa o **MapLibre** com os mapas vetoriais do **OpenFreeMap**, que não pedem chave de acesso. **Estilo e camadas** troca o estilo (Liberty, Bright, Positron, Dark ou Fiord), liga ou desliga as ligações e os nomes dos nós, escolhe as fontes on-line e limpa o cache.

Os botões ficam numa barra flutuante no topo:
- **Mostrar todos:** enquadra todos os nós.
- **Filtros.**
- **Estilo e camadas.**
- **Áreas off-line.**
- **Localizar nó.**
- **Minha localização.**

Logo abaixo da barra, o seletor **Local · On-line · Ambos** escolhe de onde vêm os nós:
- **Local:** nós ouvidos pelos seus rádios.
- **On-line:** nós publicados nos mapas da internet.
  - Meshtastic: **meshmap.net**, cerca de 1 MB, atualizado a cada 10 min com o mapa aberto.
  - MeshCore: **map.meshcore.dev**, cerca de 20 MB, atualizado a cada 6 h e só no Wi-Fi. "Atualizar agora" pergunta antes de usar dados móveis.
- **Ambos:** as duas fontes juntas.

Os nós próximos se juntam em círculos numerados, como no meshmap.net:
- verde até 10 nós;
- amarelo até 50;
- laranja acima disso.

Toque num círculo para aproximar.

Cada nó dos seus rádios é um ícone redondo:
- **Cor:** verde no Meshtastic e azul-claro no MeshCore. Fica cinza quando o nó não é ouvido há 2 h.
- **Símbolo do tipo:** torre para roteador/repetidor, GPS para rastreador/sensor e celular para os demais.
- **Seu rádio:** tem a borda na cor de destaque.
- **Nós on-line:** são menores. Ao tocar num deles, o app mostra o modelo, a função, quando foi visto e a fonte.

Linhas roxas ligam o seu rádio aos nós ouvidos diretamente e seguem as rotas de contato informadas pelo MeshCore. O percurso de uma mensagem aparece em laranja, com as paradas numeradas. Para abri-lo, toque no rodapé de saltos da mensagem ("2 saltos … 🗺 percurso"). Quando o rádio não informa os repetidores, o cartão mostra só o número de saltos.

Toque num nó para abrir o painel com bateria, RSSI/SNR do último pacote e distância em saltos.
- **Telemetria** pede dados novos ao nó pela malha. No MeshCore, o contato precisa permitir telemetria.
- **Rota** faz traceroute no Meshtastic ou mostra a rota conhecida do contato no MeshCore.

### Áreas off-line

**Áreas off-line → Baixar a área visível** baixa a região que está na tela:
1. Dê um nome à área.
2. Escolha o detalhe máximo, até o zoom 14: ruas e números.
3. Confira a estimativa de blocos e de tamanho e toque em **Baixar**.

Cada área fica limitada a 6.000 blocos, para não sobrecarregar o servidor gratuito. Uma área grande pede para aproximar o mapa ou reduzir o detalhe.

A lista **Áreas salvas** mostra o nome, a data, o tamanho e se a área está completa. Cada área tem quatro ações:
- **Ver** enquadra a área no mapa.
- **Renomear.**
- **Exportar** gera um arquivo `.db` com só aquela área.
- **Apagar.**

**Importar área (.db)** adiciona uma área exportada em outro celular.

A área guarda o estilo usado no download. Sem internet, use o mesmo estilo.

Toque em **Minha localização** para centralizar o mapa na posição do telefone. O botão usa a permissão de localização do Android e mostra a precisão quando o aparelho a informa. Toque no marcador, no atalho **Ver coordenadas** ou em um nó para copiar a latitude e longitude ou compartilhar um link. Os nós também oferecem exportação XML CoT e envio de posição por multicast UDP na LAN.

## Compilação e testes

Com JDK 17 ou posterior, SDK Android 35 e Android Studio ou Gradle:

```sh
./gradlew :app:assembleDebug
```

Para gerar o APK apenas com as ferramentas do SDK:

```sh
ANDROID_SDK_ROOT=/caminho/do/sdk ./tools/build-debug.sh
```

Esse script requer Android Build Tools 35.0.0 e gera **dist/Mesh-Unity-debug.apk** com chave de depuração. Ele não compila o código nativo do Codec2 nem inclui o LiteRT; para o APK completo use o Gradle. A saída Gradle fica em **app/build/outputs/apk/debug/**.

```sh
./tools/test-protocol.sh
```

Os testes JVM incluem sessões simuladas dos dois adaptadores, enquadramento serial, cabeçalho v3, remontagem fora de ordem, paridade, limites de pacote, empacotamento de índices AudioDec, recibos e cifra de grupo. Para ensaios em Android, **python3 tests/radio_fixture.py** oferece dois rádios simulados locais. No emulador, conecte a **10.0.2.2:14403** para Meshtastic e **10.0.2.2:15000** para MeshCore. Interoperabilidade, alcance, BLE, USB e desempenho em LoRa exigem testes em rádios físicos.

## Referências

- [Voicetastic v3](https://github.com/voicetastic/voicetastic-core/wiki/Voice-Protocol)
- [Meshtastic — esquemas protobuf](https://github.com/meshtastic/protobufs)
- [MeshCore — protocolo Companion](https://github.com/meshcore-dev/MeshCore/blob/main/docs/companion_protocol.md) e [alocação de tipos](https://github.com/meshcore-dev/MeshCore/blob/main/docs/number_allocations.md)
- [MeshApp](https://github.com/smikme/meshapp), [Reticulous](https://github.com/reticulous), [MeshCore Open TAK](https://github.com/jade-on-mesh/meshcore-open-tak) e [Organic Maps](https://github.com/organicmaps/organicmaps)

A implementação do aplicativo é própria e usa as referências para interoperabilidade e desenho. O Gradle Wrapper é distribuído sob Apache-2.0, conforme os avisos em seu código.

A leitura e geração de QR codes usa ZXing Core 3.5.3, distribuído sob Apache-2.0. [ZXing](https://github.com/zxing/zxing)
