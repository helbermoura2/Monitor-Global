/* A presentation of estimated shaking, independent of hidden P/S wave rings. */
(function(){'use strict';
let job=null;
const phases=[['epicenter-enter',6000],['epicenter-hold',5000],['paint-opening',12000],['area-hold',5000],['epicenter-return',4000],['epicenter-second-hold',7000],['area-final-opening',10000],['area-final-hold',7000]];
const duration=phases.reduce((n,p)=>n+p[1],0);
function timeline(entryMs=6000){
 return phases.map(([name,ms],index)=>[name,index===0?entryMs:ms]);
}
const LIVE_WINDOW_MS=10*60000;
function liveReason(item,now=Date.now(),localImpact=''){
 const age=now-item.time;
 if(!Number.isFinite(item.time)||age<0||age>=LIVE_WINDOW_MS||!Number.isFinite(item.mag)||item.mag<5)return '';
 if(item.mag<6)return localImpact;
 const exposure=window.exposicaoPopulacionalDoEvento?.(item);
 const alert=window.TsunamiLink?.forQuake(item,globalAlerts,globalEvents,now).some(({alert})=>!alert.cancelled&&alert.hazardNature==='warning'&&Number(alert.sev)>=2);
 if(alert)return 'Aviso oficial de tsunami associado';
 if(Number(item.sourceMmi)>=6&&Number(item.sourceFelt)>0)return 'Intensidade VI ou maior na fonte · Há relatos de percepção';
 if(exposure?.status==='available'&&Number(exposure.ranges?.[2]?.population)>0)return 'População em área de intensidade VI ou maior · estimativa';
 return '';
}
function townInStrongGrid(grid,places){
 if(!grid?.values?.some(value=>value>=7))return false;
 return places.some(({lng,lat,pop})=>pop>0&&window.RuptureShakingModel.sample(grid,lng,lat)>=7);
}
function checkLocalImpact(item,onEvidence){
 // DYFI cells locate the reported intensity. A catalog-wide maximum
 // does not establish where the shaking occurred.
 window.EventProducts?.felt(item).then(result=>{
  if(result.data?.features.some(({properties:p})=>p.cdi>=7&&p.nresp>=3))
   onEvidence('Intensidade VII ou maior · Relatos agrupados pelo USGS');
 }).catch(()=>{});
 const official=item.mag<5.5?window.EventProducts?.shaking(item):window.RuptureShaking?.query(item);
 official?.then(async shaking=>{
  if(!shaking?.grid?.values?.some(value=>value>=7))return;
  const places=await fetchLugaresPopulosos();
  if(places&&townInStrongGrid(shaking.grid,places))onEvidence('Intensidade VII ou maior em localidade · Mapa oficial',shaking);
 }).catch(()=>{});
}
const valid=j=>job===j&&eventoSelecionadoId===j.id;
function stop(){if(job){clearTimeout(job.timer);clearInterval(job.revealTimer);if(job.live&&window.__mgWaveFrontState?.id===job.id)stopWaveFront(true);if(job.flipScheduled&&!window.EventDetailsBack?.isOpen())window.fecharViradaCardAlcance?.();}job=null;window.__mgPaintTourState=null;}
function owned(j){return !window.TsunamiPresentation?.ownsCamera(j.id)&&!document.hidden&&!j.paused;}
function move(j,camera,ms){if(!owned(j)||window.EventCamera?.owns(j.id))return;clearTimeout(window.__mgRecenterT);clearTimeout(window.__mgRecenterAlertT);SeismicFocus.move(j.context,camera,ms);}
function area(j){return window.SeismicFocus.frame(j.context);}
function phase(j,index){
 if(!valid(j)){if(job===j)stop();return;}
 const current=globalEvents.find(q=>q.id===j.id);if(current?.coords){Object.assign(j.context,{lng:current.coords[0],lat:current.coords[1],mag:current.mag,depth:current.depth});window.SeismicImpact?.refresh(j.context);}
 if(index===j.steps.length){window.SeismicImpact?.finish();stop();scheduleNextAutoCycle(250);return;}
 j.index=index;const [name,ms]=j.steps[index];window.__mgPaintTourState={id:j.id,stage:name,until:Date.now()+ms,endsAt:j.endsAt,past:j.past};
 clearInterval(j.revealTimer);
 if(name==='epicenter-enter'&&window.EventCamera)EventCamera.enter(j.id,SeismicFocus.epicenter(j.context,j.focusZoom));
 else if(name==='epicenter-enter'||name==='epicenter-return')move(j,SeismicFocus.epicenter(j.context,j.focusZoom),ms);
 if(name==='paint-opening'){
  move(j,area(j),ms);const begun=Date.now();
  const extent=Math.max(10,SeismicImpactModel.extent(j.context.mag,j.context.depth));
  j.revealTimer=setInterval(()=>{if(!valid(j)){clearInterval(j.revealTimer);return;}SeismicImpact.reveal(extent*Math.min(1,(Date.now()-begun)/ms));},100);
 }
 if(name==='area-hold'){window.SeismicImpact?.finish();}
 if(name==='area-final-opening'){window.SeismicImpact?.finish();move(j,area(j),ms);}
 const expected=Date.now()+ms;
 const advance=()=>{if(!valid(j))return;if(name==='epicenter-enter'&&window.EventCamera?.owns(j.id)){j.timer=setTimeout(advance,100);return;}const delay=Math.max(0,Date.now()-expected);if(delay){j.endsAt+=delay;window.__mgHoldEndsAt=j.endsAt;if(window.__mgRevisionProtectedId===j.id)window.__mgRevisionProtectedUntil=j.endsAt;}phase(j,index+1);};
 j.timer=setTimeout(advance,ms);
}
function start(item,zoom){
 stop();if(!map||!window.SeismicImpact||!window.SeismicFocus)return false;
 clearTimeout(cycleTimeout);window.PresentationLimits?.clear();stopMapCamera();stopWaveFront();stopFeltZone();clearTimeout(window.__mgFeltZoneReturnT);clearTimeout(window.__mgWaveDelayT);clearTimeout(window.__mgRadarDelayT);
 const official=window.OfficialMapPriority?.presentationFor(item.id);
 const context={...(official?{shaking:official.shaking}:{}),id:item.id,lng:item.coords[0],lat:item.coords[1],mag:item.mag,depth:item.depth,keepCamera:true,presentation:true};
 if(window.__mgQuakePresentationMode==='new'){
  const started=Date.now(),hold=waveHoldMs(item.mag);
  const j=job={id:item.id,context,endsAt:started+hold,past:false,paused:false};
  const setDeadline=ms=>{
   clearTimeout(j.timer);j.endsAt=Date.now()+ms;
   window.__mgPaintTourState={id:j.id,stage:j.live?'live-impact':'area-hold',until:j.endsAt,endsAt:j.endsAt,past:false};
   window.__mgHoldEndsAt=j.endsAt;
   if(window.__mgRevisionProtectedId===j.id)window.__mgRevisionProtectedUntil=j.endsAt;
   if(window.__mgLiveQuakeId===j.id)window.__mgLiveQuakeUntil=j.endsAt;
   j.timer=setTimeout(()=>{
    if(!valid(j))return;
    if(!j.live&&window.EventCamera?.owns(j.id)){setDeadline(1000);return;}
    SeismicImpact.finish();stop();scheduleNextAutoCycle(250);
   },ms);
   scheduleNextAutoCycle(ms+250);
  };
  function check(){
   if(!valid(j)||document.hidden)return;
   if(!j.live&&Date.now()-started>=25000){clearInterval(j.revealTimer);return;}
   const current=globalEvents.find(q=>q.id===j.id)||item;
   const age=Date.now()-current.time;
   if(current.mag>=5&&current.mag<6&&age>=0&&age<LIVE_WINDOW_MS&&!j.paused){
    const signature=[current.time,current.mag,...current.coords].join('|');
    if(j.localSignature!==signature){
     j.localSignature=signature;j.localReason='';j.localShaking=null;
     checkLocalImpact(current,(reason,shaking)=>{
      if(!valid(j)||j.localSignature!==signature)return;
      if(shaking||!j.localReason){j.localReason=reason;j.localShaking=shaking;}
     });
    }
   }
   const reason=liveReason(current,Date.now(),j.localReason);
   if(j.live){
    if(!reason){stopWaveFront(true);j.live=false;SeismicImpact.finish();clearInterval(j.revealTimer);setDeadline(5000);}
    return;
   }
   if(!reason||j.paused||window.TsunamiPresentation?.ownsCamera(j.id))return;
   j.live=true;
   startWaveFront(...current.coords,current.mag,current.depth,current.time,{
    id:j.id,mode:'live',liveImpactReason:reason,shaking:j.localShaking||window.OfficialMapPriority?.presentationFor(j.id)?.shaking
   });
   move(j,area(j),3500);
   setDeadline(Math.min(90000,LIVE_WINDOW_MS-(Date.now()-current.time)));
  }
  SeismicImpact.start(context,true);SeismicImpact.setVisible(true);
  // New arrivals use the same globe journey as the rotation. Intensity and
  // wave updates must not interrupt its outward or travel legs.
  const entryMs=owned(j)&&window.EventCamera?EventCamera.enter(j.id,area(j)):3500;
  if(!window.EventCamera)move(j,area(j),entryMs);
  if(typeof agendarViradaCardAlcance==='function'){
   j.flipScheduled=true;
   agendarViradaCardAlcance(context.lat,context.lng,item,entryMs+(official?7000:Number(item.mag)>=8?26000:18000));
  }
  setDeadline(hold);check();
  j.revealTimer=setInterval(check,1000);
  return true;
 }
 const entryMs=window.EventCamera?.durationFor(item.id)||6000;
 const steps=official?[['epicenter-enter',entryMs],['paint-opening',4000],['area-hold',20000]]:timeline(entryMs),total=steps.reduce((n,p)=>n+p[1],0);
 const j=job={id:item.id,steps,context,focusZoom:Math.max(8,Math.min(12,zoom+2)),endsAt:Date.now()+total,past:Date.now()-item.time>30*60000,paused:false};
 window.__mgHoldEndsAt=j.endsAt;if(window.__mgRevisionProtectedId===j.id)window.__mgRevisionProtectedUntil=j.endsAt;
 if(typeof agendarViradaCardAlcance==='function'){j.flipScheduled=true;agendarViradaCardAlcance(context.lat,context.lng,item,entryMs+(official?7000:Number(item.mag)>=8?26000:18000));}
 SeismicImpact.start(context,true);SeismicImpact.setVisible(true);phase(j,0);scheduleNextAutoCycle(total+250);return true;
}
function ready(c){if(!job||job.id!==c.id||!valid(job))return;if(!job.steps){Object.assign(job.context,{lng:c.lng,lat:c.lat,mag:c.mag,depth:c.depth});move(job,area(job),3500);return;}const name=job.steps[job.index][0];if(name==='paint-opening'||name==='area-final-opening')move(job,area(job),Math.max(3500,(window.__mgPaintTourState?.until||Date.now())-Date.now()));else if(name==='area-hold'||name==='area-final-hold')move(job,area(job),3500);}
// MapLibre owns native gestures: stop() inside dragstart cancels its handlers.
function pause(stopCamera=true){if(job){job.paused=true;if(stopCamera)map.stop();}}
window.EventStore?.subscribe((reason,p)=>{if(reason==='select'&&job&&p.id!==job.id)stop();});
function install(){if(!map)return;for(const name of ['dragstart','wheel','touchstart'])map.on(name,e=>{if(e?.originalEvent)pause(false);});}
window.addEventListener('load',install,{once:true});window.addEventListener('pagehide',stop);
window.SeismicPaintTour={start,stop,ready,pause,owns:id=>job?.id===id,remaining:()=>job?Math.max(window.EventCamera?.owns(job.id)?1000:0,job.endsAt-Date.now()):0,duration,phases,timeline,liveReason};
})();
