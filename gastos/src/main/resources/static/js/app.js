// Controle de Gastos Familiares — web responsiva, sem framework.
// Toda regra de negócio está na API; aqui só existe a prévia das parcelas (o backend recalcula ao salvar).

const ZONA = 'America/Sao_Paulo';
const CHAVE_TOKEN = 'gastos.token';
const CHAVE_MES = 'gastos.mes';

const estado = {
  token: guardado(CHAVE_TOKEN),
  usuario: null,
  pessoas: [],
  categorias: [],
  mes: null,
  filtroCategoria: '',
  filtroTipo: '',
};
const app = document.getElementById('app');
let versao = 0; // evita que uma tela antiga, ainda carregando, sobrescreva a atual

// ---------- utilidades ----------

function guardado(chave, valor) {
  try {
    if (valor === undefined) return localStorage.getItem(chave);
    if (valor === null) localStorage.removeItem(chave);
    else localStorage.setItem(chave, valor);
  } catch { /* navegador sem armazenamento: segue só na memória */ }
  return null;
}

/** Cria elementos sem innerHTML (texto do usuário nunca vira HTML). */
function el(tag, attrs = {}, ...filhos) {
  const no = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined) continue;
    const aria = k.startsWith('aria-');
    if (v === false && !aria) continue;
    if (k === 'class') no.className = v;
    else if (k === 'text') no.textContent = v;
    else if (k === 'value') no.value = v;
    else if (k === 'checked') no.checked = v;
    else if (k.startsWith('on')) no.addEventListener(k.slice(2), v);
    else no.setAttribute(k, v === true && !aria ? '' : String(v));
  }
  for (const f of filhos.flat()) {
    if (f === null || f === undefined || f === false) continue;
    no.append(f instanceof Node ? f : document.createTextNode(String(f)));
  }
  return no;
}

function svg(caminho) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 24 24');
  s.setAttribute('fill', 'none');
  s.setAttribute('stroke', 'currentColor');
  s.setAttribute('stroke-width', '2');
  s.setAttribute('aria-hidden', 'true');
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  p.setAttribute('d', caminho);
  s.append(p);
  return s;
}
const SETA_ESQ = 'M15 6l-6 6 6 6';
const SETA_DIR = 'M9 6l6 6-6 6';

/** 123456 -> "R$ 1.234,56" (sem passar por número quebrado). */
function reais(centavos) {
  const sinal = centavos < 0 ? '-' : '';
  const abs = Math.abs(centavos);
  const inteiro = String(Math.floor(abs / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${sinal}R$ ${inteiro},${String(abs % 100).padStart(2, '0')}`;
}

/** "99,99", "1.234,56", "99.99" ou "150" -> centavos. Inválido -> null. */
function lerValor(texto) {
  let s = String(texto || '').replace(/R\$|\s/g, '');
  if (!s) return null;
  if (s.includes(',')) s = s.replace(/\./g, '').replace(',', '.');
  else if (!/^\d+\.\d{1,2}$/.test(s)) s = s.replace(/\./g, '');
  if (!/^\d+(\.\d{1,2})?$/.test(s)) return null;
  const [inteiro, dec = ''] = s.split('.');
  return Number(inteiro) * 100 + Number((dec + '00').slice(0, 2));
}

function valorParaCampo(centavos) {
  return `${Math.floor(centavos / 100)},${String(centavos % 100).padStart(2, '0')}`;
}

/** "70", "33,33" -> pontos-base (7000, 3333). Fora de 0..100 -> null. */
function lerPontos(texto) {
  const s = String(texto || '').trim().replace(',', '.');
  if (!/^\d{1,2}(\.\d{1,2})?$/.test(s)) return null;
  const [inteiro, dec = ''] = s.split('.');
  const pontos = Number(inteiro) * 100 + Number((dec + '00').slice(0, 2));
  return pontos > 0 && pontos < 10000 ? pontos : null;
}

function pontosParaTexto(pontos) {
  return pontos % 100 === 0 ? String(pontos / 100) : (pontos / 100).toFixed(2).replace('.', ',');
}

/** Mesmo algoritmo do DivisorParcelas.java: maior resto, empate fica com quem pagou. */
function dividir(valor, cotas, pagadorId) {
  const base = cotas.map(([, pts]) => Math.floor((valor * pts) / 10000));
  const resto = cotas.map(([, pts]) => (valor * pts) % 10000);
  const ordem = cotas.map((_, i) => i).sort((a, b) =>
    resto[b] - resto[a] || (cotas[a][0] === pagadorId ? -1 : 0) - (cotas[b][0] === pagadorId ? -1 : 0) || a - b);
  let falta = valor - base.reduce((s, v) => s + v, 0);
  for (let k = 0; k < falta; k++) base[ordem[k]] += 1;
  return cotas.map(([id], i) => ({ pessoaId: id, valor: base[i] }));
}

const fmtDiaSP = new Intl.DateTimeFormat('en-CA', { timeZone: ZONA, year: 'numeric', month: '2-digit', day: '2-digit' });
const hojeSP = () => fmtDiaSP.format(new Date());
const diaSP = (iso) => fmtDiaSP.format(new Date(iso));

function nomeMes(mes) {
  const [a, m] = mes.split('-').map(Number);
  const t = new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric', timeZone: 'UTC' })
    .format(new Date(Date.UTC(a, m - 1, 1)));
  return t.charAt(0).toUpperCase() + t.slice(1);
}

function diaPorExtenso(data) {
  const [a, m, d] = data.split('-').map(Number);
  return new Intl.DateTimeFormat('pt-BR', { day: 'numeric', month: 'long', timeZone: 'UTC' })
    .format(new Date(Date.UTC(a, m - 1, d)));
}

const ddmm = (data) => `${data.slice(8, 10)}/${data.slice(5, 7)}`;

function somarMes(mes, delta) {
  const [a, m] = mes.split('-').map(Number);
  const d = new Date(Date.UTC(a, m - 1 + delta, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}

function listaEmTexto(nomes) {
  return nomes.length <= 1 ? nomes.join('') : `${nomes.slice(0, -1).join(', ')} e ${nomes.at(-1)}`;
}

let temporizadorAviso;
function aviso(texto) {
  const caixa = document.getElementById('aviso');
  caixa.textContent = texto;
  caixa.classList.add('visivel');
  clearTimeout(temporizadorAviso);
  temporizadorAviso = setTimeout(() => caixa.classList.remove('visivel'), 3500);
}

function definirMes(mes) {
  estado.mes = mes;
  try { sessionStorage.setItem(CHAVE_MES, mes); } catch { /* ignora */ }
}

// ---------- API ----------

async function api(caminho, { metodo = 'GET', corpo } = {}) {
  const opcoes = { method: metodo, headers: {} };
  if (estado.token) opcoes.headers.Authorization = `Bearer ${estado.token}`;
  if (corpo !== undefined) {
    opcoes.headers['Content-Type'] = 'application/json';
    opcoes.body = JSON.stringify(corpo);
  }
  let resposta;
  try {
    resposta = await fetch(`/api${caminho}`, opcoes);
  } catch {
    throw new Error('Sem conexão com o servidor. Verifique a internet.');
  }
  if (resposta.status === 401 && caminho !== '/auth/login') {
    sair();
    throw new Error('Sua sessão terminou. Entre de novo.');
  }
  if (resposta.status === 204) return null;
  let dados = null;
  try { dados = await resposta.json(); } catch { /* corpo vazio */ }
  if (!resposta.ok) throw new Error(dados?.erro || `Erro ${resposta.status}.`);
  return dados;
}

async function carregarBase() {
  const [usuario, pessoas, categorias] = await Promise.all([
    api('/auth/eu'), api('/pessoas'), api('/categorias'),
  ]);
  estado.usuario = usuario;
  estado.pessoas = pessoas;
  estado.categorias = categorias;
}

function sair() {
  estado.token = null;
  estado.usuario = null;
  guardado(CHAVE_TOKEN, null);
  if (location.hash !== '#/login') location.hash = '#/login';
}

// ---------- navegação ----------

function montar(v, ...nos) {
  if (v !== versao) return false;
  app.replaceChildren(...nos);
  return true;
}

async function rotear() {
  const v = ++versao;
  const rota = location.hash.replace(/^#/, '') || '/';
  if (!estado.token) {
    if (rota !== '/login') { location.hash = '#/login'; return; }
    telaLogin(v);
    return;
  }
  if (rota === '/login') { location.hash = '#/'; return; }
  if (!estado.usuario) {
    montar(v, el('p', { class: 'carregando', text: 'Carregando…' }));
    try {
      await carregarBase();
    } catch (e) {
      if (estado.token) montar(v, telaErro(e.message));
      return;
    }
  }
  if (rota === '/') return telaLista(v);
  if (rota === '/novo') return telaFormulario(v, null);
  if (rota.startsWith('/editar/')) return telaFormulario(v, decodeURIComponent(rota.slice(8)));
  if (rota === '/resumo') return telaResumo(v);
  location.hash = '#/';
}

function telaErro(mensagem) {
  return el('div', { class: 'conteudo' },
    el('p', { class: 'erro', role: 'alert', text: mensagem }),
    el('a', { class: 'botao secundario', href: '#/' }, 'Voltar ao início'));
}

function topoComMes(titulo) {
  const anterior = el('button', {
    class: 'icone', type: 'button', 'aria-label': 'Mês anterior',
    onclick: () => { definirMes(somarMes(estado.mes, -1)); rotear(); },
  }, svg(SETA_ESQ));
  const proximo = el('button', {
    class: 'icone', type: 'button', 'aria-label': 'Próximo mês',
    onclick: () => { definirMes(somarMes(estado.mes, 1)); rotear(); },
  }, svg(SETA_DIR));
  return el('header', { class: 'topo' },
    el('div', { class: 'topo-interno' }, anterior, el('h1', { text: titulo }), proximo),
    el('p', { class: 'sub' },
      `${nomeMes(estado.mes)} · ${estado.usuario.nome} · `,
      el('button', { class: 'link-sair', type: 'button', onclick: sair }, 'Sair')));
}

function topoComVoltar(titulo, destino = '#/') {
  return el('header', { class: 'topo' },
    el('div', { class: 'topo-interno' },
      el('a', { class: 'icone', href: destino, 'aria-label': 'Voltar' }, svg(SETA_ESQ)),
      el('h1', { text: titulo }),
      el('span', { class: 'icone', 'aria-hidden': 'true' })));
}

// ---------- tela: login ----------

function telaLogin(v) {
  const erro = el('p', { class: 'erro', role: 'alert' });
  const email = el('input', { type: 'email', name: 'email', autocomplete: 'username', required: true });
  const senha = el('input', { type: 'password', name: 'senha', autocomplete: 'current-password', required: true });
  const botao = el('button', { class: 'botao', type: 'submit' }, 'Entrar');

  const form = el('form', {
    class: 'cartao', novalidate: true,
    onsubmit: async (ev) => {
      ev.preventDefault();
      erro.textContent = '';
      botao.disabled = true;
      try {
        const r = await api('/auth/login', { metodo: 'POST', corpo: { email: email.value, senha: senha.value } });
        estado.token = r.token;
        guardado(CHAVE_TOKEN, r.token);
        location.hash = '#/';
      } catch (e) {
        erro.textContent = e.message;
        botao.disabled = false;
        senha.select();
      }
    },
  },
  el('h1', { text: 'Gastos da Família' }),
  el('p', { class: 'rotulo', text: 'Entre com a sua conta para lançar e consultar os gastos.' }),
  erro,
  el('label', { class: 'campo' }, 'E-mail', email),
  el('label', { class: 'campo' }, 'Senha', senha),
  botao);

  montar(v, el('main', { class: 'login' }, form));
  email.focus();
}

// ---------- tela: lançamentos do mês ----------

function etiquetasDe(d) {
  const lista = [];
  if (d.tipo === 'PESSOAL') {
    lista.push(el('span', { class: 'etiqueta pessoal', text: `Pessoal de ${d.donoNome}` }));
  } else if (d.dividir) {
    const ordem = estado.pessoas.map((p) => p.id);
    const pct = [...d.parcelas]
      .sort((a, b) => ordem.indexOf(a.pessoaId) - ordem.indexOf(b.pessoaId))
      .map((p) => pontosParaTexto(Math.round(Number(p.percentual) * 100)))
      .join('/');
    lista.push(el('span', { class: 'etiqueta casa', text: `Casa · ${pct}` }));
  } else {
    lista.push(el('span', { class: 'etiqueta casa', text: 'Casa · sem divisão' }));
  }
  if (d.criadoEm && diaSP(d.criadoEm) !== d.dataCompra) {
    lista.push(el('span', { class: 'etiqueta', text: `lançada em ${ddmm(diaSP(d.criadoEm))}` }));
  }
  if (d.origem === 'FOTO') lista.push(el('span', { class: 'etiqueta', text: 'com comprovante' }));
  return lista;
}

function itemDespesa(d) {
  return el('a', { class: 'item', href: `#/editar/${encodeURIComponent(d.id)}` },
    el('div', { class: 'info' },
      el('span', { class: 'titulo', text: d.descricao }),
      el('span', { class: 'detalhe', text: `${d.categoriaNome} · pago por ${d.pagadorNome}` }),
      el('div', { class: 'etiquetas' }, etiquetasDe(d))),
    el('span', { class: 'preco', text: reais(d.valorCentavos) }));
}

function telaLista(v) {
  const resumoBox = el('div', {}, el('p', { class: 'carregando', text: 'Carregando…' }));
  const listaBox = el('div', { class: 'conteudo', style: 'padding: 0; gap: 16px' });

  const selCategoria = el('select', {
    onchange: () => { estado.filtroCategoria = selCategoria.value; carregarLista(); },
  }, el('option', { value: '' }, 'Todas'),
  estado.categorias.map((c) => el('option', { value: String(c.id) }, c.nome)));
  selCategoria.value = estado.filtroCategoria;

  const selTipo = el('select', {
    onchange: () => { estado.filtroTipo = selTipo.value; carregarLista(); },
  }, el('option', { value: '' }, 'Todos'), el('option', { value: 'CASA' }, 'Da casa'),
  el('option', { value: 'PESSOAL' }, 'Pessoal'));
  selTipo.value = estado.filtroTipo;

  async function carregarResumo() {
    try {
      const r = await api(`/resumo?mes=${estado.mes}`);
      resumoBox.replaceChildren(el('a', { class: 'cartao cartao-link', href: '#/resumo' },
        el('div', { class: 'linha' },
          el('span', { class: 'rotulo', text: 'Total do mês' }),
          el('span', { class: 'valor-grande', text: reais(r.totalCentavos) })),
        el('div', { class: 'faixa' }, el('span', { text: r.acerto.frase }), el('span', { text: 'Ver resumo ›' }))));
    } catch (e) {
      resumoBox.replaceChildren(el('p', { class: 'erro', role: 'alert', text: e.message }));
    }
  }

  async function carregarLista() {
    listaBox.replaceChildren(el('p', { class: 'carregando', text: 'Carregando…' }));
    const params = new URLSearchParams({ mes: estado.mes });
    if (estado.filtroCategoria) params.set('categoriaId', estado.filtroCategoria);
    if (estado.filtroTipo) params.set('tipo', estado.filtroTipo);
    let despesas;
    try {
      despesas = await api(`/despesas?${params}`);
    } catch (e) {
      listaBox.replaceChildren(el('p', { class: 'erro', role: 'alert', text: e.message }));
      return;
    }
    const filtrando = estado.filtroCategoria || estado.filtroTipo;
    const nos = [];
    if (filtrando) {
      const soma = despesas.reduce((s, d) => s + d.valorCentavos, 0);
      nos.push(el('p', { class: 'nota', text: `${despesas.length} lançamento(s) no filtro · ${reais(soma)}` }));
    }
    if (despesas.length === 0) {
      nos.push(el('p', { class: 'vazio', text: filtrando ? 'Nenhum lançamento com esses filtros.' : 'Nenhum lançamento neste mês.' }));
    }
    const porDia = new Map();
    for (const d of despesas) {
      if (!porDia.has(d.dataCompra)) porDia.set(d.dataCompra, []);
      porDia.get(d.dataCompra).push(d);
    }
    for (const [dia, itens] of porDia) {
      nos.push(el('section', { class: 'grupo' }, el('h2', { text: diaPorExtenso(dia) }), itens.map(itemDespesa)));
    }
    listaBox.replaceChildren(...nos);
  }

  const ok = montar(v, el('div', { class: 'tela' },
    topoComMes('Lançamentos'),
    el('main', { class: 'conteudo' },
      resumoBox,
      el('div', { class: 'grade-2' },
        el('label', { class: 'campo' }, 'Categoria', selCategoria),
        el('label', { class: 'campo' }, 'Tipo', selTipo)),
      listaBox),
    el('div', { class: 'rodape-fixo' },
      el('div', { class: 'interno' }, el('a', { class: 'botao', href: '#/novo' }, '+ Novo lançamento')))));
  if (ok) {
    carregarResumo();
    carregarLista();
  }
}

// ---------- tela: cadastro e edição ----------

function grupoSegmentos(legenda, opcoes, atual, aoMudar) {
  const botoes = opcoes.map(([valor, texto]) => el('button', {
    type: 'button', class: 'segmento', 'data-valor': valor, 'aria-pressed': valor === atual,
    onclick: () => {
      botoes.forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.valor === valor)));
      aoMudar(valor);
    },
  }, texto));
  return el('fieldset', {}, el('legend', { text: legenda }), el('div', { class: 'segmentos' }, botoes));
}

async function telaFormulario(v, id) {
  const pessoas = estado.pessoas;
  const eu = estado.usuario.pessoaId;
  const f = {
    descricao: '', valor: '', data: hojeSP(), categoriaId: '', tipo: 'CASA',
    pagadorId: eu, donoId: eu, dividir: true, modo: 'IGUAL', pontos: '50',
  };

  if (id) {
    montar(v, el('p', { class: 'carregando', text: 'Carregando…' }));
    let d;
    try {
      d = await api(`/despesas/${encodeURIComponent(id)}`);
    } catch (e) {
      montar(v, el('div', { class: 'tela' }, topoComVoltar('Editar lançamento'), telaErro(e.message)));
      return;
    }
    const minha = d.parcelas.find((p) => p.pessoaId === pessoas[0]?.id);
    Object.assign(f, {
      descricao: d.descricao, valor: valorParaCampo(d.valorCentavos), data: d.dataCompra,
      categoriaId: String(d.categoriaId), tipo: d.tipo, pagadorId: d.pagadorId, donoId: d.donoId || eu,
      dividir: d.tipo === 'CASA' ? d.dividir : true, modo: d.modoDivisao || 'IGUAL',
      pontos: minha ? pontosParaTexto(Math.round(Number(minha.percentual) * 100)) : '50',
    });
  }

  const erro = el('p', { class: 'erro', role: 'alert', tabindex: '-1' });
  const inDescricao = el('input', { type: 'text', maxlength: '120', value: f.descricao, required: true, autocomplete: 'off' });
  const inValor = el('input', { type: 'text', inputmode: 'decimal', value: f.valor, placeholder: '0,00', required: true, oninput: () => atualizarPrevia() });
  const inData = el('input', { type: 'date', value: f.data, max: hojeSP(), required: true });
  const selCategoria = el('select', { required: true },
    el('option', { value: '' }, 'Escolha a categoria'),
    estado.categorias.map((c) => el('option', { value: String(c.id) }, c.nome)));
  selCategoria.value = f.categoriaId;

  const opcoesPessoas = pessoas.map((p) => [p.id, p.nome]);
  const blocoDono = el('div', {},
    grupoSegmentos('De quem é o gasto', opcoesPessoas, f.donoId, (x) => { f.donoId = x; }),
    el('p', { class: 'nota', style: 'margin-top: 12px', text: 'Despesa pessoal entra no subtotal de quem é o gasto e não entra no acerto.' }));

  const inDividir = el('input', { type: 'checkbox', checked: f.dividir, onchange: () => { f.dividir = inDividir.checked; atualizarVisibilidade(); } });
  const inPontos = el('input', { type: 'text', inputmode: 'decimal', value: f.pontos, oninput: () => atualizarPrevia() });
  const outroPct = el('span', { class: 'caixa leitura' });
  const blocoPct = el('div', { class: 'grade-2' },
    el('label', { class: 'campo' }, `${pessoas[0]?.nome ?? ''} (%)`, inPontos),
    el('div', { class: 'campo' }, `${pessoas[1]?.nome ?? ''} (%)`, outroPct));
  const previa = el('section', { class: 'cartao', 'aria-label': 'Parcelas calculadas', 'aria-live': 'polite' });
  const semDivisao = el('p', { class: 'nota', text: 'Sem divisão: o gasto fica com quem pagou, entra no subtotal da casa e não entra no acerto.' });
  const blocoModo = el('div', { style: 'display: flex; flex-direction: column; gap: 12px' },
    grupoSegmentos('Como dividir', [['IGUAL', 'Meio a meio'], ['PERCENTUAL', 'Percentual']], f.modo,
      (x) => { f.modo = x; atualizarVisibilidade(); }),
    blocoPct, previa);
  const blocoCasa = el('div', { style: 'display: flex; flex-direction: column; gap: 12px' },
    el('label', { class: 'marcador' }, 'Dividir entre o casal?', inDividir), semDivisao, blocoModo);

  function atualizarVisibilidade() {
    blocoDono.hidden = f.tipo !== 'PESSOAL';
    blocoCasa.hidden = f.tipo !== 'CASA';
    semDivisao.hidden = f.dividir;
    blocoModo.hidden = !f.dividir;
    blocoPct.hidden = f.modo !== 'PERCENTUAL';
    atualizarPrevia();
  }

  function pontosPrimeira() {
    return f.modo === 'IGUAL' ? 5000 : lerPontos(inPontos.value);
  }

  function atualizarPrevia() {
    const p1 = lerPontos(inPontos.value);
    outroPct.textContent = p1 === null ? '—' : pontosParaTexto(10000 - p1);
    if (blocoModo.hidden) return;
    const valor = lerValor(inValor.value);
    const pontos = pontosPrimeira();
    if (pessoas.length !== 2) {
      previa.replaceChildren(el('p', { class: 'rotulo', text: 'A divisão funciona para famílias com duas pessoas.' }));
      return;
    }
    if (!valor) {
      previa.replaceChildren(el('p', { class: 'rotulo', text: 'Informe o valor para ver as parcelas.' }));
      return;
    }
    if (pontos === null) {
      previa.replaceChildren(el('p', { class: 'rotulo', text: 'Informe um percentual entre 0 e 100.' }));
      return;
    }
    const parcelas = dividir(valor, [[pessoas[0].id, pontos], [pessoas[1].id, 10000 - pontos]], f.pagadorId);
    const pagador = pessoas.find((p) => p.id === f.pagadorId);
    const outro = pessoas.find((p) => p.id !== f.pagadorId);
    const devido = parcelas.find((p) => p.pessoaId === outro.id).valor;
    const sobrouCentavo = (valor * pontos) % 10000 !== 0;
    previa.replaceChildren(
      ...parcelas.map((p, i) => el('div', { class: 'linha' },
        el('span', { text: `Parcela de ${pessoas[i].nome}` }), el('strong', { text: reais(p.valor) }))),
      el('div', { class: 'linha rotulo' }, el('span', { text: 'Soma das parcelas' }), el('span', { text: reais(valor) })),
      sobrouCentavo ? el('p', { class: 'rotulo', text: 'Sobrou centavo no arredondamento: ficou com quem tinha a maior fração (no meio a meio, com quem pagou).' }) : null,
      el('p', { class: 'faixa', text: `${outro.nome} passa a dever ${reais(devido)} a ${pagador.nome}.` }));
  }

  const botaoSalvar = el('button', { class: 'botao', type: 'submit' }, id ? 'Salvar alterações' : 'Salvar lançamento');
  let confirmando = false;
  let temporizador;
  const botaoExcluir = id ? el('button', {
    class: 'botao perigo', type: 'button',
    onclick: async () => {
      if (!confirmando) {
        confirmando = true;
        botaoExcluir.textContent = 'Toque de novo para excluir';
        botaoExcluir.classList.add('confirmar');
        temporizador = setTimeout(() => {
          confirmando = false;
          botaoExcluir.textContent = 'Excluir lançamento';
          botaoExcluir.classList.remove('confirmar');
        }, 4000);
        return;
      }
      clearTimeout(temporizador);
      botaoExcluir.disabled = true;
      try {
        await api(`/despesas/${encodeURIComponent(id)}`, { metodo: 'DELETE' });
        aviso('Lançamento excluído.');
        location.hash = '#/';
      } catch (e) {
        mostrarErro(e.message);
        botaoExcluir.disabled = false;
      }
    },
  }, 'Excluir lançamento') : null;

  function mostrarErro(texto) {
    erro.textContent = texto;
    erro.focus();
    erro.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }

  const form = el('form', {
    class: 'conteudo', novalidate: true,
    onsubmit: async (ev) => {
      ev.preventDefault();
      erro.textContent = '';
      const valor = lerValor(inValor.value);
      if (!inDescricao.value.trim()) return mostrarErro('Informe a descrição.');
      if (!valor) return mostrarErro('Informe um valor válido, como 99,99.');
      if (!inData.value) return mostrarErro('Informe a data da compra.');
      if (!selCategoria.value) return mostrarErro('Escolha a categoria.');
      const casa = f.tipo === 'CASA';
      const divide = casa && f.dividir;
      const percentual = divide && f.modo === 'PERCENTUAL';
      const pontos = pontosPrimeira();
      if (percentual && pontos === null) return mostrarErro('Informe um percentual entre 0 e 100.');

      const corpo = {
        descricao: inDescricao.value.trim(),
        valorCentavos: valor,
        dataCompra: inData.value,
        categoriaId: Number(selCategoria.value),
        tipo: f.tipo,
        pagadorId: f.pagadorId,
        donoId: casa ? null : f.donoId,
        dividir: divide,
        modoDivisao: divide ? f.modo : null,
        percentuais: percentual
          ? { [pessoas[0].id]: pontos / 100, [pessoas[1].id]: (10000 - pontos) / 100 }
          : null,
      };
      botaoSalvar.disabled = true;
      try {
        const salvo = id
          ? await api(`/despesas/${encodeURIComponent(id)}`, { metodo: 'PUT', corpo })
          : await api('/despesas', { metodo: 'POST', corpo });
        const mes = salvo.dataCompra.slice(0, 7);
        definirMes(mes);
        aviso(`Lançamento salvo em ${nomeMes(mes).toLowerCase()}.`);
        location.hash = '#/';
      } catch (e) {
        mostrarErro(e.message);
        botaoSalvar.disabled = false;
      }
    },
  },
  erro,
  el('label', { class: 'campo' }, 'Descrição', inDescricao),
  el('div', { class: 'grade-2' },
    el('label', { class: 'campo' }, 'Valor (R$)', inValor),
    el('label', { class: 'campo' }, 'Data da compra', inData)),
  el('p', { class: 'rotulo', style: 'margin-top: -8px', text: 'A data da compra define o mês do lançamento.' }),
  el('label', { class: 'campo' }, 'Categoria', selCategoria),
  grupoSegmentos('Tipo de despesa', [['CASA', 'Da casa'], ['PESSOAL', 'Pessoal']], f.tipo,
    (x) => { f.tipo = x; atualizarVisibilidade(); }),
  grupoSegmentos('Quem pagou', opcoesPessoas, f.pagadorId, (x) => { f.pagadorId = x; atualizarPrevia(); }),
  blocoDono,
  blocoCasa,
  botaoSalvar,
  botaoExcluir);

  if (montar(v, el('div', { class: 'tela' }, topoComVoltar(id ? 'Editar lançamento' : 'Novo lançamento'), form))) {
    atualizarVisibilidade();
    if (!id) inDescricao.focus();
  }
}

// ---------- tela: resumo do mês ----------

async function telaResumo(v) {
  const corpo = el('main', { class: 'conteudo' }, el('p', { class: 'carregando', text: 'Carregando…' }));
  if (!montar(v, el('div', { class: 'tela' }, topoComMes('Resumo do mês'), corpo))) return;

  let r;
  try {
    r = await api(`/resumo?mes=${estado.mes}`);
  } catch (e) {
    corpo.replaceChildren(el('p', { class: 'erro', role: 'alert', text: e.message }));
    return;
  }
  if (v !== versao) return;

  const maior = Math.max(1, ...r.porCategoria.map((c) => c.valorCentavos));
  const comGasto = new Set(r.porCategoria.map((c) => c.categoriaId));
  const semGasto = estado.categorias.filter((c) => !comGasto.has(c.id)).map((c) => c.nome);

  const sinal = (c) => (c > 0 ? `+${reais(c)}` : c < 0 ? `−${reais(-c)}` : reais(0));
  const saldos = r.acerto.saldos;

  corpo.replaceChildren(
    el('section', { class: 'cartao' },
      el('div', {}, el('p', { class: 'rotulo', text: 'Total registrado no mês' }),
        el('p', { class: 'valor-grande', text: reais(r.totalCentavos) })),
      el('div', { class: 'grade-2' },
        el('div', { class: 'mini casa' }, el('span', { text: 'Da casa' }), el('strong', { text: reais(r.casaCentavos) })),
        el('div', { class: 'mini pessoal' }, el('span', { text: 'Pessoais' }), el('strong', { text: reais(r.pessoalCentavos) }))),
      r.pessoalPorPessoa.map((p) => el('div', { class: 'linha' },
        el('span', { text: `Pessoal de ${p.nome}` }), el('strong', { text: reais(p.valorCentavos) })))),

    el('section', { class: 'cartao' },
      el('h2', { style: 'font-size: 15px', text: 'Por categoria' }),
      r.porCategoria.length === 0 ? el('p', { class: 'rotulo', text: 'Nenhum gasto neste mês.' }) : null,
      r.porCategoria.map((c) => el('div', { style: 'display: flex; flex-direction: column; gap: 4px' },
        el('div', { class: 'linha' }, el('span', { text: c.nome }), el('strong', { text: reais(c.valorCentavos) })),
        el('div', { class: 'barra', 'aria-hidden': 'true' },
          el('span', { style: `width: ${Math.max(2, Math.round((c.valorCentavos / maior) * 100))}%` })))),
      r.porCategoria.length > 0 && semGasto.length > 0
        ? el('p', { class: 'rotulo', text: `${listaEmTexto(semGasto)}: R$ 0,00` }) : null),

    el('section', { class: 'cartao destaque' },
      el('h2', { style: 'font-size: 15px', text: 'Acerto do mês' }),
      el('p', { class: 'faixa', style: 'font-size: 17px', text: r.acerto.frase }),
      el('table', {},
        el('thead', {}, el('tr', {}, el('th', { scope: 'col', text: 'Despesas divididas' }),
          saldos.map((s) => el('th', { scope: 'col', text: s.nome })))),
        el('tbody', {},
          el('tr', {}, el('th', { scope: 'row', style: 'font-weight: 400', text: 'Pagou' }),
            saldos.map((s) => el('td', { text: reais(s.pagouCentavos) }))),
          el('tr', {}, el('th', { scope: 'row', style: 'font-weight: 400', text: 'Cabia a cada um' }),
            saldos.map((s) => el('td', { text: reais(s.cabiaCentavos) }))),
          el('tr', { style: 'font-weight: 700' }, el('th', { scope: 'row', text: 'Saldo' }),
            saldos.map((s) => el('td', {
              class: s.saldoCentavos > 0 ? 'positivo' : s.saldoCentavos < 0 ? 'negativo' : null,
              text: sinal(s.saldoCentavos),
            }))))),
      el('p', { class: 'rotulo', text: 'Só despesas da casa marcadas para divisão entram no acerto.' })),

    el('a', { class: 'botao secundario', href: '#/' }, `Ver lançamentos de ${nomeMes(estado.mes).toLowerCase()}`));
}

// ---------- início ----------

(function iniciar() {
  let mes = null;
  try { mes = sessionStorage.getItem(CHAVE_MES); } catch { /* ignora */ }
  definirMes(/^\d{4}-\d{2}$/.test(mes || '') ? mes : hojeSP().slice(0, 7));
  window.addEventListener('hashchange', rotear);
  rotear();
}());
