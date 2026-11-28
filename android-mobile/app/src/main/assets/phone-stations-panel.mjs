import {normalizeInmetCatalog,stationFeatures} from './phone-stations-model.mjs';
const $=id=>document.getElementById(id),panel=$('stations-readout'),status=$('stations-status'),detail=$('stations-detail'),refresh=$('stations-refresh');
const TTL=60*60000,MAX=1024*1024;let controller=null,serial=0,saved=null,enabled=false,lastAttempt=0,stations=new Map();
function cancel(){serial++;controller?.abort();controller=null;refresh.disabled=false;}
function clear(){enabled=false;cancel();panel.hidden=true;detail.hidden=true;detail.replaceChildren();window.MonitorMap?.clearStations?.();}
async function read(type,signal){
 const r=await fetch('https://apitempo.inmet.gov.br/estacoes/'+type,{signal,credentials:'omit',redirect:'error',headers:{Accept:'application/json'}});
 if(!r.ok||!r.body||Number(r.headers.get('content-length')||0)>MAX)throw Error('Catálogo indisponível');
 const reader=r.body.getReader(),parts=[];let size=0;
 try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>MAX){await reader.cancel();throw Error('Catálogo excede o limite');}parts.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let off=0;for(const p of parts){bytes.set(p,off);off+=p.length;}
 return normalizeInmetCatalog(JSON.parse(new TextDecoder().decode(bytes)),type);
}
function show(data){
 stations=new Map(data.items.map(s=>[s.id,s]));detail.hidden=true;detail.replaceChildren();
 const geo=stationFeatures(data.items,[-75,-35,-28,6]);
 if(!window.MonitorMap?.showStations?.(geo))throw Error('Mapa ainda indisponível');
 const automatic=data.items.filter(s=>s.kind==='automatic').length,conventional=data.items.length-automatic;
 status.textContent=automatic+' automáticas · '+conventional+' convencionais · '+(data.partial?'catálogo parcial · ':'')+'consulta '+new Date(data.at).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT · sem medições';
}
async function load(force=false){
 if(!enabled||controller)return;const now=Date.now();
 if(saved&&now-saved.at<TTL){try{show(saved);}catch(e){status.textContent=e.message;}return;}
 if(now-lastAttempt<30000){status.textContent='Nova consulta disponível após 30 segundos.';return;}
 lastAttempt=now;const c=new AbortController(),ticket=++serial;controller=c;refresh.disabled=true;status.textContent='Consultando catálogo INMET…';
 window.MonitorMap?.clearStations?.();detail.hidden=true;
 const timer=setTimeout(()=>c.abort(),20000);
 try{
  const outcomes=await Promise.allSettled([read('T',c.signal),read('M',c.signal)]);
  if(ticket!==serial||!enabled)return;
  const items=outcomes.flatMap(x=>x.status==='fulfilled'?x.value:[]);
  if(!items.length)throw Error('Nenhuma estação confirmada nesta consulta');
  const data={items,at:Date.now(),partial:outcomes.some(x=>x.status==='rejected')};
  saved=data;show(data);
 }catch(e){if(ticket===serial&&enabled){window.MonitorMap?.clearStations?.();status.textContent='INMET: '+String(e.message).slice(0,160)+'. Nenhuma medição inferida.';}}
 finally{clearTimeout(timer);if(controller===c){controller=null;refresh.disabled=false;}}
}
function open(){
 if(enabled){clear();return;}
 enabled=true;panel.hidden=false;window.MonitorMap?.closeStationMenu?.();load();
}
$('stations-toggle').addEventListener('click',open);$('stations-close').addEventListener('click',clear);refresh.addEventListener('click',()=>load(true));
window.addEventListener('argos-stations-pause',clear);
window.addEventListener('argos-station-select',e=>{
 if(!enabled)return;const s=stations.get(e.detail);if(!s)return;
 detail.replaceChildren();const title=document.createElement('strong');title.textContent=s.name+' · '+s.uf+' · '+s.code;
 const text=document.createElement('p');text.textContent=(s.kind==='automatic'?'Automática':'Convencional')+' · situação no cadastro: operante · '+s.lat.toFixed(4)+', '+s.lon.toFixed(4)+(s.altitudeM===null?'':' · '+Math.round(s.altitudeM)+' m');
 const note=document.createElement('small');note.textContent='Fonte: INMET. Medições recentes não disponíveis nesta camada; chuva e temperatura não informadas.';
 detail.append(title,text,note);detail.hidden=false;detail.scrollIntoView({block:'nearest'});
});
