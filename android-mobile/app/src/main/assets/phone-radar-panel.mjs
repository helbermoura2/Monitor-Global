// Storm Tracker and experimental supercell candidates on observed RainViewer
// frames only. Motion is estimated between two observed frames; the
// experimental mode additionally screens persistent cores against model
// samples. Neither mode measures rotation or issues an official alert.
import {scanRainViewer} from './rainviewer-storm-tracker.mjs';
import {experimentalCandidates,observedFeatures,MAX_AGE} from './phone-storm-tracker.mjs';
const $=id=>document.getElementById(id);
const panel=$('storm-tracker-panel'),status=$('tracker-status'),search=$('tracker-search');
let controller=null,serial=0,lastAttempt=0,expiry=0,experimentalMode=false;
const movementCount=count=>count===1?'1 deslocamento':count+' deslocamentos';
const clock=ms=>new Date(ms).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
function cancel(){serial++;controller?.abort();controller=null;search.disabled=false;}
function removeLayer(){clearTimeout(expiry);window.MonitorMap?.clearObservedRadar?.();}
function searchPoint(){
 const region=$('tracker-region').value;
 if(region==='brazil')return null;
 return region==='city'?window.MonitorMap?.selectedCity?.():window.MonitorMap?.mapCenter?.();
}
async function showRainViewer(point=null){
 cancel();removeLayer();const ticket=++serial,c=new AbortController();controller=c;search.disabled=true;
 status.textContent=experimentalMode
  ?'RainViewer + modelo · procurando núcleos persistentes perto de amostras favoráveis…'
  :'RainViewer · comparando dois quadros observados'+(point?' na região…':' nas áreas cobertas do Brasil…');
 const timer=setTimeout(()=>c.abort(),45000);
 try{
  const data=await scanRainViewer(point,c.signal);
  if(ticket!==serial||panel.hidden||c.signal.aborted)return;
  let motion=data.motion,count=data.count,heading='Storm Tracker · RainViewer · '+movementCount(count);
  let label='Storm Tracker · RainViewer · '+clock(data.previous)+' → '+clock(data.current)+' · '+
   movementCount(count)+' · '+data.checked+'/'+data.total+' áreas comparadas';
  if(experimentalMode){
   const response=await fetch('https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor',
    {signal:c.signal,credentials:'omit',redirect:'error'});
   if(!response.ok)throw Error('Modelo indisponível');
   const text=await response.text();
   if(ticket!==serial||panel.hidden||c.signal.aborted)return;
   if(text.length>200000)throw Error('Catálogo de modelos inválido');
   const candidates=experimentalCandidates({tracks:data.tracks||[]},JSON.parse(text));
   if(candidates===null)throw Error('Triagem de modelo indisponível ou vencida');
   motion=observedFeatures({status:'ok',tracks:candidates});
   for(const feature of motion.features){
    feature.properties.experimental=true;
    feature.properties.label='Candidato experimental';
   }
   count=motion.features.filter(f=>f.geometry.type==='Point').length;
   heading='Candidatos experimentais · rotação não verificada';
   label='RainViewer + modelo · '+clock(data.previous)+' → '+clock(data.current)+' · '+count+
    ' candidato(s) · rotação não verificada · '+data.checked+'/'+data.total+' áreas comparadas';
  }
  if(!window.MonitorMap?.showObservedRadar?.(data.url,data.coordinates,label,motion,'RainViewer',!point,heading,data.tileTemplate))throw Error('Mapa indisponível');
  window.dispatchEvent(new CustomEvent('argos-meteo-history',{detail:{kind:'radar',product:'Storm Tracker',radar:'RainViewer',owner:'RainViewer',time:data.current,previousTime:data.previous,tracks:count}}));
  status.textContent=label+(count?'':' · sem deslocamentos confiáveis nos quadros analisados');
  expiry=setTimeout(()=>{removeLayer();status.textContent='Observações expiradas. Consulte novamente.';},
   Math.max(0,data.previous+MAX_AGE-Date.now()));
 }catch(error){
  if(ticket===serial&&!panel.hidden)status.textContent=c.signal.aborted?'Consulta excedeu o tempo disponível.':
   (experimentalMode?'Dados insuficientes: ':'Storm Tracker · ')+String(error.message||error).slice(0,160)+'. Sem conclusão sobre a área.';
 }finally{clearTimeout(timer);if(controller===c){controller=null;search.disabled=false;}}
}
function query(){
 if(controller||panel.hidden)return;
 const now=Date.now();
 if(now-lastAttempt<10000){status.textContent='Consulta recente. Aguarde alguns segundos e tente novamente.';return;}
 const point=searchPoint();
 if($('tracker-region').value!=='brazil'&&(!point||!Number.isFinite(point.lat)||!Number.isFinite(point.lon))){
  status.textContent='Centralize o mapa em uma região do Brasil.';return;
 }
 lastAttempt=now;
 $('tracker-query-point').textContent=point?(point.name||('Centro: '+point.lat.toFixed(2)+', '+point.lon.toFixed(2))):'Brasil · cobertura de radar variável';
 void showRainViewer(point);
}
function openMode(experimental=false){
 cancel();removeLayer();experimentalMode=experimental;
 window.MonitorMap?.closeScientificPanels?.();window.MonitorMap?.openStormTrackerPanel?.();
 const center=window.MonitorMap?.mapCenter?.();
 $('tracker-region').options[0].hidden=experimental;
 $('tracker-region').value=experimental?'center':center?.zoom>=5?'center':'brazil';
 $('tracker-advanced').open=false;$('tracker-query-point').textContent='';
 $('tracker-panel-title').textContent=experimental?'SUPERCÉLULAS · CANDIDATOS EXPERIMENTAIS':'STORM TRACKER · RAINVIEWER';
 $('tracker-mode-description').textContent=experimental
  ?'Busca núcleos persistentes no radar RainViewer perto de amostras favoráveis do modelo. Rotação não verificada.'
  :'Compara dois quadros recentes do RainViewer. Direção e velocidade observadas, sem trajetória futura.';
 search.textContent='Tentar novamente';
 status.textContent='Buscando observações recentes…';query();
}
$('storm-tracker-toggle').addEventListener('click',()=>openMode(false));
$('supercell-radar-toggle')?.addEventListener('click',()=>openMode(true));
$('tracker-panel-close').addEventListener('click',()=>{cancel();removeLayer();panel.hidden=true;window.MonitorMap?.returnToMap?.();});
search.addEventListener('click',query);
$('tracker-region').addEventListener('change',()=>{cancel();lastAttempt=0;query();});
window.addEventListener('argos-radar-pause',()=>{cancel();removeLayer();panel.hidden=true;});
$('radar-map-return').addEventListener('click',()=>window.MonitorMap?.openStormTrackerPanel?.());
$('radar-map-clear').addEventListener('click',()=>{cancel();removeLayer();});
window.addEventListener('argos-radar-dismiss',()=>{cancel();removeLayer();panel.hidden=true;});
