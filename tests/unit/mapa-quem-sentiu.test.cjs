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
