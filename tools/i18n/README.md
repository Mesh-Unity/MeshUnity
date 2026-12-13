# Tradução automática

Os arquivos desta pasta controlam `tools/translate.py` e a Action "Tradução automática"
(`.github/workflows/translate.yml`). O plano completo está em `docs/plano-traducao.md`, etapa 2.

- `languages.json`: idiomas traduzidos automaticamente (`auto`), o nome de cada um em inglês e o estilo
  (tratamento por tú, du, vous...). Para um idioma novo, acrescente o código aqui.
- `glossary.json`: nomes que nunca se traduzem (`keep`) e termos fixos por idioma (`terms`).
- `overrides/<idioma>.json`: correções à mão, `{"chave": "texto"}` ou, para plurais,
  `{"chave": {"one": "...", "other": "..."}}`. Sempre vencem e nunca são sobrescritas.
- `cache.json`: escrito pelo script. Guarda uma impressão do inglês de cada texto traduzido, para traduzir de
  novo só o que mudou. Não edite à mão.

Os arquivos `app/src/main/res/values-<idioma>/strings.xml` dos idiomas automáticos são reescritos a cada execução:
correções feitas direto neles se perdem; use `overrides/`.

Comandos locais (rodam sem chave):

```
python tools/translate.py --dry-run          # lista o que falta traduzir em cada idioma
python tools/translate.py --fake --only de   # grava uma cópia marcada do inglês, para testar o caminho todo
```

A Action roda a cada push na `main` que muda o inglês, ou à mão em Actions › Tradução automática › Run workflow
(o campo de idiomas aceita, por exemplo, `de,fr`; vazio traduz todos). Ela precisa do segredo `ANTHROPIC_API_KEY`
e abre ou atualiza o pull request "Tradução automática", com um relatório dos textos que ficaram em inglês e dos
botões que ficaram longos.

Configuração no GitHub (uma vez):
- segredo `ANTHROPIC_API_KEY` em Settings › Secrets and variables › Actions › Repository secrets;
- "Allow GitHub Actions to create and approve pull requests" ligado primeiro na organização
  (github.com/organizations/Mesh-Unity/settings/actions) e depois no repositório (Settings › Actions › General).
  Enquanto a organização não permite, a opção do repositório fica cinza.
