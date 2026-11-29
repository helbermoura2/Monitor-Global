const {test,expect}=require('@playwright/test');test.use({serviceWorkers:'block',reducedMotion:'reduce'});
async function boot(page,width){await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.setViewportSize({width,height:844});await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);await page.evaluate(()=>{pausarBuscas();map.stop();map._render=()=>{};map.isMoving=()=>false;clearTimeout(cycleTimeout);pendingNewCameraQuakes.clear();pendingQuakeRevisions.clear();activeAlertingIds.clear();isFirstLoad=false;isFirstDisplay=false;window.__mgColdLoadGraceUntil=0;globalAlerts=[];globalEvents=[];CapitalWeather.pick=()=>null;WorldCapitalWeather.pick=()=>null;WorldCapitalWeather.warm=()=>{};BrazilStateFlags.isBrazil=()=>false;SeismicPaintTour.stop();PresentationLimits.clear();});await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));}
for(const width of [1280,390])test('categorias indisponíveis são omitidas sem avisos comuns sequestrarem a rotação '+width,async({page})=>{
 await boot(page,width);const r=await page.evaluate(()=>{
  const now=Date.now();globalEvents=[1,2,3,4].map(i=>({id:'q'+i,type:'earthquake',source:'QA',mag:2+i*.1,depth:10,time:now-i*3600000,coords:[-70+i,-20],place:'Sismo '+i}));
  globalAlerts=[{id:'canada-1',type:'storm',source:'ECCC',hazardNature:'warning',time:now-60000,expiresAt:now+3600000,coords:[-100,50],place:'Canadá'},{id:'canada-2',type:'storm',source:'ECCC',hazardNature:'warning',time:now-60000,expiresAt:now+3600000,coords:[-110,55],place:'Canadá'},{id:'volcano-ordinary',type:'volcano',source:'QA',time:now-60000,coords:[140,35],place:'Vulcão sem explosão'}];
  window.__mgAutoRotation=undefined;const rows=[];for(let i=0;i<12;i++){const q=selectNextAutoCycleItem();rows.push(q.type);eventoSelecionadoId=q.id;NewEventPriority.queue(globalAlerts.filter(a=>a.type==='storm'));NewEventPriority.focus();}
  return {rows,pending:NewEventPriority.hasPending()};
 });for(let i=0;i<r.rows.length;i++)expect(i%4<3?r.rows[i]==='earthquake':['storm','volcano'].includes(r.rows[i])).toBe(true);expect(new Set(r.rows.filter((_,i)=>i%4===3)).size).toBe(2);expect(r.pending).toBe(false);
});
for(const width of [1280,390])test('cada viagem abre o mundo antes de atravessar e aproximar; geometria tardia não acelera '+width,async({page})=>{
 await boot(page,width);await page.emulateMedia({reducedMotion:'no-preference'});
 await page.evaluate(()=>{window.__moves=[];map.easeTo=o=>__moves.push(o);map.stop=()=>{};eventoSelecionadoId='first';EventCamera.enter('first',{center:[-70,-20],zoom:9});});
 await page.clock.runFor(6000);
 await page.evaluate(()=>{__moves=[];eventoSelecionadoId='canada';EventCamera.enter('canada',{center:[-100,50],zoom:7});});
 const wide=await page.evaluate(()=>({zoom:__moves[0].zoom,limit:EventCamera.worldZoom(map.getCenter().lat)})),wideZoom=wide.zoom;expect(wideZoom).toBeLessThanOrEqual(wide.limit);expect(wideZoom).toBeLessThan(7);
 await page.clock.runFor(2000);await page.evaluate(()=>EventCamera.enter('canada',{center:[-105,54],zoom:8}));
 await page.clock.runFor(4000);expect(await page.evaluate(()=>__moves.map(x=>x.zoom))).toEqual([wideZoom,wideZoom]);
 await page.clock.runFor(6000);const moves=await page.evaluate(()=>__moves);expect(moves.map(x=>x.zoom)).toEqual([wideZoom,wideZoom,8]);expect(moves.every(x=>x.duration>=6000)).toBe(true);expect(moves[2].center).toEqual([-105,54]);
 const before=await page.evaluate(()=>{eventoSelecionadoId='new-quake';EventStore.setSelected('new-quake');EventCamera.enter('new-quake',{center:[140,35],zoom:9});eventoSelecionadoId='newer';EventStore.setSelected('newer');return __moves.length;});await page.clock.runFor(18000);expect(await page.evaluate(()=>__moves.length)).toBe(before);
});
test('rotação sem capitais avança três sismos, tempestade e retoma após a permanência',async({page})=>{
 await boot(page,1280);
 await page.evaluate(()=>{const now=Date.now();globalEvents=[1,2,3,4].map(i=>({id:'real-q'+i,type:'earthquake',source:'QA',mag:3,depth:10,time:now-3*3600000,coords:[-70+i*.1,-20],place:'Sismo '+i}));globalAlerts=[{id:'real-weather',type:'storm',source:'ECCC',coords:[-100,50],hazardNature:'warning',time:now-60000,expiresAt:now+3600000,place:'Canadá',sev:2}];SeismicImpact.start=()=>{};SeismicImpact.reveal=()=>{};SeismicImpact.finish=()=>{};SeismicImpact.bounds=()=>[-71,-21,-69,-19];map.easeTo=()=>{};map.flyTo=()=>{};map.stop=()=>{};map.isMoving=()=>false;window.__mgAutoRotation=undefined;showNextAutoCycleItem();});
 // Respect the live presentation deadline; scheduler rechecks may add a few ticks.
 const next=async()=>{
  const before=await page.evaluate(()=>({id:eventoSelecionadoId,left:Math.max(SeismicPaintTour.remaining(),(PresentationLimits.state()?.deadline||0)-Date.now())}));
  if(before.left>1){await page.clock.runFor(before.left-1);expect(await page.evaluate(()=>eventoSelecionadoId)).toBe(before.id);}
  let id=before.id;for(let i=0;i<80&&id===before.id;i++){await page.clock.runFor(250);id=await page.evaluate(()=>eventoSelecionadoId);}
  expect(id).not.toBe(before.id);return id;
 };
 const first=await page.evaluate(()=>eventoSelecionadoId);expect(first.startsWith('real-q')).toBe(true);
 const second=await next();expect(second.startsWith('real-q')).toBe(true);
 const third=await next();expect(third.startsWith('real-q')).toBe(true);expect(new Set([first,second,third]).size).toBe(3);
 expect(await next()).toBe('real-weather');expect((await next()).startsWith('real-q')).toBe(true);
});
test('sismo novo e lava confirmada interrompem com saída ampla e suave',async({page})=>{
 await boot(page,1280);await page.emulateMedia({reducedMotion:'no-preference'});
 const r=await page.evaluate(()=>{const now=Date.now();globalEvents=[{id:'old-world-qa',type:'earthquake',source:'QA',mag:3.4,depth:10,time:now-4*3600000,coords:[-70,-20],place:'Passado'},{id:'new-world-qa',type:'earthquake',source:'QA',mag:6.3,depth:10,time:now-60000,coords:[140,35],place:'Novo'}];SeismicImpact.start=()=>{};SeismicImpact.reveal=()=>{};SeismicImpact.finish=()=>{};SeismicImpact.bounds=id=>id==='old-world-qa'?[-71,-21,-69,-19]:[139,34,141,36];map.jumpTo({center:[-70,-20],zoom:8});window.__urgentMoves=[];map.easeTo=o=>__urgentMoves.push(o);map.flyTo=o=>__urgentMoves.push(o);map.stop=()=>{};window.__mgSoftCycle=true;showEventDetails(0,false);__urgentMoves=[];queueNewCameraQuakes([globalEvents[1]]);const newFocused=focusNextNewCameraQuake();const quake={id:eventoSelecionadoId,first:__urgentMoves[0],time:SeismicPaintTour.remaining()};window.__mgSoftCycle=true;showEventDetails(0,false);__urgentMoves=[];globalAlerts=[{id:'eruption-world-qa',type:'volcano',source:'QA',coords:[-155,19],time:now,place:'Explosão vulcânica',sev:3,vulcanicActivity:'Confirmed lava flow'}];VolcanoPriority.enqueue(globalAlerts[0],'Lava confirmada pela fonte');const eruptionFocused=VolcanoPriority.focus();clearTimeout(cycleTimeout);return {worldZoom:EventCamera.worldZoom(map.getCenter().lat),newFocused,quake,eruptionFocused,eruption:{id:eventoSelecionadoId,first:__urgentMoves[0]}};});
 expect(r.newFocused).toBe(true);expect(r.quake.id).toBe('new-world-qa');expect(r.quake.time).toBe(210000);expect(r.quake.first.zoom).toBeCloseTo(r.worldZoom,10);expect(r.quake.first.duration).toBeGreaterThanOrEqual(6000);expect(r.eruptionFocused).toBe(true);expect(r.eruption.id).toBe('eruption-world-qa');expect(r.eruption.first.zoom).toBeCloseTo(r.worldZoom,10);expect(r.eruption.first.duration).toBeGreaterThanOrEqual(6000);
});
test('aviso regional mantém vinte segundos de exibição depois da viagem, mesmo com temporizador antigo',async({page})=>{
 await boot(page,390);
 await page.evaluate(()=>{const now=Date.now();globalEvents=[{id:'before-region',type:'earthquake',source:'QA',mag:3,depth:10,time:now-3*3600000,coords:[-70,-20],place:'Anterior'}];globalAlerts=[{id:'regional-trip',type:'wind',source:'QA',hazardNature:'warning',time:now,expiresAt:now+3600000,place:'Área oficial',warningGeometry:{type:'Polygon',coordinates:[[[-106,41],[-105,41],[-105,42],[-106,42],[-106,41]]]}}];SeismicImpact.start=()=>{};SeismicImpact.reveal=()=>{};SeismicImpact.finish=()=>{};map.easeTo=()=>{};map.fitBounds=()=>{};map.stop=()=>{};map.isMoving=()=>false;window.__mgSoftCycle=true;showEventDetails(0,false);clearTimeout(cycleTimeout);window.__mgRotationDisplay=true;window.__mgSoftCycle=true;showAlertDetails(globalAlerts[0],false);window.__mgRotationDisplay=false;});
 await expect.poll(()=>page.evaluate(()=>PresentationLimits.state()?.deadline-Date.now())).toBe(38000);
 await page.clock.runFor(30000);expect(await page.evaluate(()=>eventoSelecionadoId)).toBe('regional-trip');
 await page.clock.runFor(8000);expect(await page.evaluate(()=>eventoSelecionadoId)).toBe('before-region');
});
