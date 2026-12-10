# Etapa 1 — Diagnóstico da API do Varejo Fácil

Fonte: documentação Swagger oficial do Varejo Fácil (`varejofacil-swagger.yaml`, Swagger 2.0, "VAREJOFACIL API 1.0.0", base `/api`) e a legenda FIQL publicada em `/api/v1/docs/legenda`.
Todas as consultas abaixo são **GET (somente leitura)**.

## 1. Mapa de endpoints por funcionalidade

| Funcionalidade | Endpoint | Como usar | Status |
| --- | --- | --- | --- |
| Login | `POST /auth` → `GET /auth/refresh` | `{username, password}`; token no header `authorization`. Já usado em produção pela loja (Busca Preço). | ✅ |
| Pesquisa por descrição | `GET /v1/produto/produtos?q=...&sort=descricao&start&count` | FIQL. A legenda só cita `==`, `!=`, `=lt=`, `=le=`, `=gt=`, `=ge=`, `=in=`, `=bt=`. "Contém" depende de curinga `*` (padrão do FIQL/Apache CXF), **não documentado**. | ⚠️ Testar (script) |
| Pesquisa por código interno | `GET /v1/produto/produtos/{id}` ou `?q=codigoInterno=="X"` | O produto tem `id` e um campo `codigoInterno` separado. Falta saber qual dos dois vocês chamam de "código". | ⚠️ Testar |
| Leitura de código de barras | `GET /v1/produto/codigos-auxiliares?q=id=="EAN"` ou `GET /v1/produto/produtos/consulta/{id}` ("Buscar Produtos por Id ou EAN") | Câmera lê o EAN → consulta direta → abre a ficha. | ✅ |
| Código auxiliar | `GET /v1/produto/produtos/{id}/codigos-auxiliares` | Lista os EANs/códigos do produto (tipo EAN, LITERAL…). | ✅ |
| Seção / Grupo / Subgrupo | `GET /v1/produto/secoes/{s}`, `/grupos/{g}`, `/subgrupos/{sg}` | IDs vêm no produto (`secaoId`, `grupoId`, `subgrupoId`). Cachear no app (mudam pouco). | ✅ |
| Preço de venda | `GET /v1/produto/produtos/{id}/precos` | `precoVenda1` (varejo), `precoOferta1`, `precoVenda2`+`quantidadeMinimaPreco2` (atacado), filtrando `lojaId`. | ✅ |
| Custo atual | `GET /v1/produto/produtos/{id}/custos` | `custoReposicao`, `custoMedio`, `custoFiscal` por loja. | ✅ |
| Estoque atual | `GET /v1/estoque/saldos?q=produtoId==X;lojaId==1` | Campo `saldo` por `localId` (somar os locais, ou mostrar por local). | ✅ |
| Estoque mínimo/máximo | No próprio produto: `estoqueDoProduto[] {lojaId, estoqueMinimo, estoqueMaximo}` | Dá para mostrar já na versão 1, sem chamada extra. | ✅ |
| Histórico de compras | `GET /v1/compra/notas-fiscais?q=...&sort=-dataOperacao&start=0&count=4` | Nota tem `numeroNota`, `fornecedorId`, `dataEmissao`, `dataOperacao`, `situacao` e `itens[]` com `produtoId`, `quantidade`, `quantidadeCompleta`, `valorDaEmbalagem`, `valorTotalDoItem`, `custoReposicao`. **Ponto crítico:** filtrar notas pelo produto exige `itens.produtoId==X` (campo dentro da lista de itens), que **não está documentado**. | ⚠️ Testar — decide a viabilidade |
| Nome do fornecedor | `GET /v1/pessoa/fornecedores/{id}` | `nome` e `fantasia`. Cachear. | ✅ |
| Fornecedores cadastrados do produto | `GET /v1/produto/produtos/{id}/fornecedores` | Referência PRINCIPAL/SECUNDÁRIO (não tem datas nem valores). Plano B se o filtro de notas falhar. | ✅ |
| Performance de vendas (6 meses) | **Não existe endpoint de performance/vendas por produto.** Única fonte: `GET /v1/venda/cupons-fiscais` (cada cupom traz `itensVenda[]` com `produtoId`, `quantidadeVenda`, `valorTotal`). `/v1/venda/meta-venda` só agrega por seção ou dia. | ❌ Provavelmente inviável (ver §3) |

Paginação: todos os endpoints de lista usam `start`/`count` e devolvem `total`. Ordenação: `sort=-campo` (descendente). Filtros: `;` = E, `,` = OU.

## 2. Pontos que estavam em aberto (respondidos pelo teste de 08/12/2026, abaixo)

1. **Busca por descrição parcial**: qual sintaxe de curinga a API aceita (testes 03a–03d).
2. **Código interno**: `id` × `codigoInterno` (testes 02, 04).
3. **Notas de compra por produto**: se `itens.produtoId==X` filtra de verdade ou é ignorado (testes 09a/09b; o script confere se todas as notas devolvidas contêm o produto).
4. **Cupons por produto** e volume mensal de cupons (testes 11/12).

## 3. Performance de vendas — limitação

Sem endpoint agregado, o gráfico teria que somar item a item os cupons de 6 meses. Mesmo que o filtro `itensVenda.produtoId` funcione, um item de giro alto aparece em milhares de cupons, cada um com todos os itens e até o XML da nota → dezenas de chamadas pesadas por consulta no celular. Não atende "carregamento rápido".
Proposta: **fica fora da versão 1** (documentado). Alternativas futuras: (a) pedir à Varejo Fácil um endpoint de venda por produto/período; (b) um job no computador da loja que consolide as vendas diárias num banco  e exponha o resumo ao app.

## 4. Autenticação e credenciais

- O app faz login direto na API (`POST /auth`) com usuário e senha **digitados no app**, nunca no código-fonte.
- Token e renovação guardados criptografados (Android Keystore / EncryptedSharedPreferences); renovação automática via `/auth/refresh`.
- Recomendado: conta de API **somente leitura** (produtos, preços, custos, estoque, notas de compra, fornecedores). Como o app mostra custo e valor pago, cada comprador com o próprio login é melhor que uma conta compartilhada.

## 5. Arquitetura recomendada

**Android nativo: Kotlin + Jetpack Compose** (só Android; melhor câmera e desempenho; padrão atual do Google).

- Rede: Retrofit + OkHttp (interceptor de token e renovação) + kotlinx.serialization.
- Leitura de código: CameraX + ML Kit Barcode Scanning (offline, EAN-8/13, UPC).
- Arquitetura: MVVM + Repository; camada `VarejoApi` centralizada; cache em memória para seção/grupo/fornecedor.
- Telas: Login → Início (descrição / código / câmera) → Lista de resultados → Ficha do produto (Gerais, Comerciais, Estoque, Compras).
- Gráfico (se um dia houver dados): Vico. Evolução do preço de compra pode usar as próprias notas de compra.
- Regras conhecidas do uso atual da API na loja (reimplementadas aqui, sem dependência de outro projeto): variações de EAN (zero à esquerda), leitura do token, preço por loja.

Alternativa considerada: página web (PWA) servida por um computador da loja. Mais rápida de fazer, mas só funcionaria dentro da rede da loja (ou expondo o servidor à internet) e a câmera é menos confiável. Não recomendada para o pedido.

## 6. Requisitos para o desenvolvimento

- Android Studio (ou JDK 17 + Android SDK) no computador para compilar e gerar o APK; celular com Android 8.0+ (API 26) e câmera.
- Conta de API com as permissões do §4.
- Distribuição: APK instalado direto nos celulares (sem Play Store), salvo outra preferência.

## 7. Resultado do teste real da API (08/12/2026)

Produto usado: ARROZ BRISA 5KG (ID 6477, EAN 07896444190451), loja 1.

| Pergunta | Resultado |
| --- | --- |
| Login | `POST /auth` devolve `accessToken` e `refreshToken` no corpo, mais cookie. ✅ |
| Busca parcial por descrição | `descricao=="*ARROZ*"`, `descricao==*ARROZ*` e `descricao=like=ARROZ` funcionam (75 resultados); `descricao==ARROZ*` = "começa com" (60). O app usa a primeira. ✅ |
| Código do produto | `codigoInterno` vem **vazio**: o código usado na loja é o **ID** do produto. O app busca pelo ID primeiro. ✅ |
| `/produtos/consulta/{EAN}` | Funciona com EAN (fallback do leitor). ✅ |
| Códigos auxiliares em lote (`produtoId=in=(...)`) | Funciona. ✅ |
| Custos | `custoReposicao`, `custoMedio`, `custoFiscal` por loja. ✅ |
| Estoque | 7 locais por produto em `/estoque/saldos`; o app soma. Os registros trazem `criadoEm` (sem `atualizadoEm`). `estoqueDoProduto` (mín./máx.) veio vazio neste produto. ✅ |
| **Notas de compra por produto** | `itens.produtoId==X` **filtra de verdade** (todas as notas devolvidas contêm o produto), combinado com `lojaId` e `tipoDeOperacao==ENTRADA`, ordenado por `-dataOperacao`. ✅ → Etapa 3 implementada. |
| Ordenação sem filtro | `sort=-dataOperacao` **sem** `q` deu HTTP 422 ("propriedade dataOperacao não encontrada"); com o filtro funcionou. O app tem alternativas automáticas se a API recusar. ⚠️ |
| Fornecedor | `/pessoa/fornecedores/{id}` → nome/fantasia. ✅ |
| **Cupons por produto** | `itensVenda.produtoId==X` **também filtra** (108 cupons do produto de 02 a 08/12; 1.863 cupons da loja no mesmo período). Consulta lenta (~0,8 s por página pequena). |

### Consequência para a performance de vendas (Etapa 4)
É **viável**, mas pesada: o gráfico precisa somar `quantidadeVenda`/`valorTotal` item a item dos cupons. Um produto de giro como este teria ~450 cupons por mês (~2.700 em 6 meses), cada cupom trazendo todos os seus itens. Proposta:
- carregar o gráfico **sob demanda** (botão na ficha), mês a mês, com barra de progresso;
- guardar no aparelho o total dos **meses fechados** (não mudam), recalculando só o mês atual;
- os dados no Varejo Fácil parecem começar em outubro/2026 (data de criação dos registros), então os meses anteriores devem vir zerados.
