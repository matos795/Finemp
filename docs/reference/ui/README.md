# Referência visual do FINEMP

Este diretório existe para preservar a referência visual/UX homologada do protótipo sem transformar o HTML em fonte de regra de negócio.

## FATO CONFIRMADO

O protótipo visual final contém telas, hierarquia, densidade de informação, componentes, estados vazios, filtros, tabelas, cards, gráficos e fluxos de interação que continuam úteis como referência de apresentação.

O produto atual também possui funcionalidades, contratos e correções implementados depois do protótipo. A ausência de uma capacidade no HTML não significa que ela deva ser removida do FINEMP.

## DECISÃO

### O que é fonte de verdade

Para regras de negócio, contratos, persistência, cálculos, autorização e integrações, a fonte de verdade é, nesta ordem prática:

1. decisões de produto registradas em Issues;
2. contratos/backend já integrados na `main`;
3. documentação arquitetural vigente;
4. testes de valor/paridade homologados.

O protótipo HTML é referência de **visual, composição, densidade e experiência**, não autoridade para criar regra nova.

### Como usar o protótipo

Ao criar ou revisar uma tela que já existia no protótipo:

1. consultar a referência visual antes de concluir o frontend;
2. comparar hierarquia, densidade, componentes, rótulos, filtros, tabelas, estados e ações;
3. reutilizar contratos reais existentes;
4. preservar funcionalidades adicionadas depois do protótipo;
5. manter responsividade, autorização e tutoriais atuais.

Se o protótipo mostrar um bloco para o qual o backend atual não possui contrato oficial, classificar antes de implementar:

- **DADO REAL DISPONÍVEL** — exibir usando o contrato oficial;
- **DADO REAL DISPONÍVEL EM OUTRA API** — integrar pelo backend apropriado;
- **CONTRATO AUSENTE** — manter fora ou mostrar estado indisponível quando isso ajudar a compreensão;
- **REGRA NÃO HOMOLOGADA** — não transformar em indicador ou cálculo de produção.

### Regras de segurança arquitetural

- Não copiar fórmulas JavaScript do protótipo para o React como regra financeira.
- Não recalcular no frontend valores que pertencem ao backend.
- Não usar `0` como fallback para dado financeiro indisponível.
- Não remover capacidades atuais somente porque não existem no HTML.
- Não copiar dados reais, credenciais ou informações sensíveis da referência para código, fixtures, documentação pública ou testes.
- Funcionalidade e correção de domínio continuam com prioridade sobre paridade visual.

## Arquivo HTML

O arquivo homologado deve ser preservado com o nome:

`docs/reference/ui/Fluxo_de_Caixa_FINEMP_prototipo.html`

Ele deve ser adicionado **intacto**, a partir dos bytes originais. Não reconstruir o HTML a partir de snippets, transcrições ou screenshots.

Enquanto os bytes originais não estiverem disponíveis no ambiente de desenvolvimento, esta política continua válida e a Issue #712 permanece como trilha de convergência visual.

## Processo de implementação

Para uma tela nova ou alterada que tenha equivalente na referência:

`Issue → contrato/regra confirmados → TDD seletivo → implementação → comparação visual com referência → testes locais → PR → CI/review → merge`

A comparação visual é uma etapa de qualidade do frontend; ela não substitui testes funcionais nem validação das regras de negócio.

Relacionado: #712, #719.
