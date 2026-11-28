import {MODELS,SURFACE_FIELDS,HOUR,forecastUrl,normalizeSurface,normalizeEnsemble,compareSurface} from './phone-models-advanced.mjs';
const $=id=>document.getElementById(id),panel=$('models-panel'),status=$('models-status'),variable=$('models-variable'),hour=$('models-hour'),chart=$('models-chart'),values=$('models-values'),compare=$('models-compare'),ensemble=$('models-ensemble');
const MAX=512*1024,TTL=10*60000,COLORS=['#65d9ed','#e5bd75','#73e1a3'],CACHE=new Map();
let point=null,controller=null,serial=0,data=null,lastAttempt=0,timer=0,sessionCount=0;
const fmt=(x,unit='')=>Number.isFinite(x)?x.toLocaleString('pt-BR',{maximumFractionDigits:2})+(unit?' '+unit:''):'—';
const br=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'});
function reset(){data=null;chart.replaceChildren();values.replaceChildren();hour.replaceChildren();hour.disabled=true;clearTimeout(timer);}
function cancel(){serial++;controller?.abort();controller=null;compare.disabled=false;ensemble.disabled=false;clearTimeout(timer);}
function close(){cancel();reset();panel.hidden=true;point=null;}
function open(){
 close();point=window.MonitorMap?.inpeCenter?.();panel.hidden=false;window.MonitorMap?.closeStationMenu?.();
 if(point){point={lat:Number(point.lat.toFixed(3)),lon:Number(point.lon.toFixed(3))};$('models-point').textContent='Ponto escolhido: '+point.lat+', '+point.lon;}
 else $('models-point').textContent='Mapa ainda não disponível.';
 status.textContent='Escolha uma consulta. Para mudar o ponto, feche o painel e mova o mapa.';
 panel.scrollIntoView({block:'start'});
}
async function fetchRow(p,kind,signal){
 const r=await fetch(forecastUrl(p,kind),{signal,credentials:'omit',redirect:'error',headers:{Accept:'application/json'}});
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
function currentRows(){return data?.rows.filter(r=>r.from>=Date.now())??[];}
function renderValues(){
 values.replaceChildren();const rows=currentRows(),row=rows.find(r=>String(r.time)===hour.value);if(!row)return;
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
 for(const option of variable.options)option.disabled=data.kind==='ensemble'&&!['temperature_2m','precipitation'].includes(option.value);
 if(variable.selectedOptions[0]?.disabled)variable.value='temperature_2m';
 hour.replaceChildren();for(const row of rows){const o=document.createElement('option');o.value=String(row.time);o.textContent=br(row.time);hour.append(o);}hour.disabled=false;if(rows.some(r=>String(r.time)===previous))hour.value=previous;
 draw(rows,variable.value);renderValues();clearTimeout(timer);
 timer=setTimeout(()=>render(),Math.max(10,Math.min(data.queriedAt+TTL-Date.now(),rows[0].from-Date.now()+1)));
}
async function load(kind){
 if(!point||panel.hidden||controller)return;
 const key=kind+':'+point.lat+','+point.lon,now=Date.now(),cached=CACHE.get(key);
 if(cached&&now-cached.queriedAt<TTL){data=cached;status.textContent='Consulta em cache · '+br(data.queriedAt)+' BRT';render();return;}
 if(now-lastAttempt<15000){status.textContent='Aguarde 15 segundos antes de nova consulta.';return;}
 try{spend(kind==='ensemble'?1:3);}catch(e){status.textContent=e.message;return;}
 lastAttempt=now;reset();const c=new AbortController(),ticket=++serial,p={...point};controller=c;compare.disabled=true;ensemble.disabled=true;status.textContent='Consultando Open-Meteo…';
 const timeout=setTimeout(()=>c.abort(),25000);
 try{
  let result;
  if(kind==='ensemble'){const row=await fetchRow(p,'ensemble',c.signal);result={...normalizeEnsemble(row,p,now),kind,queriedAt:now};}
  else{const outcomes=await Promise.allSettled(Object.keys(MODELS).map(async id=>normalizeSurface(await fetchRow(p,id,c.signal),p,id,now)));const models=outcomes.flatMap(x=>x.status==='fulfilled'?[x.value]:[]);if(!models.length)throw Error('Nenhum modelo disponível');result={kind,rows:compareSurface(models),queriedAt:now,count:models.length};}
  if(ticket!==serial||panel.hidden)return;
  data=result;CACHE.set(key,result);while(CACHE.size>6)CACHE.delete(CACHE.keys().next().value);
  status.textContent=(kind==='ensemble'?'GEFS · 31 membros esperados':result.count+'/3 modelos disponíveis')+' · consulta '+br(now)+' BRT';render();
 }catch(e){if(ticket===serial&&!panel.hidden){reset();status.textContent='Previsão indisponível: '+String(e.message).slice(0,130);}}
 finally{clearTimeout(timeout);if(controller===c){controller=null;compare.disabled=false;ensemble.disabled=false;}}
}
$('models-toggle').addEventListener('click',open);$('models-close').addEventListener('click',close);compare.addEventListener('click',()=>load('comparison'));ensemble.addEventListener('click',()=>load('ensemble'));variable.addEventListener('change',render);hour.addEventListener('change',renderValues);window.addEventListener('argos-models-pause',close);
