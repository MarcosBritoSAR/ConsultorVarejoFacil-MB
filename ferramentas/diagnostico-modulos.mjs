// Diagnóstico dos novos módulos (pendentes de cadastro, correção de estoque, ofertas/encartes).
// SOMENTE LEITURA: faz login e apenas consultas GET. Não cria, altera nem apaga nada no Varejo Fácil.
//
// Uso (na pasta do projeto, com ferramentas/.env preenchido):
//   node ferramentas/diagnostico-modulos.mjs
// Resultado: ferramentas/saida/diagnostico-modulos.json (sem senha nem token).

import { mkdir, readFile, writeFile } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const pasta = dirname(fileURLToPath(import.meta.url));
try {
  const texto = await readFile(join(pasta, ".env"), "utf8");
  for (const linha of texto.split(/\r?\n/)) {
    const m = linha.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/);
    if (m && !process.env[m[1]]) process.env[m[1]] = m[2].replace(/^["']|["']$/g, "");
  }
} catch { /* sem .env */ }

const BASE = (process.env.VAREJO_API_BASE_URL || "https://supermercadocarnaubais.varejofacil.com/api").replace(/\/+$/, "");
const LOJA = Number(process.env.VAREJO_STORE_ID || 1);
if (!process.env.VAREJO_USERNAME || !process.env.VAREJO_PASSWORD) {
  console.error("Preencha VAREJO_USERNAME e VAREJO_PASSWORD em ferramentas/.env");
  process.exit(1);
}

let auth = {};
async function login() {
  const r = await fetch(`${BASE}/auth`, {
    method: "POST",
    headers: { accept: "application/json", "content-type": "application/json" },
    body: JSON.stringify({ username: process.env.VAREJO_USERNAME, password: process.env.VAREJO_PASSWORD }),
  });
  const texto = await r.text();
  let corpo = null;
  try { corpo = texto ? JSON.parse(texto) : null; } catch { /* não é JSON */ }
  auth = {
    access: r.headers.get("authorization") || corpo?.accessToken || corpo?.token || null,
    cookie: (r.headers.getSetCookie?.() ?? []).map((c) => c.split(";")[0]).join("; "),
  };
  // Só os NOMES dos campos da resposta do login (para saber se ela identifica o usuário/funcionário).
  return { status: r.status, camposDaResposta: corpo && typeof corpo === "object" ? Object.keys(corpo) : null };
}
async function get(caminho, params) {
  const url = new URL(BASE + caminho);
  for (const [k, v] of Object.entries(params ?? {})) url.searchParams.set(k, String(v));
  const headers = { accept: "application/json" };
  if (auth.access) headers.authorization = auth.access;
  if (auth.cookie) headers.cookie = auth.cookie;
  const r = await fetch(url, { headers });
  const texto = await r.text();
  if (!r.ok) throw Object.assign(new Error(`HTTP ${r.status}: ${texto.slice(0, 300)}`), { status: r.status });
  return texto ? JSON.parse(texto) : null;
}
const itens = (r) => (Array.isArray(r) ? r : (r?.items ?? []));
const relatorio = { geradoEm: new Date().toISOString(), loja: LOJA, testes: {} };
async function teste(nome, fn) {
  const inicio = Date.now();
  try {
    relatorio.testes[nome] = { ok: true, ms: 0, ...(await fn()) };
  } catch (e) {
    relatorio.testes[nome] = { ok: false, status: e.status, erro: e.message };
  }
  relatorio.testes[nome].ms = Date.now() - inicio;
  console.log(`${relatorio.testes[nome].ok ? "OK    " : "FALHOU"} ${nome}`);
}

relatorio.login = await login();
console.log(`login HTTP ${relatorio.login.status}`);

// ---------- Módulo 1: notas inconsistentes ----------
const resumoItem = (i) => {
  // Todos os campos do item que vieram preenchidos (inclusive os que não estão na documentação).
  const preenchidos = {};
  for (const [k, v] of Object.entries(i)) {
    if (v === null || v === undefined || v === "" || (Array.isArray(v) && v.length === 0)) continue;
    preenchidos[k] = typeof v === "object" ? JSON.stringify(v).slice(0, 300) : v;
  }
  return preenchidos;
};
for (const [rotulo, q] of [
  ["1a notas de compra INCONSISTENTES", `situacao==INCONSISTENTE;tipoDeOperacao==ENTRADA`],
  ["1b notas de compra INCONSISTENTES (sem filtro de operação)", `situacao==INCONSISTENTE`],
]) {
  await teste(rotulo, async () => {
    const r = await get("/v1/compra/notas-fiscais", { q, start: 0, count: 5 });
    const notas = itens(r);
    return {
      total: r?.total,
      camposDaNota: Object.keys(notas[0] ?? {}),
      notas: notas.map((nf) => ({
        id: nf.id, numeroNota: nf.numeroNota, serie: nf.serie, fornecedorId: nf.fornecedorId, lojaId: nf.lojaId,
        dataEmissao: nf.dataEmissao, dataOperacao: nf.dataOperacao, situacao: nf.situacao, tipoDeGeracao: nf.tipoDeGeracao,
        chaveDaNfe: nf.chaveDaNfe ? "(preenchida)" : null, observacao: nf.observacao,
        totalItens: (nf.itens ?? []).length,
        itensSemProduto: (nf.itens ?? []).filter((i) => !i.produtoId).length,
        // Até 3 itens SEM produto vinculado, com todos os campos preenchidos:
        exemplosItensSemProduto: (nf.itens ?? []).filter((i) => !i.produtoId).slice(0, 3).map(resumoItem),
        // 1 item COM produto, para comparação:
        exemploItemComProduto: (nf.itens ?? []).filter((i) => i.produtoId).slice(0, 1).map(resumoItem),
      })),
    };
  });
}
// A nota inconsistente aparece também pelo ID individual? (às vezes traz mais campos)
const primeira = relatorio.testes["1a notas de compra INCONSISTENTES"]?.notas?.[0]
  ?? relatorio.testes["1b notas de compra INCONSISTENTES (sem filtro de operação)"]?.notas?.[0];
if (primeira?.id) {
  await teste("1c nota inconsistente pelo ID", async () => {
    const nf = await get(`/v1/compra/notas-fiscais/${primeira.id}`);
    return {
      camposDaNota: Object.keys(nf ?? {}),
      itensSemProduto: (nf?.itens ?? []).filter((i) => !i.produtoId).slice(0, 3).map(resumoItem),
    };
  });
}

// ---------- Módulo 2: ajuste de estoque ----------
await teste("2a tipos de ajuste de estoque", async () => {
  const r = await get("/v1/estoque/tipos-ajuste", { start: 0, count: 200 });
  return { tipos: itens(r).map((t) => ({ id: t.id, descricao: t.descricao, tipoDeOperacao: t.tipoDeOperacao, tipoReservado: t.tipoReservado, idExterno: t.idExterno })) };
});
await teste("2b locais de estoque", async () => {
  const r = await get("/v1/estoque/locais", { start: 0, count: 50 });
  return { locais: itens(r).map((l) => ({ id: l.id, descricao: l.descricao, bloqueio: l.bloqueio, tipoDeEstoque: l.tipoDeEstoque })) };
});
await teste("2c últimos ajustes de estoque", async () => {
  const r = await get("/v1/estoque/ajustes", { sort: "-id", start: 0, count: 5 });
  return {
    total: r?.total,
    ajustes: itens(r).map((a) => ({
      id: a.id, lojaId: a.lojaId, localId: a.localId, dataDaMovimentacao: a.dataDaMovimentacao, tipoDeOperacao: a.tipoDeOperacao,
      tipoDeAjusteId: a.tipoDeAjusteId, funcionarioId: a.funcionarioId, idExterno: a.idExterno, observacao: a.observacao,
      itens: (a.itens ?? []).slice(0, 3),
    })),
  };
});
await teste("2d filtro de ajuste por idExterno (para evitar duplicidade)", async () => {
  const r = await get("/v1/estoque/ajustes", { q: `idExterno=="teste-inexistente-app"`, start: 0, count: 1 });
  return { total: r?.total, retornados: itens(r).length };
});

// ---------- Módulo 3: encartes ----------
const resumoEncarte = (e) => ({
  id: e.id, descricao: e.descricao, periodoInicial: e.periodoInicial, periodoFinal: e.periodoFinal, status: e.status,
  atualizaPreco1: e.atualizaPreco1, atualizaPreco2: e.atualizaPreco2, atualizaPreco3: e.atualizaPreco3,
  lojaId: e.lojaId, lojasIds: e.lojasIds, quantidadeProdutos: (e.produtos ?? []).length,
  produtos: (e.produtos ?? []).slice(0, 3).map(resumoItem),
  historicos: (e.historicos ?? []).slice(0, 5).map(resumoItem),
  outrosCampos: Object.keys(e).filter((k) => !["id","descricao","periodoInicial","periodoFinal","status","atualizaPreco1","atualizaPreco2","atualizaPreco3","lojaId","lojasIds","produtos","historicos"].includes(k)),
});
await teste("3a encartes (sem ordenação)", async () => {
  const r = await get("/v1/venda/promocao/encartes", { start: 0, count: 50 });
  const lista = itens(r);
  return { total: r?.total, ultimos: lista.slice(-5).map(resumoEncarte), primeiros: lista.slice(0, 2).map(resumoEncarte) };
});
for (const [rotulo, params] of [
  ["3b encartes ordenados por -periodoInicial", { sort: "-periodoInicial", start: 0, count: 3 }],
  ["3c encartes filtrados por status==ATIVO", { q: "status==ATIVO", start: 0, count: 3 }],
  ["3d encartes filtrados por descricao (igual)", { q: 'descricao=="TESTE INEXISTENTE APP"', start: 0, count: 3 }],
]) {
  await teste(rotulo, async () => {
    const r = await get("/v1/venda/promocao/encartes", params);
    return { total: r?.total, descricoes: itens(r).map((e) => `${e.id} | ${e.descricao} | ${e.status} | ${e.periodoInicial} a ${e.periodoFinal}`) };
  });
}
const algum = relatorio.testes["3a encartes (sem ordenação)"]?.ultimos?.at(-1);
if (algum?.id) {
  await teste("3e encarte pelo ID", async () => resumoEncarte(await get(`/v1/venda/promocao/encartes/${algum.id}`)));
}

// ---------- Módulo 2 (complemento): funcionário usado nos ajustes e tipos de ajuste completos ----------
await teste("2e funcionário 4 (usado nos últimos ajustes)", async () => {
  const f = await get("/v1/pessoa/funcionarios/4");
  return { id: f?.id, nome: f?.nome, inativo: f?.inativo };
});
await teste("2f tipo de ajuste 9967 (usado em um ajuste recente)", async () => {
  const t = await get("/v1/estoque/tipos-ajuste/9967");
  return { tipo: t };
});
await teste("2g tipos de ajuste (todos os campos)", async () => {
  const r = await get("/v1/estoque/tipos-ajuste", { start: 0, count: 50 });
  return { total: r?.total, tipos: itens(r) };
});

const destino = join(pasta, "saida", "diagnostico-modulos.json");
await mkdir(dirname(destino), { recursive: true });
await writeFile(destino, JSON.stringify(relatorio, null, 2));
console.log(`\nResultado salvo em: ${destino}`);
