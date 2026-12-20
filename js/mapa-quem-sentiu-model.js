/* Mapa de quem sentiu — modelo puro (sem DOM, sem rede).
   Fonte dos pontos: células agregadas DYFI do USGS (cdi = intensidade
   relatada média da célula). Fonte da contagem EMSC: testimonies-ws.
   Cor é intensidade relatada, nunca dano confirmado. Sem relato
   publicado, nada é pintado nem inventado. */
(function(root){
'use strict';
const num=v=>{const n=Number(v);return Number.isFinite(n)?n:null;};
/* Faixas simples para leigo, sobre a escala de intensidade relatada
   (CDI/DYFI e EMS-98 são comparáveis em ordem de grandeza, não iguais;
   o rótulo diz "relatada" e a fonte fica visível). */
const BANDS=[
 {id:'sem',min:0,max:2,label:'Não percebido',color:'#94a3b8'},
 {id:'leve',min:2,max:3.5,label:'Leve',color:'#38bdf8'},
 {id:'moderado',min:3.5,max:5,label:'Moderado',color:'#facc15'},
 {id:'forte',min:5,max:6.5,label:'Forte',color:'#fb923c'},
 {id:'muito-forte',min:6.5,max:99,label:'Muito forte',color:'#ef4444'}
];
function band(cdi){const v=num(cdi);if(v===null||v<1||v>12)return null;return BANDS.find(b=>v>=b.min&&v<b.max)||BANDS[BANDS.length-1];}
function color(cdi){const b=band(cdi);return b?b.color:'#94a3b8';}
/* Expressão MapLibre gerada das mesmas faixas (fonte única da verdade). */
function paintExpression(){
 const expr=['case',['has','point_count'],'#e879f9'];
 for(let i=BANDS.length-1;i>=0;i--)expr.push(['>=',['get','cdi'],BANDS[i].min],BANDS[i].color);
 expr.push('#94a3b8');return expr;
}
/* Resumo honesto das células publicadas: áreas, respostas somadas das
   células e contagem por faixa. Não estima pessoas nem dano. */
function summarize(features){
 const rows=Array.isArray(features)?features:[];
 const byBand={};let responses=0,areas=0,maxCdi=null;
 for(const f of rows){const p=f?.properties||{},b=band(p.cdi),n=num(p.nresp);
  if(!b||!(n>=1))continue;areas++;responses+=Math.round(n);
  byBand[b.id]=(byBand[b.id]||0)+1;
  maxCdi=maxCdi===null?num(p.cdi):Math.max(maxCdi,num(p.cdi));}
 return {areas,responses,byBand,maxCdi,
  legend:BANDS.filter(b=>byBand[b.id]).map(b=>({id:b.id,label:b.label,color:b.color,areas:byBand[b.id]}))};
}
function distanceKm(a,b){
 if(!Array.isArray(a)||!Array.isArray(b)||![...a,...b].slice(0,4).every(Number.isFinite))return null;
 const rad=Math.PI/180,dLat=(b[1]-a[1])*rad;let dLng=(b[0]-a[0])*rad;
 dLng=Math.atan2(Math.sin(dLng),Math.cos(dLng));
 const h=Math.sin(dLat/2)**2+Math.cos(a[1]*rad)*Math.cos(b[1]*rad)*Math.sin(dLng/2)**2;
 return 6371*2*Math.asin(Math.min(1,Math.sqrt(h)));
}
/* Dados da folha inferior de uma área/cidade tocada. Só o que a fonte
   publicou: nome da célula, respostas, intensidade relatada e a
   distância calculada ao epicentro (geometria, não relato). */
function sheetData(feature,epicenter){
 const p=feature?.properties||{},b=band(p.cdi),n=num(p.nresp);
 if(!b||!(n>=1))return null;
 const name=String(p.name||'Área de relatos').replace(/<[^>]*>/g,'').slice(0,100);
 const dist=distanceKm(epicenter,feature?.geometry?.coordinates);
 return {name,band:b.label,color:b.color,cdi:num(p.cdi),responses:Math.round(n),
  distanceKm:dist===null?null:Math.round(dist)};
}
/* EMSC testimonies-ws: só contagem e atualização do evento casado pelo
   unid. Sem casamento exato, devolve null — nunca empresta relato de
   outro evento. */
function emscUnid(q){
 const r=(q?.reports||[]).find(r=>/^EMSC$/i.test(r.source||''))||(/^EMSC$/i.test(q?.source||'')?q:null);
 const id=String(r?.sourceEventId||'').trim();
 return /^\d{8}_\d{7}$/.test(id)?id:null;
}
function normalizeEmsc(payload,unid){
 const rows=Array.isArray(payload)?payload:[];
 const row=rows.find(r=>String(r?.ev_unid||'')===String(unid||''));
 if(!row)return null;
 const count=num(row.ev_nbtestimonies);
 if(count===null||count<0)return null;
 const updated=Date.parse(String(row.ev_last_update||'').replace(' UTC','Z').replace(' ','T'));
 return {count:Math.round(count),updatedAt:Number.isFinite(updated)?updated:null,unid:String(unid)};
}
root.MapaQuemSentiuModel={BANDS,band,color,paintExpression,summarize,distanceKm,sheetData,emscUnid,normalizeEmsc};
if(typeof module!=='undefined')module.exports=root.MapaQuemSentiuModel;
})(typeof window!=='undefined'?window:globalThis);
