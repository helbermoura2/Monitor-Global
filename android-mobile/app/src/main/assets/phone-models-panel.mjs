import {categoryRequest,validateCategoryOrder,orderVerifiedLines,NATIONAL_AI_POLICY} from './phone-meteo-ai-contract.mjs';
import {explainForecast} from './phone-meteo-explain.mjs';
import {MODELS,SURFACE_FIELDS,HOUR,forecastUrl,normalizeSurface,normalizeEnsemble,compareSurface,profileUrl,normalizeProfile,windVector} from './phone-models-advanced.mjs';
const $=id=>document.getElementById(id),panel=$('models-panel'),status=$('models-status'),variable=$('models-variable'),hour=$('models-hour'),chart=$('models-chart'),values=$('models-values'),compare=$('models-compare'),ensemble=$('models-ensemble'),profile=$('models-profile');
const MAX=512*1024,TTL=10*60000,COLORS=['#65d9ed','#e5bd75','#73e1a3'],CACHE=new Map();
let point=null,controller=null,serial=0,data=null,lastAttempt=0,timer=0,sessionCount=0,aiController=null,aiTicket=0;
const aiButton=$('models-ai-order'),aiStatus=$('models-ai-status');
function cancelAi(){aiTicket++;aiController?.abort();aiController=null;aiButton.disabled=true;aiStatus.textContent='';}
const fmt=(x,unit='')=>Number.isFinite(x)?x.toLocaleString('pt-BR',{maximumFractionDigits:2})+(unit?' '+unit:''):'—';
const br=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'});
function reset(){cancelAi();$('models-explain').hidden=true;$('models-explain-content').replaceChildren();data=null;chart.replaceChildren();values.replaceChildren();hour.replaceChildren();hour.disabled=true;$('models-variable-label').hidden=false;clearTimeout(timer);}
function cancel(){serial++;controller?.abort();controller=null;compare.disabled=false;ensemble.disabled=false;profile.disabled=false;clearTimeout(timer);}
function close(){cancel();reset();panel.hidden=true;point=null;}
function open(){
 close();point=window.MonitorMap?.inpeCenter?.();panel.hidden=false;window.MonitorMap?.closeStationMenu?.();
 if(point){point={lat:Number(point.lat.toFixed(3)),lon:Number(point.lon.toFixed(3))};$('models-point').textContent='Ponto escolhido: '+point.lat+', '+point.lon;}
 else $('models-point').textContent='Mapa ainda não disponível.';
 status.textContent='Escolha uma consulta. Para mudar o ponto, feche o painel e mova o mapa.';
 panel.scrollIntoView({block:'start'});
}
async function fetchRow(p,kind,signal){
 const r=await fetch(kind==='profile'?profileUrl(p):forecastUrl(p,kind),{signal,credentials:'omit',redirect:'error',headers:{Accept:'application/json'}});
 if(!r.ok||!r.body||Number(r.headers.get('content-length')||0)>MAX)throw Error('Resposta indisponível');
 const reader=r.body.getReader(),parts=[];let size=0;
 try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>MAX){await reader.cancel();throw Error('Resposta excede limite');}parts.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;for(const p of parts){bytes.set(p,offset);offset+=p.length;}
 return JSON.parse(new TextDecoder().decode(bytes));
}
function spend(n){
 const key='argos-models-query-budget-v1',day=new Date().toISOString().slice(0,10);let record={day,count:0};
 try{const old=JSON.parse(localStorage.getItem(key)||'null');if(old?.day===day&&Number.isSafeInteger(old.count)&&old.count>=0)record=old;}catch{}
 if(sessionCount+n>40||record.count+n>40)throw Error('Limite diário de consultas atingido');
 record.count+=n;sessionCount+=n;try{localStorage.setItem(key,JSON.stringify(record));}catch{}
}
function addLine(parent,text,color){const p=document.createElement('p');p.textContent=text;if(color)p.style.color=color;parent.append(p);}
function series(rows,field){
 if(data.kind==='ensemble'){
  const key=field==='precipitation'?'rain':'temperature';
  return [{label:'P10',color:'#65d9ed',v:rows.map(r=>r[key].p10)},{label:'P50',color:'#ffffff',v:rows.map(r=>r[key].p50)},{label:'P90',color:'#e5bd75',v:rows.map(r=>r[key].p90)}];
 }
 return Object.entries(MODELS).map(([id,label],i)=>({label,color:COLORS[i],v:rows.map(r=>r.models[id]?.[field]??null)}));
}
function draw(rows,field){
 chart.replaceChildren();const lines=series(rows,field),nums=lines.flatMap(s=>s.v).filter(Number.isFinite);
 if(!nums.length){addLine(chart,'Sem valores válidos para esta variável.');return;}
 let lo=Math.min(...nums),hi=Math.max(...nums);if(lo===hi){lo-=1;hi+=1;}
 const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg');svg.setAttribute('viewBox','0 0 320 152');svg.setAttribute('role','img');svg.setAttribute('aria-label','Previsões '+variable.options[variable.selectedIndex].textContent);svg.style.width='100%';svg.style.maxHeight='180px';
 const elem=(tag,attrs)=>{const e=document.createElementNS(ns,tag);for(const [k,v] of Object.entries(attrs))e.setAttribute(k,String(v));svg.append(e);return e;};
 const x=i=>42+i*264/Math.max(1,rows.length-1),y=v=>12+116*(hi-v)/(hi-lo);
 for(let j=0;j<=4;j++){const val=lo+(hi-lo)*j/4,pos=y(val);elem('line',{x1:42,x2:306,y1:pos,y2:pos,stroke:'#ffffff30'});const t=elem('text',{x:38,y:pos+3,'text-anchor':'end',fill:'#b7bdc5','font-size':9});t.textContent=fmt(val);}
 for(const line of lines){
  let prev=null;line.v.forEach((v,i)=>{if(!Number.isFinite(v)){prev=null;return;}const p=[x(i),y(v)];if(prev)elem('line',{x1:prev[0],y1:prev[1],x2:p[0],y2:p[1],stroke:line.color,'stroke-width':2});elem('circle',{cx:p[0],cy:p[1],r:1.7,fill:line.color});prev=p;});
 }
 for(const i of new Set([0,Math.floor((rows.length-1)/2),rows.length-1])){const t=elem('text',{x:x(i),y:145,'text-anchor':i===0?'start':i===rows.length-1?'end':'middle',fill:'#b7bdc5','font-size':9});t.textContent=br(rows[i].time);}
 chart.append(svg);const legend=document.createElement('div');for(const l of lines){const span=document.createElement('span');span.textContent='● '+l.label+'  ';span.style.color=l.color;legend.append(span);}chart.append(legend);
}
function drawProfile(row){
 chart.replaceChildren();if(!row||!row.levels.length){addLine(chart,'Sem níveis atmosféricos válidos.');return;}
 const levels=row.levels,ns='http://www.w3.org/2000/svg';
 function make(label,w,h){
  const title=document.createElement('strong');title.textContent=label;chart.append(title);
  const svg=document.createElementNS(ns,'svg');svg.setAttribute('viewBox','0 0 '+w+' '+h);svg.setAttribute('role','img');svg.setAttribute('aria-label',label);svg.style.width='100%';svg.style.maxHeight='290px';chart.append(svg);
  return (tag,attrs,text)=>{const e=document.createElementNS(ns,tag);for(const [k,v] of Object.entries(attrs))e.setAttribute(k,String(v));if(text!==undefined)e.textContent=text;svg.append(e);return e;};
 }
 const ts=levels.flatMap(l=>[l.temperatureC,l.dewPointApproxC]).filter(Number.isFinite);
 const lo=Math.floor(Math.min(-20,...ts)/10)*10,hi=Math.max(lo+20,Math.ceil(Math.max(20,...ts)/10)*10);
 const x=t=>48+(t-lo)/(hi-lo)*250,y=p=>16+210*Math.log(p/250)/Math.log(1000/250);
 const e=make('Perfil de temperatura × pressão (log hPa)',320,252);
 for(const p of [1000,925,850,700,500,300,250]){
  e('line',{x1:48,x2:298,y1:y(p),y2:y(p),stroke:'#ffffff30'});e('text',{x:43,y:y(p)+3,'text-anchor':'end',fill:'#b7bdc5','font-size':10},p);
 }
 const step=hi-lo>100?20:10;
 for(let t=lo;t<=hi;t+=step){e('line',{x1:x(t),x2:x(t),y1:16,y2:226,stroke:'#ffffff20'});e('text',{x:x(t),y:243,'text-anchor':'middle',fill:'#b7bdc5','font-size':10},t+'°');}
 for(const [field,color] of [['temperatureC','#ef826c'],['dewPointApproxC','#73e1a3']]){
  let prev=null;for(const l of levels){const v=l[field];if(!Number.isFinite(v)){prev=null;continue;}const pt=[x(v),y(l.pressureHpa)];if(prev)e('line',{x1:prev[0],y1:prev[1],x2:pt[0],y2:pt[1],stroke:color,'stroke-width':2.2});e('circle',{cx:pt[0],cy:pt[1],r:2.8,fill:color});prev=pt;}
 }
 addLine(chart,'● Temperatura','#ef826c');addLine(chart,'● Orvalho aproximado (Magnus; lacunas onde indisponível)','#73e1a3');
 const vectors=levels.map(l=>({p:l.pressureHpa,vec:windVector(l.windKmh,l.directionDeg)}));
 const valid=vectors.filter(v=>v.vec);
 if(!valid.length){addLine(chart,'Hodógrafo indisponível.');return;}
 const max=Math.max(10,Math.ceil(Math.max(...valid.map(v=>Math.hypot(v.vec.u,v.vec.v)))/10)*10);
 const xx=u=>160+u/max*112,yy=v=>130-v/max*112;
 const h=make('Hodógrafo GFS · componentes u/v (m/s)',320,264);
 for(let r=max/2;r<=max;r+=max/2){h('circle',{cx:160,cy:130,r:r/max*112,fill:'none',stroke:'#ffffff35'});h('text',{x:160+r/max*112-2,y:125,'text-anchor':'end',fill:'#b7bdc5','font-size':10},fmt(r));}
 h('line',{x1:42,x2:278,y1:130,y2:130,stroke:'#ffffff60'});h('line',{x1:160,x2:160,y1:12,y2:248,stroke:'#ffffff60'});
 h('text',{x:285,y:134,fill:'#b7bdc5','font-size':10},'u E');h('text',{x:164,y:12,fill:'#b7bdc5','font-size':10},'v N');
 let prev=null;
 vectors.forEach((v,i)=>{if(!v.vec){prev=null;return;}const pt=[xx(v.vec.u),yy(v.vec.v)],color=['#65d9ed','#73e1a3','#e5bd75','#ff996f','#ee7bad','#b5a0ff','#b9dcff'][i%7];if(prev)h('line',{x1:prev[0],y1:prev[1],x2:pt[0],y2:pt[1],stroke:color,'stroke-width':2.2});h('circle',{cx:pt[0],cy:pt[1],r:3.5,fill:color});h('text',{x:pt[0]+5,y:pt[1]-5,fill:color,'font-size':10},v.p);prev=pt;});
 addLine(chart,'Níveis identificados em hPa. Vetores previstos, não direção de deslocamento da tempestade.');
}
function currentRows(){return data?.rows.filter(r=>r.from>=Date.now())??[];}
function renderValues(){
 cancelAi();values.replaceChildren();const rows=currentRows(),row=rows.find(r=>String(r.time)===hour.value);const box=$('models-explain'),content=$('models-explain-content');content.replaceChildren();box.hidden=true;if(!row)return;
 const explanation=explainForecast(data,row.time,variable.value);if(explanation){box.hidden=false;addLine(content,explanation.source+' · '+br(explanation.validAt)+' BRT');for(const line of [...explanation.lines,...explanation.notes])addLine(content,line);aiButton.disabled=explanation.items.length<2;}
 if(data.kind==='profile'){
  drawProfile(row);
  addLine(values,'Perfil previsto GFS · '+br(row.time)+' BRT');
  addLine(values,'CAPE '+fmt(row.cape,'J/kg')+' · CIN '+fmt(row.cin,'J/kg')+' · LI '+fmt(row.liftedIndex));
  const sh=row.shear850500;addLine(values,sh?'Cisalhamento 850–500 hPa: '+fmt(sh.speedMs,'m/s')+' · camada '+fmt(sh.depthM,'m'):'Cisalhamento 850–500 hPa indisponível.');
  addLine(values,'Pressão de superfície '+fmt(row.surfacePressure,'hPa')+' · não equivale a sondagem observada nem a cisalhamento 0–6 km AGL.');
  for(const l of row.levels)addLine(values,l.pressureHpa+' hPa · '+fmt(l.heightM,'m')+' · T '+fmt(l.temperatureC,'°C')+' · Td aprox. '+fmt(l.dewPointApproxC,'°C')+' · UR '+fmt(l.relativeHumidity,'%')+' · vento '+fmt(l.windKmh,'km/h')+' / '+fmt(l.directionDeg,'°'));
  return;
 }
 const field=variable.value,unit=SURFACE_FIELDS[field][0];
 if(field==='precipitation')addLine(values,'Intervalo: '+br(row.from)+' → '+br(row.time)+' BRT');
 if(data.kind==='ensemble'){
  const s=field==='precipitation'?row.rain:row.temperature;
  addLine(values,s.available+'/'+s.expected+' membros válidos');
  addLine(values,'P10 '+fmt(s.p10,unit)+' · mediana '+fmt(s.p50,unit)+' · P90 '+fmt(s.p90,unit));
  if(s.exceedance)addLine(values,s.exceedance.count+'/'+s.expected+' membros com ≥ '+s.exceedance.threshold+' mm na hora (não calibrado)');
  if(field==='precipitation'){
   const a=data.accumulation,summary=a.summary;
   if(a.from>=Date.now()){addLine(values,'Acumulado '+a.hours+' h · '+br(a.from)+' → '+br(a.to)+' BRT');addLine(values,summary.available+'/'+summary.expected+' membros completos · mediana '+fmt(summary.p50,'mm')+' · P10–P90 '+fmt(summary.p10,'mm')+' a '+fmt(summary.p90,'mm'));if(summary.exceedance)addLine(values,summary.exceedance.count+'/'+summary.expected+' membros com ≥10 mm no intervalo.');}
   else addLine(values,'Janela acumulada já começou. Consulte novamente para recalcular.');
  }
 }else Object.entries(MODELS).forEach(([id,label],i)=>addLine(values,label+' · '+fmt(row.models[id]?.[field],unit),COLORS[i]));
}
function render(){
 if(!data)return;const rows=currentRows(),previous=hour.value;
 if(!rows.length||Date.now()-data.queriedAt>=TTL){reset();status.textContent='Consulta expirada. Consulte novamente.';return;}
 $('models-variable-label').hidden=data.kind==='profile';
 for(const option of variable.options)option.disabled=data.kind==='ensemble'&&!['temperature_2m','precipitation'].includes(option.value);
 if(variable.selectedOptions[0]?.disabled)variable.value='temperature_2m';
 hour.replaceChildren();for(const row of rows){const o=document.createElement('option');o.value=String(row.time);o.textContent=br(row.time);hour.append(o);}hour.disabled=false;if(rows.some(r=>String(r.time)===previous))hour.value=previous;
 if(data.kind!=='profile')draw(rows,variable.value);renderValues();clearTimeout(timer);
 timer=setTimeout(()=>render(),Math.max(10,Math.min(data.queriedAt+TTL-Date.now(),rows[0].from-Date.now()+1)));
}
async function load(kind){
 if(!point||panel.hidden||controller)return;
 const key=kind+':'+point.lat+','+point.lon,now=Date.now(),cached=CACHE.get(key);
 if(cached&&now-cached.queriedAt<TTL){data=cached;status.textContent='Consulta em cache · '+br(data.queriedAt)+' BRT';render();return;}
 if(now-lastAttempt<15000){status.textContent='Aguarde 15 segundos antes de nova consulta.';return;}
 try{spend(kind==='comparison'?3:kind==='profile'?4:1);}catch(e){status.textContent=e.message;return;}
 lastAttempt=now;reset();const c=new AbortController(),ticket=++serial,p={...point};controller=c;compare.disabled=true;ensemble.disabled=true;profile.disabled=true;status.textContent='Consultando Open-Meteo…';
 const timeout=setTimeout(()=>c.abort(),25000);
 try{
  let result;
  if(kind==='ensemble'){const row=await fetchRow(p,'ensemble',c.signal);result={...normalizeEnsemble(row,p,now),kind,queriedAt:now};}
  else if(kind==='profile'){const row=await fetchRow(p,'profile',c.signal);result={...normalizeProfile(row,p,now),kind,queriedAt:now};}
  else{const outcomes=await Promise.allSettled(Object.keys(MODELS).map(async id=>normalizeSurface(await fetchRow(p,id,c.signal),p,id,now)));const models=outcomes.flatMap(x=>x.status==='fulfilled'?[x.value]:[]);if(!models.length)throw Error('Nenhum modelo disponível');result={kind,rows:compareSurface(models),queriedAt:now,count:models.length};}
  if(ticket!==serial||panel.hidden)return;
  data=result;CACHE.set(key,result);while(CACHE.size>6)CACHE.delete(CACHE.keys().next().value);
  status.textContent=(kind==='ensemble'?'GEFS · 31 membros esperados':kind==='profile'?'GFS · perfil vertical previsto':result.count+'/3 modelos disponíveis')+' · consulta '+br(now)+' BRT';render();
  if(result.rows.length)window.dispatchEvent(new CustomEvent('argos-meteo-history',{detail:{kind:'forecast',product:kind,time:now,from:result.rows[0].from,to:result.rows.at(-1).time,count:kind==='comparison'?result.count:null}}));
 }catch(e){if(ticket===serial&&!panel.hidden){reset();status.textContent='Previsão indisponível: '+String(e.message).slice(0,130);}}
 finally{clearTimeout(timeout);if(controller===c){controller=null;compare.disabled=false;ensemble.disabled=false;profile.disabled=false;}}
}
aiButton.addEventListener('click',async()=>{
 if(aiController||!data||panel.hidden)return;
 const explanation=explainForecast(data,Number(hour.value),variable.value),req=explanation&&categoryRequest(data.kind,explanation.items.map(i=>i.id));
 if(!req||req.ids.length<2)return;
 const ticket=++aiTicket,c=new AbortController();aiController=c;aiButton.disabled=true;aiStatus.textContent='Consultando ordem editorial…';
 const timeout=setTimeout(()=>c.abort(),19000);
 try{
  const query=new URLSearchParams({kind:req.kind,ids:req.ids.join(',')});
  const r=await fetch('https://black-sky-9ba0.terrestre.workers.dev/mobile-meteo-ai-order?'+query,{signal:c.signal,credentials:'omit',redirect:'error'});
  if(!r.ok)throw Error('unavailable');
  const text=await r.text();if(text.length>1024)throw Error('size');
  const result=JSON.parse(text);
  const latest=data&&explainForecast(data,Number(hour.value),variable.value);
  if(ticket!==aiTicket||panel.hidden||!latest||latest.validAt!==explanation.validAt)return;
  const order=result.policy===NATIONAL_AI_POLICY&&result.kind===req.kind&&['gemini','workers-ai'].includes(result.mode)&&validateCategoryOrder(req,result.ids);
  if(!order)throw Error('local');
  const lines=orderVerifiedLines(req.kind,latest.items,order);if(!lines)throw Error('invalid');
  const content=$('models-explain-content');content.replaceChildren();addLine(content,latest.source+' · '+br(latest.validAt)+' BRT');for(const line of [...lines,...latest.notes])addLine(content,line);
  aiStatus.textContent='Ordem editorial: '+(result.mode==='gemini'?'Gemini':'Cloudflare')+' · valores e análise continuam locais.';
 }catch{if(ticket===aiTicket&&!panel.hidden)aiStatus.textContent='IA indisponível ou limite gratuito; análise local preservada.';}
 finally{clearTimeout(timeout);if(aiController===c){aiController=null;aiButton.disabled=false;}}
});
$('models-toggle').addEventListener('click',open);$('models-close').addEventListener('click',close);compare.addEventListener('click',()=>load('comparison'));ensemble.addEventListener('click',()=>load('ensemble'));profile.addEventListener('click',()=>load('profile'));variable.addEventListener('change',render);hour.addEventListener('change',renderValues);window.addEventListener('argos-models-pause',close);
