import {scanRainViewer} from './rainviewer-storm-tracker.mjs';
import {discover} from './inpe-radar-catalog.mjs';
import {regionBounds,describeRadar} from './inpe-radar-panel-model.mjs';
import {availableLevels,selectCappi,fetchCappi,officialCappiUrl,MAX_AGE} from './inpe-radar-layer-model.mjs';
import {DBZ_PALETTE} from './inpe-radar-grid.mjs';
import {selectTrackingPair,track,observedFeatures,experimentalCandidates} from './phone-storm-tracker.mjs';
const $=id=>document.getElementById(id);
const panel=$('inpe-catalog'),status=$('inpe-catalog-status'),results=$('inpe-catalog-results'),search=$('inpe-catalog-search');
let controller=null,serial=0,lastAttempt=0,cache=new Map(),day='',used=0,worker=null,abortDecode=null,savedFile=null,expiry=0,renderCount=0;
const movementCount=count=>count===1?'1 deslocamento':count+' deslocamentos';
const trackerHeading=(provider,count)=>'Storm Tracker · '+provider+' · '+movementCount(count);
const clock=ms=>new Date(ms).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
function cancel(){serial++;controller?.abort();controller=null;abortDecode?.();abortDecode=null;worker?.terminate();worker=null;search.disabled=false;}
function removeLayer(){clearTimeout(expiry);window.MonitorMap?.clearInpe?.();}
function clear(){results.replaceChildren();}
function row(tag,value){const e=document.createElement(tag);e.textContent=value;return e;}
function option(value,label){const o=document.createElement('option');o.value=String(value);o.textContent=label;return o;}
function decode(bytes,selection,ticket){
 return new Promise((resolve,reject)=>{
  const w=new Worker(new URL('./vendor/cappi/inpe-cappi-worker.mjs',import.meta.url),{type:'module'});worker=w;
  const finish=(error,data)=>{clearTimeout(timer);w.terminate();if(worker===w){worker=null;abortDecode=null;}if(error)reject(Error(error));else resolve(data);};
  const timer=setTimeout(()=>finish('Tempo de processamento excedido'),30000);
  abortDecode=()=>finish('Consulta cancelada');
  w.onerror=e=>finish(e.message||'Leitor CAPPI indisponível');
  w.onmessage=({data})=>{if(data.id!==ticket)return;finish(data.error,data);};
  w.postMessage({id:ticket,bytes,product:selection.product,altitude:selection.altitude},[bytes]);
 });
}
async function showFrame(frame,altitude){
 const selected=selectCappi(frame,altitude);if(!selected){status.textContent='Produto indisponível ou observação expirada. Consulte novamente.';return;}
 cancel();removeLayer();const ticket=++serial,c=new AbortController();controller=c;search.disabled=true;
 status.textContent='Baixando e processando refletividade do INPE…';
 let timer=setTimeout(()=>c.abort(),20000);
 try{
  if(savedFile?.href!==selected.href){
   if(renderCount>=12)throw Error('Limite de 12 downloads nesta sessão');
   renderCount++;
   const bytes=await fetchCappi(selected.href,c.signal);
   if(ticket!==serial)return;
   savedFile={href:selected.href,bytes};
  }
  clearTimeout(timer);
  const decoded=await decode(savedFile.bytes.slice(0),selected,ticket);
  if(ticket!==serial||panel.hidden)return;
  if(Date.now()-frame.time>MAX_AGE)throw Error('Observação expirada');
  if(!(decoded.rgba instanceof Uint8ClampedArray)||decoded.rgba.length!==1000000)throw Error('Grade inválida');
  const canvas=document.createElement('canvas');canvas.width=500;canvas.height=500;
  canvas.getContext('2d').putImageData(new ImageData(decoded.rgba,500,500),0,0);
  const label=frame.radar+' · '+(altitude/1000)+' km · '+clock(frame.time)+' · INPE';
  if(!window.MonitorMap?.showInpe?.(canvas.toDataURL('image/png'),decoded.coordinates,label))throw Error('Mapa indisponível');
  window.dispatchEvent(new CustomEvent('argos-meteo-history',{detail:{kind:'radar',product:'CAPPI',radar:frame.radar,owner:frame.owner,time:frame.time,altitude}}));
  status.textContent='Refletividade exibida · '+label;
  expiry=setTimeout(()=>{removeLayer();status.textContent='Observação expirada. Consulte novamente.';},Math.max(0,frame.time+MAX_AGE-Date.now()));
 }catch(e){if(ticket===serial){removeLayer();status.textContent='INPE: '+String(e.message||e).slice(0,160)+'. RainViewer continua disponível.';}}
 finally{clearTimeout(timer);if(controller===c){controller=null;search.disabled=false;}}
}
async function showMotion(frames){
 const pair=selectTrackingPair(frames);
 if(!pair){status.textContent='Storm Tracker: dois quadros comparáveis recentes não disponíveis.';return;}
 const previousUrl=officialCappiUrl(pair.previous.products[pair.product]?.href,pair.product),currentUrl=officialCappiUrl(pair.current.products[pair.product]?.href,pair.product);
 if(!previousUrl||!currentUrl||previousUrl===currentUrl){status.textContent='Storm Tracker: arquivos comparáveis indisponíveis.';return;}
 cancel();removeLayer();const ticket=++serial,c=new AbortController();controller=c;search.disabled=true;
 status.textContent='Storm Tracker: analisando dois quadros observados a 3 km…';
 let timer;
 try{
  const planes=[];
  for(const [frame,href] of [[pair.previous,previousUrl],[pair.current,currentUrl]]){
   if(ticket!==serial||c.signal.aborted||panel.hidden)return;
   if(savedFile?.href!==href){
    if(renderCount>=12)throw Error('Limite de 12 downloads nesta sessão');
    renderCount++;timer=setTimeout(()=>c.abort(),20000);
    const bytes=await fetchCappi(href,c.signal);clearTimeout(timer);
    if(ticket!==serial||c.signal.aborted)return;
    savedFile={href,bytes};
   }
   const decoded=await decode(savedFile.bytes.slice(0),{product:pair.product,altitude:3000},ticket);
   if(ticket!==serial||c.signal.aborted||panel.hidden)return;
   planes.push({...decoded,time:frame.time,radar:frame.radar,owner:frame.owner,product:pair.product,altitude:3000});
  }
  const result=track(planes[0],planes[1]);
  if(result.status!=='ok')throw Error('Quadros sem grade ou horários comparáveis');
  let candidates=result.tracks;
  if(experimentalMode){
   timer=setTimeout(()=>c.abort(),10000);
   const response=await fetch('https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor',
    {signal:c.signal,credentials:'omit',redirect:'error'});
   if(!response.ok)throw Error('Modelo indisponível');
   const text=await response.text();clearTimeout(timer);
   if(ticket!==serial||c.signal.aborted||panel.hidden)return;
   if(text.length>200000)throw Error('Catálogo de modelos inválido');
   candidates=experimentalCandidates(result,JSON.parse(text));
   if(candidates===null)throw Error('Triagem de modelo indisponível ou vencida');
  }
  const features=observedFeatures({...result,tracks:candidates}),current=planes[1];
  if(experimentalMode)for(const feature of features.features){
   feature.properties.experimental=true;
   feature.properties.label='Candidato experimental';
  }
  if(Date.now()-pair.previous.time>MAX_AGE)throw Error('Observações expiradas');
  if(!(current.rgba instanceof Uint8ClampedArray)||current.rgba.length!==1000000)throw Error('Grade inválida');
  const canvas=document.createElement('canvas');canvas.width=canvas.height=500;
  canvas.getContext('2d').putImageData(new ImageData(current.rgba,500,500),0,0);
  const count=features.features.filter(f=>f.geometry.type==='Point').length;
  const label=experimentalMode?
   'Radar INPE + modelo · '+pair.current.radar+' · '+clock(pair.current.time)+' · '+count+' candidato(s) · rotação não verificada':
   'Storm Tracker · '+pair.current.radar+' · '+clock(pair.previous.time)+' → '+clock(pair.current.time)+' · '+count+' deslocamento(s) estimado(s) entre quadros · '+result.unmatched+' núcleo(s) sem associação · não é previsão';
  if(!window.MonitorMap?.showInpe?.(canvas.toDataURL('image/png'),current.coordinates,label,features,'INPE',false,experimentalMode?'Candidatos experimentais · rotação não verificada':trackerHeading('INPE',count)))throw Error('Mapa indisponível');
  window.dispatchEvent(new CustomEvent('argos-meteo-history',{detail:{kind:'radar',product:'Storm Tracker',radar:pair.current.radar,owner:pair.current.owner,time:pair.current.time,previousTime:pair.previous.time,altitude:3000,tracks:count}}));
  status.textContent=label;
  expiry=setTimeout(()=>{removeLayer();status.textContent='Observações expiradas. Consulte novamente.';},Math.max(0,Math.min(pair.previous.time+MAX_AGE,pair.current.time+(experimentalMode?45*60000:MAX_AGE))-Date.now()));
 }catch(e){if(ticket===serial){removeLayer();if(trackingMode&&!experimentalMode)void showRainViewer(searchPoint());else status.textContent=(experimentalMode?'Dados insuficientes: ':'Storm Tracker: ')+String(e.message||e).slice(0,160);}}
 finally{clearTimeout(timer);if(controller===c){controller=null;search.disabled=false;}}
}
function searchPoint(){
 return $('inpe-region').value==='city'?window.MonitorMap?.inpeCity?.():window.MonitorMap?.inpeCenter?.();
}
async function showRainViewer(point=null){
 cancel();removeLayer();const ticket=++serial,c=new AbortController();controller=c;search.disabled=true;
 status.textContent='RainViewer · comparando dois quadros observados'+(point?' na região…':' nas áreas cobertas do Brasil…');
 const timer=setTimeout(()=>c.abort(),30000);
 try{
  const data=await scanRainViewer(point,c.signal);
  if(ticket!==serial||panel.hidden||c.signal.aborted)return;
  const label='Storm Tracker · RainViewer · '+clock(data.previous)+' → '+clock(data.current)+' · '+
   movementCount(data.count)+' · '+data.checked+'/'+data.total+' áreas comparadas';
  if(!window.MonitorMap?.showInpe?.(data.url,data.coordinates,label,data.motion,'RainViewer',!point,trackerHeading('RainViewer',data.count),data.tileTemplate))throw Error('Mapa indisponível');
  status.textContent=label+(data.count?'':' · sem deslocamentos confiáveis nos quadros analisados');
  expiry=setTimeout(()=>{removeLayer();status.textContent='Observações expiradas. Consulte novamente.';},
   Math.max(0,data.previous+MAX_AGE-Date.now()));
 }catch(error){
  if(ticket===serial&&!panel.hidden)status.textContent=c.signal.aborted?'Consulta RainViewer excedeu o tempo disponível.':
   'Storm Tracker · '+String(error.message||error).slice(0,160)+'. Sem conclusão sobre a área.';
 }finally{clearTimeout(timer);if(controller===c){controller=null;search.disabled=false;}}
}
let trackingMode=false,experimentalMode=false;
function display(data){
 clear();const trackable=[];
 for(const radar of data.radars){
  const info=describeRadar(radar);
  if(!info)continue;
  const item=document.createElement('details');
  item.append(row('summary',info.name+' · '+info.owner),row('p','Última observação: '+clock(info.time)),row('p',info.products.join(' · ')),row('small',info.count+' quadros disponíveis no catálogo.'));
  const frames=radar.frames.filter(f=>availableLevels(f).length).reverse();
  if(frames.length){
   const times=document.createElement('select'),levels=document.createElement('select'),button=row('button','Exibir no mapa');
   times.setAttribute('aria-label','Horário da observação');levels.setAttribute('aria-label','Altitude CAPPI');button.type='button';
   frames.forEach((f,i)=>times.append(option(i,clock(f.time))));
   const update=()=>{levels.replaceChildren();for(const h of availableLevels(frames[Number(times.value)]))levels.append(option(h,h/1000+' km'));if([...levels.options].some(o=>o.value==='3000'))levels.value='3000';};
   times.addEventListener('change',update);update();
   button.addEventListener('click',()=>showFrame(frames[Number(times.value)],Number(levels.value)));
   item.append(row('p','Horário e altitude observados'),times,levels,button);
   const motion=row('button',experimentalMode?'Avaliar este radar · experimental':'Storm Tracker · deslocamento observado');motion.type='button';motion.disabled=!selectTrackingPair(radar.frames);motion.addEventListener('click',()=>showMotion(radar.frames));item.append(motion,row('small','Comparação de dois quadros a 3 km. Direção e velocidade estimadas; sem projeção futura ou alerta oficial.'));
   if(!motion.disabled)trackable.push(radar.frames);
   if(trackingMode){item.open=true;for(const control of [times,levels,button])control.hidden=true;}
  }else item.append(row('small','Sem grade NetCDF utilizável nesta consulta; a miniatura não será sobreposta sem georreferenciamento verificado.'));
  if(!trackingMode&&frames.length&&results.children.length===0)item.open=true;
  results.append(item);
 }
 status.textContent=trackingMode?(trackable.length?trackable.length+' radar(es) com pares comparáveis. Escolha um para rastrear.':'Sem pares recentes comparáveis. Isso não indica ausência de tempestade.'):(data.radars.length?data.radars.length+' radares retornados'+(data.partial?' · resultado parcial':''):'Sem radar INPE recente para esta área. Isso não indica ausência de chuva.');
 if(data.expanded)status.textContent+=' · busca regional ampliada';
 if(!data.radars.length&&(data.rejected||data.stale))status.textContent+=' · '+data.rejected+' registros rejeitados, '+data.stale+' antigos.';
 if(trackingMode&&trackable.length===1)void showMotion(trackable[0]);
 if(trackingMode&&!experimentalMode&&!trackable.length)void showRainViewer(searchPoint());
}
async function query(){
 if(controller||panel.hidden)return;
 removeLayer();
 if(trackingMode&&$('inpe-region').value==='brazil'){
  const now=Date.now();
  if(now-lastAttempt<10000){status.textContent='Consulta recente. Aguarde alguns segundos e tente novamente.';return;}
  lastAttempt=now;clear();$('inpe-query-point').textContent='Brasil · cobertura de radar variável';void showRainViewer();return;
 }
 const point=searchPoint();
 const bounds=regionBounds(point);
 if(!bounds){clear();status.textContent='Centralize o mapa em uma região do Brasil.';return;}
 $('inpe-query-point').textContent=point.name||('Centro: '+point.lat.toFixed(2)+', '+point.lon.toFixed(2));
 const now=Date.now(),key=bounds.join(',')+'|'+String(trackingMode),saved=cache.get(key);
 if(saved&&now-saved.at<5*60000){display(saved);return;}
 if(now-lastAttempt<10000){status.textContent='Consulta recente. Aguarde alguns segundos e tente novamente.';return;}
 const today=new Date(now).toISOString().slice(0,10);
 if(day!==today){day=today;used=0;try{const old=JSON.parse(localStorage.getItem('argos-inpe-budget-v1')||'null');if(old?.day===day&&Number.isInteger(old.used)&&old.used>=0)used=old.used;}catch{}}
 if(used>=30){clear();status.textContent='Limite diário de consultas deste aparelho atingido.';return;}
 used++;try{localStorage.setItem('argos-inpe-budget-v1',JSON.stringify({day,used}));}catch{}
 lastAttempt=now;const ticket=++serial,c=new AbortController();controller=c;search.disabled=true;clear();
 status.textContent='Consultando catálogo oficial…';
 const timeout=setTimeout(()=>c.abort(),25000);
 try{
  let data=await discover(bounds,{now,signal:c.signal});
  if(serial!==ticket||panel.hidden)return;
  const needWider=!data.radars.length||(trackingMode&&!data.radars.some(r=>selectTrackingPair(r.frames)));
  if(needWider&&used<30&&!c.signal.aborted){
   used++;try{localStorage.setItem('argos-inpe-budget-v1',JSON.stringify({day,used}));}catch{}
   const wider=regionBounds(point,5);if(wider)try{const alt=await discover(wider,{now,signal:c.signal});if(!data.radars.length||(trackingMode&&alt.radars.some(r=>selectTrackingPair(r.frames))))data={...alt,expanded:true};}catch{}
  }
  if(serial!==ticket||panel.hidden)return;
  cache.set(key,data);if(cache.size>8)cache.delete(cache.keys().next().value);
  display(data);
 }catch{if(serial===ticket&&!panel.hidden){
  if(trackingMode&&!experimentalMode)void showRainViewer(point);
  else status.textContent=experimentalMode?'Dados insuficientes: catálogo INPE indisponível nesta consulta.':'Catálogo INPE indisponível nesta consulta. O RainViewer continua disponível.';
 }}
 finally{clearTimeout(timeout);if(controller===c){controller=null;search.disabled=false;}}
}
function openMode(tracking,experimental=false){
 cancel();removeLayer();clear();trackingMode=tracking;experimentalMode=experimental;
 window.MonitorMap?.closeScientificPanels?.();window.MonitorMap?.openInpeCatalog?.();
 const center=window.MonitorMap?.inpeCenter?.();$('inpe-region').options[0].hidden=!tracking||experimental;
 $('inpe-region').value=experimental?'center':tracking?'brazil':center?.zoom>=5?'center':'city';$('inpe-advanced').open=false;$('inpe-query-point').textContent='';
 $('inpe-panel-title').textContent=experimental?'SUPERCÉLULAS · CANDIDATOS EXPERIMENTAIS':tracking?'STORM TRACKER · BRASIL':'RADARES OFICIAIS · INPE';
 $('inpe-mode-description').textContent=experimental?'Busca núcleos persistentes no radar INPE perto de amostras favoráveis do modelo. Rotação não verificada.':tracking?'Compara dois quadros recentes do mesmo radar. Visão nacional pelo RainViewer; consulte o INPE ao escolher uma região. Direção e velocidade observadas, sem trajetória futura.':'Consulta manual da região central do mapa. Mova o mapa para selecionar outra região.';
 search.textContent='Tentar novamente';
 status.textContent='Buscando observações recentes…';query();
}
$('inpe-catalog-toggle').addEventListener('click',()=>openMode(false));
$('storm-tracker-toggle').addEventListener('click',()=>openMode(true));
$('supercell-radar-toggle')?.addEventListener('click',()=>openMode(true,true));
$('inpe-catalog-close').addEventListener('click',()=>{cancel();removeLayer();panel.hidden=true;window.MonitorMap?.returnToMap?.();});
search.addEventListener('click',query);$('inpe-region').addEventListener('change',()=>{cancel();clear();lastAttempt=0;query();});
window.addEventListener('argos-inpe-pause',()=>{cancel();removeLayer();panel.hidden=true;});

$('inpe-map-return').addEventListener('click',()=>window.MonitorMap?.openInpeCatalog?.());
$('inpe-map-clear').addEventListener('click',()=>{cancel();removeLayer();});
window.addEventListener('argos-inpe-dismiss',()=>{cancel();removeLayer();panel.hidden=true;});
const legend=$('inpe-map-legend');for(const [dbz,color] of DBZ_PALETTE){const chip=row('span',String(dbz));chip.style.borderTop='4px solid '+color;chip.style.padding='2px';legend.append(chip);}
