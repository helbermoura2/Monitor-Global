import {parseCemadenPayload,normalizeRainGauges,MAX_CEMADEN_BYTES,MAX_CEMADEN_AGE} from './phone-rain-gauges.mjs';
import {normalizeInmetCatalog,normalizeMetar,stationFeatures,METAR_IDS,MAX_METAR_AGE} from './phone-stations-model.mjs';
const $=id=>document.getElementById(id),panel=$('stations-readout'),status=$('stations-status'),detail=$('stations-detail'),refresh=$('stations-refresh'),source=$('stations-source'),legend=$('stations-legend'),note=$('stations-note');
const MAX=1024*1024;let controller=null,serial=0,enabled=false,stations=new Map(),expiry=0;
const cache=new Map(),attempts=new Map(),clock=ms=>new Date(ms).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
function cancel(){serial++;controller?.abort();controller=null;refresh.disabled=false;clearTimeout(expiry);}
function clearLayer(){detail.hidden=true;detail.replaceChildren();stations.clear();window.MonitorMap?.clearStations?.();}
function clear(){enabled=false;cancel();panel.hidden=true;clearLayer();}
async function read(url,signal,parser=JSON.parse,max=MAX){
 const r=await fetch(url,{signal,credentials:'omit',redirect:'error',headers:{Accept:'application/json'}});
 if(!r.ok||!r.body||Number(r.headers.get('content-length')||0)>max)throw Error('Fonte indisponível');
 const reader=r.body.getReader(),parts=[];let size=0;
 try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>max){await reader.cancel();throw Error('Resposta excede o limite');}parts.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let off=0;for(const p of parts){bytes.set(p,off);off+=p.length;}
 return parser(new TextDecoder().decode(bytes));
}
function show(data,kind){
 clearTimeout(expiry);clearLayer();
 const now=Date.now();
 if(kind==='cemaden'&&(data.snapshotAt>now+60000||now-data.snapshotAt>=MAX_CEMADEN_AGE)){status.textContent='Arquivo de chuva expirado. Atualize para consultar novamente.';return;}
 const items=kind==='metar'?data.items.filter(s=>s.observedAt<=now+60000&&now-s.observedAt<MAX_METAR_AGE):data.items;
 if(!items.length){status.textContent='Nenhuma observação recente disponível. Consulte novamente.';return;}
 stations=new Map(items.map(s=>[s.id,s]));
 if(!window.MonitorMap?.showStations?.(stationFeatures(items,[-75,-35,-28,6])))throw Error('Mapa ainda indisponível');
 if(kind==='metar'){
  status.textContent=items.length+'/'+METAR_IDS.length+' aeroportos · observações de até 2 h · consulta '+clock(data.at);
  expiry=setTimeout(()=>{if(enabled&&source.value==='metar')show(data,kind);},Math.max(1,Math.min(...items.map(s=>s.observedAt+MAX_METAR_AGE))-now+1));
 }else if(kind==='cemaden'){
  const available=items.filter(s=>s.rain24Mm!==null).length;
  status.textContent=items.length+' pluviômetros · '+available+' com acumulado · arquivo '+clock(data.snapshotAt);
  expiry=setTimeout(()=>{if(enabled&&source.value==='cemaden'){clearLayer();status.textContent='Arquivo de chuva expirado. Atualize para consultar novamente.';}},Math.max(1,data.snapshotAt+MAX_CEMADEN_AGE-now));
 }else{
  const automatic=items.filter(s=>s.kind==='automatic').length;
  status.textContent=automatic+' automáticas · '+(items.length-automatic)+' convencionais · '+(data.partial?'catálogo parcial · ':'')+'consulta '+clock(data.at)+' · sem medições';
 }
}
function appearance(){
 const metar=source.value==='metar';
 if(source.value==='cemaden'){
  legend.replaceChildren();for(const [color,label] of [['#7d8795','Sem dado'],['#b4d8e8','0 mm'],['#48cae4','0–10 mm (exclui zero e 10)'],['#69d17c','10–<30 mm'],['#f0b84b','30–<60 mm'],['#ef6666','≥60 mm']]){const el=document.createElement('span');el.style.color=color;el.textContent='● '+label+'  ';legend.append(el);}legend.style.color='';note.textContent='CEMADEN · acumulado bruto de 24 h em mm; cores são faixas de visualização, não alertas. Horário do arquivo, não da medição individual.';return;
 }
 legend.textContent=metar?'● Verde · aeroportos METAR':'● Azul · automáticas · ● Dourado · convencionais';
 legend.style.color=metar?'#73e1a3':'';
 note.textContent=metar?'NOAA Aviation Weather Center · observações aeroportuárias, não previsão nem pluviometria.':'Localização cadastral. Não representa temperatura ou chuva atual.';
}
async function load(){
 if(!enabled||controller)return;
 const kind=source.value,now=Date.now(),saved=cache.get(kind),ttl=kind==='inmet'?60*60000:5*60000;
 if(saved&&now-saved.at<ttl&&(kind!=='cemaden'||now-saved.snapshotAt<MAX_CEMADEN_AGE)){try{show(saved,kind);}catch(e){status.textContent=e.message;}return;}
 if(now-(attempts.get(kind)||0)<30000){status.textContent='Nova consulta disponível após 30 segundos.';return;}
 attempts.set(kind,now);const c=new AbortController(),ticket=++serial;controller=c;refresh.disabled=true;status.textContent='Consultando '+(kind==='metar'?'METAR…':kind==='cemaden'?'pluviômetros CEMADEN…':'catálogo INMET…');clearLayer();
 const timer=setTimeout(()=>c.abort(),20000);
 try{
  let data;
  if(kind==='metar'){
   const raw=await read('https://black-sky-9ba0.terrestre.workers.dev/metar-observed?ids='+METAR_IDS.join(',')+'&format=mobile-v1',c.signal);
   if(raw?.version!=='mobile-v1'||raw.source!=='NOAA Aviation Weather Center')throw Error('Serviço de observações móvel ainda indisponível');
   data={items:normalizeMetar(raw.reports),at:Date.now(),partial:false};
  }else if(kind==='cemaden'){
   const raw=await read('https://black-sky-9ba0.terrestre.workers.dev/mobile-pluviometers',c.signal,parseCemadenPayload,MAX_CEMADEN_BYTES);
   data={...normalizeRainGauges(raw),at:Date.now(),partial:false};
  }else{
   const outcomes=await Promise.allSettled(['T','M'].map(async type=>normalizeInmetCatalog(await read('https://apitempo.inmet.gov.br/estacoes/'+type,c.signal),type)));
   data={items:outcomes.flatMap(x=>x.status==='fulfilled'?x.value:[]),at:Date.now(),partial:outcomes.some(x=>x.status==='rejected')};
  }
  if(ticket!==serial||!enabled||source.value!==kind)return;
  if(!data.items.length)throw Error('Nenhum dado recente confirmado');
  cache.set(kind,data);show(data,kind);
 }catch(e){if(ticket===serial&&enabled){clearLayer();status.textContent=(kind==='metar'?'METAR':kind==='cemaden'?'CEMADEN':'INMET')+': '+String(e.message).slice(0,160)+'. Nenhuma medição inferida.';}}
 finally{clearTimeout(timer);if(controller===c){controller=null;refresh.disabled=false;}}
}
function open(){if(enabled){clear();return;}enabled=true;panel.hidden=false;window.MonitorMap?.closeStationMenu?.();appearance();load();document.getElementById('map-context')?.scrollIntoView({block:'start'});}
$('stations-toggle').addEventListener('click',open);$('stations-close').addEventListener('click',clear);refresh.addEventListener('click',load);
source.addEventListener('change',()=>{cancel();clearLayer();appearance();load();});
window.addEventListener('argos-stations-pause',clear);
window.addEventListener('argos-station-select',e=>{
 if(!enabled)return;const s=stations.get(e.detail);if(!s)return;
 if(s.kind==='airport'&&Date.now()-s.observedAt>=MAX_METAR_AGE){const saved=cache.get('metar');if(saved)show(saved,'metar');return;}
 detail.replaceChildren();const title=document.createElement('strong'),text=document.createElement('p'),foot=document.createElement('small');
 title.textContent=s.name+' · '+(s.uf?s.uf+' · ':'')+s.code;
 if(s.kind==='airport'){
  const m=s.measurements,fmt=(n,unit)=>n===null?'não informado':n.toLocaleString('pt-BR',{maximumFractionDigits:1})+' '+unit;
  text.textContent='Observado '+clock(s.observedAt)+' · Temperatura '+fmt(m.temperatureC,'°C')+' · Orvalho '+fmt(m.dewPointC,'°C')+' · Vento '+fmt(m.windKmh,'km/h')+' · Direção '+fmt(m.windDirectionDeg,'°')+' · Rajada '+fmt(m.gustKmh,'km/h')+' · QNH '+fmt(m.pressureSeaLevelHpa,'hPa');
  const raw=document.createElement('p');raw.textContent=s.raw;foot.textContent='Fonte: NOAA AWC · '+(s.quality==='provider_qc_zero'?'QC sem marcação':'qualidade não confirmada')+' · chuva acumulada não informada.';detail.append(title,text,raw,foot);
 }else if(s.kind==='rain_gauge'){
  text.textContent=s.city+' · '+(s.rain24Mm===null?'Sem dado de chuva':'Acumulado 24 h: '+s.rain24Mm.toLocaleString('pt-BR',{maximumFractionDigits:2})+' mm')+' · arquivo '+clock(s.snapshotAt);
  foot.textContent='Fonte: CEMADEN · dados brutos, sujeitos a inconsistências. Horário individual da medição não informado. Não representa alerta oficial.';detail.append(title,text,foot);
 }else{
  text.textContent=(s.kind==='automatic'?'Automática':'Convencional')+' · situação no cadastro: operante · '+s.lat.toFixed(4)+', '+s.lon.toFixed(4)+(s.altitudeM===null?'':' · '+Math.round(s.altitudeM)+' m');
  foot.textContent='Fonte: INMET. Medições recentes não disponíveis nesta camada; chuva e temperatura não informadas.';detail.append(title,text,foot);
 }
 detail.hidden=false;detail.scrollIntoView({block:'nearest'});
});
