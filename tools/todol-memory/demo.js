(() => {
  const examples = [
    ['2026-03-14','done','迁移备份前先记下笔记条数。恢复后再核对条数，并随机打开几条长记录，能看出导出时有没有截断。',
      'experience','有可复用的迁移验收步骤。','恢复后再核对条数，并随机打开几条长记录，能看出导出时有没有截断。'],
    ['2025-08-21','done','以前我只看备份文件有没有生成，没实际恢复，换机时才发现少了完成历史。以后备份后用测试机恢复一次。',
      'mistake','指出漏验证的错误及补救。','没实际恢复，换机时才发现少了完成历史。以后备份后用测试机恢复一次。'],
    ['2026-08-03','done','我常常不是没想法，而是懒得切应用。把入口放到手边，能在念头还在的时候记住它。',
      'insight','解释记录阻力和方案的关联。','懒得切应用。把入口放到手边，能在念头还在的时候记住它。'],
    ['2024-05-12','done','报名截止日期是 2024 年 5 月 15 日，只开放这一场。',
      'expired','活动报名已超过截止日期。',''],
    ['2026-10-08','done','今天 17:20 快递已送到柜子，晚点去取。',
      'transient','一次性的即时状态。',''],
    ['2026-10-11','open','买两节电池。',
      'noise','普通购物待办。',''],
    ['2026-10-18','done','调整流程时先请两个第一次使用的人试一遍。两人都停住的步骤比我猜的更值得修。',
      'experience','记录了可重复的测试方法。','两人都停住的步骤比我猜的更值得修。'],
    ['2026-11-15','open','蓝色表格，改第二个。',
      'unsure','缺少原文语境。',''],
  ];
  const notes = examples.map(([date,status,text,suggested,reason,evidence],index) => ({
    id:index+1,date,status,text,suggested,reason:null,evidence:null,tag:null,review_version:0,source:'模拟笔记',
  }));
  function classify(note) {
    const [, , ,tag,reason,evidence] = examples[note.id-1];
    Object.assign(note,{tag,reason,evidence,review_version:2});
  }
  classify(notes[0]);
  classify(notes[3]);
  const useful = note => ['insight','experience','mistake'].includes(note.tag);
  const prune = note => ['expired','transient','noise'].includes(note.tag);
  const status = () => ({total:notes.length,reviewed:notes.filter(n=>n.tag).length,kept:notes.filter(useful).length,recheck:0});
  const grams = text => new Set(Array.from(text.normalize('NFKC').toLowerCase()).flatMap((char,index,chars)=>
    index+1 < chars.length && /\p{L}/u.test(char) && /\p{L}/u.test(chars[index+1]) ? [char+chars[index+1]] : []));
  const names = {insight:'深度思考',experience:'经验',mistake:'错误复盘'};
  globalThis.todolDemoApi = async (url,body) => {
    const route = new URL(url,'https://example.invalid/');
    if (route.pathname === '/api/status') return status();
    if (route.pathname === '/api/notes') {
      const filter = route.searchParams.get('filter');
      const offset = Number(route.searchParams.get('offset') || 0);
      const filters = {reviewed:n=>!!n.tag,all:()=>true,current:n=>n.status==='open',recheck:()=>false,kept:useful};
      return notes.filter(filters[filter] || (n=>n.tag === filter)).slice(offset,offset+30);
    }
    if (route.pathname === '/api/review') {
      const unknown = notes.filter(n=>!n.tag);
      for (const note of unknown) classify(note);
      return {processed:unknown.length,...status()};
    }
    if (route.pathname === '/api/tag') {
      const note = notes.find(n=>n.id===body.id);
      if (!note) throw Error('找不到这条模拟笔记。');
      Object.assign(note,{tag:body.tag,reason:body.tag ? '手动分类' : null,evidence:null,review_version:body.tag ? 2 : 0});
      return {ok:true};
    }
    if (route.pathname === '/api/ask') {
      const query = grams(String(body.question));
      const sources = notes.filter(n=>body.includeArchived || !prune(n)).map(note => [
        note,[...grams(note.text)].filter(token=>query.has(token)).length,
      ]).filter(([,hits])=>hits>0).sort((a,b)=>b[1]-a[1]).slice(0,4).map(([note])=>note);
      const answer = body.ai && sources.length ?
        '以下是依据模拟笔记生成的示例回答。\n\n' +
        sources.map(note=>'• '+note.text+' ['+note.id+']').join('\n') : null;
      return {sources,answer,engine:'模拟'};
    }
    throw Error('公开体验使用模拟笔记。请下载本机版导入自己的资料。');
  };
  document.getElementById('question').value = '备份迁移时怎么确认没有漏掉历史？';
  document.getElementById('demo-export').addEventListener('click', event => {
    event.preventDefault();
    const text = '# TODOL 模拟精选\n\n' + notes.filter(useful).map(note=>'## '+names[note.tag]+'\n\n'+note.text).join('\n\n');
    const url = URL.createObjectURL(new Blob([text],{type:'text/markdown'}));
    const a = document.createElement('a');
    a.href=url; a.download='TODOL-demo-selected.md'; a.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  });
})();
