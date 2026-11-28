
const $ = id => document.getElementById(id);
const labels = {insight:'深度思考',experience:'经验',mistake:'错误复盘',expired:'已过期',transient:'实时信息',noise:'低价值',unsure:'待判断'};
let page = 0;
let stopAfterBatch = false;
let reviewing = false;
let provider = {mode:'codex'};

function element(tag, value, className) {
  const node = document.createElement(tag);
  if (value != null) node.textContent = value;
  if (className) node.className = className;
  return node;
}

async function api(url, data) {
  if (globalThis.todolDemoApi) return globalThis.todolDemoApi(url,data);
  const result = await fetch(url, data == null ? {} : {
    method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(data),
  });
  const json = await result.json();
  if (!result.ok) throw Error(json.error || '请求失败。');
  return json;
}

function notice(text, error = false) {
  $('notice').textContent = text || '';
  $('notice').hidden = !text;
  $('notice').classList.toggle('error',error);
}

async function statistics() {
  const status = await api('/api/status');
  for (const key of ['total','reviewed','kept']) $(key).textContent = status[key];
  $('progress').max = Math.max(1,status.total);
  $('progress').value = status.reviewed;
  $('progress-label').textContent = status.reviewed + ' / ' + status.total;
  $('recheck-label').hidden = !status.recheck;
  $('recheck-label').textContent = status.recheck ? status.recheck + ' 条旧机器分类待复核，下批优先整理。' : '';
  return status;
}

function citedAnswer(answer, sources) {
  const text = element('p',null,'answer-copy');
  const allowed = new Set(sources.map(source => String(source.id)));
  for (const part of answer.split(/(\[\d+\])/g)) {
    const id = part.slice(1,-1);
    if (/^\[\d+\]$/.test(part) && allowed.has(id)) {
      const link = element('a',part);
      link.href = '#note-' + id;
      link.addEventListener('click', () => { $('note-' + id).open = true; });
      text.append(link);
    } else {
      text.append(part);
    }
  }
  return text;
}

function noteCard(note, editable = false) {
  const details = element('details',null,'note');
  details.id = 'note-' + note.id;
  const heading = note.text.split('\n',1)[0];
  details.append(element('summary',heading.slice(0,140) + (heading.length > 140 ? '…' : '')));
  const meta = element('div',null,'meta');
  for (const text of ['#' + note.id,note.date || '日期未知',note.status === 'done' ? '已完成' : '备份时未完成',note.source]) {
    meta.append(element('span',text));
  }
  const stale = note.tag && note.review_version !== 2 && note.reason !== '手动分类';
  if (note.tag) meta.append(element('span',(stale ? '待复核 · 原分类 ' : '') + labels[note.tag],'tag'));
  details.append(meta, element('p',note.text,'original'));
  if (note.reason) details.append(element('p',note.reason,'muted'));
  if (note.evidence) details.append(element('blockquote',note.evidence,'muted evidence'));
  if (editable) {
    const label = element('label','分类 ');
    const select = element('select');
    for (const [tag,name] of [['','未整理'],...Object.entries(labels)]) {
      const option = element('option',name); option.value = tag; select.append(option);
    }
    select.value = note.tag ?? '';
    select.addEventListener('change',async () => {
      try { await api('/api/tag',{id:note.id,tag:select.value || null}); await statistics(); await listNotes(); }
      catch (error) { notice(error.message,true); }
    });
    label.append(select); details.append(label);
  }
  return details;
}

async function listNotes() {
  const query = new URLSearchParams({filter:$('filter').value,offset:String(page*30)});
  const notes = await api('/api/notes?' + query);
  $('review-list').replaceChildren(...(notes.length ? notes.map(n => noteCard(n,true)) : [element('p','这里还没有笔记。','muted')]));
  $('page-number').textContent = '第 ' + (page+1) + ' 页';
  $('previous').disabled = page === 0;
  $('next').disabled = notes.length < 30;
}

for (const button of document.querySelectorAll('[data-panel]')) {
  button.addEventListener('click', () => {
    for (const item of document.querySelectorAll('[data-panel]')) item.classList.toggle('selected',item === button);
    for (const panel of document.querySelectorAll('.panel')) panel.hidden = panel.id !== button.dataset.panel;
    if (button.dataset.panel === 'results') listNotes().catch(error => notice(error.message,true));
  });
}

$('show-results').addEventListener('click', () => {
  $('filter').value = 'reviewed';
  page = 0;
  document.querySelector('[data-panel=results]').click();
});

function wireForm(id, operation, pending, display) {
  const form = $(id);
  form.addEventListener('submit', async event => {
    event.preventDefault();
    const buttons = [...form.querySelectorAll('button')];
    buttons.forEach(button => button.disabled = true);
    notice(pending);
    try {
      const result = await operation(event.submitter);
      await display(result);
    } catch (error) { notice(error.message,true); }
    finally { buttons.forEach(button => button.disabled = false); }
  });
}

async function imported(result) {
  await statistics();
  notice('读入 ' + result.scanned + ' 条，新增 ' + result.added + ' 条。');
}

wireForm('local-form', () => api('/api/import',{path:$('local-path').value}), '正在建立本机索引…',imported);
if (!globalThis.todolDemoApi) {
  for (const id of ['gitee-url','gitee-branch']) $(id).value = localStorage.getItem(id) ?? '';
}
wireForm('gitee-form', () => api('/api/gitee',{url:$('gitee-url').value,branch:$('gitee-branch').value}), '正在同步 Gitee…',async result => {
  for (const id of ['gitee-url','gitee-branch']) localStorage.setItem(id,$(id).value.trim());
  await imported(result);
});
$('model-mode').addEventListener('change', () => { $('api-fields').hidden = $('model-mode').value !== 'api'; });
$('model-form').addEventListener('submit', event => {
  event.preventDefault();
  if ($('model-mode').value === 'api') {
    if (!$('api-base').value.trim() || !$('api-model').value.trim()) {
      return notice('请填写 API 地址和模型名称。',true);
    }
    provider = {mode:'api',base:$('api-base').value.trim(),model:$('api-model').value.trim(),key:$('api-key').value.trim()};
  } else {
    provider = {mode:'codex'};
  }
  $('api-key').value = '';
  const name = provider.mode === 'api' ? '兼容 API' : 'Codex';
  $('ai-button').textContent = '用 ' + name + ' 回答';
  $('engine-hint').textContent = '本地检索支持中文关键词。' + name + ' 只接收本次命中的笔记片段。';
  notice('接下来使用 ' + name + '。');
});

wireForm('ask-form', button => api('/api/ask',{
  question:$('question').value, includeArchived:$('include-archived').checked, ai:button?.value === 'ai',provider,
}), '正在查找相关笔记…', result => {
  const block = $('ask-results');
  block.replaceChildren();
  if (!result.sources.length) {
    block.append(element('p','没有找到相关笔记。可以换一组关键词，或先导入资料。','muted'));
  } else {
    if (result.answer) {
      const box = element('div',null,'answer');
      box.append(element('h2',(result.engine || 'Codex') + ' 回答'),citedAnswer(result.answer,result.sources));
      block.append(box);
    }
    block.append(element('h2','相关原文'));
    for (const note of result.sources) block.append(noteCard(note));
  }
  notice('');
});

async function runReview(all) {
  if (reviewing) return;
  reviewing = true; stopAfterBatch = false;
  $('review-one').disabled = $('review-all').disabled = true;
  $('review-stop').disabled = false;
  $('review-stop').hidden = !all;
  try {
    let result;
    do {
      notice('正在阅读下一批笔记…');
      result = await api('/api/review',{provider});
      await statistics();
      if (!$('results').hidden) await listNotes();
    } while (all && !stopAfterBatch && result.processed > 0 && result.reviewed < result.total);
    if (stopAfterBatch) notice('本批已保存。下次可从未整理的笔记继续。');
    else if (result.reviewed === result.total) notice('全部笔记已整理。');
    else notice('已整理 ' + result.processed + ' 条，可以继续下一批。');
  } catch (error) { notice(error.message,true); }
  finally {
    reviewing = false;
    $('review-one').disabled = $('review-all').disabled = false;
    $('review-stop').hidden = true;
  }
}
$('review-one').addEventListener('click',()=>runReview(false));
$('review-all').addEventListener('click',()=>runReview(true));
$('review-stop').addEventListener('click',()=>{stopAfterBatch = true; $('review-stop').disabled = true;});
for (const [id, move] of [['previous',-1],['next',1],['filter',0]]) {
  $(id).addEventListener(id === 'filter' ? 'change' : 'click',()=>{
    page = move === 0 ? 0 : Math.max(0,page+move);
    listNotes().catch(error => notice(error.message,true));
  });
}
statistics().then(status=>{if (!status.total) notice('资料库还没有笔记，可以先导入 SQLite 或 Gitee 备份。');})
  .catch(error=>notice(error.message,true));
