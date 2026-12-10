// Diagnóstico da API do Varejo Fácil para o app "Consulta de Produtos".
// SOMENTE LEITURA: faz apenas consultas GET (e o login). Não altera nada no Varejo Fácil.
//
// Requisitos: Node.js 18 ou superior.
// 1) Copie "ferramentas/.env.example" para "ferramentas/.env" e preencha usuário e senha.
// 2) Na pasta do projeto, rode:
//      node ferramentas/diagnostico-api.mjs <EAN ou ID de um produto com compras recentes> [trecho da descrição]
//    Ex.: node ferramentas/diagnostico-api.mjs 7896005800027 arroz
// 3) O resultado vai para "ferramentas/saida/diagnostico-api.json" (sem senha nem token).

import { mkdir, readFile, writeFile } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const pasta = dirname(fileURLToPath(import.meta.url));

// --- configuração (.env simples, sem dependências) ---
async function lerEnv() {
  try {
    const texto = await readFile(join(pasta, ".env"), "utf8");
    for (const linha of texto.split(/\r?\n/)) {
      const m = linha.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/);
      if (m && !process.env[m[1]]) process.env[m[1]] = m[2].replace(/^["']|["']$/g, "");
    }
  } catch { /* sem .env */ }
}
await lerEnv();

const BASE = (process.env.VAREJO_API_BASE_URL || "https://supermercadocarnaubais.varejofacil.com/api").replace(/\/+$/, "");
const LOJA = Number(process.env.VAREJO_STORE_ID || 1);
const USUARIO = process.env.VAREJO_USERNAME;
const SENHA = process.env.VAREJO_PASSWORD;
const [codigo, termo = "arroz"] = process.argv.slice(2);

if (!USUARIO || !SENHA) {
  console.error("Preencha VAREJO_USERNAME e VAREJO_PASSWORD em ferramentas/.env");
  process.exit(1);
}
if (!codigo) {
  console.error("Informe um EAN ou ID de produto. Ex.: node ferramentas/diagnostico-api.mjs 7896005800027 arroz");
  process.exit(1);
}

// --- cliente mínimo ---
let auth = {};
function tokenDe(obj, nomes) {
  for (const n of nomes) if (typeof obj?.[n] === "string" && obj[n]) return obj[n];
  for (const k of ["data", "tokens", "resultado"]) for (const n of nomes) if (typeof obj?.[k]?.[n] === "string" && obj[k][n]) return obj[k][n];
  return null;
}
async function login() {
  const r = await fetch(`${BASE}/auth`, {
    method: "POST",
    headers: { accept: "application/json", "content-type": "application/json" },
    body: JSON.stringify({ username: USUARIO, password: SENHA }),
  });
  const texto = await r.text();
  let corpo = null;
  try { corpo = texto ? JSON.parse(texto) : null; } catch { /* não é JSON */ }
  const cookies = (r.headers.getSetCookie?.() ?? []).map((c) => c.split(";")[0]).join("; ");
  auth = {
    access: r.headers.get("authorization") || tokenDe(corpo, ["accessToken", "acessToken", "access_token", "token"]),
    cookie: cookies,
  };
  return {
    status: r.status,
    tokenNoHeader: Boolean(r.headers.get("authorization")),
    camposDaResposta: corpo && typeof corpo === "object" ? Object.keys(corpo) : typeof corpo,
    refreshNoHeader: Boolean(r.headers.get("x-refresh-token")),
    temCookie: Boolean(cookies),
    ok: r.ok && Boolean(auth.access || auth.cookie),
  };
}
async function get(caminho, params) {
  const url = new URL(BASE + caminho);
  for (const [k, v] of Object.entries(params ?? {})) url.searchParams.set(k, String(v));
  const headers = { accept: "application/json" };
  if (auth.access) headers.authorization = auth.access;
  if (auth.cookie) headers.cookie = auth.cookie;
  const r = await fetch(url, { headers });
  const texto = await r.text();
  if (!r.ok) throw Object.assign(new Error(`HTTP ${r.status}: ${texto.slice(0, 200)}`), { status: r.status });
  return texto ? JSON.parse(texto) : null;
}
const itens = (r) => (Array.isArray(r) ? r : (r?.items ?? []));

// --- testes ---
const relatorio = { geradoEm: new Date().toISOString(), base: BASE, loja: LOJA, testes: {} };
async function teste(nome, caminho, params, analisar = () => ({})) {
  const inicio = Date.now();
  try {
    const r = await get(caminho, params);
    relatorio.testes[nome] = { ok: true, caminho, params, ms: Date.now() - inicio, total: r?.total ?? (Array.isArray(r) ? r.length : undefined), ...analisar(r) };
  } catch (e) {
    relatorio.testes[nome] = { ok: false, caminho, params, ms: Date.now() - inicio, status: e.status, erro: e.message };
  }
  const t = relatorio.testes[nome];
  console.log(`${t.ok ? "OK    " : "FALHOU"} ${nome} (${t.ms} ms)${t.total !== undefined ? ` total=${t.total}` : ""}`);
  return relatorio.testes[nome];
}

relatorio.login = await login();
console.log(`${relatorio.login.ok ? "OK    " : "FALHOU"} login (HTTP ${relatorio.login.status})`);
if (!relatorio.login.ok) {
  await salvar();
  process.exit(1);
}

// 1) Identificar o produto
let produtoId = null;
const variacoes = /^\d+$/.test(codigo)
  ? [...new Set([codigo.length === 13 ? `0${codigo}` : codigo, codigo, codigo.replace(/^0+/, ""), codigo.padStart(14, "0")])].filter((c) => c.length >= 8)
  : [codigo];
if (codigo.length >= 8) {
  for (const c of variacoes) {
    const t = await teste(`01 EAN ${c} em codigos-auxiliares`, "/v1/produto/codigos-auxiliares", { q: `id=="${c}"`, start: 0, count: 10 },
      (r) => ({ achados: itens(r).filter((i) => i.id === c).map((i) => ({ id: i.id, produtoId: i.produtoId, tipo: i.tipo })) }));
    if (t.achados?.length) { produtoId = t.achados[0].produtoId; break; }
  }
}
const consulta = await teste("02 /produtos/consulta/{id ou EAN}", `/v1/produto/produtos/consulta/${encodeURIComponent(codigo)}`, null,
  (r) => ({ id: r?.id, codigoInterno: r?.codigoInterno, descricao: r?.descricao }));
produtoId ??= consulta.id ?? (/^\d{1,7}$/.test(codigo) ? Number(codigo) : null);
relatorio.produtoId = produtoId;

let produto = null;
if (produtoId) {
  try { produto = await get(`/v1/produto/produtos/${produtoId}`); } catch { /* segue */ }
  relatorio.produto = produto && {
    id: produto.id, codigoInterno: produto.codigoInterno, descricao: produto.descricao,
    secaoId: produto.secaoId, grupoId: produto.grupoId, subgrupoId: produto.subgrupoId,
    unidadeDeVenda: produto.unidadeDeVenda, estoqueDoProduto: produto.estoqueDoProduto,
  };
}

// 2) Pesquisa por descrição: qual forma de "contém" a API aceita?
const T = termo.toUpperCase();
for (const [rotulo, q] of [
  ["03a descricao==\"*TERMO*\"", `descricao=="*${T}*"`],
  ["03b descricao==*TERMO*", `descricao==*${T}*`],
  ["03c descricao=like=TERMO", `descricao=like=${T}`],
  ["03d descricao==TERMO* (começa com)", `descricao==${T}*`],
]) {
  await teste(rotulo, "/v1/produto/produtos", { q, sort: "descricao", start: 0, count: 5 },
    (r) => ({ exemplos: itens(r).slice(0, 5).map((p) => ({ id: p.id, codigoInterno: p.codigoInterno, descricao: p.descricao })) }));
}

if (produtoId) {
  // 3) Código interno
  if (produto?.codigoInterno) {
    await teste("04 busca por codigoInterno", "/v1/produto/produtos", { q: `codigoInterno=="${produto.codigoInterno}"`, count: 5 },
      (r) => ({ ids: itens(r).map((p) => p.id) }));
  }
  await teste("05 códigos auxiliares do produto", `/v1/produto/produtos/${produtoId}/codigos-auxiliares`, null, (r) => ({ exemplos: itens(r).slice(0, 5) }));
  await teste("05b códigos auxiliares em lote (produtoId=in=)", "/v1/produto/codigos-auxiliares", { q: `produtoId=in=(${produtoId})`, count: 10 }, (r) => ({ retornados: itens(r).length }));

  // 4) Preço, custo, estoque
  await teste("06 preços do produto", `/v1/produto/produtos/${produtoId}/precos`, null,
    (r) => ({ lojas: itens(r).map((p) => p.lojaId), campos: Object.keys(itens(r)[0] ?? {}) }));
  await teste("07 custos do produto", `/v1/produto/produtos/${produtoId}/custos`, null, (r) => ({ exemplos: itens(r).slice(0, 3) }));
  await teste("08 saldo de estoque", "/v1/estoque/saldos", { q: `produtoId==${produtoId};lojaId==${LOJA}`, count: 20 }, (r) => ({ exemplos: itens(r).slice(0, 5) }));

  // 5) Histórico de compras: o filtro por item da nota funciona?
  const temProduto = (nf) => (nf.itens ?? []).some((i) => Number(i.produtoId) === produtoId);
  const analisarNotas = (r) => {
    const notas = itens(r);
    return {
      retornadas: notas.length,
      todasContemOProduto: notas.length > 0 && notas.every(temProduto),
      notas: notas.slice(0, 4).map((nf) => ({
        id: nf.id, numeroNota: nf.numeroNota, serie: nf.serie, fornecedorId: nf.fornecedorId, lojaId: nf.lojaId,
        dataEmissao: nf.dataEmissao, dataOperacao: nf.dataOperacao, situacao: nf.situacao,
        tipoDeOperacao: nf.tipoDeOperacao, modalidade: nf.modalidade, classificacao: nf.classificacao,
        itensDoProduto: (nf.itens ?? []).filter((i) => Number(i.produtoId) === produtoId).map((i) => ({
          quantidade: i.quantidade, quantidadeDeItensNaUnidade: i.quantidadeDeItensNaUnidade, quantidadeCompleta: i.quantidadeCompleta,
          unidadeDeMedida: i.unidadeDeMedida, valorDaEmbalagem: i.valorDaEmbalagem, valorTotalDoItem: i.valorTotalDoItem,
          custoReposicao: i.custoReposicao,
        })),
      })),
    };
  };
  await teste("09a notas de compra com itens.produtoId", "/v1/compra/notas-fiscais", { q: `itens.produtoId==${produtoId}`, sort: "-dataOperacao", start: 0, count: 4 }, analisarNotas);
  await teste("09b idem + loja + ENTRADA", "/v1/compra/notas-fiscais", { q: `lojaId==${LOJA};tipoDeOperacao==ENTRADA;itens.produtoId==${produtoId}`, sort: "-dataOperacao", start: 0, count: 4 }, analisarNotas);
  await teste("09c notas de compra sem filtro (volume)", "/v1/compra/notas-fiscais", { sort: "-dataOperacao", start: 0, count: 1 },
    (r) => ({ ultimaData: itens(r)[0]?.dataOperacao }));

  const nf = relatorio.testes["09a notas de compra com itens.produtoId"]?.notas?.[0];
  if (nf?.fornecedorId) {
    await teste("10 fornecedor", `/v1/pessoa/fornecedores/${nf.fornecedorId}`, null, (r) => ({ nome: r?.nome, fantasia: r?.fantasia }));
  }
  await teste("10b fornecedores de referência do produto", `/v1/produto/produtos/${produtoId}/fornecedores`, null, (r) => ({ exemplos: itens(r).slice(0, 5) }));

  // 6) Vendas: dá para filtrar cupons por item?
  const inicioMes = new Date(); inicioMes.setDate(1);
  const desde = inicioMes.toISOString().slice(0, 10);
  await teste("11 cupons do mês com itensVenda.produtoId", "/v1/venda/cupons-fiscais", { q: `lojaId==${LOJA};dataVenda=ge=${desde};itensVenda.produtoId==${produtoId}`, start: 0, count: 3 },
    (r) => ({ retornados: itens(r).length, todosContemOProduto: itens(r).length > 0 && itens(r).every((c) => (c.itensVenda ?? []).some((i) => Number(i.produtoId) === produtoId)) }));
  await teste("12 cupons do mês (volume)", "/v1/venda/cupons-fiscais", { q: `lojaId==${LOJA};dataVenda=ge=${desde}`, start: 0, count: 1 });

  // 7) Seção / grupo / subgrupo
  if (produto?.secaoId) {
    await teste("13 seção", `/v1/produto/secoes/${produto.secaoId}`, null, (r) => ({ descricao: r?.descricao }));
    if (produto.grupoId) {
      await teste("14 grupo", `/v1/produto/secoes/${produto.secaoId}/grupos/${produto.grupoId}`, null, (r) => ({ descricao: r?.descricao }));
      if (produto.subgrupoId) {
        await teste("15 subgrupo", `/v1/produto/secoes/${produto.secaoId}/grupos/${produto.grupoId}/subgrupos/${produto.subgrupoId}`, null, (r) => ({ descricao: r?.descricao }));
      }
    }
  }
}

await salvar();

async function salvar() {
  const destino = join(pasta, "saida", "diagnostico-api.json");
  await mkdir(dirname(destino), { recursive: true });
  await writeFile(destino, JSON.stringify(relatorio, null, 2));
  console.log(`\nResultado salvo em: ${destino}`);
}
