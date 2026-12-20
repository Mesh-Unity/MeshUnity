# Histórico de mudanças

A partir da Build 88, cada versão leva o número da build, que é o mesmo versionCode do Android: Build 89, Build 90 e assim por diante. Essa regra vale até a versão 1.0. As entradas anteriores mantêm o nome que tinham.

## Build 120

- **Backup e restauração em um lugar só:** em Ajustes › Aplicativo, a nova tela Backup e restauração reúne o backup do app (fazer, restaurar e a cópia protegida no celular) e, para cada rádio já usado (Meshtastic e MeshCore), exportar a chave privada, importar a chave privada e o preset do rádio.
- **Importar chave privada para o rádio:** cole a chave ou abra o arquivo salvo por "Exportar chave privada". O MeshCore aceita 64 bytes (128 caracteres hex); o Meshtastic, 32 bytes em hex ou base64. Antes de gravar, o app mostra a nova chave pública ao lado da atual e avisa o que muda. Depois o rádio reinicia, e o app confere se a chave pública nova é a esperada. Se o firmware MeshCore tiver sido compilado sem importação de chave, o app avisa.
- **Versão estável:** inclui a voz Mimi da Build 119, que segue experimental; o pacote `mimi.zip` está no release da Build 119.

## Build 119 (Experimental)

- **Voz Mimi, experimental:** novo codec de voz por IA, o Mimi da Kyutai, a 1,1 kbps e 24 kHz. Manda cerca de 20 % menos bytes que o Codec2 1300, com voz bem mais natural. Instale o pacote `mimi.zip` (cerca de 163 MB, anexo a este release) em Ajustes › Áudio e imagens LoRa › Instalar Mimi (experimental); depois ele aparece como quarta opção no gravador. Quem recebe precisa do Mesh Unity Build 119 ou mais novo e do mesmo pacote; versões anteriores ignoram essas mensagens.
- **Lento em celulares simples:** num Moto g04s, 14,6 s de fala levaram cerca de 15 s para compactar e 19 s para descompactar. O app guarda os últimos áudios Mimi já descompactados, então ouvir de novo é imediato.
- **Versão experimental:** este release é uma pré-versão. O atualizador do app não a oferece; instale o APK manualmente.

## Build 118

- **Curva da bateria em forma de equalizador:** na bateria do rádio (MeshCore e Meshtastic), a faixa de tensão personalizada agora é uma curva de 21 pontos, de 0 % a 100 % de 5 em 5. Toque numa barra e deslize o ponto, ou use − e + para ajustar 0,01 V. Cada ponto fica sempre acima do anterior. "Curva da tecnologia" recomeça pela descarga real da célula, e "Linear" liga 0 % a 100 % numa reta. Uma faixa personalizada salva antes vira curva sozinha, com os mesmos 0 % e 100 %.
- **Parar uma conexão vale até reabrir o app:** ao tocar em Parar, Desconectar, "Agora não" ou "Parar reconexão" na notificação, o app desiste do rádio, inclusive de uma tentativa já em andamento. Nada em segundo plano tenta de novo: voltar à tela, religar o Bluetooth, um anúncio do rádio ou o plano de energia. A conexão volta na próxima vez que o app for aberto, ou antes se você mandar conectar.
- **Brasil 902 saiu da lista de regiões do Meshtastic:** o padrão no Brasil é o Brasil ANZ. Um rádio que já esteja em Brasil 902 continua mostrando essa região.

## Build 117

- **Padrão Brasil no Meshtastic:** a lista de regiões começa com **Brasil ANZ (915–928 MHz)**, a faixa permitida pela Anatel. Ao escolher, o app preenche a região ANZ, o preset LongFast e o slot de frequência 20 (919,875 MHz). Com o slot fixo, o LongFast (chave AQ==) continua como secundário na rede pública mesmo com um canal primário privado. Vale no assistente da primeira configuração e em Ajustes › LoRa. A faixa Brasil 902 (902–907,5 MHz) continua disponível em "Mais regiões".

## Build 116

- **A conversa desce até o que você enviou:** depois de responder uma mensagem lá em cima (ou de enviar texto, voz, imagem ou localização), a tela vai até a mensagem nova. Antes, o fechamento da barra de resposta e o teclado faziam a conversa ficar parada no ponto antigo.

## Build 115

- **Respostas como nos outros mensageiros:** a mensagem respondida aparece num bloco no topo do balão, com barra colorida, o nome de quem escreveu ("Você" para as suas) e o texto, ou o tipo (Localização, Imagem, Áudio). Tocar no bloco leva à mensagem original. Vale para conversas diretas e grupos, no Meshtastic e no MeshCore. Pelo rádio a resposta continua saindo como "> trecho" seguido do texto, então outros apps e versões anteriores leem igual.
- **Lista de conversas:** a prévia de uma resposta mostra o que foi dito, sem a linha da citação.
- **Menu da conversa:** sai também **Adicionar contato** das conversas diretas; contatos se adicionam pela aba Contatos.

## Build 114

- **Diálogos com o visual novo:** todas as janelas que abrem sobre a tela ganham bordas arredondadas, borda fina azul-clara e um ✕ para fechar. Cada opção fica numa caixa tocável; nas escolhas, a marcada aparece contornada com ✓. Os botões de baixo também viram caixas, e o principal fica preenchido.
- **Filtrar o mapa:** as opções viram caixas com ícone (Meshtastic, MeshCore, online e contatos salvos) e ✓, com Cancelar e Aplicar lado a lado.
- **Posição de um nó dentro do app:** a janela de um ponto no mapa ganha **Enviar no app**, que manda a posição como localização para a conversa ou o grupo escolhido. O envio para outros apps passa a se chamar **Compartilhar fora do app**.
- **Menu da conversa mais curto:** sai **Compartilhar localização**, que já está no botão ao lado da caixa de mensagem. Nos grupos sai também **Adicionar contato**.
- **Membros nos detalhes do grupo:** o dono e os administradores têm agora **Adicionar membro**, **Remover membro** e **Tornar administrador** direto na tela, sem precisar tocar e segurar.
- **Administradores promovem:** um administrador pode tornar um membro comum administrador. O pedido vai ao rádio do dono, que confere os papéis e envia a lista nova a todos. Só o dono rebaixa administradores.

## Build 113

- **Aviso de canal público:** ao abrir um grupo cujo canal usa uma chave que qualquer um conhece, aparece um aviso discreto acima das mensagens. Vale para a chave padrão do Meshtastic (ou canal sem chave), o canal Public do MeshCore e os canais com hashtag do MeshCore. O × esconde o aviso daquele canal. Grupos fechados do Mesh Unity, que têm cifra própria, não mostram o aviso.
- **X25519 em tempo constante:** a conta que cria a chave das mensagens privadas entre apps Mesh Unity pelo canal #meshunity passa a levar sempre o mesmo tempo, sem depender dos bits da chave privada. O resultado é o mesmo de antes, então a compatibilidade com o MeshCore e com versões anteriores continua igual.

## Build 112

- **Backup com senha:** o arquivo exportado em Fazer backup passa a ser cifrado com uma senha escolhida na hora (mínimo de 8 caracteres). Sem a senha, o arquivo não abre.
  - A cifra é AES-256-GCM, com a chave derivada da senha por PBKDF2-SHA256. Um arquivo alterado ou cortado é recusado.
  - Backups antigos, sem senha, continuam sendo restaurados normalmente.
- **Cópia no celular protegida:** a cópia automática em MeshUnity/dados (conversas, grupos, rádios e ajustes) passa a ser cifrada.
  - A senha é criada uma única vez e só é pedida para restaurar depois de reinstalar o app.
  - Sem senha, a cópia fica desligada. A cópia antiga, sem proteção, é apagada assim que a primeira cópia cifrada fica pronta.
  - Os codecs de voz continuam sem cifra, porque não contêm dados pessoais.

## Build 111

- **Assinatura própria do projeto:** o APK passa a ser assinado com a chave do Mesh Unity, e não mais com uma chave de depuração. Ninguém consegue publicar um APK falso que se instale por cima do app.
  - Quem tem a Build 110 ou anterior precisa, uma única vez: exportar um backup, desinstalar, instalar a Build 111 e restaurar o backup.
  - O SHA-256 do certificado está no README para conferência.
- **APK sem modo de depuração:** pelo cabo USB (adb) não é mais possível ler os dados privados do app, como as chaves dos rádios e os segredos dos grupos.
- **Atualização conferida:** antes de instalar, o app confere o SHA-256 do APK baixado com o arquivo `.apk.sha256` publicado no release e recusa um APK assinado com outra chave.

## Build 110

- **Sinal (dBm) de volta nas mensagens do MeshCore:** depois do Padrão Brasil, as mensagens deixaram de mostrar o dBm por dois motivos, agora corrigidos.
  - Com 22 dBm, dois rádios próximos recebem um sinal tão forte que o rádio mede 0 dBm (ou um pouco acima). O app tratava 0 como "sem medição" e escondia o valor. Agora mostra "0 dBm" ou "+N dBm". No Meshtastic, 0 continua significando que o sinal não foi medido.
  - Com múltiplos ACKs ligados, a confirmação de entrega chega primeiro num pacote MULTIPART, que o app não lia. Agora o sinal e os saltos da confirmação vêm desse pacote também.

## Build 109

- **Aviso de mensagens não lidas, como em outros mensageiros:** um círculo vermelho com o número de mensagens não lidas aparece no canto do ícone da aba Conversas.
  - O número conta as mensagens diretas. Quando só há mensagens de grupo não lidas, aparece um ponto vermelho sem número.
  - Os botões Meshtastic, MeshCore e Híbrido mostram o mesmo aviso no canto, cada um com as mensagens do seu protocolo. O Híbrido soma os dois.
  - A aba Mensagens Diretas mostra o número em vermelho, e a aba Grupos mostra a contagem em cinza.
  - Conversas silenciadas não entram nos avisos. Acima de 99, o aviso mostra "99+".

## Build 108

- **Correção do hash de caminho na tela de LoRa do MeshCore:** ao abrir a tela com o plano Brasil, o campo mostrava 2 bytes mesmo com o rádio em 1 byte, e o botão "Salvar e aplicar" ficava ativo sem mudança. Agora o campo mostra o valor do rádio, e só a troca de plano para Brasil sugere 2 bytes.

## Build 107

- **Padrão Brasil no MeshCore:** a tela de LoRa do MeshCore ganhou, no topo, um cartão que compara o rádio com os valores de referência do meshcore.com.br (página de 10/08/2026) e aplica tudo com um toque.
  - Itens comparados: frequência 923,125 MHz, largura 62,5 kHz, SF 8, CR 4/8, potência de 22 dBm (o limite da ANATEL; uma placa que alcança menos usa o máximo dela), hash de caminho de 2 bytes e múltiplos ACKs ligados.
  - Cada item mostra ✓ quando já está certo ou "valor atual → referência", e um selo conta as diferenças.
- **Hash de caminho:** novo campo nos parâmetros de rádio do MeshCore, com 1, 2 ou 3 bytes (até 64, 32 ou 21 saltos). O app lê o valor do rádio ao conectar e grava com o comando do firmware, que guarda o valor depois de reiniciar.
  - Escolher o plano Brasil sugere 2 bytes. Um aviso lembra que repetidores com firmware anterior ao 1.14 descartam hashes de 2 e 3 bytes.
  - Firmwares antigos, que não informam o hash, mostram um aviso no lugar do campo.
- **Comandos para repetidores:** a mesma tela lista os comandos da referência (hash, anúncios, atrasos, detecção de loop, múltiplos ACKs, AGC e regiões), com botão para copiar e colar no gerenciamento remoto. O atraso de transmissão muda conforme o local escolhido: telhado 0,5, prédio 1,0 ou pico 2,0.

## Build 106

- **Saltos nas mensagens privadas recebidas pelo MeshCore:** uma mensagem que chega por um caminho já conhecido não informa os saltos. Antes, a linha abaixo dela mostrava "saltos —"; agora mostra "Direta" ou o número de saltos do caminho que o rádio guarda para aquele contato. O sinal (dBm e SNR) já aparecia e continua igual.
  - Quando o caminho do contato é apagado, a contagem guardada também é apagada.

## Build 105

- **Dados de envio nas mensagens privadas do MeshCore:** abaixo de cada mensagem privada confirmada aparecem os saltos, o sinal (dBm) e o SNR, como já acontecia no Meshtastic.
  - Os números vêm do pacote de confirmação (ACK) que o rádio de destino mandou de volta. Quando ele passou por repetidores, a rota até o mapa também fica guardada.
  - Quando a confirmação volta por um caminho já conhecido, que não informa os saltos, vale o número de saltos até o contato que o rádio guarda.
  - Mensagens enviadas antes desta build continuam com "saltos —", porque esses dados não foram guardados na época.

## Build 104

- **Gráficos de cada rádio na aba Conexões:** abaixo do indicador de bateria, cada rádio conectado mostra dois gráficos das últimas 24 horas.
  - **Carga nas últimas 24 h:** a porcentagem da bateria ao longo do dia, com fundo azul quando o rádio estava na tomada e uma linha tracejada vermelha em 20%. No canto aparece quanto a bateria cai por hora, medido no último trecho de pelo menos uma hora fora da tomada.
  - **Picos de uso por hora:** uma barra por hora com os pacotes que o rádio enviou e ouviu. A hora de pico fica destacada e aparece no canto com o número de pacotes.
  - Os gráficos começam vazios e se preenchem enquanto o rádio fica conectado. A carga é anotada a cada 5 minutos, ou na hora se ela mudar 3 pontos ou o rádio entrar ou sair da tomada. Quando o rádio fica mais de meia hora sem leituras, a linha da carga é interrompida.
  - O histórico fica só no celular: não entra no backup nem na cópia automática.

## Build 103

- **Bateria na aba Conexões:** cada rádio conectado mostra a carga ao lado do nome, no lugar do botão "Mostrar no topo" / "No topo". O botão saiu porque, com dois rádios conectados, o topo da tela já mostra os dois.
  - O indicador traz um ícone de pilha preenchido até a carga, a porcentagem e a tensão. A cor segue a carga: verde com 50% ou mais, amarelo de 20 a 49% e vermelho abaixo de 20%.
  - Com o rádio na tomada, o ícone ganha um raio e o texto diz "Na tomada", em azul.
  - No MeshCore a porcentagem continua com "≈", porque é estimada pela tensão.
  - O indicador só mostra a carga e não responde ao toque; a tela se atualiza sozinha quando a carga muda.

## Build 102

- **Tradução, etapa 1d (fim da etapa 1):** o app inteiro tem inglês e espanhol. Entraram os textos que faltavam: estado da conexão com o rádio e PIN, regiões e presets LoRa, perfis de energia e tipos de bateria, tempo de ar, grupos fechados, melodias do buzzer, codecs de voz, modelos de IA, backup, mapa on-line e QR codes.
  - **Automático** agora segue o idioma do celular: português, inglês ou espanhol; um celular em outro idioma vê o app em inglês. English e Español não estão mais marcados como "(parcial)".
  - Os testes de protocolo continuam rodando sem Android: uma classe `Text` lê os textos do app, e nos testes devolve o português de `values-pt`.
  - Estados de mensagem antigos guardados no celular (voz e imagem entregues, voz incompleta, importada do histórico) também aparecem traduzidos.

## Build 101

- **Tradução, etapa 1c:** Ajustes (aba Aplicativo, ajustes de cada rádio, LoRa, canais, segurança, avisos no dispositivo, administração, posição e GPS, energia, bateria, tempo de ar, sons, entrega, voz, ponte e gateway), a aba Conexões, o assistente inicial, o PIN, as notificações e as mensagens do serviço de rádio já têm inglês e espanhol.
  - Os canais de notificação do Android trocam de nome junto com o idioma do app.
  - A palavra que se digita para confirmar a restauração de fábrica do MeshCore segue o idioma: RESTAURAR em português e espanhol, RESET em inglês.
  - Datas em Contatos e no caminho das mensagens seguem o idioma escolhido, e os tamanhos de imagem (Leve, Normal, Detalhada) também foram traduzidos.
  - Ainda em português: nomes de regiões e presets LoRa, perfis de energia, Pix, grupos fechados e alguns textos de estado da conexão. Eles ficam para a etapa 1d; até lá, English e Español seguem marcados como "(parcial)".

## Build 100

- **Aviso de nova versão e atualização pelo próprio app.** O app confere no GitHub, no máximo a cada 12 horas e só com internet, se saiu uma build nova. Quando sai, uma faixa fina aparece no topo da tela inicial: "⬇ Nova versão: Build N · Atualizar".
  - Tocar em **Atualizar** mostra o que mudou e o tamanho do download, com três escolhas: **Atualizar**, **Agora não** e **Pular esta**.
  - **Atualizar** baixa o APK do GitHub com uma barra de progresso, que pode ser cancelada. O app confere se o arquivo é mesmo uma versão mais nova do Mesh Unity e entrega a instalação ao Android, que pede para confirmar.
  - Na primeira vez, o Android pede para permitir que o Mesh Unity instale apps. Depois de ativar e voltar, a instalação continua sozinha.
  - Em Ajustes › Aplicativo › Sobre, **Atualizações** procura na hora, e **Aviso de nova versão** liga ou desliga a faixa. Só a lista pública de versões é consultada; nada sobre o celular ou sobre você é enviado.
- **Tradução, etapa 1b:** os textos de Conversas, Contatos, Mapa, imagens, voz e grupos saíram do código e já têm inglês e espanhol. Quem escolher English ou Español em Idioma do app vê essas telas traduzidas; o resto continua em português até as próximas etapas.
  - Os estados das mensagens (na fila, entregue, recebendo imagem…) continuam gravados como antes e só a tela os mostra traduzidos, então nada muda nas conversas antigas nem entre celulares.
  - As datas entre as mensagens seguem o idioma escolhido.

## Build 99

- **Primeiro passo para o Mesh Unity em vários idiomas** (plano em `docs/plano-traducao.md`).
  - Nova opção **Idioma do app** em Ajustes › Aplicativo › Geral: Automático (segue o idioma do celular), Português, English ou Español. No Android 13 ou mais novo, a escolha também fica em Configurações do Android › Apps › Mesh Unity › Idioma, e o serviço e as notificações seguem o mesmo idioma.
  - Os textos vão sair do código aos poucos, tela por tela. Enquanto isso, quase tudo continua em português, English e Español aparecem como "(parcial)", e o Automático fica em português, para ninguém ver uma tela meio em inglês.
  - O inglês passa a ser o idioma padrão dos textos: quem usar um idioma ainda sem tradução verá o app em inglês quando a tradução terminar.
  - Nova verificação `tools/check-strings.py`: confere que todos os idiomas têm os mesmos textos e marcadores e conta os textos que ainda estão no código. Textos que viajam pelo rádio (reações, ponte, convites, gateway) continuam fixos e não entram na tradução.

## Build 98

- **Lembrete de apoio discreto.** Depois de 7 dias de uso e 10 mensagens entregues (✓✓), uma faixa fina de uma linha aparece no topo da tela inicial: "♥ Gostando do Mesh Unity? Apoie com Pix".
  - Tocar em **Apoie com Pix** abre Sobre o Mesh Unity já no cartão Pix. O ✕ fecha a faixa, e ela também some sozinha depois de 15 segundos.
  - Ela só aparece ao abrir o app, na tela inicial, nunca dentro de uma conversa. Volta só depois de 60 dias, no máximo 2 vezes no total, e não volta mais depois de "Apoie com Pix".
  - A contagem fica só no celular. Em Ajustes › Aplicativo › Sobre, **Lembrete de apoio** liga ou desliga a faixa.

## Build 97

- **Rodapé das mensagens numa linha só.** O rodapé de uma mensagem enviada a um canal com ponte (hora, canal, "↪ MeshCore", "aguardando recibos", 👥 e ✓) não quebra mais em duas linhas em telas mais estreitas: a letra diminui um pouco até tudo caber, e o ✓ fica no lugar.

## Build 96

- **Ponte entre Meshtastic e MeshCore mais clara.**
  - No Mesh Unity, a mensagem que chega pela ponte mostra quem a escreveu, na cor da rede de origem, seguido de "↪ ponte B8C2". Antes aparecia o rádio da ponte como autor e o texto "↪ Ana (Meshtastic): …". Os apps oficiais continuam vendo a linha como antes. O que a ponte do seu celular enviou aparece com o texto limpo e "↪ ponte · Ana (Meshtastic)" acima.
  - O que você escreve num canal ligado à ponte, no celular que faz a ponte, também vai para a outra rede. Antes a ponte só repassava o que recebia pelo rádio.
  - Quando a sua mensagem volta pela ponte de outro celular, ela não aparece de novo como mensagem nova. A sua mensagem ganha a marca "↪ MeshCore via B8C2" (ou "↪ MeshCore", se foi a ponte deste celular).
  - Uma localização não vai mais e volta entre duas pontes: a ponte reconhece a localização pelo lugar, mesmo quando outra ponte mudou o nome.
  - Com duas pontes na mesma região, cada uma espera de 3 a 7 segundos antes de repassar o que recebeu. Se a outra ponte já repassou, ela não repete, e a mensagem não chega duplicada do outro lado.
  - A ponte mostra o nome que o rádio anuncia na malha, não o apelido que você deu ao contato neste celular.

## Build 95

- **Reações nos grupos fechados.** Reagir a uma mensagem de grupo fechado agora mostra a reação aos outros membros; antes ela ficava só no seu celular.
  - A reação vai cifrada ao rádio do dono, como as mensagens do grupo, e o dono a repassa a cada membro. Trocar ou remover a reação segue o mesmo caminho.
  - Todos os membros precisam da Build 95 ou mais nova para ver as reações dos outros.

## Build 94

- **Apoie o Mesh Unity com Pix.** Em Ajustes → Aplicativo → Sobre, o cartão de apoio traz o QR Code Pix do projeto (toque para ampliar), **Copiar chave Pix** e **Pagar no app do meu banco**.
  - **Pagar no app do meu banco** copia o código Pix copia e cola e pergunta qual banco abrir, entre os instalados no celular. No banco, cole o código na área Pix e escolha o valor.
  - **Outro app** compartilha o código. Nenhuma função do app fica bloqueada.

## Build 93

- **Novo endereço do projeto.** O botão **Página do Projeto**, em Ajustes → Aplicativo → Sobre, abre github.com/Mesh-Unity/MeshUnity.

## Build 92

- **Topo com os dois rádios.** Com Meshtastic e MeshCore conectados, o topo mostra um cartão por rádio, lado a lado.
  - Cada cartão tem o ícone da rede na cor dela, a bateria (ou `Na tomada`), a tensão e a própria barra de atividade.
  - Com um rádio só, o topo continua como antes.
  - O texto encolhe para caber, sem quebrar linha.

## Build 91

- **Aviso ao enviar áudio e imagem.** Logo depois de confirmar o envio, aparece a notificação curta `Processando o envio, aguarde...` enquanto o app comprime e põe na fila. Ela substitui o antigo `Comprimindo com Lyra v2…`, que só aparecia no Lyra.
- Testado: com `Não enviar posição` no MeshCore, o app desliga `Incluir a localização nos anúncios` no rádio.

## Build 90

- **Posição do MeshCore no mapa dos outros.** O firmware MeshCore tira as coordenadas do anúncio quando `Incluir a localização nos anúncios` está desligado. Assim, os outros nós não viam o rádio no mapa, mesmo com o app enviando a posição a cada 15 min.
  - Ao compartilhar a posição (GPS do celular ou do rádio) ou usar `Enviar minha posição`, o app liga essa opção no rádio.
  - Com `Não enviar posição`, ela volta a ficar desligada, mas só se foi o app que a ligou.
  - `Posição e GPS` avisa que a posição fica visível para os nós no alcance e pode aparecer em mapas públicos.

## Build 89

- **Aviso no envio de imagem.** O diálogo `Enviar imagem` mostra um quadro explicando que a imagem perde qualidade no rádio. Ele recomenda imagens vetoriais ou com poucos detalhes (desenhos, ícones, esquemas, mapas simples, textos grandes).
- As opções Leve, Normal e Detalhada ficam sempre numa linha: o texto diminui para caber, em vez de quebrar.

## Build 88 (antes 0.4.0-etapa7.68)

- **Tons de cinza é o padrão de envio de imagens.** A troca continua em Ajustes → Áudio e imagens LoRa → `Imagens enviadas`. Cada opção agora tem uma descrição com os números medidos, e Tons de cinza aparece como recomendada.
- **Botões de codec sem os raios (⚡).** Cada botão mostra só o nome e o bitrate.
- A legenda da imagem chegando mostra o tempo restante numa segunda linha.

## 0.4.0-etapa7.67

- **Imagens: algoritmo LoRa 0.4-mod.** O app testa cinco tamanhos (0,8× a 1,8× o lado nominal), reduz por média de área com nitidez leve e dá a cada tamanho a melhor qualidade que cabe no limite de bytes. Depois decodifica cada um, compara com a foto e envia o mais fiel.
  - Com os mesmos pacotes, a imagem fica de 2,6 a 4,4 dB mais fiel nas simulações, e textos pequenos chegam legíveis.
  - O formato no ar não mudou.
- **Envio em tons de cinza.** Usa 70% dos bytes, o que dá cerca de 30% menos pacotes.
  - Em Ajustes → Áudio e imagens LoRa → `Imagens enviadas`, o padrão pode ser Colorida, Tons de cinza ou Perguntar a cada envio.
  - O diálogo `Enviar imagem` tem a chave Colorida / Tons de cinza, com tamanho, pacotes e tempo de cada opção.
- **IA fiel.** Ao ampliar uma imagem recebida, o resultado do Real-ESRGAN é misturado com uma ampliação clássica, que pesa mais onde a IA diverge, e inventa menos letras e traços. `IA máxima` mantém o resultado puro.
- **Entrega mais rápida:**
  - Quem recebe manda a confirmação duas vezes, a segunda de 4,5 a 7 s depois.
  - Quando o último pedaço (ou uma sonda) chega e faltam pedaços, o pedido sai em cerca de 2,5 s, em vez de esperar 30 s de silêncio.
  - A primeira sonda sai cerca de 10 s depois do último pedaço, em vez de 22 a 55 s.
  - Em envios com mais de 12 pacotes, quem recebe avisa no meio do caminho quais pedaços faltaram. O aviso só sai quando há lacunas.
- **Progresso visível:**
  - Nos balões enviados: barra, etapas (Na fila › Enviando i/n › Confirmando › Entregue), tempo restante e contagem até a próxima tentativa.
  - Do lado de quem recebe, a voz aparece enquanto chega, com barra, "x/n pedaços" e tempo restante. A imagem chegando ganhou uma barra.
## 0.4.0-etapa7.66

- **Corte de silêncio configurável** em Ajustes → Áudio e imagens LoRa → Gravação e codec → `Corte de silêncio no envio`:
  - `Não cortar`: envia a gravação inteira, com as pausas.
  - `Só início e fim`: tira o silêncio antes e depois da fala.
  - `Início, fim e pausas longas`: o padrão, como antes; as pausas ficam com 0,3 s.

## 0.4.0-etapa7.65

- **Correção: envio de áudio ou imagem parado quando o Bluetooth do rádio reconecta no meio do envio.**
  - O que acontecia: no teste da Lyra pelo MeshCore, o S21 reconectou ao rádio durante o envio. A fila de saída continuou presa à sessão antiga e nenhum pedaço chegou ao moto; o envio só andou com "Tentar novamente".
  - O que mudou: a fila de envio passa para a nova sessão do mesmo rádio e reenvia o pedaço que estava em trânsito. A 7.62 já tinha feito isso para a recepção e as confirmações; faltava a saída.
  - Depois da correção, a Lyra pelo MeshCore (26 pacotes) chegou em 1 min 35 s, dentro da estimativa.
- A legenda da imagem recebida põe "✨ Melhorada por IA" (ou "melhorando com IA…") numa segunda linha; em telas estreitas o "IA" ficava cortado.
- Matriz de teste com moto e S21, nos dois sentidos, todos entregues com confirmação:
  - Meshtastic: Codec2 1300, Codec2 700, Lyra e imagens Normal e Detalhada.
  - MeshCore: Codec2 1300, Codec2 700, Lyra e imagens Leve e Normal.
  - Nos dois celulares: os três codecs tocaram e a ampliação por IA funcionou (moto: cerca de 8,6 s para 160×120).
## 0.4.0-etapa7.64

- **Correção: `GPS do rádio` oferecido em `Compartilhar localização` num rádio sem GPS.** No Heltec V4 com MeshCore e sem módulo GPS, a opção aparecia ativa, com `agora`. A posição que ela mandaria era a do celular, que o app põe no anúncio quando a fonte é `GPS do smartphone`, não uma leitura do rádio.
  - Agora a opção só fica ativa quando o rádio tem GPS e ele está ligado, em qualquer placa e nas duas redes. A detecção é a mesma de Ajustes → Hardware: Meshtastic pelo `gps_mode` e MeshCore pela variável `gps`; até o rádio responder, vale a última detecção.
  - Sem módulo, a opção fica apagada com `este rádio não tem GPS`. Com o GPS desligado, ela mostra `GPS do rádio desligado` e o atalho para religar.

## 0.4.0-etapa7.63

- **Ampliação de imagens recebidas por IA**, no próprio celular, sem internet.
  - Modelo: Real-ESRGAN General x4v3 (BSD-3-Clause), em LiteRT. Ele não vem no APK: importe em Ajustes → **Áudio e imagens LoRa** → **Imagens recebidas**. Aceita o `.tflite` ou o `.zip` do Qualcomm AI Hub, e o app testa o modelo antes de instalar.
  - Cada imagem recebida inteira é ampliada 4 vezes em segundo plano (160×120 vira 640×480), em blocos de 128 px com sobreposição para não deixar emendas. O resultado fica guardado; a original continua no histórico.
  - O balão mostra "melhorando…" e depois "✨ Melhorada por IA". Na tela inteira, o botão **Ver original** / **Ver melhorada** alterna entre as duas.
  - A opção **Melhorar imagens recebidas com IA** vem ligada e pode ser desligada.
  - No S21: cerca de 2,5 s por imagem Normal com o modelo float. A versão quantizada (w8a8) saiu mais lenta (cerca de 7 s) e com cores menos fiéis, então o recomendado é o float (4,7 MB).
- A tela de ajustes "Áudio LoRa" passou a se chamar **Áudio e imagens LoRa**.
- Uma imagem que esgota as tentativas e fica guardada para reenvio mostra "Imagem guardada • reenvia quando o contato voltar", em vez de "Áudio guardado".
## 0.4.0-etapa7.62

- **Correção: áudio ou imagem parados quando o Bluetooth do rádio reconecta no meio da transferência.**
  - O que acontecia: no teste pelo MeshCore, a ligação do S21 com o rádio caiu por tempo esgotado depois de 4 de 13 pedaços e voltou sozinha. A montagem continuou presa à sessão antiga, então os pedaços seguintes eram descartados e o pedido dos que faltavam nunca saía. A imagem ficou "Incompleta".
  - O que mudou: uma transferência em andamento passa para a nova sessão do mesmo rádio, tanto ao receber quanto ao enviar (pedidos de reenvio e sondas).
- Os estados da imagem agora falam de imagem: "Enviando imagem", "aguardando confirmação da imagem", "Imagem entregue no destino", "Tentativas encerradas • imagem sem confirmação".
- Um envio de imagem interrompido ao reabrir o app passa a ser marcado como interrompido, como já acontecia com o áudio.
## 0.4.0-etapa7.61

- **Imagens pelo LoRa**, nas duas redes (Meshtastic e MeshCore, conversa direta e canal). Há um botão novo de imagem ao lado da localização, com "Tirar foto" ou "Escolher da galeria".
- A foto é reduzida e comprimida em WebP. O app oferece três tamanhos, cada um com os KB, os pacotes e o tempo estimado no enlace atual:
  - **Leve:** 120 px, até cerca de 1 KB;
  - **Normal:** 160 px, até cerca de 1,8 KB;
  - **Detalhada:** 240 px, até cerca de 3,4 KB.
- No perfil Economia, só a Leve.
- O primeiro pacote leva uma prévia de cores de cerca de 36 bytes. Quem recebe vê a imagem borrada, com "Recebendo · 3/9 fragmentos", até chegar o resto. Se faltar um pedaço, ela fica como "Incompleta".
- A imagem usa a mesma entrega em pedaços do áudio: paridade nos canais, pedido dos pedaços que faltam, recibo de entrega, "Tentar novamente" e "Cancelar envio".
- Toque na imagem para vê-la na tela inteira. "Baixar" salva em .webp. A imagem entra no backup (`imageBase64`).
- Só o Mesh Unity 7.61 ou posterior mostra a imagem. A ponte entre redes não repassa imagens.
## 0.4.0-etapa7.60

- **AudioDec retirado.** Sai do menu de codecs, de Ajustes → Áudio LoRa e da cópia no armazenamento compartilhado. O pacote do modelo instalado é apagado ao abrir o app. Áudios AudioDec já recebidos continuam no histórico e no backup, marcados como "AudioDec · antigo", mas não tocam mais ("formato antigo · não suportado").
- **Voicetastic só para receber.** O app não grava nem converte mais para AMR-NB: saem o chip Voicetastic, a faixa de taxas e o campo "Bitrate AMR-NB" dos Ajustes. Áudios Voicetastic recebidos continuam tocando, e podem ser salvos e copiados.
- **Tentar novamente** reenvia o mesmo áudio, sem a opção de recodificar para AMR-NB.
- Codecs de envio: Codec2 (padrão), Codec2 700 e Lyra v2. Quem tinha Voicetastic ou AudioDec como padrão passa para o Codec2.
- O ONNX Runtime, usado só pelo AudioDec, saiu do app: o APK ficou bem menor.
- Documentação atualizada (USO, FONTES, README); o script de exportação do AudioDec foi removido.
## 0.4.0-etapa7.59

- **Novo codec de voz: Codec2**, feito para voz em rádio, no próprio celular e sem modelo para instalar. Passa a ser o padrão. Tem dois modos: **Codec2** (1,3 kbps, 175 B/s) e **Codec2 700** (0,7 kbps, 100 B/s). Um áudio de 10 s ocupa cerca de 9 pacotes LongFast no 1300 e 5 no 700, contra cerca de 19 no Lyra e 31 no Voicetastic. A voz soa mais "de rádio", mas é bem inteligível. Só outro Mesh Unity 7.59+ toca. O perfil Economia passa a usar o Codec2 700.
- O Codec2 1.2.0 (LGPL-2.1, drowe67/codec2) é compilado a partir do código-fonte, só com a parte de voz (`app/src/main/jni`, cerca de 230 KB por arquitetura). As tabelas de quantização são geradas a partir dos arquivos originais.
- O corte do silêncio no começo e no fim e o encurtamento das pausas para 0,3 s, que já existiam, valem também para o Codec2.
- Backup e restauração (`codec2Base64`), duração na onda, salvar, copiar e reenviar como Voicetastic funcionam com o Codec2.
## 0.4.0-etapa7.58

- **Tocar numa resposta leva à mensagem citada.** A conversa rola até a mensagem original e a destaca por um instante, como em outros mensageiros. A citação vai no próprio texto (para funcionar pelo rádio e em outros apps), então a original é achada pelo começo: a mensagem anterior mais recente cujo trecho coincide. Se ela não estiver mais na conversa, o app avisa.

## 0.4.0-etapa7.57

- **Notificações e sons** (Ajustes › Aplicativo; era "Notificações e segundo plano"). A tela tem uma grade com três colunas, Celular, Meshtastic e MeshCore, e as linhas Som, Vibração, Luz/LED e Só alertas (sino). A linha "Vincular", alinhada às colunas, faz as colunas marcadas mudarem juntas. Os botões Tudo / Só alertas / Silêncio valem para as colunas vinculadas. Nada é gravado antes de "Salvar e aplicar". O Meshtastic grava tudo numa única vez, avisando que o rádio reinicia (cerca de 22 s fora do ar, medido no WisMesh Tag). O PWM acompanha o som, como em Avisos no dispositivo.
- **Automático: o som do rádio segue o celular.** Ao conectar, com o celular no silencioso, no vibrar ou no Não perturbe, o som de mensagem do rádio é desligado; os valores anteriores ficam guardados e voltam na conexão seguinte com o celular tocando. A troca só acontece na conexão, nunca enquanto o rádio está conectado, porque cada gravação reinicia o Meshtastic.
- **MeshCore:** o app pergunta ao rádio pelo comando de texto (`get buzzer` / `set buzzer on|off`, firmware v1.19+) se ele tem buzzer. Sem buzzer (Heltec V4, por exemplo), a coluna fica sem opções.
- **Corrigido:** o falso "O rádio não confirmou a alteração" ao salvar Avisos no dispositivo. O rádio reiniciava no meio da gravação e o fechamento da edição apagava a marca de "sem resposta". Agora o app avisa que vai conferir quando o rádio reconectar.
## 0.4.0-etapa7.56

- **Convite de grupo fechado dentro do app:** antes, o convite só podia ser enviado pelo compartilhamento do Android ou copiado.
  - **Link de Convite:** ganhou o botão "Enviar no app". Ele abre a mesma janela usada para encaminhar mensagens (conversas recentes, favoritos, contatos e canais) e coloca o link na conversa escolhida, pronto para enviar.
  - **Adicionar Membros:** agora escolhe uma conversa do app e coloca nela um convite de uso único.
  - "Compartilhar fora do app" continua disponível, e a página do grupo fecha ao abrir a conversa.
## 0.4.0-etapa7.55

Correções da aba **Híbrido**, que não seguia as regras das abas de cada rede:

- **Grupos sem mensagens sumiam:** o Híbrido só listava canais que já tinham mensagem, mais o público. Agora mostra também os grupos fechados (o "teste" do MeshCore) e os canais do rádio ainda sem mensagens.
- **Faltavam botões:** "Entrar por link de convite" e "Abrir canal por número" ganharam versão no Híbrido. Para abrir um canal, o app pergunta de qual rede.
- **Ordem dos grupos:** o canal público de cada rede volta a ficar no topo (Meshtastic, depois MeshCore). Em seguida vêm os mais recentes e, por último, os grupos sem mensagens.
- **Renomear um grupo ou mudar o estado dele** agora atualiza a lista do Híbrido.
- **"Novo grupo" e "Adicionar contato" (chave, câmera ou imagem):** no Híbrido, o app pergunta em qual rede, avisando se aquele rádio está desconectado. Antes, usava sem avisar a rede da última conversa aberta.
- **Abrir Conversas no Híbrido** reconecta os dois rádios configurados, não só um.
- **Deslizar no seletor de rede** passa por Meshtastic → MeshCore → Híbrido, um passo por vez.
- **Aviso de rádio desconectado:**
  - Contatos não mostra mais o aviso para um rádio que nunca foi configurado.
  - Conversas mostra o aviso de um rádio configurado mesmo sem conversas dele naquela aba.
- **Bateria no topo:** no Híbrido, sem escolha em Conexões, mostra sempre o primeiro rádio conectado, e não muda conforme a última conversa aberta.
## 0.4.0-etapa7.54

- **Tempo de ar:** o app conta quanto tempo cada envio ocupa no ar, com a fórmula LoRa e os parâmetros do rádio conectado, e separa o que você manda do que o app manda sozinho.
  - Suas mensagens, áudios e ações nunca esperam.
  - O tráfego automático (recibos, sondas de presença, novas tentativas, posição automática, gateway, controle e histórico de grupos) fica limitado a 3 % da hora por rede, ajustável de 1 % a 10 %. Acima do limite, ou com o canal Meshtastic acima de 25 % de uso, ele espera a vez.
  - Reparos de áudio acima do limite são descartados, e o áudio fica "sem confirmação".
  - Uma nova tentativa que espera mostra "Canal ocupado • nova tentativa em breve".
- **Ajustes → Aplicativo → Tempo de ar (novo):** mostra, por rede, o tempo no ar na última hora, o total por tipo de tráfego, quantos envios automáticos esperaram e o uso do canal informado pelo rádio Meshtastic. Também é onde se escolhe o limite.
- **docs/POLITICA-REDES.md (novo):** regras de convivência com as duas redes: formatos nativos, porta e prefixos do app, tempo de ar, detecção de recursos, marca e licença, processo a cada versão e o rascunho do pedido de porta própria no Meshtastic.
- **Testes:** nova suíte "airtime and network conformance" (13 suítes). Ela confere a fórmula de tempo de ar, os limites, a porta 256 e os prefixos `~MU`, e que o texto comum continua um pacote padrão.
## 0.4.0-etapa7.53

- **Compartilhar localização → GPS do rádio:** "sem fix" saiu. A legenda agora diz o estado real do GPS, lido da configuração do rádio:

  | Legenda | Quando aparece |
  |---|---|
  | "aguardando sinal de GPS · leve o rádio para céu aberto" | O GPS está ligado, mas ainda sem posição |
  | "GPS do rádio desligado" | Meshtastic com `gps_mode` desativado, ou MeshCore com a variável `gps` em 0 |
  | "este rádio não tem GPS" | Meshtastic com `gps_mode` "ausente", ou MeshCore sem a variável `gps` |

- **Link "↻ Religar o GPS do rádio",** abaixo da opção, quando o GPS está desligado:
  1. Uma confirmação explica o efeito: no Meshtastic o rádio reinicia, e o GPS gasta mais bateria.
  2. O app envia o comando ao firmware: `set_config` de posição com `gps_mode` ENABLED no Meshtastic, ou a variável `gps:1` no MeshCore.
  3. Quando o firmware confirma, o app avisa "GPS do rádio ativado" e muda a fonte de posição em Ajustes → Posição para o GPS do rádio, mantendo o intervalo já escolhido.
  4. A configuração do rádio guardada no app também é atualizada.
  5. No Meshtastic, o rádio reinicia ao aplicar a mudança e costuma cair antes de responder. Sem resposta, o app espera o rádio voltar (até 90 s) e confere o `gps_mode` na configuração que o rádio envia de novo, sem dar um falso "GPS não ativado". Testado no moto com o 6b97: depois de reiniciar, o GPS ligou e captou 12 satélites.

## 0.4.0-etapa7.52

- **Correção: o PIN do Bluetooth era pedido a cada reconexão** (moto g04s com o rádio MeshCore 435E). O registro do Bluetooth mostrou a causa:
  - Depois de uma desconexão, o rádio não aceita mais a chave de pareamento guardada no Android.
  - Cada tentativa cai em 5 s (status 8) durante a criptografia.
  - Na terceira queda, o app concluía que o "pareamento não vale mais" e pedia o PIN, embora o PIN não tivesse mudado.
- **Como passou a funcionar:**
  - Com o PIN guardado no app, o pareamento é refeito sozinho: o vínculo antigo é removido e o novo pareamento é respondido com o mesmo PIN.
  - Quando isso dá certo, o app guarda que aquele rádio esquece o pareamento e, nas próximas vezes, o refaz já na primeira queda. Medido no moto: reconexão em cerca de 16 s, sem pedir o PIN.
  - O PIN só é pedido se o pareamento automático também falhar.

## 0.4.0-etapa7.51

- **Rodapé das mensagens enviadas (opção B):** o botão "Ver confirmações" saiu de dentro da bolha.
  - **Em canais e grupos:** o rodapé mostra um contador compacto, "👥 1/3", ao lado do ✓✓. Tocar no rodapé abre a lista de quem confirmou.
  - **Em mensagens diretas:** não há contador.
- **"Tentar novamente" virou um link discreto,** "↻ Tentar novamente", numa linha própria abaixo do rodapé, e não é mais um botão dentro da bolha.
- **Legendas de falha dizem o que o app sabe:** a falta de confirmação, não a falta de entrega. Tocar na legenda vermelha explica o motivo.

  | Legenda | Situação |
  |---|---|
  | "sem confirmação" | Mensagem direta com as tentativas esgotadas |
  | "via e5d0 · sem confirmação" | Enviada por outro rádio (gateway) que não confirmou |
  | "via e5d0 · recusada" | O outro rádio recusou o repasse |
  | "sem resposta do rádio que repassa" | O outro rádio não respondeu |
  | "sem confirmação · contato pode não ter você salvo" | Contato do MeshCore que pode não ter você salvo |
  | "áudio interrompido" ou "envio cancelado" | Áudio que parou ou foi cancelado |

- **Rádio desconectado:** a mensagem em fila mostra "não enviada · rádio desconectado", com o link "↻ Reconectar o rádio". No caso de envio por gateway, o rádio considerado é o da outra rede.
- **Linguagem para leigos:** "gateway" saiu das conversas.
  - Mensagens a caminho aparecem como "via e5d0 · aguardando entrega", com o nome curto do nó.
  - O aviso "Nenhum gateway alcançável agora" passou a "Nenhum rádio ao alcance para repassar a mensagem agora".
  - O termo continua nos Ajustes, onde a função é configurada.

## 0.4.0-etapa7.50

- **Ajustes → Meshtastic/MeshCore → Bateria do rádio** permite definir como a carga é calculada:
  - **Faixa de tensão personalizada:** a tensão de 0 %, como o ponto em que o rádio desliga, e a de 100 %, por exemplo 3,35 V e 4,20 V.
  - **Forma do cálculo:** a curva da tecnologia reescalada para a faixa (recomendado), ou linear.
  - **Origem do percentual no Meshtastic:** o do firmware, ou o calculado pelo app.
  - **Correção da leitura,** com o botão **Calibrar** para usar com a bateria recém-carregada.
  - **Prévia ao vivo:** a leitura atual, o percentual resultante e o limite mínimo em volts.
- **Ajuste guardado por rádio.** Antes ele valia para a rede inteira, então dois rádios MeshCore em celulares diferentes podiam ficar com tecnologias diferentes sem que se notasse. Um rádio novo começa com a última tecnologia escolhida. O ajuste por rádio entra no backup de predefinições.
- **Aviso de tecnologia que não combina:** a linha Bateria do rádio fica vermelha e o app manda uma notificação quando a tensão é impossível para a tecnologia escolhida. Exemplo: um rádio marcado como LiFePO4 que já informou mais de 3,8 V. Era o caso do S21: 3,49 V aparecia como ≈94 %.
- **A carga usa a média das leituras dos últimos 15 minutos,** para que a queda de tensão durante uma transmissão não mude o número.
- **Rádio na tomada:** quando o Meshtastic informa alimentação externa, o topo mostra "Na tomada" e os avisos de mínimo ficam suspensos.
- Testes de host para:
  - a faixa personalizada, nas formas curva e linear;
  - a correção e a origem do percentual;
  - o ajuste por rádio;
  - o aviso de tecnologia e a média das leituras.

## 0.4.0-etapa7.49

- **Ajustes → MeshCore → Administração** agora traz as mesmas funções do Meshtastic, adaptadas ao firmware MeshCore:
  - **Desligar o rádio:**
    - Envia o comando de texto `poweroff` pelo comando 66 do companion, que existe a partir do firmware 1.19 (protocolo 14). O rádio desliga o LoRa, a tela e o GPS e entra em sono profundo.
    - Antes de enviar, um aviso explica que o rádio só volta pelo botão, pelo reset ou ao religar a energia.
    - Se a placa não tiver desligamento no firmware, o rádio responde e continua ligado, e o app avisa.
    - Em firmware mais antigo, o botão aparece desativado, com a explicação.
  - **Limpar a base de nós do rádio:**
    - No MeshCore a "base de nós" são os contatos gravados no rádio. Eles são removidos um por vez pela fila de sincronização de contatos e continuam no app, marcados como "só no app".
    - A opção **Manter favoritos e membros de grupos fechados** vem marcada.
    - O aviso explica que, sem o contato gravado, o rádio não troca mensagens diretas com aquela pessoa até o contato voltar.
  - **Reiniciar** e **Restaurar configurações de fábrica** continuam como antes. A restauração tem dupla confirmação, a segunda digitando RESTAURAR.
- **Desligar o rádio no Meshtastic:**
  - O aviso agora diz que o rádio não pode ser religado pelo app e que, desligado, não recebe nem repassa mensagens.
  - Depois do desligamento, nas duas redes, o app para de tentar reconectar, como em "Desconectar". Depois de ligar o rádio, toque em **Reconectar** na aba Conexões.
- **Testes:** voltaram a compilar e passar.
  - Incluí no script as classes novas Gateway, OpenDirect e LoraPlans, com dublês de SharedPreferences e Store.
  - O teste do handshake MeshCore passou a esperar as leituras de ajuste fino e de adição automática.
  - Há um teste novo do comando de desligar: o comando enviado, a placa que ignora o pedido e o pedido recusado.

## 0.4.0-etapa7.48

- **Assistente de configuração para rádio novo.** Quando conecta um rádio que ainda não foi configurado, o app abre um passo a passo nas cores da rede do rádio, como os apps oficiais.
  - **Como o app reconhece um rádio MeshCore novo:** o nome ainda é o padrão de fábrica (o começo da chave pública, como "f989b8c2", ou "NONAME").
  - **Passos no MeshCore:** boas-vindas → nome do nó → ajuste de rádio (Brasil já marcado: 923,125 MHz · SF8 · BW 62,5 · CR 8; outros países em "Mostrar ajustes de outros países") → pronto, com "Anunciar na malha" e "Ir para Conversas". A potência de transmissão não muda.
  - **Como o app reconhece um rádio Meshtastic novo:** a região LoRa ainda está "Não definida".
  - **Passos no Meshtastic:** região LoRa (ANZ 915 já marcada, Brasil 902 ao lado; as outras em "Mostrar outras regiões") → nome longo e nome curto (até 4 letras) → preset do modem (o padrão da região já marcado; os outros em "Mostrar outros presets") → "Salvar e reiniciar o rádio". O rádio reinicia e reconecta sozinho.
  - Cada passo grava no rádio na hora e só avança se o rádio confirmar.
  - **"Pular configuração"** em todas as etapas, com pontos que mostram a etapa atual.
  - Pular, fechar ou concluir conta como visto: o assistente não aparece de novo para aquele rádio.
- **Arrastar a mensagem para a direita para responder** (conversas diretas e grupos), como no Telegram.
  - A bolha acompanha o dedo, e um ícone de resposta aparece no espaço que fica à esquerda.
  - A 64 dp o ícone acende e o celular vibra de leve. Ao soltar, a bolha volta, abre "Respondendo a …" e o teclado aparece.
  - Soltar antes desse ponto cancela.
  - Rolar a conversa na vertical não dispara a resposta.
  - Voltar para a lista arrastando continua funcionando: comece o arrasto na borda esquerda da tela ou fora das mensagens.
  - "Responder" no menu do toque longo continua igual.
- Testado no emulador:
  - Arrastar uma mensagem abre a resposta com o teclado, sem abrir o menu do toque longo.
  - Arrastar a partir da borda volta para a lista.
  - As telas do assistente MeshCore (azul) e Meshtastic (verde) aparecem certas em celular com fonte 1,3.
  - **Não testado:** gravar no rádio de verdade e a tela final. É preciso um rádio de fábrica ou com nome/região zerados.
## 0.4.0-etapa7.47

- **Texto dos botões sempre numa linha só.** Nenhum botão quebra mais o texto em duas linhas nem deixa o texto invadir a borda.
  - **Botões lado a lado que não cabem** (por exemplo "Reconectar" e "Escrever para a fila", ou "Salvar no rádio" e "Agora não" em tela estreita ou com fonte grande do Android): passam a ficar um embaixo do outro, cada um com a largura toda. Quando há espaço outra vez (girar a tela, tablet), voltam a ficar lado a lado.
  - **Botão sozinho mais largo que o espaço:** termina em "…".
  - **Seletores** (Meshtastic, MeshCore, Híbrido; Mensagens Diretas, Grupos): o texto diminui até caber, sem quebrar.
  - **Barra de abas:** o texto diminui até caber, sem quebrar.
  - **"Visto há…" dos contatos:** o texto diminui até caber, sem quebrar.
  - **Seletor de rede com fonte grande:** se o nome ainda não couber, o logo sai e o nome fica inteiro (antes aparecia "Meshta…").
  - **Etiquetas dos contatos** (por exemplo "Convidar"): sem espaço para o nome inteiro, fica só o ícone, em vez de "Conv…".
  - **Janelas de diálogo** (todas as 75 do app): com fonte grande em tela pequena, os botões empilhados apareciam cortados ou sumiam (por exemplo "Não perguntar de novo" nas permissões). Agora o texto rola e os botões aparecem inteiros.
  - **Aviso "Áudio e grupos fechados…" no topo da conversa:** quebra em quantas linhas precisar, sem perder o fim da frase.
  - **Campo "ID do nó" ao adicionar contato:** a dica ficou mais curta, "ID do nó (só Meshtastic)", e cabe inteira.- **Interface adaptável a tablets e janelas largas** (a partir de 720 dp de largura, inclusive celulares grandes deitados):
  - **Conversas em dois painéis:** a lista fica à esquerda e a conversa abre ao lado, sem trocar de tela.
    - A conversa aberta fica marcada na lista, e a lista mantém a posição de rolagem.
    - Sem conversa escolhida, o painel direito mostra "Escolha uma conversa".
    - O cabeçalho do app continua visível.
  - **Balões de mensagem:** acompanham a largura do painel da conversa, até 640 dp.
  - **Contatos:** os contatos salvos, favoritos e descobertos aparecem em duas colunas.
  - **Propriedades do contato:** em duas colunas. À esquerda, o que o rádio informa; à direita, nome, apelido, observações e a memória do rádio.
  - **Ajustes, Conexões e páginas internas:** largura confortável de leitura, centralizada.
  - **Barra de abas:** centralizada.
- **Celulares:** o layout continua o mesmo. Girar a tela reorganiza a interface conforme a nova largura.
- **Testado no emulador:** tablet (1280 dp), celular comum e celular estreito (360 dp) com fonte do sistema em 130%.
- **Para desenvolvimento:** `gradlew assembleDebug -PwithX86` inclui as bibliotecas x86_64 para rodar no emulador. O APK normal continua só ARM.
## 0.4.0-etapa7.46

- **Contato compartilhado vira cartão na conversa.** Uma mensagem com link de contato (Meshtastic ou MeshCore, recebida ou enviada) não mostra mais o link cru. Ela aparece como um cartão de contato:
  - **Conteúdo do cartão:** iniciais, nome, protocolo, tipo (contato, repetidor, sala ou sensor), ID e um trecho da chave pública.
  - **Situação:** "Já está nos seus contatos" ou "Este é o seu rádio".
  - **Botões:** a ação de cada caso (**Adicionar contato**, **Salvar contato**, **Abrir contato** ou **Ver identidade**). Para contato salvo, também **Conversar**.
  - **Texto escrito junto:** aparece acima do cartão. As linhas automáticas do compartilhamento ("Nome · MeshCore", "Chave pública: …") são omitidas.
  - **Link ilegível:** fica visível e sublinhado, com o aviso "Link de contato inválido: incompleto ou com a chave pública alterada".
- **Lista de conversas, notificações, citações e fixados** mostram "📇 Contato MeshCore: Nome" no lugar do link.
- **Geração do link corrigida:**
  - **Espaço no nome:** sai como `%20`, como no app oficial do MeshCore. Antes saía como "+", que outros apps exibiam literalmente ("Ana+Maria").
  - **Meshtastic sem chave:** contatos de firmware sem chave pública (sem PKC) também geram link.
  - **Envio no app:** quando o link completo não cabe na mensagem da conversa, o app envia sem o nome e, se preciso, também sem o tipo. Um canal MeshCore aceita 100 bytes, e o link MeshCore só com a chave tem 98.
  - **QR code de contato:** ganhou **Enviar no app**, além de **Compartilhar fora do app**.
- **Leitura do link mais tolerante:**
  - pontuação depois do link ("…&type=1." ou entre parênteses);
  - chave em maiúsculas;
  - nomes com espaço ou acento sem codificação, vindos de outros apps;
  - "+" e "%" no nome;
  - Meshtastic em base64 padrão ou com "=";
  - link sem "https://".
- **Leitura do link mais segura:**
  - chave truncada ou zerada é recusada;
  - um link sem chave nunca apaga a chave já conhecida do contato.
- **Ícone de conversa nas propriedades do contato.** O canto superior direito de **Propriedades do contato** ganhou um ícone para iniciar a conversa privada, venha a página de Conversas, Contatos, Mapa, Ajustes ou de um cartão de contato.
  - **Ao tocar:** as páginas abertas por cima se fecham e a conversa com o contato abre.
  - **Mapa:** a janela "Mais" de um nó também tem o ícone.
## 0.4.0-etapa7.45

Correções no suporte ao firmware MeshCore, conferidas com o código oficial (v1.19.0):

- **Reenvio sem mensagem duplicada.** Antes, cada nova tentativa de uma mensagem direta saía com horário novo. Para o MeshCore isso é outra mensagem, então, quando só a confirmação se perdia, o destinatário recebia o texto repetido (no app oficial e no Mesh Unity).
  - **Agora:** toda tentativa mantém o horário original da mensagem e conta a tentativa no byte próprio (0 a 3), como faz o app oficial. O destinatário reconhece a mesma mensagem, e cada tentativa tem sua própria confirmação.
  - **Confirmação atrasada:** uma confirmação que chega de uma tentativa anterior ainda vale.
- **Última tentativa por inundação.** Antes da última tentativa, o app pede ao rádio para esquecer a rota direta aprendida (CMD_RESET_PATH). Assim a mensagem não fica presa numa rota cujo repetidor saiu do ar, e o rádio aprende uma rota nova.
- **Tipo do contato preservado.** O app agora guarda o tipo de cada contato MeshCore (conversa, repetidor, sala ou sensor):
  - **Origem:** vem do registro do rádio e do `type=` dos links `meshcore://contact/add`.
  - **Uso:** é usado ao gravar o contato no rádio e ao compartilhar o link. Antes, todo contato era gravado e compartilhado como "conversa".
  - **Banco de dados:** v15.
## 0.4.0-etapa7.44

- **Visão Híbrido em Conversas e Contatos.** O seletor do topo ganhou uma terceira opção, **Híbrido**, ao lado de Meshtastic e MeshCore.
  - **Conversas:** mensagens diretas e grupos dos dois protocolos numa lista só, da mais recente para a mais antiga.
  - **Contatos:** todos os contatos numa listagem única.
  - **Protocolo visível:** cada linha mostra o símbolo do protocolo (verde Meshtastic, azul MeshCore) antes do nome.
  - **Ao abrir uma conversa:** ela continua sendo de um só protocolo. Ao voltar, a lista Híbrido reaparece. A escolha fica salva.
  - **Contatos descobertos:** "Buscar novos contatos" pede apresentação a todos os rádios conectados.
- **Envio indisponível com o rádio desconectado.** Mensagens para contatos de um protocolo só saem pelo rádio desse protocolo, nunca pelo outro.
  - **Na conversa:** o campo de mensagem dá lugar ao aviso "Rádio X desconectado · envio indisponível", com **Reconectar** (ou **Conectar rádio**, se nenhum foi configurado) e **Escrever para a fila**.
  - **Escrever para a fila:** devolve o campo de mensagem. O que for enviado fica na fila e sai quando o rádio voltar.
  - **Nas listas:** um cartão "Rádio X desconectado" com **Reconectar** aparece no topo. No Híbrido, as linhas do rádio ausente ficam esmaecidas.
- **MeshCore sem contato mútuo entre apps Mesh Unity.** O rádio MeshCore só decifra mensagem direta de quem ele guarda nos contatos.
  - **Quando os dois usam o Mesh Unity e os rádios ainda não têm um ao outro salvo:** a mensagem vai pelo canal **#meshunity**. É um canal hashtag, com chave derivada do nome, que o app instala sozinho numa vaga livre, só depois de ler a lista de canais do rádio, para nunca sobrescrever um canal seu.
  - **Cifra:** a mensagem é cifrada pelo app só para o destinatário, com a mesma troca de chaves X25519 que o MeshCore usa (chave privada lida do rádio e mantida só na memória), AES-128-CTR e HMAC-SHA256. Os outros nós do canal não conseguem lê-la.
  - **Recibo:** a confirmação "Recebida pelo app" volta pelo mesmo canal.
  - **Mensagem direta sem resposta:** quando uma mensagem direta comum se esgota sem resposta para um contato que não é mútuo, o app tenta mais uma vez pelo canal, antes de dar como falha.
  - **Limite:** cerca de 90 bytes de texto por mensagem pelo canal. Exige firmware MeshCore com datagramas de canal (o mesmo requisito do áudio em grupo).
- **"X quer conversar: salvar no rádio?"** Quem recebe a primeira mensagem pelo canal vê uma notificação e uma faixa na conversa, com **Salvar no rádio** e **Agora não**. O app nunca salva sozinho.
  - **Ao salvar:** o app avisa o app do outro lado, que salva este rádio também. A conversa passa a ser direta, com confirmação do rádio, e aparece "X salvou você no rádio".
- **Contato que usa outro app MeshCore.** Quando uma mensagem direta não chega e o contato não é mútuo, a mensagem fica marcada "Não entregue · o contato precisa salvar você no rádio dele".
  - **Notificação:** "X precisa salvar você nos contatos", com **Enviar anúncio** e **Ver meu QR**, no máximo uma a cada 6 h por contato.
  - **Na conversa:** a mesma orientação aparece numa faixa, que pode ser ocultada.
- **Contato mútuo:** o app passa a saber quando os dois rádios guardam um ao outro, pela mensagem direta recebida do contato ou confirmada pelo rádio dele. O histórico existente já conta (banco v14).
## 0.4.0-etapa7.43

- **Link de contato reconhecido também nas mensagens enviadas.** Antes, só as mensagens recebidas com `meshcore://contact/add?...` ou `https://meshtastic.org/v/#...` viravam link com botão. Quem enviava via só texto comum.
- **Agora o link fica sublinhado nos dois sentidos, e o botão muda conforme o caso:**
  - **"Adicionar contato"** em mensagem recebida de um contato que você ainda não salvou.
  - **"Salvar contato"** em mensagem enviada de um contato que você ainda não salvou.
  - **"Abrir contato"** quando o contato já está salvo.
  - **"Seu rádio MeshCore/Meshtastic"** quando a chave é do seu próprio rádio. Abre a identidade e o QR code do rádio.
  - **"Link de contato inválido"** quando a chave não confere.
- A procura do link passou a usar o texto exibido. Antes usava o texto bruto da mensagem, e as posições do destaque podiam não coincidir.

## 0.4.0-etapa7.42

- **Sincronização de contatos entre o app e a memória dos rádios.** O app guarda todos os contatos, e cada rádio guarda só uma parte, limitada pela memória dele. Para cada contato e cada rádio (identificado pelo número do nó, não pelo Bluetooth), o app sabe se o contato está **no rádio**, **só no app** ou **aguardando** gravação ou remoção.
- **Ao conectar:** o app lê a lista do rádio e compara com a sua.
  - **Contato que o rádio guarda e o app não conhecia:** entra no app. No MeshCore vai para Contatos. No Meshtastic, os favoritos do rádio vão para Contatos e os demais nós ficam em Contatos descobertos.
  - **Contato que sumiu do rádio:** continua no app, marcado "só no app", com o motivo (memória cheia ou apagado por outro app). O app nunca apaga um contato sozinho.
  - **Quem prevalece:** nome anunciado, chave, rota e sinal vêm do rádio. Nome personalizado, apelido, favorito do app, grupos e a nova **Observações** ficam só no celular.
  - **Leitura leve:** a lista é lida só ao conectar e quando o rádio avisa de uma mudança (MeshCore: anúncio de contato e contato apagado; Meshtastic: nó novo ouvido). Não há releitura periódica.
- **Fila de alterações:**
  - Pedidos feitos sem o rádio conectado ficam guardados e são aplicados na próxima conexão. Pedidos feitos antes de qualquer rádio conectar valem para o primeiro que conectar.
  - **Ordem:** primeiro as remoções, que abrem espaço, depois as gravações, depois os favoritos.
  - **Falhas:** cada alteração é tentada uma vez por conexão. Depois de 3 falhas as tentativas automáticas param até você tocar em "Tentar de novo". O motivo aparece em Contatos, em Conexões e na página do contato.
- **Comandos no rádio:**
  - **MeshCore:** remover contato (CMD 15) e capacidade da memória (DEVICE_INFO).
  - **Meshtastic:** remover nó (remove_by_nodenum), favoritar e desfavoritar no rádio (set/remove_favorite_node) e leitura do favorito do rádio (is_favorite).
- **Memória cheia:**
  - **Vagas:** Contatos mostra "Memória do rádio: X de Y · Z livres". No Meshtastic o número é estimado pela placa (≈80 nos nRF52, ≈100 nos demais), porque o firmware não informa.
  - **Sugestão:** ao cadastrar com a memória cheia, o app sugere quem remover: os ouvidos há mais tempo, nunca favoritos (do app ou do rádio) nem membros de grupos fechados.
  - **No Meshtastic** também há "Gravar assim mesmo": o firmware apaga o nó mais antigo que não é favorito dele.
- **Telas:**
  - **Contatos:** um ícone ao lado do nome mostra o estado: antena para "no rádio", antena apagada para "só no app", relógio para "aguardando" e relógio vermelho para "falhou".
  - **Página do contato:** novo cartão "Memória do rádio". Os botões são "Cadastrar no rádio", "Remover do rádio" (com confirmação), "Favoritar/Desfavoritar no rádio" (Meshtastic), "Cancelar alteração pendente" e "Tentar de novo". O cartão se atualiza sozinho com a resposta do rádio.
  - **Conexões:** o cartão do rádio mostra "Contatos no rádio: X de Y" e as pendências.
  - **Importar contato** usa a mesma fila: sem o rádio conectado, o contato é gravado quando o rádio conectar.
- **Backup:** as observações entram no backup de contatos. O estado por rádio não entra; ele é refeito ao conectar.
- **Banco de dados:** versão 13, com a tabela `radio_contact` e a coluna `contact.notes`.
- **Não testado nos rádios:** o APK compilou, mas nenhum celular estava conectado ao adb no fim desta etapa.

## 0.4.0-etapa7.41

- **Causa da falha de conexão Bluetooth em vez do número cru.** Antes aparecia "BLE desconectado (8)". O Android informa só um código; o app agora explica a causa provável e mantém o código entre parênteses, para diagnóstico.
  - **8:** "O rádio parou de responder" quando a conexão já estava pronta, ou "O rádio não respondeu" quando ela nem abriu. Se o link chegou a subir e caiu durante a criptografia ou a sincronização, a mensagem é "A conexão caiu antes de concluir… sinal fraco ou um pareamento salvo que não vale mais".
  - **19:** o rádio encerrou a conexão, porque reiniciou ou porque outro celular conectou nele.
  - **22:** o Android encerrou a conexão.
  - **34:** sinal fraco ou rádio travado.
  - **62 e 147:** não foi possível abrir a conexão.
  - **133:** falha genérica do Bluetooth do Android.
  - **257:** o Bluetooth do celular falhou; desligue e ligue o Bluetooth.
  - **61:** a criptografia falhou com a chave guardada no celular, ou seja, o pareamento salvo não confere.
  - **5, 15 e 137:** PIN incorreto ou trocado no rádio.
  - **Tempo esgotado (18 s):** a mensagem diz se o rádio nem respondeu ou se conectou e não concluiu a sincronização.
- **Rádio ausente:** quando o rádio não responde ao pedido de conexão, o app procura o sinal Bluetooth dele por 5 s, no máximo uma vez por minuto.
  - **Sem sinal:** "Rádio não encontrado por perto: desligado, fora de alcance ou conectado a outro celular". O rádio para de anunciar quando outro celular está conectado nele.
  - **Com sinal:** "O rádio está por perto, mas não aceitou a conexão".
- **Pareamento salvo que não confere:** três quedas seguidas durante a criptografia, com o rádio pareado no Android, abrem o diálogo de PIN com essa explicação. A falha 61 abre o diálogo na primeira vez. Nesse caso, "Agora não" volta a tentar a conexão.
- **Causa do pareamento recusado:** o diálogo "PIN do Bluetooth" mostra o motivo informado pelo Android.
  - Motivos: PIN não confere, recusado pelo rádio, cancelado, tempo para digitar esgotado, tentativas demais.
  - Quando foi o app que respondeu com o PIN guardado, a causa diz que esse PIN não foi aceito.
  - O motivo 9 ("removido") não é confiável: o moto o informa também para PIN errado.
- **Botão "Redefinir PIN"** no diálogo de PIN e no cartão do rádio em Conexões:
  - Apaga o PIN guardado no app e o pareamento salvo no Android.
  - Abre a tela "Parear novo dispositivo" do Android; se ela não abrir, abre as configurações de Bluetooth.
  - Ali você toca no rádio e digita o PIN no diálogo do próprio Android. Assim que o pareamento termina, o app reconecta sozinho.
  - Enquanto isso, o cartão em Conexões explica o que fazer.
- **Janela "Aplicando as mudanças no rádio, por favor aguarde a confirmação...":** abre em toda mudança que faz o rádio Meshtastic reiniciar. Vale para LoRa, segurança, função na malha, economia, avisos, módulos, modo de PIN e bateria.
  - O texto quebra em várias linhas, sem cortes, e a linha de baixo mostra a etapa: envio, reinício do rádio, conferência dos valores.
  - A janela só fecha com o resultado: "✓ Configuração… conferida" ou o motivo da falha, e então o botão "OK".
  - Depois de 30 s aparece "Ocultar". O limite é de 6 min.
- **Testado em 09/12/2026:**
  - **Janela no S21 (tema escuro):** liguei e desliguei o "Canal de administração legado" do e5d0. Nas duas vezes a janela mostrou "Conferindo os valores gravados no rádio…" e depois "✓ Configuração do Meshtastic conferida". O canal ficou desligado de novo, como antes. Na primeira tentativa a janela sumiu antes do resultado; não se repetiu.
  - **PIN no V4 do moto:**
    - Gravei o PIN fixo 135790 e reiniciei o rádio. Com 111111 guardado no app, o diálogo mostrou a causa e o "Redefinir PIN".
    - "Redefinir PIN" abriu "Parear novo dispositivo". Toquei no V4 e digitei o PIN no Android, e o app reconectou sozinho.
    - No fim, o V4 voltou ao PIN aleatório; vale quando ele reiniciar.
  - **Não testado no rádio:** as mensagens de rádio ausente e de pareamento salvo que não confere. Elas exigem um rádio desligado ou um pareamento corrompido; o código foi compilado e conferido.

## 0.4.0-etapa7.40

- **Correções após o teste com os dois celulares e os quatro rádios:**
  - **Popup de compartilhar:** a borda agora é uma linha fina de 1 dp, sem o brilho. No tema escuro o brilho deixava a borda grossa. O menu da mensagem e os cartões do mapa continuam com o brilho.
  - **Listas longas (região, preset, slot):** o item escolhido aparece marcado com ✓, em destaque. A lista abre rolada até ele, e antes nada indicava qual estava selecionado.
- **Testado em 09/12/2026:**
  - **Bancada:**
    - moto g04s (tema claro): Meshtastic 6b97 (WisMesh Tag) e MeshCore V4 B45C77FB.
    - Galaxy S21 (tema escuro): Meshtastic e5d0 (WisMesh Tag) e MeshCore "Heltec V4 MeshCore".
  - **LoRa Meshtastic no S21:** ANZ com LongFast dá slot 20 · 919,875 MHz e Brasil 902 dá slot 8 · 903,875 MHz, iguais aos do moto. O teste saiu sem gravar.
  - **LoRa MeshCore no S21:** o preset "Brasil" foi reconhecido. Escolher "Austrália" preenche 915,8 MHz, 250 kHz, SF10 e CR 5. Nada foi gravado.
  - **PIN no V4 do moto, de ponta a ponta:**
    - PIN fixo 135790 gravado; o rádio foi reiniciado pelo app.
    - Depois de esquecer o pareamento, o app respondeu sozinho com o PIN e reconectou, sem diálogo do Android.
    - Com um PIN errado guardado, o app parou de tentar e abriu "PIN do Bluetooth". "Parear de novo" com o PIN certo reconectou.
    - Um pareamento feito à mão nas configurações do Android também foi respondido pelo app.
    - No fim, o V4 voltou ao PIN aleatório.
  - **PIN Meshtastic:** o e5d0 aparece como "PIN fixo · 123456", lido do firmware.
  - **Desligar no S21:** o e5d0 ficou desligado depois de o app ir e voltar do segundo plano, e reconectou quando o app foi reiniciado.
  - **Popup de encaminhar no tema escuro:** as seções abrem e fecham. Recentes, Favoritos, Salvos e Contatos próximos (89) aparecem.
  - **Observado:** logo depois de reinstalar o app, o V4 do moto ficou alguns minutos em "BLE desconectado (8)". A criptografia do link expirava sem terminar, e o problema acabou ao parear de novo. Já tinha acontecido em outra reinstalação; vale acompanhar.

## 0.4.0-etapa7.39

- **LoRa do Meshtastic com tudo o que o firmware implementa (Ajustes › Meshtastic › LoRa):**
  - **Região:** as 38 regiões do protocolo, cada uma com a faixa em MHz ao lado. Os valores vêm da tabela do firmware (RadioInterface.cpp).
    - "Brasil 902 · 902–907,5 MHz" vem no topo, seguida de "Austrália, Brasil e Nova Zelândia (ANZ 915) · 915–928 MHz"; as demais seguem em ordem alfabética.
    - Abaixo do seletor aparecem a potência máxima e o ciclo de trabalho da região. As regiões de radioamador ITU avisam que exigem licença.
    - As regiões novas (radioamador, Europa 866 Lite, Europa 868 estreita) aparecem com firmware 2.8 ou mais novo. As que o firmware ainda não tem (Europa 874 e 917) ficam fora da lista.
  - **Modem:** escolha entre "Preset do modem" e "Parâmetros manuais".
    - Presets: os 17 do protocolo, com largura de banda, SF e CR de cada um, e o padrão da região marcado. A lista mostra só os presets que a região aceita: Lite na Europa 866, Narrow na Europa 868 estreita, Tiny no radioamador 2 m.
    - Manual: largura de banda (de 31,25 a 500 kHz, e até 1625 kHz em 2,4 GHz) e SF de 5 a 12.
    - Taxa de codificação: "Padrão" ou de 4/5 a 4/8. Com preset, ela só pode aumentar a do preset.
  - **Frequência:**
    - Slot "Automático" (pelo nome do canal principal ou do preset) ou um slot fixo, todos listados com a frequência em MHz.
    - Frequência fixa e correção do cristal.
    - A frequência em uso é recalculada na hora, como no firmware: largura do slot, djb2 do nome e slot fixo da região.
  - **Transmissão:** limite de saltos, potência, transmissão ligada, ignorar ciclo de trabalho, ganho de recepção ampliado (SX126x), ventoinha do amplificador, ignorar mensagens vindas do MQTT e permitir envio ao MQTT.
  - **Correções:** o nome usado no cálculo do slot era "LongModerate" e passou a ser "LongMod", como no firmware; no modo manual o nome passou a ser "Custom". A tabela de faixas também foi corrigida: Filipinas 868 é 868–869,4 MHz.
- **LoRa do MeshCore com presets por região:** o seletor "Preset da região" traz os 27 presets que a comunidade MeshCore sugere, os mesmos do app oficial.
  - O primeiro é "Brasil · 923,125 MHz · 62,5 kHz · SF8 · CR 4/8"; os demais seguem em ordem alfabética.
  - Escolher um preset preenche frequência, banda, SF e CR. Mudar um valor à mão mostra o preset correspondente, ou "Personalizado" se nenhum corresponder.
- **Listas longas** (regiões, presets, slots) abrem em diálogo, com o texto quebrando em várias linhas. Os outros seletores do app também deixaram de cortar o texto.
- **PIN do Bluetooth (Ajustes › Segurança), gravado no firmware:**
  - **Meshtastic:** "PIN aleatório" (mostrado na tela do rádio), "PIN fixo" com o campo de 6 dígitos, ou "Sem PIN". Usa o `BluetoothConfig` (mode e fixed_pin), e o rádio reinicia para aplicar.
  - **MeshCore:** "PIN aleatório" (valor 0: novo a cada início em placas com tela; sem tela o firmware usa o padrão da placa, normalmente 123456) ou "PIN fixo" de 100000 a 999999 (CMD_SET_DEVICE_PIN). Vale após reiniciar o rádio.
  - Ao gravar um PIN fixo, o app guarda o PIN daquele rádio e responde sozinho ao próximo pedido de pareamento.
- **PIN errado:** quando o rádio recusa o pareamento, a reconexão para e o app pede o PIN, em vez de o Android perguntar de novo a cada tentativa.
  - Detecta o fim do pareamento sem vínculo e os erros GATT 5, 15 e 137.
  - "Parear de novo" apaga o pareamento antigo e reconecta, respondendo ao Android com o PIN digitado. Se esse PIN também for recusado, ele é esquecido e o app pede outro.
- **Desligar em Conexões:** "Desligar", "Parar" (entre tentativas), o "Parar" da notificação e "Desconectar" em Ajustes deixam o rádio desligado.
  - **Correção:** antes, ao voltar do segundo plano, o app reconectava até o rádio desligado à mão.
  - O rádio só volta com "Reconectar", com uma nova conexão ou quando o app é reiniciado ("Encerrar aplicativo" também conta como reinício).
- **Compartilhar dentro do app:** Encaminhar, enviar o próprio contato e enviar uma localização numa conversa agora abrem um único popup sobre a tela, com borda fina arredondada.
  - Seções que abrem e fecham, como na aba Contatos: "Recentes", "Favoritos ★", "Salvos" e "Contatos próximos" (os nós vistos, do mais recente para o mais antigo). O app lembra quais seções ficaram abertas.
  - A busca abre todas as seções e também encontra os canais.
  - Um destino da outra rede leva a marca "Meshtastic → MeshCore" (ou o contrário).
- **Testado no moto g04s com o WisMesh Tag (firmware 2.7.26), tema claro:**
  - Tela LoRa Meshtastic:
    - ANZ com LongFast dá 919,875 MHz, slot 20 de 52.
    - Mudar para Brasil 902 recalcula para 903,875 MHz, slot 8 de 22. O teste saiu sem gravar.
  - LoRa MeshCore: o preset "Brasil" foi reconhecido nos parâmetros atuais do V4.
  - PIN: o Tag aparece como "PIN fixo · 123456", lido do firmware. Nada foi gravado no rádio.
  - Popup de encaminhar: as seções abrem e fecham.
  - "Desligar" e "Parar" no MeshCore continuam valendo depois de o app ir e voltar do segundo plano.
  - **Não testado:**
    - O pedido de PIN após recusa: exige um pareamento com PIN errado.
    - O tema escuro: o S21 desconectou do adb.

## 0.4.0-etapa7.38

- **Gateway entre redes (para usuários do Mesh Unity), em Ajustes › Aplicativo › Gateway entre redes:**
  - **Para que serve:** quem tem só um rádio (Meshtastic ou MeshCore) conversa em particular com nós da outra rede pelo celular de outro usuário do Mesh Unity. Esse celular precisa ter os dois rádios conectados e ter "Atuar como gateway" ligado.
  - **Política mantida:** a mensagem vai pelo rádio do usuário até o nó do gateway. Do gateway, sai pelo rádio dele da rede de destino. Nenhuma mensagem sai pelo rádio da outra rede.
  - **Procurar gateways:** o app pergunta aos usuários do Mesh Unity ouvidos nas últimas 6 horas se são gateways. Cada gateway responde com os contatos que alcança na outra rede: até 12, primeiro os salvos e depois os ouvidos nas últimas 48 h.
  - **Na conversa:** tocar num desses contatos abre a conversa. Quando o celular não tem rádio daquela rede conectado, os textos seguem pelo gateway e mostram os estados "Com o gateway", "Entregue pelo gateway", "não confirmou" ou "Recusada".
  - **Respostas:** o contato recebe "↪ Nome (Rede): mensagem" vindo do nó do gateway. As respostas dele voltam para a mesma conversa por até 24 horas.
  - **No gateway:** dá para aceitar de qualquer usuário do Mesh Unity ou só de contatos salvos. O limite é de 12 mensagens por usuário a cada 10 minutos. Há um contador das mensagens levadas e um botão para avisar os usuários por perto.
  - **Confiabilidade:** pacotes sem resposta são reenviados até 3 vezes, um por minuto, e o gateway não envia duas vezes o mesmo pedido. Textos longos vão em partes "(1/2)".
  - **Protocolo:** tipos novos no envelope Mesh Unity (HELLO 20, OFFER 21, SEND 22, STATUS 23, DELIVER 24), sempre em mensagem privada autenticada.
  - **Limites:** só texto privado. Canais usam a Ponte entre redes, e áudio não passa pelo gateway.
  - **Contatos oferecidos:** só pessoas. Repetidores, salas e roteadores ficam fora, porque não respondem a mensagens privadas.
  - **Tela do gateway:** depois de "Procurar gateways", a tela se atualiza sozinha quando as respostas chegam.
  - **Testado entre o Galaxy S21 (gateway, com os dois rádios) e o moto g04s (só Meshtastic):** o pedido de busca saiu pelo Meshtastic, e o S21 respondeu com a oferta e os contatos MeshCore dele.
  - **Estado da mensagem:** o rodapé da mensagem mostra o que o gateway informa ("com o gateway…", "entregue pelo gateway…"), e as falhas aparecem em vermelho. Antes aparecia "enviada ao rádio · aguardando confirmação".
  - **Conversa:** sem o rádio da rede, o cabeçalho mostra "Pelo gateway …" em vez de "Rádio desconectado", e a conversa vazia explica que o texto vai pelo gateway.
  - **Tentar novamente:** uma falha pelo gateway pode ser reenviada. O reenvio sai como pedido novo, porque o gateway já respondeu ao anterior.
  - **Teste de envio:** o moto mandou um texto ao Meshcore V4. O S21 levou o texto pelo rádio MeshCore e, sem confirmação do destino, avisou o moto ("o gateway … não confirmou a entrega"). O reenvio voltou a "com o gateway … aguardando entrega".
## 0.4.0-etapa7.37

- **Ponte Meshtastic ⇄ MeshCore refeita:**
  - **Política de envio:** o que vai para o Meshtastic sai só pelo rádio Meshtastic, e o que vai para o MeshCore, só pelo rádio MeshCore. O despacho agora recusa e registra qualquer envio cuja rede seja diferente da rede do rádio.
  - **Rádio de destino desconectado:** a mensagem entra na fila daquele rádio e sai quando ele conectar. Antes, era descartada.
  - **Textos longos:** são divididos em partes "(1/2)" para caber no limite do MeshCore. Antes, eram descartados.
  - **Autor e origem:** aparecem por nome, como "↪ Ana (Meshtastic): …", no mesmo formato do Encaminhar. Antes, aparecia o ID em hexadecimal com "[MU↔]".
  - **No celular que faz a ponte:** a mensagem levada aparece na conversa do canal de destino, com o andamento da entrega.
  - **Localização:** o waypoint do Meshtastic vira link geo: no MeshCore, e o link geo: do MeshCore vira waypoint no Meshtastic.
  - **Várias ligações de canais:** cada ligação tem o seu sentido (→, ← ou ⇄). A ligação única das versões anteriores vira uma ligação nos dois sentidos.
  - **Contra laços e duplicatas:** o que chegou por outra ponte nunca é repassado de novo. O que outra ponte já levou não é repetido, numa janela de 1 hora.
  - **Fora da ponte:** mensagens privadas e grupos fechados continuam fora da ponte automática. Para eles, use Encaminhar.
## 0.4.0-etapa7.36

- **Ajustes › MeshCore · opções novas do firmware companion:**
  - **PIN do Bluetooth (Segurança):**
    - **Valores:** 0 ou 6 dígitos (100000 a 999999), os únicos que o firmware aceita.
    - **Quando vale:** depois de reiniciar o rádio. Às vezes é preciso parear de novo.
  - **Ajuste fino do rádio (nova linha em Rádio e malha):**
    - **Fator de tempo no ar:** de 0 a 9.
    - **Atraso base de recepção:** de 0 a 20.
    - **Confirmações extras de entrega:** de 0 a 3.
    - **Aplicação:** tudo vale na hora, sem reiniciar.
  - **Adicionados sozinhos (Anúncios e contatos):**
    - **Tipos:** com "só manualmente" marcado, o rádio ainda adiciona sozinho os tipos escolhidos (pessoas, repetidores, salas, sensores).
    - **Lista cheia:** opção de substituir o contato mais antigo quando a lista encher.
    - **Distância:** escolha da distância máxima, até 64 saltos.
  - **Restaurar configurações de fábrica (Administração):**
    - **O que apaga:** contatos, canais, ajustes e o par de chaves do rádio. O celular mantém as conversas.
    - **Confirmação:** dupla, a segunda digitando RESTAURAR.
  - **Firmware antigo:** o app lê esses valores ao conectar. Num firmware antigo que não os informa, as opções ficam ocultas ou com um aviso.
## 0.4.0-etapa7.35

- **Ajustes › MeshCore revisados contra o firmware (companion, MyMesh.cpp):**
  - **LoRa · frequência:** o app aceitava de 137 a 1020 MHz, e o firmware aceita de 150 a 2500 MHz. Valores entre 137 e 150 MHz eram recusados pelo rádio, e as placas de 2,4 GHz ficavam de fora.
  - **LoRa · potência:** a potência é um número com sinal e vai de -9 dBm até o máximo informado pela placa. Antes, o app lia potências negativas como 247 a 255 dBm, não deixava gravar abaixo de 1 dBm e, sem saber o máximo, assumia 30 dBm (o padrão do firmware é 20).
  - **LoRa · aplicação:** o MeshCore grava e aplica os parâmetros na hora, sem reiniciar. O aviso "o rádio reinicia" foi trocado por um aviso correto.
  - **Canais:** a lista mostra todos os canais que o firmware informa (até 40, os mesmos lidos ao conectar). Antes, o limite era 16. A tela agora explica que o firmware só aceita chaves de 128 bits.
  - **Contatos manuais:** o firmware só usa o bit 0. O app passou a ler e gravar só esse bit e mantém os demais como o rádio tem.
  - **GPS do rádio:** quando o firmware tem a variável `gps_interval`, o intervalo escolhido é gravado nela, limitado a 86400 s como no firmware.
## 0.4.0-etapa7.34

- **Etiquetas de membro nos grupos fechados ("Técnico", "Supervisor", "Secretário"…):**
  - **Quem define:** o dono ou um admin, segurando o dedo sobre o membro e tocando em "Definir etiqueta". O próprio dono ou admin define a sua segurando a linha "Você".
  - **Como preencher:** há sugestões prontas, ou você digita a sua, com até 24 bytes.
  - **Onde aparece:** como etiqueta na lista de membros e ao lado do nome nas mensagens.
  - **Distribuição:** o dono distribui a todos. O pedido de um admin vai ao dono, que confere o papel.
- **Mensagens fixadas no grupo fechado:**
  - **Como fixar:** "Fixar no grupo" e "Desafixar do grupo" no menu da mensagem, para o dono e os admins.
  - **Onde aparece:** uma faixa no topo da conversa, igual para todos, com até 3 mensagens fixadas.
  - **Conteúdo:** a faixa leva o autor e um trecho, então quem entrou depois ou não recebeu a mensagem também a lê.
  - **Entrada no grupo:** um membro novo recebe as etiquetas e as fixadas, e também as recebe ao sincronizar a lista de membros.
- **Menções:**
  - **Sugestões:** digitar "@" num grupo sugere "@todos" e as pessoas do grupo (membros do grupo fechado, ou autores recentes e contatos salvos do canal). A menção entra como `@[Nome]`, o formato que o app MeshCore destaca.
  - **Na conversa:** as menções aparecem coloridas, e em negrito quando chamam você.
  - **Notificação:** uma menção a você ou ao @todos notifica mesmo com a conversa silenciada e mostra "mencionou você".
  - **@todos no Meshtastic:** em texto Meshtastic, o @todos leva o caractere "sino", e os rádios com notificação externa tocam o buzzer e piscam o LED. O caractere é removido do que aparece na tela.
  - **@todos nos grupos fechados:** só o dono e os admins podem usar.
- **Protocolo:** pacote novo `META` (15) nos grupos fechados, cifrado e autenticado como os demais.
- **Banco de dados:** foi para a versão 12, com a tabela nova `managed_meta`.
- **Ajustes sem piscar nem pular:**
  - **Tela mantida:** fica montada entre as trocas de aba e volta com a mesma rolagem, a mesma aba interna e a mesma busca.
  - **Volta de uma subtela:** a lista é atualizada no lugar, e a rolagem é aplicada antes do primeiro quadro, como em Conversas.
  - **Bateria e tensão:** uma leitura nova redesenha só o cartão do rádio, não a lista inteira.

## 0.4.0-etapa7.33

- **Encaminhar, nova escolha de destino:** a escolha mostra as duas redes juntas.
  - **Seções:**
    - **Conversas recentes:** as 12 mais novas, de canais e privadas.
    - **Contatos salvos:** em ordem alfabética.
    - **Canais e outros nós:** aparecem só ao buscar.
  - **Busca:** procura por nome, rede ou ID.
  - **Cada linha:** ícone da rede, nome, rede e detalhe.
- **Encaminhamento entre Meshtastic e MeshCore:** um destino da outra rede leva a etiqueta "Meshtastic → MeshCore" (ou o contrário), e o app envia pelo outro rádio.
  - **Texto de outra pessoa:** sai com o autor e, entre redes, com a rede de origem: "↪ Ana (Meshtastic): …".
  - **Texto maior que o limite da rede de destino** (MeshCore: 100 bytes em canal, 145 em privado; Meshtastic: 200): é dividido entre palavras em partes numeradas "(1/2)".
  - **Localização:** sai como localização, waypoint no Meshtastic ou `geo:` no MeshCore, com o nome do autor.
  - **Voz:** sai como voz pelo outro rádio.
  - **Rádio de destino desconectado:** o envio fica na fila e o app avisa.

## 0.4.0-etapa7.32

- **Compartilhar localização, nova folha:** ao tocar no ícone de localização, você escolhe a fonte.
  - **Opções:**
    - **GPS do celular:** precisão e idade da última posição. Uma posição nova é buscada ao enviar, se a última for antiga.
    - **GPS do rádio:** a posição do próprio nó, com modelo, precisão, satélites e idade. Fica apagada com "sem fix" ou "rádio desconectado".
    - **Escolher no mapa:** um pino fixo no centro do mapa e a barra "Enviar este ponto".
  - **Ícones:** vetoriais de contorno (`ic_gps_phone`, `ic_gps_radio`, `ic_map_pick`, `ic_accuracy`, `ic_satellite`, `ic_clock`), nas cores do tema e da rede.
  - **Depois da escolha:** você dá nome ao local e toca em Enviar localização.
- **Propriedades do contato:**
  - **"Conversar":** o botão saiu da tela.
  - **Botões no fim da página:** Fechar à esquerda. À direita fica Salvar contato, ou Excluir quando o contato já está salvo.
  - **Excluir:** em vermelho, com confirmação; tira o contato da lista de contatos.
  - **Edições de um contato salvo:** nome, apelido e favorito são salvos ao sair da tela.
- **Bateria MeshCore:** o MeshCore só informa a tensão. O percentual agora é estimado pela curva do tipo de bateria escolhido em Ajustes e aparece com "≈".
  - **Onde aparece:** no topo da tela, nas propriedades do contato e no painel do mapa. Para os outros nós, a estimativa usa célula Li-ion.
- **Conexões:** cada rádio conectado tem a etiqueta "Mostrar no topo" ou "✓ No topo", para escolher de qual rádio o topo da tela mostra bateria, tensão e atividade. Tocar na linha de bateria do topo alterna para o outro rádio conectado.

## 0.4.0-etapa7.31

- **Nova tela "Propriedades do contato":** página inteira, no lugar do diálogo, nos temas claro e escuro.
  - **Topo:** avatar com as iniciais na cor da rede, etiquetas de atividade, saltos e Mesh Unity, e as ações Conversar, Ver no mapa, Telemetria e Rota.
  - **Cartões de métricas LoRa:**
    - **Sinal:** RSSI com barras, SNR com a margem para o SF, ruído no seu rádio, saltos, distância e pacotes recebidos.
    - **Rádio LoRa:** frequência, preset, SF, largura de banda, coding rate e potência; são os parâmetros da sua rede.
    - **Dispositivo:** bateria, tensão, uso do canal, airtime TX, tempo ligado, função, hardware e firmware.
    - **Posição:** coordenadas, altitude, precisão, satélites e horário.
    - **Ambiente:** temperatura, umidade, pressão e IAQ.
    - **Identidade:** ID, nome público, chave (toque para copiar), primeiro contato e última atividade.
  - **Dados ausentes:** aparecem como "desconhecido".
  - **Atualização:** os cartões se atualizam quando chegam dados novos, e os campos Nome personalizado, Apelido e Favorito ficam no fim, com o botão Salvar.
- **Novos dados capturados:**
  - **Telemetria Meshtastic:** uso do canal, airtime TX e tempo ligado (DeviceMetrics); temperatura, umidade, pressão e IAQ (EnvironmentMetrics); ruído do próprio rádio (LocalStats, firmware 2.7+).
  - **Posição Meshtastic:** altitude, satélites e precisão (`precision_bits` ou `gps_accuracy`).
  - **Telemetria MeshCore (LPP):** temperatura, umidade, pressão e altitude.
  - **Contagem de pacotes e primeiro contato:** cada pacote ouvido de um nó é contado, e o app guarda quando ele foi ouvido pela primeira vez.
  - **Frequência Meshtastic:** calculada pela região, pelo preset e pelo slot do canal (hash djb2 do nome do canal primário), ou tirada do `override_frequency`.
- **Banco de dados:** foi para a versão 11, com a tabela nova `node_metric`.

## 0.4.0-etapa7.30

- **Localizações reconhecidas pelo Android:**
  - **Abrir em app de mapas:** usa o intent padrão `geo:lat,lon?q=lat,lon(nome)`, que Google Maps, Waze, OsmAnd, Organic Maps e outros registram. O nome vira o rótulo do pino. Sem app de mapas, abre o link no navegador.
  - **Onde aparece:** no cartão de localização do chat (ícone ao lado de "Ver no mapa", junto com o de compartilhar), no marcador do mapa, nos detalhes de nó, na minha localização, nos nós do mapa público e nas paradas de rota.
  - **Compartilhar para fora:** o texto leva "📍 nome", as coordenadas e o link universal do Google Maps (`https://www.google.com/maps/search/?api=1&query=lat,lon`), que os mensageiros tornam clicável e o Android abre no app de mapas. Os apps de mapas aparecem primeiro na folha de compartilhamento. Antes era um link do OpenStreetMap.
  - **Enviar numa conversa a partir de uma parada de rota:** a mensagem agora sai no formato de localização (`📍 nome geo:…`) e aparece como cartão.

## 0.4.0-etapa7.29

- **Tema escuro sem cinza nas janelas sobrepostas:**
  - **Subpáginas:** as subpáginas de Ajustes e os detalhes do grupo abriam em janelas com o tema padrão do Material. Por isso os menus, listas suspensas e seletores dentro delas ainda saíam cinza. Agora essas janelas usam o tema do app.
  - **Abas Meshtastic e MeshCore:** no tema escuro, usavam superfícies grafite e ardósia (`#16191E`/`#242526` e `#1F2937`/`#374151`). Agora usam o azul-escuro do app: fundo `#0D1420`, cards `#151F2E` e bordas `#2B3D54`, com o texto do app. Cada rede mantém só a cor de destaque (verde Meshtastic, azul MeshCore).
  - **Tema claro:** não mudou.

## 0.4.0-etapa7.28

- **Botões secundários:** mudança em `action()`, que desenha esses botões em todas as telas.
  - **Tema claro:** o fundo cinza continua e ganha um contorno fino na cor de destaque a 28%.
  - **Tema escuro:** o botão é só contorno, sem fundo, com borda na cor de destaque a 30%.
  - **Abas Meshtastic e MeshCore:** o contorno segue a cor de destaque de cada aba.
  - **Sem mudança:** os botões principais preenchidos não mudaram.
  - **"Tentar novamente" e "Cancelar envio":** seguem a mesma regra, com o contorno de destaque inteiro.

## 0.4.0-etapa7.27

- **Reações enviadas pela malha:** antes ficavam só no celular; agora vão para a conversa nas duas redes.
  - **Meshtastic:** usa a reação nativa (`emoji = 1` + `reply_id` = id do pacote da mensagem), que os apps Meshtastic oficiais mostram na mensagem. O Mesh Unity também recebe as reações nativas enviadas pelos apps oficiais.
  - **Protocolo do Mesh Unity:** uma linha de texto `👍 ↩ "trecho da mensagem" #a1b2`. A tag são os 2 primeiros bytes do SHA-256 do texto da mensagem; "⊘" remove a reação.
  - **Quando o protocolo é usado:** no MeshCore, que não tem reação nativa; para remover uma reação (o Meshtastic não tem como desfazer); e em mensagens sem id de pacote conhecido. O Mesh Unity aplica a linha na mensagem certa e não a mostra como texto; outros apps leem a linha como uma reação.
  - **Id do pacote:** o app passou a guardar o id de pacote de cada mensagem Meshtastic enviada ou recebida. O banco foi para a versão 10, com a coluna `packets` e a tabela `reaction`.
- **Na conversa:** um só selo reúne as reações de todos, a sua primeiro, com contagem ("👍 2  ❤️") e borda de destaque quando você reagiu. Tocar no selo mostra quem reagiu, com as opções Trocar e Remover a minha.
- **Sem envio:** quando a reação não pode sair (rádio desconectado ou grupo fechado), ela fica salva no celular e o app avisa.

## 0.4.0-etapa7.26

- **Encerrar aplicativo:** novo último item de Ajustes › Aplicativo, em vermelho e com ícone de desligar. Pede confirmação e então, nesta ordem:
  - desconecta os rádios, fechando a conexão BLE, Wi-Fi ou USB;
  - para o serviço e remove a notificação persistente;
  - cancela reconexão, timers de sono, GPS e buscas, desligando a reconexão automática para que nem o sistema nem a reinicialização do celular reabram o app;
  - salva a cópia de dados (a fila de mensagens já fica no banco);
  - fecha as telas e encerra o processo.
  
  Ao abrir o app de novo, os rádios lembrados reconectam como sempre.
- **Tema escuro:** diálogos, seletores de data e hora, menus, listas suspensas e seletores usam o azul dos cards (`#151F2E`) com a borda fina dos cards (`#2B3D54`), no lugar do cinza do Material. A mudança está no tema central (`values.xml`). O tema claro não mudou.

## 0.4.0-etapa7.25

- **Ícone de localização:** o alfinete foi trocado pela gota invertida, como nos apps de mapa.
  - **Conversa:** o novo ícone `ic_location` aparece no botão do campo de mensagem e no cartão de localização.
  - **Mapa:** o pino passou a ser a própria gota na cor de destaque, com contorno e ponto central brancos, e a ponta fica sobre o ponto.
  - **Alfinete:** continua só em "Fixar mensagem".

## 0.4.0-etapa7.24

- **Identidade do rádio:**
  - **Botões e chave:** o botão "Compartilhar contato (link)" saiu. O campo da chave pública e o botão de compartilhar ao lado continuam. "Cancelar" fica à esquerda e "Salvar nome" à direita.
  - **Compartilhar:** o botão ao lado da chave oferece três opções: enviar o contato para um contato ou grupo dentro do app (o rádio da mesma rede aparece primeiro), compartilhar fora do app (link do contato e chave pública) ou copiar a chave.
  - **Receber:** links de contato Meshtastic ou MeshCore recebidos numa conversa ganham o botão "Adicionar contato".
- **Avisos no dispositivo (Meshtastic):** a tela foi reorganizada sem mudar o protocolo nem os campos gravados no rádio.
  - **Seção principal:** um interruptor para cada saída que o rádio tem (Som, LED, Vibração). Cada um liga junto a mensagem e o sino.
  - **"Só alertas urgentes":** deixa ligado só o sino; mensagens comuns chegam em silêncio.
  - **LED de pulsação:** continua na seção principal.
  - **Personalizado:** quando os ajustes não cabem nos interruptores simples, aparece "Personalizado — veja Avançado" e nada é sobrescrito.
  - **Avançado (recolhido):**
    - mensagem e sino separados para cada saída;
    - "Sons do buzzer";
    - melodia, com "Ouvir no celular" e "Tocar a melodia";
    - durações;
    - "Buzzer passivo (PWM)", com aviso de que é uma característica da placa.
  - **PWM pelo modelo:** em modelos conhecidos o PWM vem preenchido: ligado em WisMesh Tag/Tap, T1000-E, SenseCAP e ThinkNode M1; desligado em T-Deck e T-Watch S3. Nos outros modelos fica o valor atual do rádio.

## 0.4.0-etapa7.23

- **Compartilhar localização:**
  - **Como enviar:** use o botão 📍 ao lado do campo de mensagem (ele some enquanto você digita) ou "Compartilhar localização" no menu ⋯ da conversa. O app pega a posição do celular e pede um nome para o ponto (até 30 bytes).
  - **Meshtastic:** a posição vai como waypoint (porta 8, ícone 📍, válido por 24 h), que o app Meshtastic oficial mostra no mapa e na conversa. Em conversa direta, o envio tem confirmação de entrega (✓✓).
  - **MeshCore:** como o MeshCore não tem waypoint, a posição vai como texto com o link `geo:lat,lon`. Outros apps mostram o texto.
- **Cartão de localização:** waypoints recebidos de qualquer nó Meshtastic, e textos com `geo:`, aparecem na conversa como cartão. O cartão mostra o pino, o nome, a distância ("x km daqui"), as coordenadas e o botão "Ver no mapa".
- **Ver no mapa:** o botão abre o mapa do Mesh Unity centralizado no ponto, com um pino nomeado. Tocar no pino abre as opções Copiar coordenadas, Compartilhar e Remover marcador.
- **Prévias e notificações:** mostram "📍 nome" em vez das coordenadas.

## 0.4.0-etapa7.22

- **Mapa:** os botões do painel do nó (Conversar, Telemetria, Rota, Mais) ficam sempre em uma linha. A margem lateral diminuiu e o texto reduz sozinho (até 10 sp) só onde não caberia.

## 0.4.0-etapa7.21

- **Mensagens não lidas:**
  - **Lista de conversas:** contador redondo (até "99+") abaixo do horário, que fica na cor de destaque. O contador fica cinza em conversas silenciadas.
  - **Conversa aberta:** uma faixa de ponta a ponta antes da primeira não lida diz "1 mensagem não lida" ou "N mensagens não lidas", e em grupos acrescenta "· N pessoas". A conversa abre posicionada nessa faixa, e a faixa fica no lugar enquanto a conversa estiver aberta.
  - **Botão de descer:** aparece quando a conversa não está no fim, com o número de não lidas abaixo da tela, e leva direto à última mensagem.
  - **Leitura:** a mensagem conta como lida quando aparece na tela com o app em primeiro plano. Responder marca a conversa toda como lida.
  - **Notificação:** quando não sobra nenhuma não lida, a notificação da conversa é removida.
  - **Ao voltar ao app:** o que chegou nesse meio-tempo ganha uma faixa nova.
- **Banco versão 9:** tabela `read_mark` com o "lido até" de cada conversa. As conversas que já existiam começam como lidas.
- **Testado entre o Galaxy S21 e o moto g04s:** 3 mensagens geraram o contador "3", a faixa apareceu e a notificação sumiu ao abrir; o botão de descer mostrou "2" e, ao tocar, zerou tudo.

## 0.4.0-etapa7.20

- **Fim da tela "piscando" ao trocar de aba ou atualizar:**
  - **Conversa aberta:** antes, a conversa aparecia no topo (mensagens antigas) e só depois rolava até o fim. Agora a posição é aplicada antes do primeiro quadro, e isso vale também quando chegam atualizações de status ou de sinal, ou quando mensagens antigas são inseridas acima.
  - **Barra de atividade do cabeçalho:** não reinicia mais a animação a cada troca de aba; anima só quando chega atividade nova do rádio.
  - **Transição entre abas:** curta e sem partir de uma tela transparente.
- **Teclado:** ao fechar o teclado (ou ao mudar a altura da conversa), a última mensagem continua visível, e não fica mais escondida atrás do campo de texto.
- **Separadores de dia:** "Hoje", "Ontem" ou a data aparecem entre as mensagens, já que o rodapé mostra só a hora.
- **Chips de plataforma:** mantêm o tamanho com fonte grande ou zoom de tela ampliado (o "Mesh Unity" aparecia cortado no Galaxy S21).
- **Testado entre dois celulares (Galaxy S21 Ultra e moto g04s, cada um com uma WisMesh Tag por Bluetooth):** texto nos dois sentidos com ✓✓, contatos reconhecidos como usuários do Mesh Unity e reconexão automática após reinstalar.

## 0.4.0-etapa7.19

- **Plataforma de cada contato:**
  - Em Contatos, abaixo do nome aparecem chips de 20 dp:
    - a rede (Meshtastic ou MeshCore), com o logo;
    - "Mesh Unity", quando o contato usa o app;
    - ou "Convidar", quando não usa.
  - "Online" ou o último horário ficam numa coluna fixa à direita, alinhada em todas as linhas.
- **Conversas:**
  - logo da rede antes do nome;
  - marca do Mesh Unity no canto do avatar;
  - coluna fixa com o horário e, abaixo dele, o botão de convite só com ícone.
- **Conversa aberta:** com quem não usa o Mesh Unity, aparece um aviso de que áudio e grupos fechados precisam do app do outro lado. O aviso tem o botão Convidar e pode ser ocultado.
- **Convite:**
  - o texto é editável e o contador de bytes segue o limite da rede (200 no Meshtastic, 145 no MeshCore);
  - é enviado como mensagem privada pela malha;
  - depois de enviado, o chip passa a "Convidado" e permite reenviar.
- **Detecção:** um contato passa a contar como usuário do Mesh Unity quando chegam dele envelopes do app (porta 256) ou textos que pedem recibo do app. Fica gravado no banco, versão 8.
- **Sem convite para:** roteadores, repetidores, sensores e o próprio rádio.
- **Cores:** todas vêm do tema (cor da rede, destaque, texto secundário).

## 0.4.0-etapa7.18

- **Ajustes adaptados ao hardware e ao firmware de cada rádio:**
  - **O que o app passou a ler do Meshtastic:**
    - módulos deixados fora da compilação do firmware ("excluded_modules");
    - suporte a chaves públicas (PKC);
    - se a placa é ESP32;
    - a versão do firmware.

    Tudo fica guardado e aparece em Hardware detectado, inclusive com o rádio desconectado.
  - **Listas filtradas pela versão do firmware:**
    - **Funções:** Roteador-cliente sai a partir do 2.3.15 e Repetidor a partir do 2.7.11. Cliente base entra a partir do 2.7.
    - **Retransmissão:** "Todos, sem decodificar" sai a partir do 2.7.11.
    - **Presets:** Very Long Slow sai a partir do 2.6.5 e Long Slow a partir do 2.7.
    - **Regiões:** Ucrânia 868 sai a partir do 2.8.
    - O valor que o rádio usa hoje sempre continua na lista.
  - **Modo do buzzer:** passou a exigir firmware 2.7, a versão em que ele surgiu. Antes o app exigia 2.6.
  - **Avisos no dispositivo:** sem o módulo Notificação Externa, só a pulsação do LED e o modo do buzzer aparecem, com uma explicação. O app não grava nada desse módulo.
  - **Configuração de módulos:**
    - Telemetria, Store & Forward e vizinhos só aparecem se estiverem no firmware.
    - A linha de Ajustes mostra quais módulos existem e fica desativada quando nenhum existe.
    - Store & Forward aparece como indisponível em placas que não são ESP32.
  - **Segurança:** desativada em firmware anterior ao 2.5. Sem PKC, as chaves não aparecem.
  - **Administração:** "Desligar o rádio" só aparece em placas que desligam por comando ("canShutdown").
  - **Perfil de energia:**
    - Fora do ESP32, os tempos de sono leve não são gravados.
    - O modo de economia explica que, nessas placas, ele só apaga a tela.
    - A telemetria some quando o módulo não existe.
  - **Wi-Fi:** passou a depender só do Wi-Fi do firmware. O Ethernet informado pelas placas RAK deixou de contar.
  - **MeshCore:** a linha Avisos no dispositivo fica desativada quando o firmware não oferece variáveis de LED nem de buzzer.
  - "Liberar todos os ajustes", em Hardware detectado, continua mostrando tudo.

## 0.4.0-etapa7.17

- **Ajustes do Meshtastic seguem os limites do firmware (2.7):**
  - **Store & Forward:** em placas que não são ESP32 (nRF52, como RAK e WisMesh), a opção aparece indisponível e explica o motivo, porque o firmware só roda o módulo em ESP32 e, como servidor, exige PSRAM. Se o módulo já estiver ligado, ainda dá para desligar.
  - **Informação de vizinhos:**
    - O intervalo mínimo passou a ser 4 h, o limite do firmware. Antes o app aceitava 15 min e o rádio trocava o valor por 6 h.
    - Nova opção "Enviar também pelo LoRa". Sem ela, a lista vai só para o celular.
    - Com o canal principal na chave pública padrão, o app avisa que o firmware não envia a lista pelo LoRa.
  - **Intervalo de anúncio do nó:** o mínimo passou a ser 60 min, o limite do firmware.
  - **Telemetria:** com o canal principal na chave pública padrão, o firmware usa no mínimo 30 min, ou 12 h para roteadores.
    - O campo de intervalo e o perfil de energia passaram a respeitar esse mínimo.
    - Antes, pedir 20 min deixava "Salvar e aplicar" sempre ativo, porque o rádio voltava para 30 min.
  - **Store & Forward com "Liberar todos os ajustes":** a opção continua liberada, mas o aviso sobre a placa aparece.
  - **Economia do rádio:** em placas que não são ESP32, o app avisa que não existe sono leve e que os tempos de sono do perfil são ignorados.

## 0.4.0-etapa7.16

- **Alerta sonoro breve por padrão (Meshtastic):** o rádio toca ou pisca por 3 segundos ao receber uma mensagem. O padrão do firmware é 15 s.
  - O app aplica esse valor uma vez em cada rádio com buzzer, ao conectar. O rádio reinicia uma vez.
  - Em Ajustes › Avisos no dispositivo, "Tocar a melodia" ganhou a opção "Breve · 3 s (padrão)".
  - O campo de segundos em Avançado passou a se chamar "Duração do alerta sonoro" e pode ser personalizado. O valor escolhido depois não é trocado pelo app.
  - Pelo firmware, uma melodia mais longa que esse tempo ainda toca até o fim, uma vez. O botão do rádio interrompe o alerta.

## 0.4.0-etapa7.15

- **Ajustes › Energia:** os ajustes de energia e consumo ficam juntos numa seção "Energia".
  - **Abas Meshtastic e MeshCore:** a seção reúne o perfil de energia, a economia do rádio (só no Meshtastic), a bateria do rádio e a bateria do celular. A seção "Dispositivo" ficou só com avisos e posição.
  - **Aba Aplicativo:** a seção reúne o perfil de energia de cada rádio e a bateria do celular. A troca automática pela bateria do celular saiu de "Conexão com os rádios".

## 0.4.0-etapa7.14

- **Reconexão ao abrir o app:** ao abrir o aplicativo, do zero ou voltando do segundo plano, ele tenta na hora reconectar os últimos rádios usados (Meshtastic e MeshCore) que não estão conectados, inclusive um desligado à mão.
  - Se o rádio não ficar pronto em 40 segundos, aparece o aviso "Não foi possível reconectar", com o motivo e as opções "Tentar novamente" e "Agora não".
  - Quando a tentativa nem pode ser feita, o aviso aparece na hora. Isso acontece com o Bluetooth desligado, sem permissão ou com o rádio USB desconectado.
  - Depois do aviso, o app continua tentando em segundo plano. Se o rádio conectar, o aviso fecha sozinho.
  - Um rádio que o plano de energia pôs para dormir só é acordado se "acordar ao abrir o app" estiver ligado.
- **Correção:** desligar o Bluetooth do celular com um rádio conectado por Bluetooth fechava o aplicativo. Agora só a conexão cai, e o app volta a tentar quando o Bluetooth religar.

## 0.4.0-etapa7.13

- **Abrir uma conversa ficou mais rápido:** no celular de teste, o tempo até a conversa aparecer caiu de cerca de 670 ms para cerca de 280 ms, numa conversa com 42 mensagens.
  - As 10 mensagens mais recentes aparecem na hora. As mais antigas são montadas logo depois da animação de abertura, 6 por quadro, sem travar a tela nem mover o que está à vista.
  - Os ícones do rodapé (sinal, mapa, relógio) não são mais carregados de novo para cada mensagem.
  - O formato da hora do rodapé também é criado uma vez só, e não para cada mensagem.

## 0.4.0-etapa7.12

- **Contatos:** tocar num contato abre a conversa privada, e o ícone de conversa à direita saiu. Os detalhes do contato ficam no toque longo, opção "Detalhes".

## 0.4.0-etapa7.11

- **"Tentar novamente" nas mensagens:** segue o mesmo padrão de "Cancelar envio": sem sombra e com borda na cor de destaque do tema.

## 0.4.0-etapa7.10

- **"Cancelar envio" no áudio:** perdeu a sombra embaixo e ganhou borda na cor de destaque do tema, a mesma do traço da aba selecionada (azul no tema claro, verde-água no escuro).

## 0.4.0-etapa7.9

- **Aba Conversas:**
  - O título "Conversas" saiu. No lugar dele fica um espaço um pouco maior entre o seletor Meshtastic/MeshCore e as abas.
  - Em Grupos, o botão "Novo grupo" virou um ícone azul de três pessoas com "+", ao lado do campo de busca, no estilo do ícone "Adicionar contato".
  - Nessa aba, o campo de busca mostra "Buscar grupos".

## 0.4.0-etapa7.8

- **Recibos nos canais Meshtastic** (como LongFast, canal 0):
  - No envio, o app anota os nós on-line naquele momento e pede recibo junto com o texto. O texto continua comum no ar, então outros apps leem e o buzzer toca normalmente.
  - Cada app Mesh Unity que recebe responde com um recibo privado. O rodapé mostra "recebida por 1 de 3" e, quando todos confirmam, "recebida por todos (3)" com ✓✓.
  - Um app que recebeu sem estar na lista também conta.
  - Tocar no rodapé mostra quem confirmou e quem não confirmou.
  - Sem nós on-line, a mensagem fica como "enviada ao canal", sem esperar confirmação.
  - Liga e desliga em Ajustes › Entrega privada › "Recibo do aplicativo nos canais Meshtastic" (ligado por padrão). Nós com outros apps não enviam recibo e ficam como sem confirmação.

## 0.4.0-etapa7.7

- **Botão do microfone nas conversas:**
  - Segurar o botão grava com o codec e a taxa padrão; ao soltar, abre a prévia.
  - Um toque simples abre o menu de codecs e taxas. Escolher um deles só define o novo padrão, sem gravar, e ele vale até a próxima troca.
- **Taxas do Voicetastic:** 12,2 kbps saiu da lista de envio (áudios recebidos nessa taxa continuam tocando). As taxas de 4,75 a 10,2 kbps aparecem sem os raios, e o botão Voicetastic mostra um raio só.
- **Menu de codecs:** Voicetastic, AudioDec e Lyra v2 dividem a largura da tela em partes iguais, alinhados com o quadro das taxas.

## 0.4.0-etapa7.6

- **Melodia do buzzer** (Avisos no dispositivo):
  - Escolha entre melodias prontas: Padrão do Meshtastic, Bipe curto, Bipe duplo agudo, Alerta, Campainha, Subida e Suave. Também aceita uma melodia RTTTL digitada (até 230 bytes).
  - O botão "Ouvir no celular" toca a melodia antes de gravar.
  - A melodia é lida do rádio e gravada nele pelo canal de administração, sem reiniciar.
- **"Tocar a melodia N vezes":** escolher 1, 2, 3, 5 ou 10 vezes calcula sozinho os segundos de "Repetir o aviso até ser lido". O texto embaixo mostra quanto dura cada toque e quantas vezes o rádio toca com o valor atual.
- O firmware não tem ajuste de volume. A tela avisa que notas agudas soam mais alto e que a melodia "Suave" funciona como um volume menor.

## 0.4.0-etapa7.5

- **Vibração das notificações:**
  - Com "Padrão do sistema", o canal das mensagens era criado com a vibração desligada, então o celular só vibrava no modo vibrar. Os canais são refeitos uma vez com a vibração ligada.
  - Novos ritmos "Chamada" (três pulsos de 1 s, como uma ligação) e "Chamada longa". "Chamada" é o padrão das mensagens privadas.
  - A vibração segue o modo do celular: no modo vibrar, vibra sem som; no silencioso, não toca nem vibra; com o Não perturbe ligado, a notificação espera. A tela de notificações avisa quando o Não perturbe está ligado.
- **Notificações agrupadas por remetente:** cada conversa privada ou grupo é um cartão com as mensagens em ordem cronológica (até 10), dentro de um único pacote "Mesh Unity · N mensagens de M conversas", com a conversa mais recente no topo. O pacote não toca de novo; quem avisa é a conversa. Uma conversa dispensada sai do pacote.
- **Contatos:** os favoritos ficam no topo, em ordem alfabética, na seção "Favoritos ★". Um toque no título exibe ou oculta a lista, e a escolha é lembrada.
- **Ajustes:** o cartão do rádio no topo (conectado, conectando, reconectando, desconectado) agora atualiza sozinho em até 1 s. Antes, só mudava ao trocar de aba.
- **"O rádio desliga sozinho?":** ganhou o botão "Nunca desligar na bateria" quando o rádio tem o desligamento na bateria ativo. O ajuste do firmware (`power.on_battery_shutdown_after_secs`) desliga o rádio depois desse tempo sem carregador, mesmo com a bateria cheia.

## 0.4.0-etapa7.4

- Trajeto da mensagem: cada informação do detalhe fica numa única linha em qualquer celular. O valor diminui a fonte se não couber, e a data ficou mais curta ("dd/MM HH:mm:ss"). As linhas das paradas também não quebram mais.
- Trocar de aba deslizando agora é sempre ligado. A opção "Trocar abas deslizando" saiu da aba Aplicativo.
- O buzzer do rádio não tocava nas conversas privadas com "Recibo do aplicativo" ligado, porque a mensagem ia no envelope do Mesh Unity (porta 256) e o firmware só toca em mensagens de texto comuns. Agora a conversa privada vai como texto comum, com um pedido de recibo:
  - o rádio de destino toca;
  - outros apps Meshtastic conseguem ler a mensagem;
  - o app de lá continua devolvendo o recibo (✓✓ "Recebida pelo app").
  - Testado com o microfone do PC.
- Buzzer ativo por padrão: na primeira conexão com um rádio que tem buzzer, o app liga "Tocar ao receber mensagem" (e o PWM, quando a placa não define o pino). Isso é feito uma vez por rádio, e depois vale o que você escolher em Avisos no dispositivo.
- Avisos no dispositivo: com o PWM ligado, o firmware toca a melodia também no aviso de LED das mensagens, então desmarcar só "Tocar" não silenciava o rádio. Agora:
  - sem nenhuma opção de tocar marcada, o PWM é desligado junto;
  - ao marcar de novo, o PWM volta como estava;
  - um aviso explica o caso "só sino" com o LED de mensagem ligado.

## 0.4.0-etapa7.3

Correções encontradas no teste com os rádios reais (celular com o app + segundo rádio no PC, Meshtastic 2.7.26):

- O rodapé das mensagens era cortado na largura do balão: em mensagens curtas sumiam o sinal, o mapa e o ✓✓. Agora ocupa a própria largura (e quebra linha se precisar). O mesmo valia para o nome do autor nos grupos.
- Com "recibos privados" ligado, uma mensagem confirmada pelo rádio de destino, mas sem o recibo do app de lá, aparecia sem ✓✓ e sem estado. Agora mostra ✓✓ e "sem recibo do app".
- Trocar o nome do nó (e outros ajustes) faz o rádio reiniciar e a conexão Bluetooth cair e voltar. A tela de ajuste continuava presa à conexão antiga: o botão "Salvar e aplicar" ficava verde, mas não chegava ao rádio. Agora a tela avisa quando o rádio desconecta e se reabre sozinha na nova conexão, com os valores lidos do rádio e nas cores da rede.
- Ao fechar uma subtela (pela seta ou arrastando), a lista de Ajustes voltava ao topo. Agora fica onde estava, separadamente em cada aba.

## 0.4.0-etapa7.2

- Conversas no visual da prévia aprovada:
  - balões arredondados: recebidos na cor do painel com borda fina, enviados em azul sem borda (azul-marinho no tema escuro);
  - rodapé com " · " entre os itens;
  - ícone de sinal colorido pela qualidade (verde, laranja ou vermelho), RSSI e SNR juntos ("−48 dBm · SNR 9,5") e ícone de mapa azul.
- O estado do envio saiu de dentro do balão e foi para o rodapé: "na fila do rádio" com o relógio, "enviada ao rádio · aguardando confirmação ✓", "enviando áudio · cerca de…" e as falhas em vermelho.
- Mensagens enviadas a um canal mostram "Canal N · repetida pela malha ✓✓" quando a malha retransmite.

## 0.4.0-etapa7.1

- Economia do rádio (Meshtastic) ganhou o quadro **O rádio desliga sozinho?**. Ele lê do rádio o desligamento na bateria, o modo de economia, a função na malha, o multiplicador do ADC e a tensão medida, e marca com ⚠ o que pode desligar o rádio com a bateria cheia. Um botão volta o multiplicador do ADC ao padrão da placa.
- "Desligar após minutos na bateria" arredonda para cima: um valor abaixo de 1 minuto no rádio não aparece mais como 0 ("nunca").

## 0.4.0-etapa7

- **Sobre o Mesh Unity** no fim da aba Aplicativo: ícone, nome e versão, botão Página do Projeto e convite para apoiar o desenvolvimento.
- Um único botão **Salvar e aplicar** em cada tela de ajuste (rádio e app). Ele fica inativo enquanto a tela coincide com o que está gravado no rádio ou no app e acende quando algo muda na tela ou no rádio. No perfil de energia, "Salvar perfil" e "Aplicar no rádio…" viraram esse botão.
- Arrastar para a direita volta da conversa aberta para a lista e fecha os detalhes do grupo, como nas subtelas de Ajustes.

## 0.4.0-etapa6

- Rodapé com horário, saltos e sinal em todas as mensagens, com "—" quando o dado falta.
- Estado do envio no rodapé: relógio para pendente, ✓ para aceito pelo rádio e ✓✓ azul para entrega confirmada.
- Mensagens enviadas guardam o sinal, os saltos e a rota do ACK (banco versão 7, coluna `acked`).
- Folha de trajeto ao tocar no rodapé: mapa tracejado com escalas numeradas, lista de paradas, detalhes do envio e da confirmação, traceroute com ida e volta no Meshtastic.
- Toque num nó do trajeto: coordenadas (decimal e GMS), copiar, abrir em app de mapas, ver no mapa do app, enviar numa conversa do app ou compartilhar.

## 0.4.0-etapa5

- **Ajustes reorganizados:**
  - **Aplicativo** tem só o que muda o app no celular e os ajustes globais. Reconexão de cada rádio, Retransmitir áudios por rede e Limpar nós (só no celular) vieram das abas dos rádios.
  - **Meshtastic** e **MeshCore** têm só o que vai para o rádio, agrupado em Identidade, Rádio e malha, Dispositivo, Módulos e Manutenção.
  - No Meshtastic, a antiga Configuração do dispositivo virou **Função na malha** e **Economia do rádio**, e ganhou a ação **Limpar a base de nós do rádio**.
  - No MeshCore, ela virou **Anúncios e contatos**.
- **Avisos no dispositivo:**
  - **Meshtastic:** pulsação do LED, modo do buzzer (firmware 2.6+), LED, buzzer e vibração ao receber mensagem ou alerta, duração e repetição do aviso.
  - **MeshCore:** variáveis de LED e buzzer do firmware, quando existem; sem elas, a tela avisa "Não suportado por este firmware".
  - **Detecção:** Hardware detectado agora mostra LED, buzzer e vibra-motor.
- **Notificações:** som (lista dos sons de notificação do Android, com prévia), 8 ritmos de vibração, prioridade e luz, para mensagens privadas, grupos e alertas de bateria e conexão.
- **Alterações no rádio Meshtastic:**
  - **Espera maior:** até 30 s por alteração.
  - **Chave de sessão reaproveitada por até 4 min**, sem pedi-la a cada passo.
  - **Reinício no passo final:** quando o rádio reinicia antes de confirmar o salvamento, o app trata como gravado e confere depois.
  - **Conferência:** depois de gravar, o app compara os valores enviados com os que ficaram no rádio e avisa o que diverge.

## 0.4.0-etapa4

- **Presença ao vivo:**
  - Contatos, Mensagens Diretas e o cabeçalho da conversa mostram "● Online (−84 dBm)" para quem foi ouvido há pouco. Os demais aparecem como "Visto há 25 min (−97 dBm)".
  - Conta como online quem foi ouvido dentro do dobro do intervalo de presença do perfil, com mínimo de 5 min: 5 min no Desempenho e 10 min no Equilibrado.
  - Os textos se atualizam sozinhos a cada poucos segundos.
  - No perfil **Economia** o app não faz varreduras de presença e mostra só o último valor conhecido, com "· perfil Economia".
- **Grupos fechados:**
  - A tela do grupo ganhou o cartão **Seu papel**, que explica o que Dono, Admin e Membro podem fazer.
  - O cartão também lembra que as ações ficam no toque longo sobre o membro e que os pedidos do Admin passam pelo rádio do dono.
  - A revisão não encontrou erro de permissão: o Admin convida e remove membros comuns, e só o dono remove administradores e muda papéis.
- **Percurso no mapa:**
  - O rodapé de saltos de cada mensagem ("2 saltos • 📶 −90dBm  🗺 percurso") abre o mapa com a origem, os repetidores informados pelo rádio e o destino.
  - Quando o rádio não informa os repetidores, o cartão do mapa mostra só o número de saltos e avisa isso.

## 0.4.0-etapa3

- **Microfone com menu de codecs:**
  - Tocar no microfone abre, acima do campo de texto, uma fileira com Voicetastic, AudioDec e Lyra. Cada codec mostra ⚡ conforme a velocidade no rádio (⚡⚡⚡ é o mais leve).
  - Tocar num codec começa a gravar. Tocar de novo no botão (■) para e abre a prévia. Não é mais preciso segurar o botão.
  - O Voicetastic abre um submenu ligado a ele, com as taxas em ordem crescente e uma linha de "mais rápido no rádio" a "mais lento · melhor som". Tocar numa taxa grava com ela.
  - Um codec sem modelo mostra **Codec não instalado**. **Instalar** leva à instalação daquele codec; **Cancelar** fecha.
- **Limite de 10 s** de gravação para todos os codecs.
- **Onda sonora:**
  - A prévia e os balões de áudio mostram play/pausa, uma onda com um ponto na posição e o tempo "00:03/00:08", como no Telegram.
  - Tocar ou arrastar na onda leva a outro ponto do áudio.
  - Os balões também trazem o codec usado.
- **Tempo estimado:**
  - A prévia mostra quanto o envio deve levar, somando a compressão e os pacotes.
  - Enquanto envia, o balão mostra "cerca de N s".
- **Cancelar envio:** depois de cancelar, a única escolha é **Remover** a mensagem, ou fechar. Não aparece mais a opção de recodificar.
- **Perfil Economia:**
  - Usa só o codec instalado mais eficiente, ou seja, o Lyra quando instalado e, senão, o Voicetastic a 4,75 kbps. Os outros aparecem desativados.
  - No perfil Personalizado, a opção **Áudio só com o codec mais eficiente** controla isso.
- **Retransmitir áudios:**
  - Nova opção em Ajustes → Meshtastic e em Ajustes → MeshCore, na seção Rádio. Vem desligada.
  - Ligada, um áudio direto que esgotou as tentativas sem confirmação fica guardado por até 24 h.
  - Quando o rádio volta a ouvir o contato, o áudio é reenviado, até 3 vezes.

## 0.4.0-etapa2

- **Conversas:** "Privadas" virou **Mensagens Diretas**. O botão "Adicionar contato" saiu da aba Conversas e continua em Contatos.
- **Trocar deslizando:**
  - Na faixa do topo (seletor e título), Meshtastic ⇄ MeshCore, em Conversas e em Contatos.
  - Na lista (inclusive na área vazia), Mensagens Diretas ⇄ Grupos.
  - Opção em Ajustes → Aplicativo → **Trocar abas deslizando**.
- **Conversa aberta com cabeçalho de uma linha:**
  - O cabeçalho do app e o seletor de rede ficam ocultos.
  - A linha traz voltar, a marca da rede, o nome com status e sinal, e o menu.
- **Teclado:** com o teclado aberto, a barra de abas e o cabeçalho do app somem, e a conversa rola até a última mensagem, como no Telegram.
- **Ajustes:** em qualquer tela e subtela, arrastar da esquerda para a direita volta. O gesto é ignorado quando começa sobre um controle horizontal, como uma barra de valores ou uma lista lateral.
- **Convites de grupo fechado no chat:** o link aparece sublinhado, e o botão **Entrar no grupo** abre o pedido de entrada no próprio app.
- **Conexões → Identidade e QR code:**
  - Mostra o QR code da chave pública e a chave escrita, com um botão de compartilhar na cor da rede.
  - "Revelar chave privada" saiu daqui e continua em Ajustes → Segurança.

## 0.4.0-etapa1

- **Dados guardados no celular:**
  - Cópia viva em `Armazenamento interno/MeshUnity`, com banco, todos os ajustes (inclusive rádios conectados) e codecs de voz.
  - A cópia é atualizada alguns segundos após cada alteração e não some ao desinstalar o app.
  - Ao reinstalar, o app restaura a cópia e reinicia sozinho. Se já houver dados, pergunta antes.
  - Uma cópia de uma versão mais nova não é aberta. Um codec que a versão atual não carrega é descartado da cópia.
- **Permissão de armazenamento na abertura:** "Acesso a todos os arquivos" no Android 11 ou mais novo, ou o pedido comum no Android 8 a 10. Aparece também na tela Permissões e em Aplicativo → Dados no celular.
- **Mapa novo com MapLibre e OpenFreeMap**, sem chave. Substitui o CARTO, que passou a exibir "API KEY REQUIRED".
  - Cinco estilos.
  - Nós como ícones por rede e tipo.
  - Agrupamentos numerados como no meshmap.net.
  - Ligações roxas como no MeshCore Open.
  - Percurso das mensagens em laranja.
- **Local · On-line · Ambos:** nós do meshmap.net (Meshtastic) e do map.meshcore.dev (MeshCore, só no Wi-Fi), guardados em cache.
- **Barra do mapa corrigida:** os ícones eram desenhados em cor escura sobre fundo escuro. Agora os botões são círculos na cor de destaque.
- **Áreas off-line:**
  - Baixar a área visível, com escolha do detalhe e estimativa de tamanho, limitada a 6.000 blocos.
  - Lista com tamanho e situação.
  - Ver, renomear, exportar (.db com só a área), importar e apagar.
- **Métricas do dispositivo:** o campo vem com 20 minutos por padrão. O valor escolhido fica guardado por rádio.
## 0.3.2

- **Ajustes em três abas:** Meshtastic, MeshCore e Aplicativo.
  - Cada aba de rádio usa as cores do site do protocolo.
  - Abre a aba do rádio conectado; dá para trocar deslizando para o lado.
  - A busca procura nas três abas.
  - O topo da aba mostra o rádio, o estado da conexão e a bateria, com Conectar, Reconectar agora ou Desconectar.
  - Rádio desconectado mostra a última configuração conhecida, sem edição.
- **Energia por rádio:** perfil, bateria, posição e reconexão passam a valer para cada rádio. Os valores antigos são copiados para os dois na primeira abertura.
- **Perfis completos (app + rádio)** Economia, Equilibrado e Desempenho:
  - no app: desconexão, reconexão, prioridade do Bluetooth e presença;
  - no rádio: economia, tela, GPS, telemetria, Wi-Fi e potência.
- Novo perfil **Personalizado**, que começa com os valores do perfil anterior.
- **Aplicar no rádio…** mostra a lista do que muda e guarda a configuração atual. **Restaurar** volta a ela.
- **Potência adaptativa** pelo vizinho mais fraco, entre um mínimo e um máximo: no MeshCore sem reinício, no Meshtastic no máximo a cada 6 h.
- **Saltos por mensagem** (Meshtastic): mínimo e máximo. O limite de cada mensagem segue a distância conhecida até o destino.
- **Hardware detectado:**
  - Meshtastic: Wi-Fi, Bluetooth e desligamento pelos metadados do firmware; GPS pela configuração de posição; tela pelo modelo.
  - MeshCore: GPS pelas variáveis do firmware.
  - Ajustes de módulos ausentes ficam ocultos. **Liberar todos os ajustes** força a exibição e **Detectar novamente** relê o hardware.
- Bateria **LiPo** como opção, separada da Li-ion cilíndrica.
- **Reconectar ao chegar mensagem:** o app escuta em baixo consumo o Bluetooth do rádio que está fora. O Meshtastic em economia religa o Bluetooth quando chega uma mensagem; um rádio que volta ao alcance reconecta no primeiro anúncio.
- **Reconectar ao abrir conversas ou ajustes.** Revisado o que já existia: enviar mensagem e abrir o app já reconectavam.
- **Presença nas conversas:** com a conversa aberta, um contato calado recebe um pedido de telemetria no intervalo do perfil. Nos grupos, um membro por vez. O cabeçalho do grupo mostra quantos estão online e a faixa de sinal.
- **Troca automática pela bateria do celular:** os dois rádios passam a Economia abaixo do limite.
- **Permissões na primeira abertura:** Bluetooth, localização, microfone, notificações e execução contínua, todas pedidas de uma vez. Há uma tela com a situação de cada uma.
- **Backup por categorias:** configurações do app, preset de cada rádio (Meshtastic e MeshCore escolhidos separadamente), contatos, conversas e grupos vinculados (com funções, membros e chaves). Ao restaurar, você escolhe o que recuperar.

## 0.3.1
- **Menu da mensagem** ao lado do balão (não por cima), na paleta do app com borda azul-clara neon fina e cantos arredondados. Tem reações rápidas no topo e as ações em grupos: Dados da mensagem, Responder, Reagir, Selecionar mensagem, Copiar, Baixar, Encaminhar, Fixar, Favoritar e Apagar. O balão escolhido ganha a mesma borda enquanto o menu está aberto.
- **Seleção múltipla** com barra para copiar, encaminhar ou apagar várias mensagens.
- **Rodapé** de cada mensagem: `hora • Direta/N saltos • 📶 RSSI`, com 📌 e ★ quando fixada ou favorita. Mensagem fixada aparece no topo da conversa.
- Cada mensagem recebida guarda RSSI, SNR e os repetidores. No MeshCore vêm do pacote bruto (push 0x88), no Meshtastic do `relay_node` ou de um traceroute.
- **Mapa on-line** CARTO Positron (claro) / Dark Matter (escuro), com cache de 30 dias. Os mapas offline (OpenAndroMaps, MBTiles, IBGE/SGB) foram retirados temporariamente (`archive/offline-map`).
- Marcadores redondos com brilho: verde no Meshtastic, azul-claro no MeshCore. O ícone mostra o tipo do nó: torre (roteador/repetidor), etiqueta (rastreador/sensor) ou celular. Linhas tracejadas ligam nós que se comunicam.
- **Painel do nó** com bateria, RSSI/SNR, distância em saltos e os botões Conversar, Telemetria (pedido pela malha), Rota (traceroute no Meshtastic, rota do contato no MeshCore) e Mais.
- **Percurso da mensagem** no mapa: linha com setas de direção, nomes fixos sob cada nó, destino com círculos azuis concêntricos e cartão com saltos e bytes por salto. Avisa "Origem sem posição informada" quando falta a posição.
- Banco v6 (sinal, marcação, reação e percurso por mensagem; tipo e saltos por nó).
## 0.3.0-etapa5

- **Ajustes** no estilo da referência: busca, seletor Meshtastic/MeshCore e seções Configuração do rádio, Aplicativo, Cópia de segurança & restauro e Avançado. Cada item abre uma tela própria.
- Configuração do rádio pelo app:
  - **Usuário:** nome e nome curto.
  - **LoRa:** no Meshtastic, região, preset, saltos, potência e duty cycle; no MeshCore, frequência, largura de banda, SF, CR e potência.
  - **Canais:** nome e chave, com geração de chave aleatória.
  - **Segurança:** chaves, QR, console serial e canal admin legado.
  - **Dispositivo:** no Meshtastic, função do nó, retransmissão, intervalo de anúncio, economia do rádio e desligamento na bateria; no MeshCore, contatos manuais, localização nos anúncios e anúncio manual.
  - **Módulos** (Meshtastic): telemetria, Store & Forward e vizinhos.
  - **Administração:** reiniciar, desligar, limpar base de nós e restaurar padrão de fábrica.
- As mudanças no Meshtastic reenviam a seção inteira com só os campos editados trocados; várias mudanças vão numa única transação (um reinício).
- **Posição e GPS**: enviar a posição pelo GPS do smartphone (intervalo de 5 min a 2 h, também em segundo plano) ou ativar o GPS do rádio. Botão "Enviar minha posição".
- **Energia**: perfis Economia, Equilibrado e Desempenho. Só o perfil Economia desconecta o rádio, e só se a opção estiver marcada: com a malha quieta por N minutos, o app desconecta e volta a cada M minutos (ou ao enviar uma mensagem ou abrir o app) para buscar o que o rádio guardou.
- Tipo de bateria (Li-ion, LiFePO4, NiMH, chumbo-ácido) para estimar a carga pela tensão, limite mínimo (aviso e, se quiser, desligamento do rádio Meshtastic) e limite máximo (aviso).
- **Mapa** no estilo da referência: barra flutuante (mostrar todos os nós, filtros, baixar mapas, camadas, localizar nó, minha localização) e zoom flutuante. Filtros por plataforma, online e contatos salvos.
- "Limpar banco de dados de nós" esquece os nós que não são contatos salvos (e limpa a base do rádio Meshtastic).
## 0.3.0-etapa4

- Grupos fechados com papéis: **Dono** (quem criou), **Admin** e **Membro**. O dono remove qualquer um e promove ou rebaixa administradores. Um admin gera convites e remove membros comuns. Ninguém remove o dono, e o inverso da hierarquia é recusado pelo rádio do dono.
- Nova tela de detalhes do grupo no estilo da referência: foto, "N membros, M online", botões Mensagem / Silenciar / Sair, **Link de Convite** com QR code, **Adicionar Membros** e lista de membros com selos Dono (roxo) e Admin (verde), "visto às…", perfil ao tocar e botão de DM em cada membro (menos o próprio).
- Protocolo de grupo fechado **v2**: o texto agora é cifrado com a credencial de cada membro (AES-CTR) além da DM do rádio, e autenticado com HMAC. Novos pacotes ROSTER (lista de membros para todos) e MANAGE (pedidos de admin e membro ao dono). Incompatível com a 0.2.x.
- Identidade do membro = ID do rádio + chave pública fixada na entrada. Se a chave mudar, o dono suspende a entrega até aceitar a nova chave.
- Membros podem sair do grupo; o dono é avisado e a lista é atualizada.
- Banco v5 (papel e chave do membro, lista recebida do dono).
## 0.3.0-etapa3

- Abas reorganizadas: Conversas, Contatos, Mapa, Ajustes e Conexões (antiga aba Rádios, agora no fim). Transição animada entre telas e ao abrir ou fechar conversas.
- Nova aba **Contatos** no estilo da referência: avatares coloridos com iniciais, "visto às 13:59" / "visto 05 de nov., 16:30", lista alfabética com letra-índice, busca e atalhos no topo.
- **Contatos descobertos**: nós ouvidos pela malha que ainda não foram salvos, sem o próprio rádio, com sinal, botões de salvar e conversar. **Buscar novos contatos** envia um único pedido (Meshtastic: NodeInfo com pedido de resposta e releitura da base de nós do rádio; MeshCore: anúncio próprio e releitura dos contatos do rádio), limitado a um por minuto.
- Contatos agora têm marcação de "salvo" (banco v4). Na atualização, ficam salvos os que tinham nome, apelido, estrela ou conversa. Backups exportam e importam a marcação.
- **Conexões**: marca de cada plataforma, seletor só com símbolos (Bluetooth, Wi-Fi, USB) e destaque do último meio usado. O TCP virou **Wi-Fi**, com descoberta automática de rádios Meshtastic na rede (mDNS `_meshtastic._tcp`).
- Grupos: o canal público padrão aparece sempre no topo, com o nome do preset Meshtastic (LongFast, MediumFast…) ou "Public" no MeshCore.
- Atalho de emojis no campo de mensagem, com os usados recentemente primeiro.
- Tema claro inspirado no MeshApp (painéis brancos, destaque azul); tema escuro mantido.
- Backup de conversas exporta áudios Lyra como `lyraBase64` (antes saíam como AMR).
## 0.3.0-etapa2

- Novo gravador: segure o microfone para gravar e solte para revisar, ou toque uma vez para gravar sem segurar. A prévia tem play/pausa, barra de posição, tempo no formato `00:05/00:20`, e os botões excluir, continuar gravação e enviar.
- Limites por codec: Voicetastic até 10 s, AudioDec e Lyra até 20 s, reduzidos quando o enlace não comporta. A preferência antiga de duração (padrão de 4 s, que cortava os áudios) foi removida.
- Silêncio no início e no fim é removido e pausas longas viram 0,3 s antes da codificação, com normalização de volume. Menos pacotes e menos tempo de transmissão.
- AudioDec v2: 8 estágios (6,4 kbps) e decoder final do treino, sem o chiado do pacote v1. Áudios v1 continuam sendo tocados. Novo pacote `Mesh-Unity-AudioDec-LibriTTS-6.4kbps-v2.zip`.
- Lyra v2 (Google, 3,2 kbps) como codec extra, com o pacote `Mesh-Unity-Lyra-v2-3.2kbps.zip`.
- Codec padrão escolhido em Ajustes; o codec de cada gravação pode ser trocado na prévia.
- "Tentar novamente" deixa de oferecer o áudio original do Voicetastic e converte áudios AudioDec e Lyra para AMR-NB.
- APK só com bibliotecas nativas ARM (18 MB).
## 0.3.0-etapa1

- Serviço persistente (`START_STICKY`), reinício após ligar o aparelho ou atualizar o app e pedido de execução contínua sem otimização de bateria.
- O app lembra o último rádio de cada protocolo (BLE, USB ou TCP) e reconecta sozinho ao abrir e após quedas, como o erro "BLE desconectado (8)". As tentativas seguem com intervalos crescentes até 60 s e podem ser paradas pela tela de rádios ou pela notificação. "Desligar" desativa a reconexão automática.
- Notificações de novas mensagens privadas e de grupos, com chave geral em Ajustes e opção de silenciar cada conversa. A conversa aberta na tela não gera notificação, e backups importados também não.
- A busca BLE mostra apenas rádios Meshtastic (UUID de serviço) e MeshCore (serviço UART ou nome "MeshCore"), com o sinal em dBm.
- Script `tools/test-protocol.ps1` para rodar os testes no Windows.

## 0.2.2

- Identidade com ação direta de revelar a chave privada, além de copiar, compartilhar e salvar.
- Presença estimada separada do último sinal recebido e ajustes de espaçamento.
- Posição do telefone no mapa, cópia e compartilhamento de coordenadas, pacotes regionais IBGE e SGB.

## 0.2.1

- AudioDec opcional e menu de bitrate no microfone.
- Importação JSON e grupos fechados com convites, administração e revogação.
- Exibição e compartilhamento de chaves quando fornecidas pelo firmware.

## 0.2.0

- Conversas e contatos organizados, ações de mensagem, recibos e tentativas de áudio. Atribuição baseada na documentação e nos artefatos disponíveis.

## 0.1.2 e 0.1.1

- APKs anteriores identificados pelos respectivos nomes. A 0.1.2 tem captura histórica de conversas. A atribuição detalhada de correções de Bluetooth a cada build permanece incerta.

## Ainda não lançado

- Documentação e empacotamento para transferência do projeto. O código e o APK existentes foram preservados.
