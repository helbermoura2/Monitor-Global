/* Explicit historical review. Never edits origin time, queues alerts or plays audio. */
(function(){'use strict';let job=null,bar=null,timer=null;
const phases=[['Epicentro',11000],['Área pintada / região do evento',12000],['Volta ao foco',13000],['Visão geral',17000]];
function elapsedSeconds(j){
 const [ , duration]=phases[j.index];
 const remaining=j.paused?j.remaining:Math.max(0,j.deadline-Date.now());
 const prior=phases.slice(0,j.index).reduce((ms,[,length])=>ms+length,0);
 return (prior+Math.max(0,duration-remaining*j.speed))/1000;
}
const replayDurationSeconds=phases.reduce((ms,[,length])=>ms+length,0)/1000;
const selected=id=>typeof eventoSelecionadoId!=='undefined'&&eventoSelecionadoId===id;
function stop(restore=true){const j=job;clearTimeout(timer);timer=null;job=null;bar?.remove();bar=null;if(!j)return;if(j.waves&&window.__mgWaveFrontState?.id===j.item.id)stopWaveFront(true);if(restore&&selected(j.item.id)){map.stop();map.easeTo({...j.before,duration:matchMedia('(prefers-reduced-motion: reduce)').matches?0:3500,essential:true});}if(typeof scheduleNextAutoCycle==='function')scheduleNextAutoCycle(30000);}
function camera(j,index){const q=j.item;if(q.type==='earthquake'){
 if(j.waves){
  const depth=Number.isFinite(q.depth)?q.depth:10;
  const radius=window.GlobalQuakeTravel?.radius('p',depth,replayDurationSeconds);
  const zoom=zoomParaAreaPintada(...q.coords,Math.max(450,radius||0));
  return {center:centroCompensado(...q.coords,zoom),zoom};
 }

 const c={id:q.id,lng:q.coords[0],lat:q.coords[1],mag:q.mag,depth:q.depth};if(index===1||index===3)return window.SeismicFocus.frame(c);const zoom=Math.min(10,Math.max(5,typeof calcZoomParaAlcance==='function'?calcZoomParaAlcance(q.coords[1],Math.max(10,typeof raioCritico==='function'?raioCritico(q.mag,q.depth):30)):7));return {center:typeof centroCompensado==='function'?centroCompensado(...q.coords,zoom):q.coords,zoom};
 }
 if(q.type==='tsunami'&&(index===1||index===3)){const route=window.TsunamiMap?.stops();if(route?.[0])return TsunamiMap.cameraFor(route[0].bounds);}
 if((index===1||index===3)&&q.warningGeometry){const points=[];const scan=c=>{if(typeof c[0]==='number')points.push(c);else c.forEach(scan);};scan(q.warningGeometry.coordinates);if(points.length){const [w,e]=TsunamiMapModel.longitudeBounds(points.map(p=>p[0])),ys=points.map(p=>p[1]);return WeatherWarningCamera.frame([[w,Math.min(...ys)],[e,Math.max(...ys)]]);}}
 const zoom=index===1||index===3?4.5:6.5;return {center:typeof centroCompensado==='function'?centroCompensado(...q.coords,zoom):q.coords,zoom};}
function render(){const j=job;if(!j||!bar)return;bar.querySelector('strong').textContent='REPRODUÇÃO · '+(j.index===0&&j.item.type!=='earthquake'?'Local / área de referência':phases[j.index][0])+' · '+(j.index+1)+'/4';bar.querySelector('[data-replay=pause]').textContent=j.paused?'Retomar':'Pausar';bar.querySelector('small').textContent=(j.item.place||'Evento')+(j.item.type==='earthquake'?' · origem ':' · publicação ')+(typeof formatBrasiliaDateTime==='function'?formatBrasiliaDateTime(j.item.time):new Date(j.item.time).toLocaleString('pt-BR'))+' · mapas disponíveis agora';}
function stage(index){const j=job;if(!j||!selected(j.item.id)){stop(false);return;}clearTimeout(timer);if(index>=phases.length){stop();return;}j.index=Math.max(0,index);j.paused=false;j.remaining=phases[j.index][1]/j.speed;j.deadline=Date.now()+j.remaining;render();const c=camera(j,j.index);map.stop();map.flyTo({...c,padding:{top:0,right:0,bottom:0,left:0},pitch:0,bearing:0,duration:matchMedia('(prefers-reduced-motion: reduce)').matches?0:Math.min(j.remaining-1000,(j.index===3?10000:6000)/j.speed),essential:true,curve:1.35});timer=setTimeout(()=>stage(j.index+1),j.remaining);}
function pause(stopCamera=true){const j=job;if(!j||j.paused)return;j.remaining=Math.max(1,j.deadline-Date.now());j.paused=true;clearTimeout(timer);if(stopCamera)map.stop();render();}
function resume(){const j=job;if(!j||!j.paused)return;j.paused=false;j.deadline=Date.now()+j.remaining;render();const c=camera(j,j.index);map.flyTo({...c,duration:matchMedia('(prefers-reduced-motion: reduce)').matches?0:Math.min(3500,j.remaining),essential:true});timer=setTimeout(()=>stage(j.index+1),j.remaining);}
function start(q=window.EventStore?.getSelected()){if(!q||!Array.isArray(q.coords)||!q.coords.every(Number.isFinite))return false;stop(false);window.MonitorWorkbench?.close();window.EventInsights?.close();window.EventDetailsBack?.close();if(typeof fecharViradaCardAlcance==='function')fecharViradaCardAlcance();MonitorWorkbench.pauseCamera();clearTimeout(cycleTimeout);
 q=q.type?q:{...q,type:Number.isFinite(q.mag)?'earthquake':q.type};
 const j=job={item:{...q,coords:q.coords.slice()},index:0,speed:1,paused:false,before:{center:map.getCenter().toArray(),zoom:map.getZoom(),bearing:map.getBearing(),pitch:map.getPitch(),padding:map.getPadding()}};
 if(q.type==='earthquake'){
  const context={id:q.id,lng:q.coords[0],lat:q.coords[1],mag:q.mag,depth:q.depth,keepCamera:true,presentation:true,demoPreview:true};
  const published=window.RuptureShaking?.get(q);
  if(published)context.shaking=published;
  j.waves=Number.isFinite(q.mag)&&q.mag>=6;
  if(!j.waves)SeismicImpact.start(context,true);
  if(!published&&q.mag>=5.5)window.RuptureShaking?.query(q).then(shaking=>{if(shaking&&job===j&&selected(q.id))SeismicImpact.start({...context,shaking},true);});
  SeismicImpact.setVisible(true);window.TsunamiMap?.setVisible(false);
 }
 bar=document.createElement('aside');bar.id='event-replay-bar';bar.setAttribute('aria-label','Controles de reprodução');const W=MonitorWorkbench;W.node(bar,'strong','REPRODUÇÃO');W.node(bar,'small','');const actions=W.node(bar,'div',null,'workbench-actions');W.button(actions,'Anterior',()=>stage(Math.max(0,j.index-1)));const p=W.button(actions,'Pausar',()=>job?.paused?resume():pause());p.dataset.replay='pause';W.button(actions,'Próxima etapa',()=>stage(j.index+1));const speed=W.node(actions,'select');speed.setAttribute('aria-label','Velocidade da reprodução');for(const value of [.5,1,2]){const o=W.node(speed,'option',value+'×');o.value=value;}speed.value=1;speed.onchange=()=>{j.speed=Number(speed.value);stage(j.index);};W.button(actions,'Encerrar reprodução',()=>stop());document.body.append(bar);stage(0);
 if(j.waves){
  startWaveFront(...q.coords,q.mag,q.depth,Date.now(),{
   id:q.id,mode:'replay',replayElapsed:()=>elapsedSeconds(j),shaking:window.RuptureShaking?.get(q)
  });
  SeismicImpact.finish();
  SeismicImpact.setVisible(true);
 }
 return true;}
window.EventStore?.subscribe((reason,p)=>{if(reason==='select'&&job&&p.id!==job.item.id)stop(false);});window.addEventListener('load',()=>{if(typeof map==='undefined')return;for(const event of ['dragstart','touchstart','wheel'])map.on(event,e=>{if(e?.originalEvent)pause(false);});},{once:true});document.addEventListener('visibilitychange',()=>{if(document.hidden)pause();});window.addEventListener('pagehide',()=>stop(false));
window.EventReplay={start,stop,pause,resume,isActive:()=>!!job,state:()=>job?{id:job.item.id,index:job.index,paused:job.paused,speed:job.speed,originTime:job.item.time}:null};
})();
