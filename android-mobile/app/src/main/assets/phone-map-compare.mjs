// Dual view, local controllers, explicit independent observation times.
// No additional credentials, no third map, no copied external comparison library.
const $=id=>document.getElementById(id),pane=$('compare-pane'),info=$('compare-info'),status=$('compare-status'),host=$('compare-controls');
let primary=null,secondary=null,satellite=null,observer=null,frameObserver=null,open=false,lock=false,serial=0,loadTimer=0;
export function cameraState(map){
 const c=map.getCenter(),zoom=map.getZoom(),bearing=map.getBearing(),pitch=map.getPitch();
 if(![c.lng,c.lat,zoom,bearing,pitch].every(Number.isFinite))return null;
 return {center:[c.lng,c.lat],zoom,bearing,pitch};
}
export function sameCamera(a,b){
 if(!a||!b)return false;
 const angle=(x,y)=>Math.abs(((x-y+180)%360+360)%360-180);
 return angle(a.center[0],b.center[0])<1e-5&&Math.abs(a.center[1]-b.center[1])<1e-5&&Math.abs(a.zoom-b.zoom)<1e-5&&angle(a.bearing,b.bearing)<1e-4&&Math.abs(a.pitch-b.pitch)<1e-4;
}
function sync(from,to){
 if(!open||lock||!from||!to)return;
 const camera=cameraState(from);if(!camera||sameCamera(camera,cameraState(to)))return;
 lock=true;try{to.jumpTo(camera);}finally{lock=false;}
}
const fromPrimary=()=>sync(primary,secondary),fromSecondary=()=>sync(secondary,primary);
function close(message){
 serial++;open=false;clearTimeout(loadTimer);observer?.disconnect();observer=null;frameObserver?.disconnect();frameObserver=null;$('compare-frame-label').textContent='Aguardando imagem da fonte';
 primary?.off('move',fromPrimary);secondary?.off('move',fromSecondary);
 try{satellite?.destroy();}catch{}satellite=null;
 try{secondary?.remove();}catch{}secondary=null;
 host.replaceChildren();pane.hidden=true;info.hidden=true;document.body.classList.remove('map-comparing');$('compare-toggle').setAttribute('aria-pressed','false');
 const old=primary;primary=null;try{old?.resize();}catch{}
 if(typeof message==='string'&&message){status.textContent=message;$('compare-toggle').title=message;}else $('compare-toggle').title='';
}
function start(){
 if(open){close();return;}
 const map=window.MonitorMap?.comparisonMap?.();if(!map||!window.maplibregl||!window.BrazilSatellite){$('compare-toggle').title='Mapa indisponível';return;}
 primary=map;const initial=cameraState(primary);if(!initial){primary=null;return;}
 window.dispatchEvent(new Event('argos-stations-pause'));window.dispatchEvent(new Event('argos-models-pause'));window.dispatchEvent(new Event('argos-hail-pause'));window.dispatchEvent(new Event('argos-history-pause'));
 open=true;const ticket=++serial;pane.hidden=false;info.hidden=false;document.body.classList.add('map-comparing');
 $('compare-toggle').setAttribute('aria-pressed','true');status.textContent='Carregando mapa de satélite…';window.MonitorMap.closeStationMenu();window.MonitorMap.returnToMap?.();
 try{
  primary.resize();
  secondary=new maplibregl.Map({container:'compare-map',...initial,minZoom:2,maxZoom:10,renderWorldCopies:false,pixelRatio:Math.min(window.devicePixelRatio||1,1),maxTileCacheSize:32,fadeDuration:0,attributionControl:false,style:{version:8,sources:{imagery:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19,attribution:'Esri, Maxar, Earthstar Geographics'}},layers:[{id:'imagery',type:'raster',source:'imagery',paint:{'raster-fade-duration':0}}]}});
  primary.on('move',fromPrimary);secondary.on('move',fromSecondary);
  secondary.on('webglcontextlost',()=>{if(open&&serial===ticket)close('Comparação encerrada: limite gráfico do aparelho.');});
  secondary.on('error',e=>{if(open&&serial===ticket&&e.sourceId==='imagery')status.textContent='Imagem de base indisponível; verifique a conexão.';});
  secondary.on('load',()=>{
   if(!open||ticket!==serial)return;clearTimeout(loadTimer);
   try{
    satellite=window.BrazilSatellite.create({map:secondary,host,enabled:true});
    const sourceStatus=host.querySelector('.br-satellite-status');
    const syncLabel=()=>{$('compare-frame-label').textContent=sourceStatus?.textContent||'Aguardando imagem da fonte';};
    syncLabel();if(sourceStatus&&typeof MutationObserver==='function'){frameObserver=new MutationObserver(syncLabel);frameObserver.observe(sourceStatus,{childList:true,characterData:true,subtree:true});}
    status.textContent='Câmeras sincronizadas · mapa superior independente · consulte o horário do satélite abaixo.';
    sync(primary,secondary);
   }catch{close('Não foi possível iniciar o satélite da comparação.');}
  });
  if(typeof ResizeObserver==='function'){observer=new ResizeObserver(()=>{if(open){primary?.resize();secondary?.resize();sync(primary,secondary);}});observer.observe(pane);}
  loadTimer=setTimeout(()=>{if(open&&serial===ticket)close('Segundo mapa não carregou. Tente novamente.');},30000);
 }catch{close('Segundo mapa indisponível neste aparelho.');}
}
$('compare-toggle').setAttribute('aria-pressed','false');$('compare-toggle').addEventListener('click',start);$('compare-close').addEventListener('click',()=>close());$('compare-settings').addEventListener('click',()=>info.scrollIntoView({block:'start'}));
window.addEventListener('argos-compare-pause',()=>close());window.addEventListener('pagehide',()=>close());
