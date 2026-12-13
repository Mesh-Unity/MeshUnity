# Plano · Mesh Unity em vários idiomas

Decisões: **inglês como idioma padrão** (quem usa um idioma sem tradução vê inglês) e **tradução automática por script no GitHub** (caminho A). O português continua igual ao de hoje, agora em `values-pt`.

## Situação hoje (levantamento de 13/12/2026)

- Cerca de 3.000 textos escritos direto no código Java. O `MainActivity.java` tem 1.850 linhas com texto em português; `MeshService` 171, `RadioSession` 47, `LoraPlans` 40, `RadioLink` 37, `ManagedGroups` 32.
- Pontos de uso mais comuns: `label(` 245, `say(` 188, `setTitle(` 66, `Button(` 158, `check(` 53, `field(` 45, `setContentDescription(` 36, linhas de Ajustes 51.
- `strings.xml` tem uma única entrada (`app_name`). O build pela linha de comando (`tools/build-debug.sh`) já compila a pasta `res` com o aapt2, então novas pastas `values-xx` entram sem mudança no build.

## O que **não** pode ser traduzido

1. **Textos que viajam pelo rádio.** Um celular em inglês precisa entender o que um celular em português mandou, e os apps oficiais leem o mesmo texto. Ficam fixos:
   - reações em texto (`Reactions`), linhas da ponte "↪ Ana (Meshtastic): …" (`BridgeText`), menções (`Mentions`);
   - convites e pacotes de grupo (`GroupInvite`, `GroupPacket`), gateway (`Gateway`), CoT/ATAK (`Cot`), links de contato (`ContactLink`, `OpenDirect`);
   - nome padrão de waypoint enviado ("Localização") e rótulos "Mensagem de voz …"/"Imagem" quando vão para o rádio ou para os apps oficiais.
   Esses arquivos ganham o comentário `// texto de protocolo: não traduzir`, e a verificação automática ignora esses trechos.
2. **Estados guardados no banco.** O estado das mensagens é gravado em português e o código o lê de volta: há mais de 20 checagens como `state.startsWith("Imagem chegando")` e `state.equals("Envio cancelado")`. Na etapa 1 o texto gravado continua o mesmo (vira uma chave interna) e só a **exibição** passa por uma tabela de tradução (`StateText`). Trocar por códigos numéricos fica para depois, com migração do banco.

## Etapa 1 · estrutura e separação dos textos

Cada parte vira uma build com release, como de costume. O português precisa ficar idêntico ao de hoje: confiro as telas no moto (claro) e no S21 (escuro).

### 1a · Estrutura (Build 99, feita)
- Pastas `res/values/strings.xml` (inglês), `res/values-pt/strings.xml` (português) e `res/values-es/strings.xml` (espanhol).
- **Idioma do app** em Ajustes › Aplicativo › Geral: *Automático* (segue o idioma do celular), Português, English, Español.
  - Android 13 ou mais novo: usa o idioma por app do sistema (`locales_config.xml` + `LocaleManager`). Também aparece em Configurações do Android › Apps › Mesh Unity › Idioma.
  - Android 8 a 12: o app aplica o idioma escolhido em `attachBaseContext` da tela e do serviço, para as notificações saírem no mesmo idioma.
- Classe `Lang`: aplica a escolha na tela, no serviço e no app. Enquanto `Lang.READY` for falso, o Automático fica em português e English/Español aparecem como "(parcial)".
- Verificação `tools/check-strings`: lista os textos em português que ainda estão no código fora dos trechos de protocolo. Ela mede o avanço e, ao fim da etapa 1, passa a barrar textos novos fora do `strings.xml`.
- Teste de consistência: todo `values-xx` tem as mesmas chaves e os mesmos marcadores (`%1$s`, `%2$d`) que o inglês.

### 1b · Telas principais (Build 100, feita)
Conversas (lista, conversa, rodapés, menus, reações, seleção), Contatos e Mapa, com a tabela `StateText` que traduz na tela os estados de mensagem gravados no banco.

### 1c · Ajustes, Conexões, avisos e notificações (Build 101, feita)
Todas as páginas de Ajustes, Conexões e pareamento, Sobre e apoio (faixa e cartão Pix), diálogos, avisos (`say`), notificações (`MeshService`, `MessageNotifier`) e mensagens de erro.

### 1d · Restante (Build 102, feita)
Classe `Text` para os arquivos que também rodam nos testes sem Android (`tools/test-protocol.ps1`): no app ela lê `R.string`; nos testes, devolve o texto em português, e os 16 conjuntos de testes continuam passando. Depois, `RadioSession`, `RadioLink`, `LoraPlans` (nomes das regiões e predefinições), `ManagedGroups`, `PowerPolicy` e os demais. No fim, `check-strings` deve dar zero e `Lang.READY` passa a verdadeiro.

### Regras da separação
- Frases montadas por partes viram uma frase com marcadores, porque a ordem das palavras muda de um idioma para outro:
  `"Rádio " + net + " desconectado"` → `<string name="radio_disconnected">%1$s radio disconnected</string>`.
- Contagens usam plurais do Android (`<plurals>`): "1 ligação / 2 ligações".
- Nomes de chave por tela: `chat_…`, `settings_…`, `about_…`, `error_…`.
- Nomes próprios não se traduzem: Mesh Unity, Meshtastic, MeshCore, LoRa, Pix, Lyra, Codec2.
- O inglês da etapa 1 eu escrevo ao separar os textos. O espanhol entra junto, gerado pela primeira execução do script da etapa 2 e conferido nas telas.

## Etapa 2 · tradução automática no GitHub (feita, aguardando a chave)
- `tools/translate.py` lê o inglês (`values/strings.xml`), traduz **só as chaves novas ou alteradas** e grava `values-xx/strings.xml`. `tools/i18n/cache.json` guarda uma impressão do inglês de cada tradução, para saber o que mudou. Uma chave que já existe no arquivo do idioma e não está no cache conta como tradução feita à mão (é o caso do espanhol atual): fica como está.
- Tradutor: API do Claude (`claude-opus-5-5`, esforço baixo, resposta em JSON validado). O DeepL ficou de fora: o plano gratuito (500 mil caracteres por mês) não cobre a primeira tradução de oito idiomas (cerca de 760 mil caracteres) e não escreve as formas de plural de polonês, russo e ucraniano.
- Glossário (`tools/i18n/glossary.json`): nomes que nunca se traduzem e termos fixos por idioma. Estilo de cada idioma em `tools/i18n/languages.json` (tú, du, vous...).
- Conferência antes de gravar: mesmos marcadores, XML válido, escapes do Android. Chave com problema fica em inglês e aparece no relatório; botão muito mais longo que o inglês também.
- Correções à mão: `tools/i18n/overrides/xx.json` (`{"chave": "texto"}`), sempre têm prioridade.
- Lista de idiomas do app: `res/values/languages.xml` e `res/xml/locales_config.xml`, reescritos pelo script com cada idioma com pelo menos 98% traduzido. Um idioma novo aparece no seletor assim que o pull request entra.
- GitHub Action (`.github/workflows/translate.yml`): a cada push na `main` que muda o inglês, roda o script e abre ou atualiza o pull request "Tradução automática". Também roda à mão (aba Actions › Tradução automática › Run workflow), com a opção de escolher só alguns idiomas.
- Novo idioma = acrescentar o código em `tools/i18n/languages.json`. Idiomas: es, de, fr, it, pl, ru, uk, ja, zh (pt e en são escritos à mão).
- Teste sem chave: `python tools/translate.py --dry-run` lista o que falta; `--fake` grava cópias marcadas do inglês.
- Custo estimado: cerca de US$ 3 por idioma na primeira vez (uns US$ 25 para os oito novos); depois, centavos por build.

## Etapa 3 · conferência das telas por idioma (prévia)
No emulador `MeshUnityTeste`, um roteiro abre as telas principais em cada idioma e aponta qualquer texto que quebre linha ou saia do espaço, seguindo a regra de interface do projeto.

## O que preciso de você
- Na etapa 1: nada além de aprovar cada build.
- Na etapa 2: criar a chave da API de tradução e guardá-la como segredo do repositório no GitHub (eu explico o passo a passo na hora).
