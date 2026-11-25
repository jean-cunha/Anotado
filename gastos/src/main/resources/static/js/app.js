// Anotado — web responsiva, sem framework.
// A regra de negócio está na API; aqui só existe a prévia das parcelas (o backend recalcula ao salvar).

const ZONA = 'America/Sao_Paulo';
const CHAVE_TOKEN = 'gastos.token';
const CHAVE_MES = 'gastos.mes';

const estado = {
  token: guardado(CHAVE_TOKEN),
  usuario: null,
  familia: null,
  pessoas: [],
  categorias: [],
  mes: null,
  filtroCategoria: '',
  filtroTipo: '',
};
const app = document.getElementById('app');
let versao = 0; // impede que uma tela antiga, ainda carregando, sobrescreva a atual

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

const ICONE = {
  esq: 'M15 6l-6 6 6 6',
  dir: 'M9 6l6 6-6 6',
  lista: 'M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01',
  resumo: 'M4 20V11M10 20V5M16 20v-6M2 20h20',
  familia: 'M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7M2.5 20c.5-3.4 3.2-5.5 6.5-5.5s6 2.1 6.5 5.5M16 4.3a3.5 3.5 0 0 1 0 6.4M18 14.8c2 .8 3.2 2.6 3.5 5.2',
  caneta: 'M4 20h4L19 9l-4-4L4 16v4zM13.5 6.5l4 4',
  copiar: 'M9 9h11v11H9zM5 15H4V4h11v1',
  compartilhar: 'M12 15V3M7.5 7.5L12 3l4.5 4.5M5 12v8h14v-8',
  sobe: 'M12 19V5M6 11l6-6 6 6',
  desce: 'M12 5v14M6 13l6 6 6-6',
  igual: 'M5 9h14M5 15h14',
  camera: 'M4 8h3l2-3h6l2 3h3v11H4zM12 16.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7',
  certo: 'M5 12.5l4.5 4.5L19 7.5',
  alerta: 'M12 4l9 16H3zM12 10v4M12 17.5v.01',
};
const ICONE_CATEGORIA = {
  1: 'M3 4h2l2.4 11.2a1 1 0 0 0 1 .8h8.9a1 1 0 0 0 1-.8L20 8H6.2M9 20.5h.01M17 20.5h.01',
  2: 'M3 11l9-7 9 7M5.5 9.5V20h13V9.5M10 20v-6h4v6',
  3: 'M6 17V6a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v11M6 17h12M6 11h12M8 20v-3M16 20v-3',
  4: 'M20.8 8.6a5 5 0 0 0-8.8-3 5 5 0 0 0-8.8 3c0 5.4 8.8 11 8.8 11s8.8-5.6 8.8-11zM7 12h3l1.5-2.5L13 14l1.5-2H17',
  5: 'M4 7h16v3a2 2 0 0 0 0 4v3H4v-3a2 2 0 0 0 0-4zM14 7v10',
  6: 'M3 12V4h8l9 9-8 8zM7.5 7.5h.01',
};

function svg(caminho) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 24 24');
  s.setAttribute('fill', 'none');
  s.setAttribute('stroke', 'currentColor');
  s.setAttribute('stroke-width', '2');
  s.setAttribute('stroke-linecap', 'round');
  s.setAttribute('stroke-linejoin', 'round');
  s.setAttribute('aria-hidden', 'true');
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  p.setAttribute('d', caminho);
  s.append(p);
  return s;
}

function iconeCategoria(id, classe = 'cat') {
  return el('span', { class: classe, 'aria-hidden': 'true' }, svg(ICONE_CATEGORIA[id] || ICONE_CATEGORIA[6]));
}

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
  const falta = valor - base.reduce((s, v) => s + v, 0);
  for (let k = 0; k < falta; k++) base[ordem[k]] += 1;
  return cotas.map(([id], i) => ({ pessoaId: id, valor: base[i] }));
}

const fmtDiaSP = new Intl.DateTimeFormat('en-CA', { timeZone: ZONA, year: 'numeric', month: '2-digit', day: '2-digit' });
const hojeSP = () => fmtDiaSP.format(new Date());
const diaSP = (iso) => fmtDiaSP.format(new Date(iso));

function dataUTC(mes, dia = 1) {
  const [a, m] = mes.split('-').map(Number);
  return new Date(Date.UTC(a, m - 1, dia));
}
const maiuscula = (t) => t.charAt(0).toUpperCase() + t.slice(1);
const nomeMes = (mes) => maiuscula(new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(dataUTC(mes)));
const soMes = (mes) => new Intl.DateTimeFormat('pt-BR', { month: 'long', timeZone: 'UTC' }).format(dataUTC(mes));
const mesCurto = (mes) => new Intl.DateTimeFormat('pt-BR', { month: 'short', timeZone: 'UTC' }).format(dataUTC(mes)).replace('.', '');

/** Mais de 90 dias antes de hoje: a tela pede para conferir a data lida da nota. */
function dataAntiga(data) {
  if (!data) return false;
  const dias = (dataUTC(hojeSP().slice(0, 7), Number(hojeSP().slice(8, 10))) - dataUTC(data.slice(0, 7), Number(data.slice(8, 10)))) / 86400000;
  return dias > 90;
}

function diaPorExtenso(data) {
  return new Intl.DateTimeFormat('pt-BR', { day: 'numeric', month: 'long', timeZone: 'UTC' })
    .format(dataUTC(data.slice(0, 7), Number(data.slice(8, 10))));
}
const ddmm = (data) => `${data.slice(8, 10)}/${data.slice(5, 7)}`;

function somarMes(mes, delta) {
  const d = dataUTC(mes);
  d.setUTCMonth(d.getUTCMonth() + delta);
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}

function listaEmTexto(nomes) {
  return nomes.length <= 1 ? nomes.join('') : `${nomes.slice(0, -1).join(', ')} e ${nomes.at(-1)}`;
}

const inicial = (nome) => (nome || '?').trim().charAt(0).toUpperCase();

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

const sozinho = () => estado.pessoas.length < 2;

// ---------- API ----------

async function api(caminho, { metodo = 'GET', corpo, formulario, resposta: formato = 'json' } = {}) {
  const opcoes = { method: metodo, headers: {} };
  if (estado.token) opcoes.headers.Authorization = `Bearer ${estado.token}`;
  if (formulario) {
    opcoes.body = formulario; // o navegador põe o Content-Type multipart
  } else if (corpo !== undefined) {
    opcoes.headers['Content-Type'] = 'application/json';
    opcoes.body = JSON.stringify(corpo);
  }
  let resposta;
  try {
    resposta = await fetch(`/api${caminho}`, opcoes);
  } catch {
    throw new Error('Sem conexão com o servidor. Verifique a internet.');
  }
  if (resposta.status === 401 && !caminho.startsWith('/auth/')) {
    sair();
    throw new Error('Sua sessão terminou. Entre de novo.');
  }
  if (resposta.status === 204) return null;
  if (resposta.ok && formato === 'blob') return resposta.blob();
  let dados = null;
  try { dados = await resposta.json(); } catch { /* corpo vazio */ }
  if (!resposta.ok) {
    const erro = new Error(dados?.erro || (resposta.status === 413 ? 'Imagem grande demais (máximo 10 MB).' : `Erro ${resposta.status}.`));
    erro.status = resposta.status;
    erro.dados = dados;
    throw erro;
  }
  return dados;
}

async function carregarBase() {
  const [usuario, familia, categorias] = await Promise.all([api('/auth/eu'), api('/familia'), api('/categorias')]);
  estado.usuario = usuario;
  estado.familia = familia;
  estado.pessoas = familia.membros;
  estado.categorias = categorias;
}

function entrarCom(resposta, destino = '#/') {
  estado.token = resposta.token;
  estado.usuario = null;
  guardado(CHAVE_TOKEN, resposta.token);
  location.hash = destino;
}

function sair() {
  estado.token = null;
  estado.usuario = null;
  estado.familia = null;
  guardado(CHAVE_TOKEN, null);
  if (location.hash !== '#/login') location.hash = '#/login';
}

// ---------- navegação ----------

function montar(v, ...nos) {
  if (v !== versao) return false;
  app.replaceChildren(...nos);
  window.scrollTo(0, 0);
  return true;
}

function rotaAtual() {
  const h = location.hash.replace(/^#/, '') || '/';
  const [caminho, consulta = ''] = h.split('?');
  return { caminho, params: new URLSearchParams(consulta) };
}

async function rotear() {
  const v = ++versao;
  const { caminho, params } = rotaAtual();
  if (!estado.token) {
    if (caminho === '/cadastro') return telaCadastro(v, params);
    if (caminho !== '/login') { location.hash = '#/login'; return; }
    return telaLogin(v);
  }
  if (caminho === '/login' || caminho === '/cadastro') { location.hash = '#/'; return; }
  if (!estado.usuario) {
    montar(v, el('p', { class: 'carregando', text: 'Abrindo o caderno…' }));
    try {
      await carregarBase();
    } catch (e) {
      if (estado.token) montar(v, el('main', { class: 'conteudo' }, telaErro(e.message)));
      return;
    }
  }
  if (caminho === '/') return telaLista(v);
  if (caminho === '/novo') return telaFormulario(v, null);
  if (caminho.startsWith('/editar/')) return telaFormulario(v, decodeURIComponent(caminho.slice(8)));
  if (caminho === '/resumo') return telaResumo(v);
  if (caminho === '/familia') return telaFamilia(v);
  location.hash = '#/';
}

function telaErro(mensagem) {
  return el('div', { class: 'folha' },
    el('p', { class: 'erro', role: 'alert', text: mensagem }),
    el('a', { class: 'botao secundario', href: '#/' }, 'Voltar para os lançamentos'));
}

function seletorMes() {
  const mudar = (delta) => () => { definirMes(somarMes(estado.mes, delta)); rotear(); };
  return el('div', { class: 'mes' },
    el('button', { class: 'icone', type: 'button', 'aria-label': 'Mês anterior', onclick: mudar(-1) }, svg(ICONE.esq)),
    el('span', { 'aria-live': 'polite', text: nomeMes(estado.mes) }),
    el('button', { class: 'icone', type: 'button', 'aria-label': 'Próximo mês', onclick: mudar(1) }, svg(ICONE.dir)));
}

/** Estrutura comum: menu lateral (computador), topo, conteúdo, abas e botão Anotar (celular). */
function casca({ ativo, titulo, comMes = false, voltar = null }, ...conteudo) {
  const itens = [['/', 'Lançamentos', ICONE.lista], ['/resumo', 'Resumo', ICONE.resumo], ['/familia', 'Família', ICONE.familia]];
  const link = (classe) => ([rota, texto, icone]) => el('a', {
    class: classe, href: `#${rota}`, 'aria-current': ativo === rota ? 'page' : null,
  }, svg(icone), el('span', { text: texto }));

  const inicioTopo = voltar
    ? el('a', { class: 'icone so-celular', href: voltar, 'aria-label': 'Voltar' }, svg(ICONE.esq))
    : el('a', { class: 'marca-nome', href: '#/', 'aria-label': 'Anotado, início' }, 'anotado');

  return el('div', { class: 'casca' },
    el('aside', { class: 'lateral' },
      el('a', { class: 'marca-nome', href: '#/', 'aria-label': 'Anotado, início' }, 'anotado'),
      el('a', { class: 'botao', href: '#/novo' }, svg(ICONE.caneta), 'Anotar gasto'),
      el('nav', { 'aria-label': 'Seções' }, itens.map(link(''))),
      el('div', { class: 'rodape' },
        el('strong', { text: estado.usuario.nome }),
        el('span', { text: estado.familia.nome }),
        el('button', { class: 'link-botao', type: 'button', onclick: sair }, 'Sair'))),
    el('div', { class: 'principal' },
      el('header', { class: 'topo' },
        el('div', { class: 'topo-interno' },
          inicioTopo,
          el('h1', { class: 'titulo-tela', text: titulo }),
          comMes ? seletorMes() : el('span'))),
      el('main', { class: 'conteudo' }, ...conteudo)),
    el('nav', { class: 'abas', 'aria-label': 'Seções' }, itens.map(link('aba'))),
    ativo === '/novo' ? null : el('a', { class: 'fab', href: '#/novo' }, svg(ICONE.caneta), 'Anotar'));
}

// ---------- entrada: login e cadastro ----------

function cabecalhoEntrada(lema) {
  return el('div', { style: 'display: flex; flex-direction: column; gap: 10px' },
    el('span', { class: 'marca-nome', 'aria-label': 'Anotado' }, 'anotado'),
    el('p', { class: 'lema', text: lema }));
}

function telaLogin(v) {
  const erro = el('p', { class: 'erro', role: 'alert' });
  const email = el('input', { type: 'email', name: 'email', autocomplete: 'username', required: true });
  const senha = el('input', { type: 'password', name: 'senha', autocomplete: 'current-password', required: true });
  const botao = el('button', { class: 'botao', type: 'submit' }, 'Entrar');

  const form = el('form', {
    class: 'folha', novalidate: true,
    onsubmit: async (ev) => {
      ev.preventDefault();
      erro.textContent = '';
      botao.disabled = true;
      try {
        entrarCom(await api('/auth/login', { metodo: 'POST', corpo: { email: email.value, senha: senha.value } }));
      } catch (e) {
        erro.textContent = e.message;
        botao.disabled = false;
        senha.select();
      }
    },
  },
  cabecalhoEntrada('Os gastos da casa, anotados e divididos.'),
  erro,
  el('label', { class: 'campo' }, 'E-mail', email),
  el('label', { class: 'campo' }, 'Senha', senha),
  botao,
  el('p', { class: 'troca' }, 'Ainda não tem conta? ', el('a', { href: '#/cadastro' }, 'Criar conta')));

  montar(v, el('main', { class: 'entrada' }, form));
  email.focus();
}

async function telaCadastro(v, params) {
  const conviteUrl = params.get('convite') || '';
  let modo = conviteUrl ? 'ENTRAR' : 'CRIAR';

  const erro = el('p', { class: 'erro', role: 'alert', tabindex: '-1' });
  const avisoConvite = el('p', { class: 'aviso-convite', hidden: true });
  const nome = el('input', { type: 'text', autocomplete: 'given-name', maxlength: '60', required: true });
  const email = el('input', { type: 'email', autocomplete: 'email', maxlength: '120', required: true });
  const senha = el('input', { type: 'password', autocomplete: 'new-password', minlength: '8', maxlength: '72', required: true });
  const nomeFamilia = el('input', { type: 'text', maxlength: '60', placeholder: 'Ex.: Casa da Ana e do Bruno' });
  const codigo = el('input', {
    type: 'text', maxlength: '7', autocapitalize: 'characters', autocomplete: 'off', spellcheck: 'false',
    value: conviteUrl.toUpperCase(), style: 'text-transform: uppercase; letter-spacing: .12em; font-weight: 700',
    onchange: () => conferirConvite(),
  });
  const campoFamilia = el('label', { class: 'campo' }, 'Nome da família', nomeFamilia,
    el('span', { class: 'ajuda', text: 'Depois você convida a outra pessoa com um código.' }));
  const campoCodigo = el('label', { class: 'campo' }, 'Código de convite', codigo,
    el('span', { class: 'ajuda', text: 'São 6 letras e números. Peça para quem criou a família.' }));
  const botao = el('button', { class: 'botao', type: 'submit' }, 'Criar conta');

  const botoesModo = [['CRIAR', 'Criar uma família'], ['ENTRAR', 'Tenho um código']].map(([valor, texto]) =>
    el('button', {
      type: 'button', class: 'segmento', 'aria-pressed': modo === valor, 'data-valor': valor,
      onclick: () => { modo = valor; atualizar(); },
    }, texto));

  function atualizar() {
    botoesModo.forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.valor === modo)));
    campoFamilia.hidden = modo !== 'CRIAR';
    campoCodigo.hidden = modo !== 'ENTRAR';
    avisoConvite.hidden = modo !== 'ENTRAR' || !avisoConvite.textContent;
  }

  async function conferirConvite() {
    const c = codigo.value.trim();
    avisoConvite.textContent = '';
    if (c.length < 6) { atualizar(); return; }
    try {
      const r = await api(`/convites/${encodeURIComponent(c)}`);
      avisoConvite.textContent = r.temVaga
        ? `Você vai entrar na família ${r.nomeFamilia}.`
        : `A família ${r.nomeFamilia} já tem duas pessoas.`;
    } catch (e) {
      avisoConvite.textContent = e.message;
    }
    atualizar();
  }

  function mostrarErro(texto) {
    erro.textContent = texto;
    erro.focus();
  }

  const form = el('form', {
    class: 'folha', novalidate: true,
    onsubmit: async (ev) => {
      ev.preventDefault();
      erro.textContent = '';
      if (!nome.value.trim()) return mostrarErro('Informe seu nome.');
      if (!email.value.trim()) return mostrarErro('Informe o e-mail.');
      if (senha.value.length < 8) return mostrarErro('A senha precisa ter pelo menos 8 caracteres.');
      if (modo === 'CRIAR' && !nomeFamilia.value.trim()) return mostrarErro('Dê um nome para a família.');
      if (modo === 'ENTRAR' && !codigo.value.trim()) return mostrarErro('Digite o código de convite.');
      botao.disabled = true;
      try {
        const r = await api('/auth/cadastro', {
          metodo: 'POST',
          corpo: {
            nome: nome.value.trim(), email: email.value.trim(), senha: senha.value,
            nomeFamilia: modo === 'CRIAR' ? nomeFamilia.value.trim() : null,
            codigoConvite: modo === 'ENTRAR' ? codigo.value.trim() : null,
          },
        });
        aviso(modo === 'CRIAR' ? 'Conta criada. Agora convide a outra pessoa.' : 'Conta criada. Bem-vindo à família.');
        entrarCom(r, modo === 'CRIAR' ? '#/familia' : '#/');
      } catch (e) {
        mostrarErro(e.message);
        botao.disabled = false;
      }
    },
  },
  cabecalhoEntrada('Crie sua conta para anotar e dividir os gastos da casa.'),
  erro,
  avisoConvite,
  el('label', { class: 'campo' }, 'Seu nome', nome),
  el('label', { class: 'campo' }, 'E-mail', email),
  el('label', { class: 'campo' }, 'Senha', senha, el('span', { class: 'ajuda', text: 'Pelo menos 8 caracteres.' })),
  el('fieldset', {}, el('legend', { text: 'Família' }), el('div', { class: 'segmentos' }, botoesModo)),
  campoFamilia,
  campoCodigo,
  botao,
  el('p', { class: 'troca' }, 'Já tem conta? ', el('a', { href: '#/login' }, 'Entrar')));

  if (!montar(v, el('main', { class: 'entrada' }, form))) return;
  atualizar();
  nome.focus();
  if (conviteUrl) conferirConvite();
}

// ---------- acerto: quem passa quanto para quem ----------

function cartaoAcerto(acerto, { comTabela = false } = {}) {
  if (sozinho()) {
    return el('section', { class: 'folha acerto' },
      el('h2', { text: 'Acerto do mês' }),
      el('p', { class: 'sub', text: 'O acerto aparece quando a outra pessoa entrar na família.' }),
      el('a', { class: 'botao secundario', href: '#/familia' }, svg(ICONE.familia), 'Convidar para a família'));
  }
  const saldos = acerto.saldos;
  const zerado = !acerto.valorCentavos;
  const devedor = zerado ? saldos[0].nome : acerto.devedor;
  const credor = zerado ? saldos[1].nome : acerto.credor;

  const frase = zerado
    ? el('p', { class: 'frase', text: 'Contas acertadas neste mês.' })
    : el('p', { class: 'frase' }, `${devedor} repassa `, el('mark', { class: 'marca', text: reais(acerto.valorCentavos) }), ` para ${credor}.`);

  const fluxo = el('div', { class: 'fluxo', 'aria-hidden': 'true' },
    el('div', { class: 'pessoa' }, el('span', { class: 'avatar', text: inicial(devedor) }), devedor),
    el('div', { class: `seta${zerado ? ' zerada' : ''}` }, el('span', { class: 'valor', text: reais(acerto.valorCentavos) })),
    el('div', { class: 'pessoa' }, el('span', { class: 'avatar', text: inicial(credor) }), credor));

  const sinal = (c) => (c > 0 ? `+${reais(c)}` : c < 0 ? `−${reais(-c)}` : reais(0));
  const tabela = comTabela ? el('table', { class: 'tabela' },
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
        }))))) : null;

  return el('section', { class: 'folha acerto', 'aria-label': 'Acerto do mês' },
    el('h2', { text: 'Acerto do mês' }), frase, fluxo, tabela,
    el('p', { class: 'sub', text: 'Só as despesas da casa marcadas para divisão entram no acerto.' }));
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
    lista.push(el('span', { class: 'etiqueta casa', text: `Casa, dividida ${pct}` }));
  } else {
    lista.push(el('span', { class: 'etiqueta casa', text: 'Casa, sem divisão' }));
  }
  if (d.criadoEm && diaSP(d.criadoEm) !== d.dataCompra) {
    lista.push(el('span', { class: 'etiqueta', text: `anotada em ${ddmm(diaSP(d.criadoEm))}` }));
  }
  if (d.origem === 'FOTO') lista.push(el('span', { class: 'etiqueta', text: 'com comprovante' }));
  return lista;
}

function itemDespesa(d) {
  return el('a', { class: 'item', href: `#/editar/${encodeURIComponent(d.id)}` },
    iconeCategoria(d.categoriaId),
    el('div', { class: 'info' },
      el('span', { class: 'titulo', text: d.descricao }),
      el('span', { class: 'detalhe', text: `${d.categoriaNome}, pago por ${d.pagadorNome}` }),
      el('div', { class: 'etiquetas' }, etiquetasDe(d))),
    el('span', { class: 'preco', text: reais(d.valorCentavos) }));
}

function telaLista(v) {
  const acertoBox = el('div', {}, el('p', { class: 'carregando', text: 'Carregando…' }));
  const totaisBox = el('div');
  const listaBox = el('div', { class: 'coluna-lista' });

  const selCategoria = el('select', {
    onchange: () => { estado.filtroCategoria = selCategoria.value; carregarLista(); },
  }, el('option', { value: '' }, 'Todas'), estado.categorias.map((c) => el('option', { value: String(c.id) }, c.nome)));
  selCategoria.value = estado.filtroCategoria;
  const selTipo = el('select', {
    onchange: () => { estado.filtroTipo = selTipo.value; carregarLista(); },
  }, el('option', { value: '' }, 'Todos'), el('option', { value: 'CASA' }, 'Da casa'), el('option', { value: 'PESSOAL' }, 'Pessoal'));
  selTipo.value = estado.filtroTipo;

  async function carregarResumo() {
    try {
      const r = await api(`/resumo?mes=${estado.mes}`);
      acertoBox.replaceChildren(cartaoAcerto(r.acerto));
      totaisBox.replaceChildren(el('section', { class: 'folha' },
        el('div', { class: 'linha' }, el('h2', { text: 'Total do mês' }), el('span', { class: 'numero grande', text: reais(r.totalCentavos) })),
        el('div', { class: 'grade-2' },
          el('div', { class: 'cifra casa' }, el('span', { text: 'Da casa' }), el('strong', { class: 'numero', text: reais(r.casaCentavos) })),
          el('div', { class: 'cifra pessoal' }, el('span', { text: 'Pessoais' }), el('strong', { class: 'numero', text: reais(r.pessoalCentavos) }))),
        el('a', { class: 'botao secundario so-computador', href: '#/resumo' }, svg(ICONE.resumo), 'Ver resumo do mês')));
    } catch (e) {
      acertoBox.replaceChildren(el('p', { class: 'erro', role: 'alert', text: e.message }));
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
      nos.push(el('p', { class: 'nota', text: `${despesas.length} lançamento(s) no filtro, somando ${reais(soma)}` }));
    }
    if (despesas.length === 0) {
      nos.push(filtrando
        ? el('div', { class: 'vazio' }, el('strong', { text: 'Nada com esses filtros.' }), 'Troque a categoria ou o tipo.')
        : el('div', { class: 'vazio' },
          el('strong', { text: `Nenhum gasto anotado em ${soMes(estado.mes)}.` }),
          'Anote o primeiro digitando os dados do comprovante.',
          el('a', { class: 'botao', href: '#/novo', style: 'max-width: 260px' }, svg(ICONE.caneta), 'Anotar gasto')));
    }
    const porDia = new Map();
    for (const d of despesas) {
      if (!porDia.has(d.dataCompra)) porDia.set(d.dataCompra, []);
      porDia.get(d.dataCompra).push(d);
    }
    for (const [dia, itens] of porDia) {
      const somaDia = itens.reduce((s, d) => s + d.valorCentavos, 0);
      nos.push(el('section', { class: 'dia' },
        el('div', { class: 'dia-cabeca' }, el('h3', { text: diaPorExtenso(dia) }), el('span', { text: reais(somaDia) })),
        itens.map(itemDespesa)));
    }
    listaBox.replaceChildren(...nos);
  }

  const ok = montar(v, casca({ ativo: '/', titulo: 'Lançamentos', comMes: true },
    el('div', { class: 'duas-colunas' },
      el('aside', {}, acertoBox, totaisBox),
      el('div', { class: 'coluna-lista' },
        el('div', { class: 'filtros' },
          el('label', { class: 'campo' }, 'Categoria', selCategoria),
          el('label', { class: 'campo' }, 'Tipo', selTipo)),
        listaBox))));
  if (ok) {
    carregarResumo();
    carregarLista();
  }
}

// ---------- comprovante ----------

/** Foto da câmera: reduz para no máximo 2000 px em JPEG e aplica a rotação gravada pela câmera. */
async function prepararImagem(arquivo) {
  if (!arquivo.type.startsWith('image/')) throw new Error('Escolha uma imagem (foto do comprovante).');
  let bitmap;
  try {
    bitmap = await createImageBitmap(arquivo, { imageOrientation: 'from-image' });
  } catch {
    throw new Error('Não deu para abrir esta imagem. Tente uma foto em JPG ou PNG.');
  }
  // PNG (print de tela, nota salva) de tamanho razoável vai como está: recomprimir em JPEG borra letra pequena
  if (arquivo.type === 'image/png' && arquivo.size <= 4 * 1024 * 1024 && Math.max(bitmap.width, bitmap.height) <= 2400) {
    if (bitmap.close) bitmap.close();
    return arquivo;
  }
  const escala = Math.min(1, 2000 / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(bitmap.width * escala);
  canvas.height = Math.round(bitmap.height * escala);
  canvas.getContext('2d').drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  if (bitmap.close) bitmap.close();
  return new Promise((ok, falha) => canvas.toBlob(
    (b) => (b ? ok(b) : falha(new Error('Não deu para preparar a imagem.'))), 'image/jpeg', 0.9));
}

const SUFIXOS = new Set(['LTDA', 'ME', 'EPP', 'SA', 'EIRELI', 'MEI']);
/** "SUPERMERCADO BOM PRECO LTDA" -> "Supermercado Bom Preco LTDA" */
function nomeBonito(texto) {
  return (texto || '').toLowerCase().split(' ')
    .map((p) => (SUFIXOS.has(p.toUpperCase()) ? p.toUpperCase() : maiuscula(p))).join(' ');
}

const MOTIVO_DUPLICIDADE = {
  MESMA_FOTO: 'mesma foto',
  MESMA_NOTA: 'mesma nota fiscal',
  MESMA_COMPRA: 'mesmo valor e data',
};

function listaDuplicidades(lista) {
  return el('ul', { class: 'duplicidades' }, lista.map((d) => el('li', {},
    el('a', { href: `#/editar/${encodeURIComponent(d.despesaId)}`, text: d.descricao }),
    ` — ${reais(d.valorCentavos)} em ${ddmm(d.dataCompra)} (${MOTIVO_DUPLICIDADE[d.motivo] || 'parecido'})`)));
}

async function urlDaImagem(comprovanteId) {
  return URL.createObjectURL(await api(`/comprovantes/${encodeURIComponent(comprovanteId)}/imagem`, { resposta: 'blob' }));
}

// ---------- tela: anotar e editar ----------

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
    pagadorId: eu, donoId: eu, dividir: !sozinho(), modo: 'IGUAL', pontos: '50',
  };
  const titulo = id ? 'Editar lançamento' : 'Anotar gasto';

  if (id) {
    montar(v, el('p', { class: 'carregando', text: 'Carregando…' }));
    let d;
    try {
      d = await api(`/despesas/${encodeURIComponent(id)}`);
    } catch (e) {
      montar(v, casca({ ativo: '/novo', titulo, voltar: '#/' }, telaErro(e.message)));
      return;
    }
    const primeira = d.parcelas.find((p) => p.pessoaId === pessoas[0]?.id);
    Object.assign(f, {
      descricao: d.descricao, valor: valorParaCampo(d.valorCentavos), data: d.dataCompra,
      categoriaId: String(d.categoriaId), tipo: d.tipo, pagadorId: d.pagadorId, donoId: d.donoId || eu,
      comprovanteId: d.comprovanteId,
      dividir: d.tipo === 'CASA' ? d.dividir : !sozinho(), modo: d.modoDivisao || 'IGUAL',
      pontos: primeira ? pontosParaTexto(Math.round(Number(primeira.percentual) * 100)) : '50',
    });
  }

  const erro = el('p', { class: 'erro', role: 'alert', tabindex: '-1' });
  const inValor = el('input', { type: 'text', inputmode: 'decimal', value: f.valor, placeholder: '0,00', required: true, oninput: () => { inValor.classList.remove('lido'); atualizarPrevia(); } });
  const inDescricao = el('input', { type: 'text', maxlength: '120', value: f.descricao, required: true, autocomplete: 'off', placeholder: 'Ex.: Supermercado do mês' });
  const inData = el('input', { type: 'date', value: f.data, max: hojeSP(), required: true });
  const selCategoria = el('select', { required: true },
    el('option', { value: '' }, 'Escolha a categoria'),
    estado.categorias.map((c) => el('option', { value: String(c.id) }, c.nome)));
  selCategoria.value = f.categoriaId;

  const opcoesPessoas = pessoas.map((p) => [p.id, p.nome]);
  const grupoPagou = grupoSegmentos('Quem pagou', opcoesPessoas, f.pagadorId, (x) => { f.pagadorId = x; atualizarPrevia(); });
  const blocoDono = el('div', { style: 'display: flex; flex-direction: column; gap: 12px' },
    grupoSegmentos('De quem é o gasto', opcoesPessoas, f.donoId, (x) => { f.donoId = x; }),
    el('p', { class: 'nota', text: 'Despesa pessoal entra no subtotal de quem é o gasto e não entra no acerto.' }));
  const notaSozinho = el('p', { class: 'nota' }, 'Para dividir gastos, convide a outra pessoa na tela ', el('a', { href: '#/familia' }, 'Família'), '.');

  const inDividir = el('input', { type: 'checkbox', checked: f.dividir, onchange: () => { f.dividir = inDividir.checked; atualizarVisibilidade(); } });
  const inPontos = el('input', { type: 'text', inputmode: 'decimal', value: f.pontos, oninput: () => atualizarPrevia() });
  const outroPct = el('span', { class: 'caixa leitura' });
  const blocoPct = el('div', { class: 'grade-2' },
    el('label', { class: 'campo' }, `${pessoas[0]?.nome ?? ''} (%)`, inPontos),
    el('div', { class: 'campo' }, `${pessoas[1]?.nome ?? ''} (%)`, outroPct));
  const previa = el('section', { class: 'folha', style: 'background: var(--papel); box-shadow: none', 'aria-label': 'Parcelas calculadas', 'aria-live': 'polite' });
  const semDivisao = el('p', { class: 'nota', text: 'Sem divisão: o gasto fica com quem pagou, entra no subtotal da casa e não entra no acerto.' });
  const blocoModo = el('div', { style: 'display: flex; flex-direction: column; gap: 12px' },
    grupoSegmentos('Como dividir', [['IGUAL', 'Meio a meio'], ['PERCENTUAL', 'Percentual']], f.modo,
      (x) => { f.modo = x; atualizarVisibilidade(); }),
    blocoPct, previa);
  const blocoCasa = el('div', { style: 'display: flex; flex-direction: column; gap: 12px' },
    el('label', { class: 'marcador' }, 'Dividir entre o casal?', inDividir), semDivisao, blocoModo);

  function atualizarVisibilidade() {
    grupoPagou.hidden = sozinho();
    blocoDono.hidden = f.tipo !== 'PESSOAL' || sozinho();
    blocoCasa.hidden = f.tipo !== 'CASA' || sozinho();
    notaSozinho.hidden = !sozinho();
    semDivisao.hidden = f.dividir;
    blocoModo.hidden = !f.dividir;
    blocoPct.hidden = f.modo !== 'PERCENTUAL';
    atualizarPrevia();
  }

  const pontosPrimeira = () => (f.modo === 'IGUAL' ? 5000 : lerPontos(inPontos.value));

  function atualizarPrevia() {
    const p1 = lerPontos(inPontos.value);
    outroPct.textContent = p1 === null ? '—' : pontosParaTexto(10000 - p1);
    if (blocoModo.hidden || blocoCasa.hidden) return;
    const valor = lerValor(inValor.value);
    const pontos = pontosPrimeira();
    if (!valor) {
      previa.replaceChildren(el('p', { class: 'sub', text: 'Informe o valor para ver as parcelas.' }));
      return;
    }
    if (pontos === null) {
      previa.replaceChildren(el('p', { class: 'sub', text: 'Informe um percentual entre 0 e 100.' }));
      return;
    }
    const parcelas = dividir(valor, [[pessoas[0].id, pontos], [pessoas[1].id, 10000 - pontos]], f.pagadorId);
    const pagador = pessoas.find((p) => p.id === f.pagadorId);
    const outro = pessoas.find((p) => p.id !== f.pagadorId);
    const devido = parcelas.find((p) => p.pessoaId === outro.id).valor;
    const sobrouCentavo = (valor * pontos) % 10000 !== 0;
    previa.replaceChildren(...[
      ...parcelas.map((p, i) => el('div', { class: 'linha' },
        el('span', { text: `Parte de ${pessoas[i].nome}` }), el('strong', { text: reais(p.valor) }))),
      el('div', { class: 'linha sub' }, el('span', { text: 'Soma das partes' }), el('span', { text: reais(valor) })),
      sobrouCentavo ? el('p', { class: 'sub', text: 'Sobrou centavo no arredondamento: ficou com quem tinha a maior fração (no meio a meio, com quem pagou).' }) : null,
      el('p', { style: 'font-weight: 700' }, `${outro.nome} passa a dever `, el('mark', { class: 'marca', text: reais(devido) }), ` a ${pagador.nome}.`),
    ].filter(Boolean));
  }

  // ----- comprovante (só no lançamento novo; na edição, só para ver a foto) -----
  let comprovante = null; // { id, leitura, url }
  const notaCategoria = el('p', { class: 'sub', style: 'margin-top: -6px', hidden: true });
  const caixaDuplicidade = el('div', { class: 'aviso-duplicidade', role: 'alert', hidden: true });
  const blocoComprovante = el('section', { class: 'comprovante', 'aria-label': 'Comprovante' });

  function seletorArquivo(texto, classe) {
    const entrada = el('input', {
      type: 'file', accept: 'image/*', class: 'sr-only',
      onchange: () => { if (entrada.files[0]) enviarFoto(entrada.files[0]); entrada.value = ''; },
    });
    return el('label', { class: classe }, entrada, svg(ICONE.camera), texto);
  }

  function desenharComprovante(estadoTela = 'vazio', mensagem = '') {
    if (id) return;
    if (estadoTela === 'vazio') {
      blocoComprovante.replaceChildren(
        seletorArquivo('Fotografar ou enviar comprovante', 'botao secundario'),
        el('p', { class: 'sub', text: 'O app lê o valor, a data e o estabelecimento. Você confere antes de salvar.' }),
        ...(mensagem ? [el('p', { class: 'erro', role: 'alert', text: mensagem })] : []));
      return;
    }
    if (estadoTela === 'lendo') {
      blocoComprovante.replaceChildren(el('div', { class: 'comprovante-linha' },
        el('div', { class: 'miniatura carregando-img', 'aria-hidden': 'true' }),
        el('p', { class: 'sub', 'aria-live': 'polite', text: 'Lendo o comprovante…' })));
      return;
    }
    const l = comprovante.leitura;
    let situacao;
    if (l.valorCentavos == null) {
      situacao = el('div', { class: 'lida ruim' }, svg(ICONE.alerta),
        el('div', {}, el('strong', { text: 'Não conseguimos identificar o valor.' }),
          el('span', { text: 'A foto pode estar cortada ou borrada. Troque a foto ou digite o valor.' })));
    } else if (l.confianca === 'ALTA') {
      situacao = el('div', { class: 'lida boa' }, svg(ICONE.certo),
        el('div', {}, el('strong', {}, 'Valor lido: ', el('mark', { class: 'marca', text: reais(l.valorCentavos) })),
          l.conferencias.map((c) => el('span', { text: `Conferido: ${c}` }))));
    } else {
      situacao = el('div', { class: 'lida media' }, svg(ICONE.alerta),
        el('div', {}, el('strong', { text: `Valor lido: ${reais(l.valorCentavos)}` }),
          el('span', { text: 'Confira: não deu para bater com outras contas da nota.' })));
    }
    blocoComprovante.replaceChildren(...[
      el('div', { class: 'comprovante-linha' },
        el('a', { class: 'miniatura', href: comprovante.url, target: '_blank', rel: 'noopener', 'aria-label': 'Abrir a foto do comprovante' },
          el('img', { src: comprovante.url, alt: '' })),
        el('div', { class: 'comprovante-info' },
          situacao,
          l.dataCompra ? null : el('p', { class: 'sub', text: 'Data não encontrada na nota: confira a data da compra.' }),
          dataAntiga(l.dataCompra) ? el('p', { class: 'sub alerta-texto', text:
            `A nota é de ${diaPorExtenso(l.dataCompra)} de ${l.dataCompra.slice(0, 4)}: confira se a data está certa.` }) : null,
          el('div', { class: 'comprovante-acoes' },
            seletorArquivo('Trocar foto', 'link-botao'),
            el('button', { class: 'link-botao', type: 'button', onclick: removerComprovante }, 'Remover comprovante')))),
      l.duplicidades.length ? el('div', { class: 'aviso-duplicidade' },
        el('strong', { text: 'Parece com um lançamento que já existe:' }), listaDuplicidades(l.duplicidades),
        el('span', { class: 'sub', text: 'Se for outra compra, pode salvar normalmente.' })) : null,
      l.textoLido ? el('details', {}, el('summary', { text: 'Ver o texto que o app leu' }), el('pre', { text: l.textoLido })) : null,
    ].filter(Boolean));
  }

  async function enviarFoto(arquivo) {
    const anterior = comprovante;
    desenharComprovante('lendo');
    try {
      const blob = await prepararImagem(arquivo);
      const dados = new FormData();
      dados.append('imagem', blob, blob.type === 'image/png' ? 'comprovante.png' : 'comprovante.jpg');
      const leitura = anterior
        ? await api(`/comprovantes/${encodeURIComponent(anterior.id)}/imagem`, { metodo: 'PUT', formulario: dados })
        : await api('/comprovantes', { metodo: 'POST', formulario: dados });
      if (anterior) URL.revokeObjectURL(anterior.url);
      comprovante = { id: leitura.comprovanteId, leitura, url: URL.createObjectURL(blob) };
      aplicarLeitura(leitura);
      desenharComprovante('lido');
    } catch (e) {
      comprovante = anterior;
      if (anterior) {
        desenharComprovante('lido');
        mostrarErro(e.message);
      } else {
        desenharComprovante('vazio', e.message);
      }
    }
  }

  // O que a leitura anterior escreveu em cada campo. Ao trocar a foto, só é substituído o que a pessoa não mexeu.
  let preenchidoPelaFoto = {};
  const intacto = (campo, atual) => campo in preenchidoPelaFoto && preenchidoPelaFoto[campo] === atual;

  function aplicarLeitura(l) {
    caixaDuplicidade.hidden = true;
    if (l.valorCentavos != null) {
      inValor.value = valorParaCampo(l.valorCentavos);
      inValor.classList.add('lido');
    } else {
      inValor.value = '';
      inValor.classList.remove('lido');
    }
    if (l.dataCompra) {
      inData.value = l.dataCompra;
      inData.classList.add('lido');
    } else if (intacto('data', inData.value)) {
      inData.value = f.data;
      inData.classList.remove('lido');
    }
    const nome = l.estabelecimento ? nomeBonito(l.estabelecimento) : '';
    if (!inDescricao.value.trim() || intacto('descricao', inDescricao.value)) inDescricao.value = nome;
    if (l.categoriaSugeridaId) {
      selCategoria.value = String(l.categoriaSugeridaId);
      selCategoria.classList.add('lido');
      notaCategoria.textContent = l.motivoSugestao;
    } else {
      if (intacto('categoria', selCategoria.value)) selCategoria.value = '';
      selCategoria.classList.remove('lido');
      notaCategoria.textContent = 'Estabelecimento sem categoria conhecida: escolha uma. Da próxima vez o app lembra.';
    }
    notaCategoria.hidden = false;
    preenchidoPelaFoto = {
      ...(l.dataCompra ? { data: inData.value } : {}),
      ...(nome && inDescricao.value === nome ? { descricao: nome } : {}),
      ...(l.categoriaSugeridaId ? { categoria: selCategoria.value } : {}),
    };
    atualizarPrevia();
  }

  async function removerComprovante() {
    const atual = comprovante;
    comprovante = null;
    preenchidoPelaFoto = {};
    [inValor, inData, selCategoria].forEach((c) => c.classList.remove('lido'));
    notaCategoria.hidden = true;
    caixaDuplicidade.hidden = true;
    desenharComprovante('vazio');
    if (atual) {
      URL.revokeObjectURL(atual.url);
      api(`/comprovantes/${encodeURIComponent(atual.id)}`, { metodo: 'DELETE' }).catch(() => {});
    }
  }

  if (id && f.comprovanteId) {
    blocoComprovante.replaceChildren(el('button', {
      class: 'botao secundario', type: 'button',
      onclick: async (ev) => {
        const b = ev.currentTarget;
        b.disabled = true;
        try {
          const url = await urlDaImagem(f.comprovanteId);
          blocoComprovante.replaceChildren(el('a', { class: 'foto-grande', href: url, target: '_blank', rel: 'noopener' },
            el('img', { src: url, alt: 'Foto do comprovante deste lançamento' })));
        } catch (e) {
          b.disabled = false;
          mostrarErro(e.message);
        }
      },
    }, svg(ICONE.camera), 'Ver foto do comprovante'));
  }
  desenharComprovante();

  const botaoSalvar = el('button', { class: 'botao', type: 'submit' }, id ? 'Salvar alterações' : 'Anotar gasto');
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
    class: 'folha formulario', novalidate: true,
    onsubmit: async (ev) => {
      ev.preventDefault();
      erro.textContent = '';
      const valor = lerValor(inValor.value);
      if (!valor) return mostrarErro('Informe um valor válido, como 99,99.');
      if (!inDescricao.value.trim()) return mostrarErro('Informe a descrição.');
      if (!inData.value) return mostrarErro('Informe a data da compra.');
      if (!selCategoria.value) return mostrarErro('Escolha a categoria.');
      const casa = f.tipo === 'CASA';
      const divide = casa && f.dividir && !sozinho();
      const percentual = divide && f.modo === 'PERCENTUAL';
      const pontos = pontosPrimeira();
      if (percentual && pontos === null) return mostrarErro('Informe um percentual entre 0 e 100.');

      const corpo = {
        descricao: inDescricao.value.trim(),
        valorCentavos: valor,
        dataCompra: inData.value,
        categoriaId: Number(selCategoria.value),
        tipo: f.tipo,
        pagadorId: sozinho() ? eu : f.pagadorId,
        donoId: casa ? null : (sozinho() ? eu : f.donoId),
        dividir: divide,
        modoDivisao: divide ? f.modo : null,
        percentuais: percentual ? { [pessoas[0].id]: pontos / 100, [pessoas[1].id]: (10000 - pontos) / 100 } : null,
      };
      if (comprovante) corpo.estabelecimento = comprovante.leitura.estabelecimento;
      await salvar(corpo, false);
    },
  },
  erro,
  blocoComprovante,
  caixaDuplicidade,
  el('label', { class: 'campo campo-valor' }, 'Valor (R$)', inValor),
  el('label', { class: 'campo' }, 'Descrição', inDescricao),
  el('div', { class: 'grade-2' },
    el('label', { class: 'campo' }, 'Data da compra', inData),
    el('label', { class: 'campo' }, 'Categoria', selCategoria)),
  notaCategoria,
  el('p', { class: 'sub', style: 'margin-top: -6px', text: 'A data da compra define o mês do lançamento.' }),
  grupoSegmentos('Tipo de despesa', [['CASA', 'Da casa'], ['PESSOAL', 'Pessoal']], f.tipo,
    (x) => { f.tipo = x; atualizarVisibilidade(); }),
  grupoPagou,
  blocoDono,
  blocoCasa,
  notaSozinho,
  botaoSalvar,
  botaoExcluir);

  async function salvar(corpo, confirmarDuplicidade) {
    botaoSalvar.disabled = true;
    try {
      let salvo;
      if (id) {
        salvo = await api(`/despesas/${encodeURIComponent(id)}`, { metodo: 'PUT', corpo });
      } else if (comprovante) {
        salvo = await api(`/comprovantes/${encodeURIComponent(comprovante.id)}/confirmar`,
          { metodo: 'POST', corpo: { despesa: corpo, confirmarDuplicidade } });
      } else {
        salvo = await api('/despesas', { metodo: 'POST', corpo });
      }
      const mes = salvo.dataCompra.slice(0, 7);
      definirMes(mes);
      aviso(id ? 'Alterações salvas.' : `Gasto anotado em ${soMes(mes)}.`);
      location.hash = '#/';
    } catch (e) {
      botaoSalvar.disabled = false;
      if (e.status === 409 && e.dados?.duplicidades) {
        // O sistema só avisa; quem decide é a pessoa (compras diferentes podem ter o mesmo valor)
        caixaDuplicidade.replaceChildren(
          el('strong', { text: 'Este comprovante parece já ter sido lançado:' }),
          listaDuplicidades(e.dados.duplicidades),
          el('div', { class: 'grade-2' },
            el('button', {
              class: 'botao secundario', type: 'button',
              onclick: async () => { await removerComprovante(); location.hash = '#/'; aviso('Lançamento cancelado.'); },
            }, 'Cancelar este lançamento'),
            el('button', { class: 'botao', type: 'button', onclick: () => salvar(corpo, true) }, 'Salvar mesmo assim')));
        caixaDuplicidade.hidden = false;
        caixaDuplicidade.scrollIntoView({ block: 'center', behavior: 'smooth' });
        return;
      }
      mostrarErro(e.message);
    }
  }

  if (montar(v, casca({ ativo: '/novo', titulo, voltar: '#/' }, form))) {
    atualizarVisibilidade();
    if (!id) inValor.focus();
  }
}

// ---------- tela: resumo do mês ----------

function graficoCategorias(r) {
  if (r.porCategoria.length === 0) return el('p', { class: 'sub', text: 'Nenhum gasto neste mês.' });
  const maior = Math.max(...r.porCategoria.map((c) => c.valorCentavos));
  const comGasto = new Set(r.porCategoria.map((c) => c.categoriaId));
  const semGasto = estado.categorias.filter((c) => !comGasto.has(c.id)).map((c) => c.nome);
  return el('div', { class: 'barras' },
    r.porCategoria.map((c) => {
      const pct = Math.round((c.valorCentavos / r.totalCentavos) * 100);
      return el('div', { class: 'barra-linha' },
        iconeCategoria(c.categoriaId),
        el('div', {},
          el('div', { class: 'barra-topo' },
            el('span', {}, c.nome, el('span', { class: 'pct', text: `${pct}%` })),
            el('strong', { text: reais(c.valorCentavos) })),
          el('div', { class: 'trilho', 'aria-hidden': 'true' },
            el('span', { style: `width: ${(c.valorCentavos / maior) * 100}%` }))));
    }),
    semGasto.length ? el('p', { class: 'sub', text: `Sem gastos: ${listaEmTexto(semGasto)}.` }) : null);
}

function graficoEvolucao(r) {
  const totais = r.evolucao.map((m) => m.casaCentavos + m.pessoalCentavos);
  const maior = Math.max(1, ...totais);
  return el('div', {},
    el('div', { class: 'colunas', role: 'list' },
      r.evolucao.map((m, i) => {
        const total = totais[i];
        const atual = m.mes === r.mes;
        const hCasa = (m.casaCentavos / maior) * 100;
        const hPessoal = (m.pessoalCentavos / maior) * 100;
        const descricao = `${nomeMes(m.mes)}: casa ${reais(m.casaCentavos)}, pessoal ${reais(m.pessoalCentavos)}, total ${reais(total)}`;
        return el('div', { class: `coluna${atual ? ' atual' : ''}`, role: 'listitem', tabindex: '0', 'aria-label': descricao },
          atual && total > 0 ? el('span', { class: 'total-col', 'aria-hidden': 'true', text: reais(total) }) : null,
          el('div', { class: 'dica', 'aria-hidden': 'true' },
            el('strong', { text: nomeMes(m.mes) }), el('br'),
            `Casa ${reais(m.casaCentavos)}`, el('br'), `Pessoal ${reais(m.pessoalCentavos)}`),
          el('div', { class: 'pilha', 'aria-hidden': 'true' },
            m.pessoalCentavos > 0 ? el('div', { class: 'seg-pessoal', style: `height: ${hPessoal}%` }) : null,
            m.casaCentavos > 0 ? el('div', { class: `seg-casa${m.pessoalCentavos > 0 ? '' : ' topo-seg'}`, style: `height: ${hCasa}%` }) : null),
          el('span', { class: 'rotulo-mes', 'aria-hidden': 'true', text: mesCurto(m.mes) }));
      })),
    el('div', { class: 'base-grafico' }),
    el('div', { class: 'legenda', style: 'margin-top: 10px' },
      el('span', {}, el('i', { style: 'background: var(--caneta)' }), 'Da casa'),
      el('span', {}, el('i', { style: 'background: var(--pessoal)' }), 'Pessoal')));
}

function comparacao(r) {
  const anterior = soMes(somarMes(r.mes, -1));
  if (r.totalMesAnteriorCentavos === 0) {
    return el('p', { class: 'comparacao', text: `${maiuscula(anterior)} não tem gastos anotados para comparar.` });
  }
  const diferenca = r.totalCentavos - r.totalMesAnteriorCentavos;
  if (diferenca === 0) return el('p', { class: 'comparacao' }, svg(ICONE.igual), `Igual a ${anterior}.`);
  const pct = Math.round((Math.abs(diferenca) / r.totalMesAnteriorCentavos) * 100);
  return el('p', { class: 'comparacao' },
    svg(diferenca > 0 ? ICONE.sobe : ICONE.desce),
    `${reais(Math.abs(diferenca))} a ${diferenca > 0 ? 'mais' : 'menos'} que em ${anterior} (${pct}%).`);
}

async function telaResumo(v) {
  const corpo = el('div', { class: 'resumo-grade' }, el('p', { class: 'carregando largo', text: 'Carregando…' }));
  if (!montar(v, casca({ ativo: '/resumo', titulo: 'Resumo do mês', comMes: true }, corpo))) return;

  let r;
  try {
    r = await api(`/resumo?mes=${estado.mes}`);
  } catch (e) {
    corpo.replaceChildren(telaErro(e.message));
    return;
  }
  if (v !== versao) return;

  // O valor nunca quebra no meio ("R$" numa linha e o número na outra)
  const manchete = r.totalCentavos > 0
    ? [`Em ${soMes(r.mes)}, ${sozinho() ? 'você gastou' : 'vocês gastaram'} `,
      el('span', { style: 'white-space: nowrap', text: reais(r.totalCentavos) }), '.']
    : [`Nenhum gasto anotado em ${soMes(r.mes)}.`];

  corpo.replaceChildren(
    el('section', { class: 'folha largo' },
      el('p', { class: 'manchete' }, ...manchete),
      comparacao(r),
      el('div', { class: 'grade-2', style: 'grid-template-columns: repeat(auto-fit, minmax(150px, 1fr))' },
        el('div', { class: 'cifra casa' }, el('span', { text: 'Da casa' }), el('strong', { class: 'numero', text: reais(r.casaCentavos) })),
        el('div', { class: 'cifra pessoal' }, el('span', { text: 'Pessoais' }), el('strong', { class: 'numero', text: reais(r.pessoalCentavos) }),
          r.pessoalPorPessoa.map((p) => el('span', { text: `${p.nome}: ${reais(p.valorCentavos)}` }))),
        el('div', { class: 'cifra neutra' }, el('span', { text: 'Lançamentos' }), el('strong', { class: 'numero', text: String(r.quantidade) })))),
    cartaoAcerto(r.acerto, { comTabela: true }),
    el('section', { class: 'folha' }, el('h2', { text: 'Por categoria' }), graficoCategorias(r)),
    el('section', { class: 'folha' }, el('h2', { text: 'Últimos 6 meses' }), graficoEvolucao(r)),
    el('section', { class: 'folha' },
      el('h2', { text: 'Maiores gastos do mês' }),
      r.maiores.length === 0 ? el('p', { class: 'sub', text: 'Nenhum gasto neste mês.' })
        : el('ol', { class: 'ranking' }, r.maiores.map((m, i) => el('li', {},
          el('span', { class: 'pos', text: String(i + 1) }),
          el('a', { class: 'desc', href: `#/editar/${encodeURIComponent(m.id)}`, style: 'text-decoration: none; color: inherit' },
            el('strong', { text: m.descricao }),
            el('span', { text: `${m.categoriaNome}, ${diaPorExtenso(m.dataCompra)}` })),
          el('strong', { text: reais(m.valorCentavos) }))))));
}

// ---------- tela: família ----------

async function telaFamilia(v) {
  const corpo = el('div', { class: 'resumo-grade' }, el('p', { class: 'carregando largo', text: 'Carregando…' }));
  if (!montar(v, casca({ ativo: '/familia', titulo: 'Família' }, corpo))) return;

  async function desenhar() {
    let fam;
    try {
      fam = await api('/familia');
    } catch (e) {
      corpo.replaceChildren(telaErro(e.message));
      return;
    }
    if (v !== versao) return;
    estado.familia = fam;
    estado.pessoas = fam.membros;
    const link = `${location.origin}${location.pathname}#/cadastro?convite=${fam.codigoConvite}`;

    const membros = el('section', { class: 'folha' },
      el('h2', { text: fam.nome }),
      el('div', { class: 'membros' }, fam.membros.map((p) => el('div', { class: 'membro' },
        el('span', { class: 'avatar', 'aria-hidden': 'true', text: inicial(p.nome) }),
        el('span', {}, p.nome, p.id === estado.usuario.pessoaId ? el('small', { text: ' (você)' }) : null)))),
      fam.completa
        ? el('p', { class: 'sub', text: `${listaEmTexto(fam.membros.map((p) => p.nome))} dividem as despesas da casa.` })
        : el('p', { class: 'sub', text: 'Falta uma pessoa para dividir as despesas da casa.' }));

    let convite = null;
    if (!fam.completa) {
      convite = el('section', { class: 'folha', 'aria-label': 'Convite' },
        el('h2', { text: 'Convide a outra pessoa' }),
        el('p', { class: 'sub', text: 'Mande o link. Ou peça para ela abrir o Anotado, tocar em Criar conta e digitar este código:' }),
        el('p', { class: 'codigo', 'aria-label': `Código ${fam.codigoConvite.split('').join(' ')}`, text: fam.codigoConvite }),
        el('button', {
          class: 'botao', type: 'button',
          onclick: async () => {
            try {
              await navigator.clipboard.writeText(link);
              aviso('Link de convite copiado.');
            } catch {
              aviso(`Não deu para copiar. O link é: ${link}`);
            }
          },
        }, svg(ICONE.copiar), 'Copiar link de convite'),
        navigator.share ? el('button', {
          class: 'botao secundario', type: 'button',
          onclick: () => navigator.share({ title: 'Anotado', text: `Entre na família ${fam.nome} no Anotado:`, url: link }).catch(() => {}),
        }, svg(ICONE.compartilhar), 'Compartilhar') : null,
        el('button', {
          class: 'link-botao', type: 'button',
          onclick: async () => {
            try {
              await api('/familia/novo-codigo', { metodo: 'POST' });
              aviso('Código novo gerado. O anterior não vale mais.');
              desenhar();
            } catch (e) {
              aviso(e.message);
            }
          },
        }, 'Gerar outro código'));
    }

    const conta = el('section', { class: 'folha' },
      el('h2', { text: 'Sua conta' }),
      el('p', { class: 'sub', text: `Conectado como ${estado.usuario.nome}.` }),
      el('button', { class: 'botao secundario', type: 'button', onclick: sair }, 'Sair'));

    corpo.replaceChildren(membros, convite, conta);
  }
  desenhar();
}

// ---------- início ----------

(function iniciar() {
  let mes = null;
  try { mes = sessionStorage.getItem(CHAVE_MES); } catch { /* ignora */ }
  definirMes(/^\d{4}-\d{2}$/.test(mes || '') ? mes : hojeSP().slice(0, 7));
  window.addEventListener('hashchange', rotear);
  rotear();
}());
