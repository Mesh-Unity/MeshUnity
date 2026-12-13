# Lista de alterações para a 0.5

Pedidos do proprietário registrados a partir de 08/12/2026. Nenhum item foi implementado ainda.

## 1. Localização compartilhada na conversa

| # | Pedido | Situação na 0.4 | Abordagem |
|---|---|---|---|
| 1.1 | Compartilhar a localização como um botão que abre o mapa | O app não envia nem recebe waypoints. As coordenadas só abrem um app de mapas externo (`geo:`), nas telas de posição. | Um botão **Compartilhar localização** na conversa envia a posição atual, ou um ponto escolhido no mapa, com nome, descrição, ícone e validade. |
| 1.2 | Meshtastic: usar o formato nativo | — | Enviar um **waypoint** pela porta `WAYPOINT_APP` (8). Quem usa o app oficial do Meshtastic vê o ponto no mapa do app e na conversa. Funciona em canal e em DM. |
| 1.3 | Receber pontos de outros nós | Waypoints recebidos são ignorados. | Um waypoint recebido aparece na conversa como cartão: 📍 nome, distância e "Ver no mapa". O cartão abre o mapa do Mesh Unity centrado no ponto. Os pontos válidos também ficam numa camada do mapa e somem quando expiram. Um waypoint excluído por quem o criou também sai do mapa. |
| 1.4 | MeshCore | O MeshCore não tem waypoint. | Enviar um texto com as coordenadas num formato legível, por exemplo `📍 Nome · -23.55012, -46.63331`. O Mesh Unity transforma esse texto em cartão clicável. Os outros apps MeshCore veem só o texto. |

## 1b. Bloquear contato — aprovado, aguarda pedido (a 7.51 foi usada pelo novo rodapé)

O proprietário aprovou, mas a implementação só começa quando ele pedir para trabalhar na 7.51.

1. **"Bloquear contato"** em três lugares: no menu Conversa, nos Detalhes do contato e no toque longo em Contatos descobertos.
2. **Confirmação que explica o efeito.** No Meshtastic, com a caixa "Também ignorar no rádio" marcada por padrão (lista de nós ignorados do firmware, por comando de administração).
3. **Ajustes → Aplicativo → Contatos bloqueados,** com "Desbloquear".
4. **Backup:** o bloqueio entra no backup de contatos.
5. **Histórico:** opção de manter ou apagar o histórico da conversa ao bloquear.

Comportamento combinado:
- **Bloqueio local:** a malha e as retransmissões não mudam.
- **MeshCore:** o app descarta as mensagens diretas pela chave pública e impede que a adição automática grave o contato de novo no rádio. No canal, só dá para esconder pelo nome.
- **Grupos fechados:** se o usuário for dono ou administrador, o app avisa que o certo é remover o membro do grupo.
- **Gateway:** o gateway não repassa mensagens do contato bloqueado.

## 2. Oferta sem resposta

| # | Assunto | Situação | Abordagem proposta |
|---|---|---|---|
| 2.1 | Criptografar o PIN Bluetooth guardado | O PIN fixo do rádio fica em texto nas preferências privadas do app (chave `ble-pin:<MAC>`), com `allowBackup=false`. O Android guarda só a chave do pareamento, não o PIN. O app apaga o PIN quando o rádio o recusa ou em "Redefinir PIN". | Cifrar o PIN com uma chave do Android Keystore. Aguarda a decisão do proprietário. |

## 3. Testes pendentes em aparelho e rádio

- **0.4.0-etapa7.51 · Rodapé B:** o contador 👥 em grupo e canal, as legendas de falha, o detalhe ao tocar, "Reconectar o rádio" e o alinhamento à direita da linha "↻".
- **0.4.0-etapa7.50 · Bateria do rádio:**
  - A faixa personalizada e a prévia ao vivo, no moto e no S21.
  - O ajuste separado por rádio, trocando de rádio MeshCore no mesmo celular.
  - O aviso de tecnologia que não combina.
  - "Na tomada" num rádio Meshtastic no carregador.
  - O botão Calibrar.
- **0.4.0-etapa7.49 · Administração MeshCore:**
  - "Desligar o rádio" (`poweroff`) num rádio nRF52 (RAK, WisMesh, T1000-E) e num ESP32 (Heltec V4).
  - O aviso "Esta placa não desliga por comando".
  - A parada da reconexão depois de desligar, nas duas redes.
  - "Limpar a base de nós do rádio", com e sem "Manter favoritos".
- **0.4.0-etapa7.48 · Assistente de configuração:**
  - A gravação real do nome, do rádio MeshCore e da região, nome e preset do Meshtastic.
  - A tela "Rádio configurado" e a volta depois que o Meshtastic reinicia.
  - Para testar, é preciso um rádio de fábrica ou com nome e região zerados.
- **0.4.0-etapa7.48 · Arrastar para responder:** foi testado só no emulador. Falta testar:
  - no celular, com o dedo de verdade;
  - que o toque longo não dispara durante o arrasto;
  - em grupos;
  - no tablet com duas colunas.
- **0.4.0-etapa7.47:**
  - O destaque da conversa selecionada.
  - As linhas de conversa com mensagens no tablet.

## Pontos a confirmar

- **Waypoint no app oficial** · Conferir num aparelho como o app Android e o app iOS do Meshtastic mostram o waypoint na conversa, e se tocar nele abre o mapa.
- **Links** · O Meshtastic não tem link próprio para abrir uma coordenada no mapa dele. Os links `meshtastic.org/e/` servem só para canais e contatos. Um link `geo:` ou do Google Maps abre o app de mapas do celular.
