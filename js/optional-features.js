/* Optional interfaces and type-specific renderers. Core alerts stay synchronous. */
(function(){
 'use strict';
 const loaded=new Map();
 const effects={
  wind:['js/card-gale-field.js?v=20261009-adaptive-quality','css/wind-cinema.css?v=20261030-gale-anchor'],
  tornado:['js/card-tornado-field.js?v=20261009-adaptive-quality','css/tornado-cinema.css?v=20261005-tornado-vortex'],
  flood:['js/card-flood-rise.js?v=20261009-adaptive-quality','css/flood-rise.css?v=20261007-flood-rise'],
  tsunami:['js/card-tsunami-surge.js?v=20261009-adaptive-quality','css/tsunami-cinema.css?v=20261007-hydraulic-bore'],
  volcano:['js/card-volcano-monitoring.js?v=20261009-adaptive-quality']
 };
 const ready=new Set();
 function asset(url,module=false){
  if(loaded.has(url))return loaded.get(url);
  const promise=new Promise((resolve,reject)=>{
   const css=url.startsWith('css/'),node=document.createElement(css?'link':'script');
   if(css){node.rel='stylesheet';node.href=url;}else{node.src=url;if(module)node.type='module';}
   node.onload=()=>resolve();node.onerror=()=>{node.remove();loaded.delete(url);reject(Error('Falha ao carregar '+url));};
   document.head.append(node);
  });loaded.set(url,promise);return promise;
 }
 function effect(type){
  return Promise.all((effects[type]||[]).map(url=>asset(url))).then(()=>ready.add(type));
 }
 window.OptionalFeatures={zip:()=>asset('vendor/jszip.min.js?v=acc7e41455a8'),seismicScenarios:()=>asset('js/seismic-scenario-demo.js?v=20261016-multi-source'),effect,effectReady:type=>!effects[type]||ready.has(type),siteEffectDemo:()=>Promise.all(['css/site-effect-demo.css?v=20261016-live-effects','js/site-effect-demo.js?v=20261016-live-effects'].map(url=>asset(url))),fetch:window.fetch.bind(window)};
 // Menu-only panels do not need code, styles or DOM during public startup.
 // Keep small entry points for existing menu handlers; failed loads can retry.
 let adminOpening;
 function openTelegramAdmin(section='open'){
  if(adminOpening)return adminOpening;
  adminOpening=(async()=>{
   try{
    await asset('css/telegram-history.css?v=20261017-lazy-panels');
    await asset('js/telegram-history.js?v=20261117-m66-detail-repost');
    return window.TelegramAdmin[section]();
   }catch(error){failure(error);}
   finally{adminOpening=null;}
  })();return adminOpening;
 }
 window.TelegramAdmin={
  isAuthenticated:()=>false,
  open:()=>openTelegramAdmin('open'),
  openImperialBronze:()=>openTelegramAdmin('openImperialBronze')
 };
 let demoOpening,demoGeneration=0;
 const demoStub={isActive:()=>false,stop(){demoGeneration++;},cancelForRealEvent(){demoGeneration++;}};
 async function demo(method,args){
  const token=demoGeneration;
  try{
   if(!demoOpening)demoOpening=(async()=>{await asset('css/card-effect-demo.css?v=20261017-mobile-six');await window.OptionalFeatures.seismicScenarios();await asset('js/card-effect-demo.js?v=20261017-lazy-map-tools');})().finally(()=>demoOpening=null);
   await demoOpening;
   if(token!==demoGeneration||document.hidden)return false;
   return window.CardEffectDemo[method](...args);
  }catch(error){failure(error);return false;}
 }
 demoStub.open=(...args)=>demo('open',args);demoStub.preview=(...args)=>demo('preview',args);
 window.CardEffectDemo=demoStub;
 function selected(){
  try{EventStore.syncFromLegacy();const item=EventStore.getSelected();if(item)return item;}catch(e){}
  const id=typeof eventoSelecionadoId==='undefined'?null:eventoSelecionadoId;
  return [...(typeof globalEvents==='undefined'?[]:globalEvents),...(typeof globalAlerts==='undefined'?[]:globalAlerts),...(typeof lastMerged==='undefined'?[]:lastMerged)].find(item=>item.id===id);
 }
 function failure(error){console.warn('[recurso opcional]',error);window.showToast?.('Não foi possível carregar. Tente novamente.','warning');}
 // Imagem solicitada no painel do evento.
 async function siteImageAssets(){
  await asset('js/quake-tsunami-status.js?v=20261130-tsunami-threat');
  await asset('js/argos-eye-brand.js?v=1');
  await asset('js/quake-card-layout.js?v=20261130-tsunami-threat'); // geometria compartilhada
  await asset('js/quake-image-paint.js?v=20261024-editorial-v16');
  await asset('js/quake-site-flags.js?v=site-concept6-v1');
  await asset('js/quake-site-card.js?v=argos-orbis-v2');
  await asset('js/site-event-story.js?v=argos-cartographic-v12');
  await asset('js/story-share.js?v=argos-cartographic-v12');
 }
 window.shareResumoDiarioStory=async()=>{try{
  await asset('js/quake-tsunami-status.js?v=20261130-tsunami-threat');
  await asset('js/argos-eye-brand.js?v=1');
  await asset('js/quake-card-layout.js?v=20261130-tsunami-threat');
  await asset('js/quake-image-paint.js?v=20261024-editorial-v16');
  await asset('js/story-share.js?v=argos-cartographic-v12');
  return await window.shareResumoDiarioStory();
 }catch(error){failure(error);}};
 function isQuake(item){return !!item&&(item.type==='earthquake'||(!item.type&&item.mag!=null));}
 function eligibleVideo(item){
  if(!isQuake(item))return false;
  if(Number(item.mag)>=6)return true;
  if(item.countryCode==='BR'||item.bandeira==='🇧🇷')return true;
  const lat=Number(item.coords?.[1]),lon=Number(item.coords?.[0]);
  return Number.isFinite(lat)&&Number.isFinite(lon)&&window.CountryBoundaries?.lookup(lat,lon)?.countryCode==='BR';
 }
 function init(){
  // A discoverable admin entry in '⋯ Mais'. Only the login UI is public:
  // the Worker still validates ADMIN_TOKEN for every private request.
  const menu=document.getElementById('ts-more-menu');
  if(menu&&!document.getElementById('admin-telegram-history')){
   const link=document.createElement('button');
   link.type='button';link.id='admin-telegram-history';link.className='submenu-action';
   link.textContent='🔒 Telegram · administração';
   link.addEventListener('click',()=>window.TelegramAdmin.open());
   menu.append(link);
  }
  if(menu&&!document.getElementById('admin-telegram-imperial')){
   const publish=document.createElement('button');
   publish.type='button';
   publish.id='admin-telegram-imperial';
   publish.className='submenu-action';
   publish.textContent='🏛️ Publicar Imperial Bronze no Telegram';
   publish.title='Enviar a arte oficial M6,6 ao @argosorbis com a chave administrativa';
   publish.addEventListener('click',()=>window.TelegramAdmin.openImperialBronze());
   menu.append(publish);
  }
  if(new URLSearchParams(location.search).get('admin')==='1')window.TelegramAdmin.open();
  const button=document.getElementById('pd-share-btn'),videoButton=document.getElementById('pd-video-btn');
  button?.addEventListener('click',async event=>{
   event.stopPropagation();const item=selected();
   if(!item){window.showToast?.('Selecione um evento na lista primeiro.','info');return;}
   button.disabled=true;button.textContent='Carregando…';
   try{await siteImageAssets();await window.shareEventAsStory(item);}catch(error){failure(error);}
   finally{button.disabled=false;button.textContent='📤 Imagem';}
  });
  // Não mostra replay de vídeo em alertas meteorológicos, sismos <M6 fora do
  // Brasil nem em eventos sem confirmação da localização brasileira.
  const refreshVideo=()=>{if(videoButton)videoButton.hidden=!eligibleVideo(selected());};
  refreshVideo();
  try{window.EventStore?.subscribe?.(refreshVideo);}catch{}
  window.CountryBoundaries?.ready?.then(refreshVideo,refreshVideo);
  videoButton?.addEventListener('click',async event=>{
   event.stopPropagation();
   const item=selected();
   if(!eligibleVideo(item)){refreshVideo();window.showToast?.('Vídeo disponível somente para M6+ ou sismos brasileiros.','info');return;}
   videoButton.disabled=true;videoButton.textContent='Preparando…';
   try{
    await siteImageAssets();
    await asset('js/quake-site-video.js?v=terrain-replay-v4');
    const {blob,extension}=await window.QuakeSiteVideo.record(item,pct=>{videoButton.textContent='Vídeo '+pct+'%';});
    const filename='argos-orbis-sismo-'+String(item.id||'evento').replace(/[^a-zA-Z0-9_.-]/g,'_')+'.'+extension;
    await window.presentEventShareFile(blob,filename,'Vídeo',item.place||'');
   }catch(error){console.warn('[Vídeo do sismo]',error);window.showToast?.(error.message||'Não foi possível gerar vídeo neste navegador.','warning');}
   finally{videoButton.disabled=false;videoButton.textContent='▶ Vídeo';refreshVideo();}
  });
  const brazil=document.getElementById('chip-geo-br');if(!brazil)return;
  const desktop=matchMedia('(min-width:901px)'),activateAt=Date.parse('2026-10-25T16:55:00-03:00'),retireAt=Date.parse('2026-10-26T06:00:00-03:00');
  let generation=0,busy=false,expiryTimer;
  const chip=document.createElement('button');chip.id='chip-election';chip.className='chip chip-toggle';chip.type='button';
  chip.setAttribute('aria-controls','election-panel');chip.setAttribute('aria-expanded','false');chip.setAttribute('data-tt','Apuração presidencial · TSE');
  chip.innerHTML='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true"><path d="M4 12h16v8H4zM7 12l-2-3h4m7 0h3l2 3M10 3l7 4-4 7-7-4z"/><path d="m10 8 1 2 3-1M8 17h8"/></svg><span>Eleição</span>';document.getElementById('chips-row').insertBefore(chip,document.getElementById('more-filters-toggle'));
  const visibility=()=>{const now=Date.now();chip.hidden=!desktop.matches||now>=retireAt;clearTimeout(expiryTimer);if(desktop.matches&&now<retireAt)expiryTimer=setTimeout(visibility,Math.min(3600000,Math.max(1,(now<activateAt?activateAt:retireAt)-now)));};visibility();desktop.addEventListener('change',visibility);document.addEventListener('visibilitychange',visibility);
  const arrivals=new Set();
  window.ElectionPanel={arrivalIds:arrivals,newQuakes:items=>{
   for(const item of items||[]){if(!item||item.id==null||arrivals.has(item.id))continue;arrivals.add(item.id);if(Number(item.mag)>6)generation++;}
   if(arrivals.size>1000){const recent=[...arrivals].slice(-500);arrivals.clear();recent.forEach(id=>arrivals.add(id));}
  }};
  async function open(){
   visibility();if(busy||chip.hidden)return;if(Date.now()<activateAt){if(typeof showToast==='function')showToast('Consultas ao TSE a partir de 25/10 às 16h55 de Brasília.','info');return;}busy=true;const token=generation;chip.disabled=true;chip.setAttribute('aria-busy','true');
   try{
    await asset('css/election-results.css?v=20261018-records-drawer');
    await asset('js/election-results.js?v=20261025-tse-1655',true);
    chip.removeEventListener('click',open);desktop.removeEventListener('change',visibility);document.removeEventListener('visibilitychange',visibility);clearTimeout(expiryTimer);
    if(token===generation&&desktop.matches&&Date.now()>=activateAt&&Date.now()<retireAt)window.ElectionPanel.open();
   }catch(error){failure(error);}
   finally{busy=false;chip.disabled=false;chip.removeAttribute('aria-busy');}
  }
  chip.addEventListener('click',open);
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();


