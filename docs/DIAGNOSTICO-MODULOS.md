# Diagnóstico — novos módulos (pendentes de cadastro, correção de estoque, ofertas, cargas)

Fonte: `docs/varejofacil-swagger.yaml`. Itens marcados ⚠️ dependem do teste `ferramentas/diagnostico-modulos.mjs` (somente leitura).

## Resumo

| Módulo | Integração real pela API | Situação |
| --- | --- | --- |
| 1. Produtos pendentes de cadastro | Parcial: notas `situacao==INCONSISTENTE` existem, mas o item da nota não documenta EAN nem descrição do produto do fornecedor | ⚠️ depende do teste |
| 2. Correção de estoque por substituição | `POST /v1/estoque/ajustes` (ENTRADA/SAÍDA, com `idExterno` único) | ✅ viável |
| 3. Ofertas → encarte | `POST /v1/venda/promocao/encartes` | ✅ viável, com limitação na quantidade mínima de atacado |
| 4. Envio de cargas | Não existe endpoint de **envio**. `POST /v1/pessoa/lojas/{loja}/cargas` só **devolve** as alterações para um PDV de terceiros buscar | ❌ não viável pela API |

## 1. Produtos pendentes de cadastro

- `GET /v1/compra/notas-fiscais?q=situacao==INCONSISTENTE` traz as notas com fornecedor, número, série, emissão, entrada e itens.
- **Lacuna:** o item da nota (`ItemNotaFiscal`) só identifica o produto por `produtoId`. Não há campo documentado com o EAN, a descrição ou o código do produto no fornecedor (dados do XML). Para um produto **sem cadastro**, `produtoId` deve vir vazio, e nada no item diria qual é o produto.
- `GET /v1/produto/inconsistencias-produto` **não serve**: trata de inconsistência fiscal (sem NCM, CEST, PIS etc.) de produtos já cadastrados.
- O teste mostra os campos que realmente vêm no item sem produto. Se vier EAN/descrição (campos fora da documentação), o módulo é viável como pedido. Se não vier, a API não permite identificar o produto. Alternativas a decidir:
  - (a) pedir à Varejo Fácil um endpoint que exponha os itens não vinculados da NF-e (EAN, descrição, código do fornecedor);
  - (b) ler o XML da NF-e por outra fonte (ex.: pasta de XMLs ou portal do fornecedor) — fora da API;
  - (c) versão reduzida: listar notas inconsistentes (fornecedor, número, data, quantidade de itens sem vínculo), sem permitir buscar pelo código do produto.

## 2. Correção de estoque por substituição — viável

- Cada substituição = 2 ajustes em `POST /v1/estoque/ajustes`:
  - **ENTRADA** do produto vendido no sistema (volta ao estoque);
  - **SAÍDA** do produto que saiu de fato.
- Campos: `lojaId`, `localId`, `dataDaMovimentacao`, `tipoDeOperacao`, `tipoDeAjusteId`, `funcionarioId`, `observacao`, `idExterno`, `itens[{produtoId, quantidade}]`.
- **Sem duplicidade:** cada operação recebe um `idExterno` único (`app-subst-<uuid>-E` / `-S`). Antes de gravar, o app confere se o `idExterno` já existe, então um toque repetido ou uma nova tentativa depois de uma falha não lança duas vezes.
- **Consistência:** a API não tem transação para os dois ajustes juntos. Se a ENTRADA gravar e a SAÍDA falhar, o app mostra "correção incompleta" e oferece concluir (grava só a parte que falta, pelo mesmo `idExterno`).
- **Histórico auditável:** fica no próprio Varejo Fácil (ajustes com `observacao` = "Substituição na venda: vendido X / retirado Y — app, usuário Z" e `idExterno` com prefixo `app-subst-`). O app lista esse histórico pela API.
- **Não há estorno/exclusão de ajuste na API:** desfazer = lançar a correção inversa. Por isso o app pede confirmação mostrando os dois ajustes.
- A decidir: qual **tipo de ajuste** usar (ver teste 2a; o ideal é criar no ERP tipos próprios, ex. "SUBSTITUIÇÃO NA VENDA – ENTRADA/SAÍDA"), qual **local de estoque** (teste 2b) e o `funcionarioId` (a API de login não informa o funcionário; pode ser configurado por usuário no app).

## 3. Ofertas → encarte — viável

- `POST /v1/venda/promocao/encartes` com `descricao` = descrição exata do produto, `periodoInicial`, `periodoFinal`, `lojaId`/`lojasIds`, `status`, `atualizaPreco1/2/3` e `produtos[{produtoId, valorOfertaPreco1, valorOfertaPreco2}]`.
  - Preço de varejo → `valorOfertaPreco1` (+ `atualizaPreco1`).
  - Preço de atacado → `valorOfertaPreco2` (+ `atualizaPreco2`).
- **Limitação:** o encarte **não tem campo de quantidade mínima de atacado**. No Varejo Fácil essa quantidade fica no cadastro de preço do produto (`quantidadeMinimaPreco2`). Opções:
  - (a) o app mostra a quantidade mínima atual do produto e só permite oferta de atacado se ela já estiver configurada;
  - (b) o app também altera `quantidadeMinimaPreco2` no cadastro (mudança permanente, não só durante a oferta) — exige confirmação extra.
- **Sem duplicidade:** o botão trava após o toque e, antes de criar, o app procura um encarte com a mesma descrição e o mesmo período (`GET ...encartes?q=descricao==...`).
- Não envia carga (regra pedida).
- A decidir: com qual **status** criar (`PROGRAMADO` × `EDICAO`). O teste 3a mostra como os encartes atuais estão.

## 4. Envio de cargas — não viável pela API

- `POST /v1/pessoa/lojas/{lojaId}/cargas` ("Gerar Carga") devolve os registros alterados desde um `marcador` (produtos, preços etc.), para um sistema de PDV externo **buscar**. Ele não aciona o envio de carga para os PDVs e balanças da loja, não informa a última carga enviada nem quais equipamentos receberam.
- Não há outro endpoint de carga, balança ou equipamento no Swagger.
- Caminhos possíveis:
  - (a) pedir à Varejo Fácil um endpoint para disparar e consultar a carga dos PDVs/balanças;
  - (b) um agente no computador da loja que acione a tela de carga do sistema web (automação de navegador). Funciona, mas é mais frágil: quebra se a tela mudar;
  - (c) por ora, o app não oferece o módulo.

## Resultado do teste real (09/12/2026)

- **Pendentes de cadastro:** 24 notas de compra `INCONSISTENTE`. O item sem cadastro traz só `sequencial`, `quantidade`, `valorDaEmbalagem`, `valorTotalDoItem` e `ncm` (às vezes `cest`). **Não vem EAN, descrição nem código do fornecedor**, nem pela consulta da nota por ID. A nota traz `descricaoDaPessoa` (nome do fornecedor), `documentoDaPessoa` (CNPJ) e `chaveDaNfe`, inclusive quando o fornecedor ainda não está cadastrado (`fornecedorId` vazio). Conclusão: pela API **não dá para pesquisar a pendência pelo código de barras ou pela descrição do produto**. Decisão pendente (ver §1).
- **Ajustes de estoque:** tipos `1 POSITIVO (+)` e `2 NEGATIVO (-)`; local `1 GERAL`; os ajustes recentes usam `funcionarioId 4`; o filtro `idExterno==` funciona (base da proteção contra duplicidade).
- **Encartes:** a lista não aceita `sort=-id` (HTTP 422) e o filtro `descricao=="*...*"` deu HTTP 500. O app procura encarte repetido por descrição exata e, se a API recusar, percorre a lista e filtra no aparelho.

## Decisões do usuário (09/12/2026)

- Oferta de atacado só para produto que **já tem** preço de atacado e quantidade mínima no cadastro.
- Encarte criado já com status **ATIVO**.
- Envio de cargas: **fora do app** (feito manualmente por outra via).
- Produtos pendentes de cadastro: **fora do app por enquanto** (a API não informa EAN/descrição do item sem cadastro). Reavaliar se a Varejo Fácil expuser esses dados.

## Estoque por local e alteração de preço (10/12/2026)

### Estoque por local — viável
- `GET /v1/estoque/saldos?q=produtoId==X;lojaId==L` já devolve **um registro por local** (`localId`, `saldo`). É a mesma consulta que dá o total da ficha (nenhuma chamada a mais por produto).
- Nomes: `GET /v1/estoque/locais` (consultado uma vez e guardado em memória). Na loja: 1 GERAL, 2 ALMOXARIFADO, 3 AVARIAS, 4 ITENS VENCIDOS PARA TROCA, 5 ORIGEM – TERCEIROS, 6 DESTINOS – TERCEIROS, 7 DOAÇÕES.
- O total da ficha continua sendo a soma de todos os locais (comportamento de antes). A lista por local mostra só locais com saldo diferente de zero (negativos também) e aparece apenas quando há saldo fora do GERAL. Locais do tipo TERCEIROS são marcados e o app informa quanto do total está neles.
- A API não informa "disponível" × "reservado": só `saldo`.

### Alteração de preço — viável
- `PUT /v1/produto/precos/{id}`: o preço é um registro por produto e loja; o `id` vem de `GET /v1/produto/produtos/{produto}/precos`.
- O PUT **substitui o registro inteiro** (preços 1/2/3, ofertas, margens, custos). O app lê o registro completo (`GET /v1/produto/precos/{id}`), devolve todos os campos como vieram e troca só `precoVenda1`, `dataUltimoReajustePreco1` (hoje) e `margemPreco1` quando identifica a fórmula da margem atual (markup ou margem sobre a venda, com o custo do próprio registro). Se nenhuma fórmula bater, a margem não é mexida.
- Proteções: confere antes se o preço no sistema ainda é o que o usuário viu (se mudou, cancela sem alterar); um envio por vez; depois do PUT lê de novo e só mostra "alterado" se o Varejo Fácil devolver o preço novo.
- **Histórico:** a API não tem histórico de preços (só a data do último reajuste). O app guarda no aparelho as alterações feitas por ele (preço anterior, novo, data/hora, usuário).
- Não envia carga para caixas e balanças.
- ⚠️ Ainda não testado contra a API real: confirmar no primeiro uso se o PUT aceita o registro completo.
