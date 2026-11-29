// On-demand national layer: no background network, no paid service, no simulated weather.
import {discoverNational,createMosaic,freshSnapshots,REFRESH} from './inpe-national-model.mjs';
import {fetchCappi,MAX_AGE,LIMIT} from './inpe-radar-layer-model.mjs';
const $=id=>document.getElementById(id),panel=$('inpe-national-controls'),status=$('inpe-national-status'),play=$('inpe-national-play'),slider=$('inpe-national-frame'),refresh=$('inpe-national-refresh');
let active=false,controller=null,timer=0,animation=0,expiry=0,frames=[],cache=new Map(),selected=-1,live=true,generation=0;
const clock=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'});
const label=s=>'INPE Brasil · CAPPI 3 km · '+s.count+' radar(es) · '+clock(s.oldest)+(s.latest!==s.oldest?'–'+clock(s.latest):'')+' BRT'+(s.partial?' · parcial':'');
function stopAnimation(){clearInterval(animation);animation=0;play.textContent='Reproduzir';}
function updateControls(){
 slider.max=String(Math.max(0,frames.length-1));slider.disabled=frames.length<2;
 slider.value=String(Math.max(0,selected));play.disabled=frames.length<2;
}
function show(snapshot){return window.MonitorMap?.showInpeMosaic?.(snapshot.url,snapshot.coordinates,label(snapshot));}
function prune(){
 const old=frames[selected];frames=freshSnapshots(frames);
 if(!frames.length){selected=-1;stopAnimation();updateControls();return false;}
 selected=Math.max(0,frames.indexOf(old));if(live)selected=frames.length-1;updateControls();return true;
}
function armExpiry(){
 clearTimeout(expiry);
 const deadlines=frames.map(s=>s.oldest+MAX_AGE);
 if(!deadlines.length)return;
 expiry=setTimeout(()=>{
  if(!active)return;
  const before=frames[selected];if(prune()){if(before!==frames[selected])show(frames[selected]);armExpiry();}
  else{window.MonitorMap?.clearInpe?.();status.textContent='Observações expiradas · aguardando novas leituras do INPE.';}
 },Math.max(1,Math.min(...deadlines)-Date.now()+5));
}
function stop(){
 if(!active){panel.hidden=true;return;}
 active=false;generation++;controller?.abort();controller=null;
 clearTimeout(timer);clearTimeout(expiry);stopAnimation();frames=[];cache.clear();selected=-1;live=true;
 panel.hidden=true;$('inpe-national-toggle').setAttribute('aria-pressed','false');$('inpe-map-return').hidden=false;
 refresh.disabled=false;window.MonitorMap?.clearInpe?.();
}
function decoded(bytes,selection,signal){
 return new Promise((resolve,reject)=>{
  if(signal.aborted){reject(Error('Cancelado'));return;}
  const w=new Worker(new URL('./vendor/cappi/inpe-cappi-worker.mjs',import.meta.url),{type:'module'});
  let done=false;
  const finish=(err,data)=>{if(done)return;done=true;clearTimeout(timeout);signal.removeEventListener('abort',abort);w.terminate();err?reject(Error(err)):resolve(data);};
  const abort=()=>finish('Cancelado'),timeout=setTimeout(()=>finish('Leitura excedeu o prazo'),30000);
  signal.addEventListener('abort',abort,{once:true});
  w.onerror=e=>finish(e.message||'Leitor CAPPI indisponível');
  w.onmessage=({data})=>{if(data.id===1)finish(data.error,data);};
  try{w.postMessage({id:1,bytes,product:selection.product,altitude:3000},[bytes]);}catch(e){finish(e.message);}
 });
}
async function requestFrame(frame,selection,signal,onBytes=()=>{}){
 const prior=cache.get(selection.href);
 if(prior?.time===frame.time)return prior;
 const c=new AbortController(),abort=()=>c.abort();
 signal.addEventListener('abort',abort,{once:true});
 if(signal.aborted)c.abort();
 const deadline=setTimeout(abort,25000);
 try{
  const bytes=await fetchCappi(selection.href,c.signal),size=bytes.byteLength;
  onBytes(size);clearTimeout(deadline);
  const image=await decoded(bytes,selection,c.signal);
  if(!(image.rgba instanceof Uint8ClampedArray)||image.rgba.length!==1000000)throw Error('Grade inválida');
  const value={rgba:image.rgba,coordinates:image.coordinates,time:frame.time,size};
  cache.set(selection.href,value);
  while(cache.size>64)cache.delete(cache.keys().next().value);
  return value;
 }finally{clearTimeout(deadline);signal.removeEventListener('abort',abort);}
}
function snapshot(mosaic,count,oldest,latest,partial){
 const canvas=document.createElement('canvas');canvas.width=canvas.height=mosaic.size;
 canvas.getContext('2d').putImageData(new ImageData(mosaic.rgba(),mosaic.size,mosaic.size),0,0);
 return {url:canvas.toDataURL('image/png'),coordinates:mosaic.coordinates,count,oldest,latest,partial};
}
async function cycle(){
 if(!active||controller)return;
 const id=++generation,c=new AbortController();controller=c;refresh.disabled=true;
 const start=Date.now(),deadline=setTimeout(()=>c.abort(),270000);
 let count=0,oldest=Infinity,latest=-Infinity,failed=0,spent=0,published=false;
 const current=()=>active&&generation===id&&!c.signal.aborted;
 try{
  status.textContent='Buscando radares em todo o Brasil…';
  for(const [key,value] of cache)if(start-value.time>MAX_AGE)cache.delete(key);
  const catalog=await discoverNational({now:start,signal:c.signal,onProgress:({calls,found})=>{if(current())status.textContent='Catálogo INPE · '+found+' radares encontrados · '+calls+' consultas';}});
  if(!current())return;
  const mosaic=createMosaic();
  let last=null;
  let next=0,reserved=0;
  async function processRadar(){
   while(current()&&next<catalog.radars.length){
    const item=catalog.radars[next++];let usable=false;
    for(const {frame,selection} of item.candidates||[]){
     if(!current())break;
     if(Date.now()-frame.time>MAX_AGE)continue;
     const cached=cache.get(selection.href)?.time===frame.time;
     if(!cached&&spent+reserved+LIMIT>256*1024*1024)continue;
     if(!cached)reserved+=LIMIT;
     let bytes=0;
     try{
      const value=await requestFrame(frame,selection,c.signal,n=>{bytes=n;});
      if(!current())break;
      if(Date.now()-frame.time>MAX_AGE)throw Error('Quadro expirado');
      mosaic.add(value);count++;usable=true;oldest=Math.min(oldest,frame.time);latest=Math.max(latest,frame.time);
      if((count===1||count%4===0)&&live){last=snapshot(mosaic,count,oldest,latest,true);show(last);}
      break;
     }catch{}finally{if(!cached){reserved-=LIMIT;spent+=bytes;}}
    }
    if(!usable)failed++;
    if(current())status.textContent='Carregando Brasil · '+count+'/'+catalog.radars.length+' radar(es) · '+failed+' sem quadro utilizável';
   }
  }
  await Promise.all(Array.from({length:3},processRadar));
  if(!active||generation!==id)return;
  if(count&&Date.now()-oldest<=MAX_AGE){
   last=snapshot(mosaic,count,oldest,latest,catalog.partial||failed>0||c.signal.aborted||count<catalog.radars.length);
   const previous=frames.at(-1);
   // Keep an actual new observation only, not a duplicate refresh.
   if(!previous||previous.latest!==last.latest||previous.oldest!==last.oldest||previous.count!==last.count||previous.url!==last.url)frames.push(last);
   prune();
   if(live&&frames.length){selected=frames.length-1;show(frames[selected]);}
   armExpiry();published=true;
   status.textContent=count+' de '+catalog.radars.length+' radares encontrados com quadro utilizável · '+(catalog.radars.length-count)+' sem quadro utilizável nesta consulta'+(catalog.partial?' · catálogo parcial':'')+(!mosaic.ranks.some(Boolean)?' · sem ecos válidos nos quadros recebidos; áreas sem dados não indicam tempo seco':'')+' · consulta a cada 5 min enquanto aberto.';
  }else{
   if(prune()){if(live)show(frames.at(-1));armExpiry();}else window.MonitorMap?.clearInpe?.();
   status.textContent='Nenhum quadro recente utilizável nesta consulta. Isso não significa ausência de chuva.';
  }
 }catch(e){if(current()){if(prune()){if(live)show(frames.at(-1));armExpiry();}else window.MonitorMap?.clearInpe?.();status.textContent='Consulta nacional indisponível; nova tentativa automática.';}}
 finally{
  clearTimeout(deadline);
  if(active&&generation===id){
   if(c.signal.aborted&&!published){
    if(prune()){if(live)show(frames.at(-1));armExpiry();}else window.MonitorMap?.clearInpe?.();
    status.textContent='Prazo de consulta atingido · nova tentativa automática.';
   }
   controller=null;refresh.disabled=false;clearTimeout(timer);timer=setTimeout(cycle,Math.max(1000,REFRESH-(Date.now()-start)));
  }
 }
}
function start(){
 if(active){stop();return;}
 window.MonitorMap?.showForecast?.();
 if(!window.MonitorMap?.inpeCenter?.()){status.textContent='Mapa ainda indisponível.';panel.hidden=false;return;}
 active=true;live=true;panel.hidden=false;$('inpe-map-return').hidden=true;$('inpe-national-toggle').setAttribute('aria-pressed','true');
 window.MonitorMap?.inpeNationalView?.();updateControls();void cycle();
}
$('inpe-national-toggle').addEventListener('click',start);
$('inpe-national-close').addEventListener('click',stop);
refresh.addEventListener('click',()=>{clearTimeout(timer);if(!controller)void cycle();});
slider.addEventListener('input',()=>{const index=Number(slider.value);stopAnimation();if(!prune())return;selected=Math.min(index,frames.length-1);live=selected===frames.length-1;if(frames[selected])show(frames[selected]);updateControls();});
play.addEventListener('click',()=>{
 if(animation){stopAnimation();return;}
 if(!prune()||frames.length<2)return;
 live=false;selected=0;show(frames[0]);updateControls();play.textContent='Pausar';
 animation=setInterval(()=>{if(!prune()||frames.length<2){stopAnimation();return;}selected=(selected+1)%frames.length;show(frames[selected]);updateControls();},1200);
});
$('inpe-national-latest').addEventListener('click',()=>{stopAnimation();live=true;if(prune()){selected=frames.length-1;show(frames[selected]);updateControls();}});
for(const event of ['argos-inpe-pause','argos-inpe-dismiss','argos-inpe-national-stop'])window.addEventListener(event,stop);
$('inpe-map-clear').addEventListener('click',stop);
document.addEventListener('visibilitychange',()=>{if(document.hidden)stop();});
