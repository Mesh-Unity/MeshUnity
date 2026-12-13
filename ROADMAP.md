# Recursos previstos e validação

| Item | Estado | O que falta para concluir |
| --- | --- | --- |
| Sessões Meshtastic e MeshCore em paralelo | Implementado e simulado | Conectar dois rádios físicos, trocar mensagens e recuperar a sessão após desconexão por BLE, USB e TCP. |
| Voz AMR-NB e AudioDec | Implementações experimentais | Testar envio privado e em canal com rádios reais, medir tempo e perdas, confirmar reprodução e recibos com firmwares compatíveis. |
| Recibos e retransmissão de grupo | Parcial | Exercitar convidados offline, retransmissão posterior e revogação em campo. Confirmar quais modos cobrem recuperação após o destinatário voltar à rede. |
| Presença, sinal e saltos | Implementado com estimativas | Comparar eventos reais em conexão direta e com retransmissão. Confirmar valores e indicar claramente dados indisponíveis. |
| Mapas offline e GPS | Implementado e simulado | Baixar recortes completos em dispositivo físico e verificar navegação offline, coordenadas e precisão com os sensores do aparelho. |
| Integração ATAK | Parcial | Verificar XML CoT e multicast com cliente ATAK real. A integração atual cobre exportação e envio LAN. |
| Release reproduzível com assinatura do proprietário | Pendente | Definir certificado e processo seguro, instalar atualização com assinatura compatível e publicar os binários e hashes no repositório autorizado. |
