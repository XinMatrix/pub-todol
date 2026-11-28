import {mkdirSync,readFileSync,writeFileSync} from 'node:fs';
import path from 'node:path';
const from = file => readFileSync(path.join(import.meta.dirname,file),'utf8');
const target = path.resolve(import.meta.dirname,'../../docs/demo');
const html = from('index.html')
  .replace('<title>TODOL 回顾</title>','<title>TODOL 回顾 · 公开演示</title>')
  .replace('<link rel="stylesheet" href="/style.css">','<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; style-src \'unsafe-inline\'; script-src \'unsafe-inline\'; base-uri \'none\'; form-action \'none\'">\n  <style>' + from('style.css') + '</style>')
  .replace('  <script src="/app.js" defer></script>','')
  .replace('>本机资料库</span>','>公开演示 · 模拟数据</span>')
  .replace('在旧待办里找经验、复盘和当时的想法。','体验检索、带原文编号的问答和分类整理。这里只使用模拟笔记。')
  .replace('>用 Codex 回答</button>','>模拟回答</button>')
  .replace('本地检索支持中文关键词。Codex 只接收本次命中的笔记片段。','试一下默认问题，也可以输入「记录阻力」或「快递」。演示在浏览器中运行。')
  .replace('用当前模型分批阅读全库。查看建议、手动改分类，再导出精选。','体验模拟分类，再到「整理结果」查看依据、改分类和导出。')
  .replace('href="/api/export"','href="#" id="demo-export"')
  .replace('<h1>导入资料</h1>','<h1>本机版</h1>')
  .replace('从 TODOL 的 SQLite 备份或 Gitee 日期文件建立本机索引。','在电脑上运行开源本机版即可导入自己的 SQLite 或 Gitee 资料，使用 Codex 或自备 API。')
  .replace('<button type="button" data-panel="sources">导入资料</button>','<button type="button" data-panel="sources">本机版</button>')
  .replace('<form id="local-form" class="card source-form">','<a class="primary link-button" href="https://github.com/XinMatrix/pub-todol/tree/main/tools/todol-memory">获取本机版和使用说明</a>\n        <form id="local-form" class="card source-form" hidden>')
  .replace('<form id="gitee-form" class="card source-form">','<form id="gitee-form" class="card source-form" hidden>')
  .replace('<form id="model-form" class="card source-form" autocomplete="off">','<form id="model-form" class="card source-form" hidden autocomplete="off">')
  .replace('</body>','<script>' + from('demo.js') + '</script>\n<script>' + from('app.js') + '</script>\n</body>');
mkdirSync(target,{recursive:true});
writeFileSync(path.join(target,'index.html'),html);
