const {test}=require('node:test'),assert=require('node:assert/strict');
const M=require('../../js/mapa-quem-sentiu-model.js');

test('faixas simples cobrem a escala relatada sem buraco',()=>{
 assert.equal(M.band(1.4).label,'Não percebido');
 assert.equal(M.band(2.9).label,'Leve');
 assert.equal(M.band(4.2).label,'Moderado');
 assert.equal(M.band(5.8).label,'Forte');
 assert.equal(M.band(7.1).label,'Muito forte');
 assert.equal(M.band(0.5),null);
 assert.equal(M.band('x'),null);
 assert.equal(M.color(7.1),'#ef4444');
});

test('resumo só conta célula publicada válida, sem inventar relato',()=>{
 const features=[
  {properties:{name:'A',nresp:120,cdi:5.8}},
  {properties:{name:'B',nresp:30,cdi:4.2}},
  {properties:{name:'C',nresp:0,cdi:6}},
  {properties:{name:'D',nresp:10,cdi:null}},
  {properties:{name:'E',nresp:5,cdi:2.5}}];
 const s=M.summarize(features);
 assert.equal(s.areas,3);
 assert.equal(s.responses,155);
 assert.equal(s.maxCdi,5.8);
 assert.deepEqual(s.legend.map(b=>b.label),['Leve','Moderado','Forte']);
 assert.equal(M.summarize([]).areas,0);
 assert.equal(M.summarize(null).responses,0);
});

test('folha da cidade usa só o publicado e distância geométrica',()=>{
 const f={type:'Feature',geometry:{type:'Point',coordinates:[-46.63,-23.55]},
  properties:{name:'São Paulo, SP',nresp:248,cdi:4.6}};
 const d=M.sheetData(f,[-46.63,-22.55]);
 assert.equal(d.name,'São Paulo, SP');
 assert.equal(d.band,'Moderado');
 assert.equal(d.responses,248);
 assert.ok(d.distanceKm>105&&d.distanceKm<117);
 assert.equal(M.sheetData({properties:{nresp:0,cdi:5}},null),null);
});

test('EMSC só casa pelo unid exato do evento',()=>{
 const q={source:'USGS',reports:[{source:'EMSC',sourceEventId:'20261219_0000266'}]};
 assert.equal(M.emscUnid(q),'20261219_0000266');
 assert.equal(M.emscUnid({source:'EMSC',sourceEventId:'123'}),null);
 assert.equal(M.emscUnid({source:'USGS',reports:[]}),null);
 const payload=[
  {ev_unid:'20261219_0000266',ev_nbtestimonies:434,ev_last_update:'2026-12-20T13:06:47.000 UTC'},
  {ev_unid:'20261219_0009999',ev_nbtestimonies:9,ev_last_update:'2026-12-20T13:06:47.000 UTC'}];
 const found=M.normalizeEmsc(payload,'20261219_0000266');
 assert.equal(found.count,434);
 assert.equal(found.updatedAt,Date.parse('2026-12-20T13:06:47Z'));
 assert.equal(M.normalizeEmsc(payload,'20261219_0000001'),null);
 assert.equal(M.normalizeEmsc(null,'20261219_0000266'),null);
});

test('expressão de cor do mapa nasce das mesmas faixas da legenda',()=>{
 const expr=M.paintExpression();
 assert.equal(expr[0],'case');
 for(const b of M.BANDS)assert.ok(expr.includes(b.color),b.id);
});

test('folha no celular flutua acima da barra de detalhes, sem sobreposição',()=>{
 const fs=require('node:fs'),path=require('node:path');
 const css=fs.readFileSync(path.join(__dirname,'../../css/mapa-quem-sentiu.css'),'utf8');
 const mobile=css.match(/@media\(max-width:700px\) and \(orientation:portrait\)\{[^}]*\}/);
 assert.ok(mobile,'regra de celular em retrato existe');
 // Barra recolhida: 68px de altura + 10px de margem inferior + 8px de respiro.
 assert.match(mobile[0],/bottom:calc\(86px \+ env\(safe-area-inset-bottom\)\)/);
 // Camada acima do #painel-direito (z-index 500005), mesmo expandido.
 const z=Number(mobile[0].match(/z-index:(\d+)/)[1]);
 assert.ok(z>500005,'folha acima da barra de detalhes');
 assert.match(mobile[0],/width:min\(460px,calc\(100% - 20px\)\)/);
 assert.match(mobile[0],/overflow-y:auto/);
});


test('folha e legenda opacas: resumo atrás nunca vaza no celular',()=>{
 const fs=require('node:fs'),path=require('node:path');
 const css=fs.readFileSync(path.join(__dirname,'../../css/mapa-quem-sentiu.css'),'utf8');
 for(const sel of ['.mqs-sheet{','.felt-reports-legend.mqs-legend{']){
  const rule=css.slice(css.indexOf(sel),css.indexOf('}',css.indexOf(sel)));
  assert.match(rule,/background:linear-gradient\(180deg,#191307,#050505/,sel+' fundo sólido premium');
  assert.match(rule,/backdrop-filter:none/,sel+' sem desfoque translúcido');
 }
 // Nenhum fundo com alfa (hex de 8 dígitos ou rgba) em folha/legenda/chips.
 assert.doesNotMatch(css,/background:#[0-9a-f]{8}\b/i);
 assert.doesNotMatch(css,/background:rgba\(/i);
 assert.doesNotMatch(css,/opacity:/,'animação só desliza, nunca translúcida');
});
