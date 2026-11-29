const{test,expect}=require('@playwright/test');test.use({serviceWorkers:'block',reducedMotion:'reduce'});
async function boot(page,width=1280,{stale=false}={}){await page.setViewportSize({width,height:900});await page.route('**/*',r=>{const u=new URL(r.request().url());if(u.pathname==='/data/cemaden-alerts.json')return r.fulfill({json:{version:1,checkedAt:Date.now()-(stale?46*60000:0),alerts:[{id:'cemaden-1',ibge:'3550308',city:'SÃO PAULO',uf:'SP',event:'Movimentos de Massa - Moderado',level:'Moderado',status:1,lat:-23.55,lng:-46.63,sourceUpdatedText:'2026-10-16 03:39:49.659'}]}});if(u.hostname==='127.0.0.1')return r.continue();return r.abort();});await page.goto('/');await page.waitForFunction(()=>__mgMapReady&&!__fetchGlobalFeedsEmAndamento&&window.EventReplay);await page.evaluate(()=>{pausarBuscas();PeriodicScheduler.cancel('correlation');clearTimeout(cycleTimeout);EventCamera.cancel();SeismicPaintTour.stop();stopWaveFront();stopFeltZone();pendingNewCameraQuakes.clear();pendingQuakeRevisions.clear();PresentationLimits.clear();for(const l of map.getStyle().layers)if(l.type==='raster')map.removeLayer(l.id);const now=Date.now();globalEvents=[{id:'replay-q',type:'earthquake',mag:6.6,depth:10,time:now-3600000,coords:[-46.63,-23.55],place:'Sismo passado',source:'QA'}];globalAlerts=[{id:'volcano-q',type:'volcano',source:'VAAC Darwin',time:now,reportAt:now,coords:[127.6,1.5],place:'Vulcão de teste',ashStatus:'RE-SUSPENDED VA',ashHeight:'SFC/FL150 MOV NE 10KT',detail:'RE-SUSPENDED VA',link:'https://www.bom.gov.au/products/Volc_ash_latest.shtml'}];showEventDetails(0,false);clearTimeout(cycleTimeout);});}
for(const width of [1280,390])test('volcano context and official municipal risk references work '+width,async({page})=>{await boot(page,width);await page.evaluate(()=>{showAlertDetails(globalAlerts[0],false);clearTimeout(cycleTimeout);});await page.locator('#pd-event-insights').getByRole('button',{name:'Atividade',exact:true}).click();await expect(page.locator('#monitor-workbench-dialog')).toContainText('Cinzas ressuspensas');await expect(page.locator('#monitor-workbench-dialog')).toContainText('15.000 pés');await expect(page.locator('#monitor-workbench-dialog')).toContainText('NE 10KT');await page.screenshot({path:'/tmp/volcano-context-'+width+'.png'});await page.getByRole('button',{name:'Fechar',exact:true}).click();await page.evaluate(()=>MonitorWorkbench.open('brazil'));await expect(page.locator('#monitor-workbench-dialog')).toContainText('SÃO PAULO / SP');await expect(page.locator('#monitor-workbench-dialog')).toContainText('fuso não indicado');await page.screenshot({path:'/tmp/brazil-risks-'+width+'.png'});await page.getByRole('button',{name:'Mostrar municípios no mapa',exact:true}).click();await expect(page.locator('#cemaden-current-legend')).toContainText('referência municipais');expect(await page.evaluate(()=>BrazilRisk.state().count)).toBe(1);await page.evaluate(()=>{showEventDetails(0,false);clearTimeout(cycleTimeout);});await expect(page.locator('#cemaden-current-legend')).toHaveCount(0);});
test('stale municipal snapshot is not displayed as current or as no risk',async({page})=>{await boot(page,390,{stale:true});await page.evaluate(()=>MonitorWorkbench.open('brazil'));await expect(page.locator('#monitor-workbench-dialog')).toContainText('Catálogo sem consulta recente');await expect(page.locator('#monitor-workbench-dialog .brazil-risk-row')).toHaveCount(0);await expect(page.getByRole('button',{name:'Mostrar municípios no mapa'})).toHaveCount(0);});
for(const width of [1280,390])test('replay preserves event origin, is silent and supports pause/step/speed/stop '+width,async({page})=>{await boot(page,width);await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));const before=await page.evaluate(()=>{window.__replaySounds=[];playAlertTone=(...a)=>__replaySounds.push(a);return {time:globalEvents[0].time,id:eventoSelecionadoId,count:globalEvents.length};});await page.locator('#pd-event-insights').getByRole('button',{name:/^Rever evento/}).click();await expect(page.locator('#event-replay-bar')).toContainText('REPRODUÇÃO');await page.getByRole('button',{name:'Pausar',exact:true}).click();await page.clock.runFor(20000);expect(await page.evaluate(()=>EventReplay.state().index)).toBe(0);await page.getByRole('button',{name:'Retomar',exact:true}).click();await page.getByRole('button',{name:'Próxima etapa',exact:true}).click();expect(await page.evaluate(()=>EventReplay.state().index)).toBe(1);await page.getByLabel('Velocidade da reprodução').selectOption('2');expect(await page.evaluate(()=>EventReplay.state().speed)).toBe(2);expect(await page.evaluate(()=>({time:globalEvents[0].time,id:eventoSelecionadoId,count:globalEvents.length}))).toEqual(before);expect(await page.evaluate(()=>__replaySounds.length)).toBe(0);await page.screenshot({path:'/tmp/event-replay-'+width+'.png',animations:'disabled'});await page.getByRole('button',{name:'Encerrar reprodução'}).click();await expect(page.locator('#event-replay-bar')).toHaveCount(0);});
test('new event stops replay without restoring old camera; native drag can pause it',async({page})=>{await boot(page);await page.evaluate(()=>{EventReplay.start(globalEvents[0]);map.fire('dragstart',{originalEvent:{type:'mousedown'}});});expect(await page.evaluate(()=>EventReplay.state().paused)).toBe(true);await page.evaluate(()=>{globalEvents.push({...globalEvents[0],id:'new-m8',mag:8,time:Date.now(),coords:[140,35]});showEventDetails(1,true);clearTimeout(cycleTimeout);});expect(await page.evaluate(()=>EventReplay.isActive())).toBe(false);await expect(page.locator('#event-replay-bar')).toHaveCount(0);expect(await page.evaluate(()=>eventoSelecionadoId)).toBe('new-m8');});
test('menus expose saved places and Brazilian risks; legacy replay entry uses the new review',async({page})=>{await boot(page,390);await page.locator('#fab-menu').click();await page.getByRole('button',{name:'Meus lugares',exact:true}).click();await expect(page.locator('#monitor-workbench-dialog')).toContainText('Até 8 lugares');await page.getByRole('button',{name:'Fechar',exact:true}).click();
 // Distinct menu openings must clear the shared 450ms pointerup/click debounce.
 await page.waitForTimeout(500);await page.locator('#fab-menu').click();await page.getByRole('button',{name:'Riscos no Brasil',exact:true}).click();await expect(page.locator('#monitor-workbench-dialog')).toContainText('SÃO PAULO');await page.getByRole('button',{name:'Fechar',exact:true}).click();await page.evaluate(()=>menuAcao('replay'));await expect(page.locator('#event-replay-bar')).toContainText('REPRODUÇÃO');});
test('natural replay completes quietly and saved map references clear on selection',async({page})=>{await boot(page);await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));await page.evaluate(()=>{EventReplay.start(globalEvents[0]);});for(const ms of [11100,12100,13100,17100])await page.clock.runFor(ms);expect(await page.evaluate(()=>EventReplay.isActive())).toBe(false);await page.evaluate(()=>{MonitorWorkbench.addPlace({name:'Casa',lat:-23.55,lng:-46.63});MonitorWorkbench.open('places');});await page.getByRole('button',{name:'Ver lugar no mapa',exact:true}).click();await expect(page.locator('.saved-place-marker')).toContainText('Casa');await page.evaluate(()=>{showAlertDetails(globalAlerts[0],false);clearTimeout(cycleTimeout);});await expect(page.locator('.saved-place-marker')).toHaveCount(0);});
test('legacy catalog records without a type still expose sequence and replay as earthquakes',async({page})=>{await boot(page);await page.evaluate(()=>{delete globalEvents[0].type;showEventDetails(0,false);clearTimeout(cycleTimeout);});await expect(page.locator('#pd-event-insights').getByRole('button',{name:'Sequência',exact:true})).toBeVisible();await page.getByRole('button',{name:/^Rever evento/}).click();await expect(page.locator('#event-replay-bar')).toContainText('Epicentro');expect(await page.evaluate(()=>EventReplay.state().id)).toBe('replay-q');});

test('replay mostra as ondas estimadas a partir de M6,0 e acompanha os controles',async({page})=>{
 await page.emulateMedia({reducedMotion:'no-preference'});
 await boot(page);
 await page.clock.install();
 await page.clock.pauseAt(await page.evaluate(()=>Date.now()+10000));
 const layer=()=>page.evaluate(()=>map.getLayoutProperty('wave-front-s-line','visibility'));
 await page.evaluate(()=>EventReplay.start({...globalEvents[0],mag:5.9}));
 expect(await layer()).toBe('none');
 await page.evaluate(()=>EventReplay.start({...globalEvents[0],mag:6}));
 expect(await layer()).toBe('visible');
 await expect(page.locator('.wave-front-status')).toContainText('Reprodução · M6.0');
 await page.clock.runFor(3000);
 const elapsed=()=>page.evaluate(()=>__mgWaveFrontState.elapsedS);
 expect(await elapsed()).toBeCloseTo(3,0);
 await page.evaluate(()=>EventReplay.pause());
 await page.clock.runFor(3000);
 expect(await elapsed()).toBeCloseTo(3,0);
 await page.getByRole('button',{name:'Próxima etapa'}).click();
 await page.clock.runFor(300);
 expect(await elapsed()).toBeCloseTo(11,0);
 await page.getByRole('button',{name:'Encerrar reprodução'}).click();
 expect(await layer()).toBe('none');
});

test('replay de Yelizovo enquadra as ondas de um sismo a 191 km',async({page})=>{
 await page.emulateMedia({reducedMotion:'no-preference'});
 await boot(page);
 await page.evaluate(async()=>{
  map._render=()=>{};
  map.flyTo=camera=>map.jumpTo(camera);
  Object.assign(globalEvents[0],{coords:[158.22,53.67],mag:6.7,depth:191,place:'Yelizovo, Rússia'});
  showEventDetails(0,false);
  clearTimeout(cycleTimeout);
  await GlobalQuakeTravel.load();
 });
 await page.getByRole('button',{name:'Rever evento · Ondas',exact:true}).click();
 await expect(page.locator('#event-replay-bar')).toContainText('Yelizovo');
 await expect(page.locator('.wave-front-status')).toContainText('Aguardando as ondas');
 await page.evaluate(()=>{
  const next=Array.from(document.querySelectorAll('#event-replay-bar button')).find(button=>button.textContent==='Próxima etapa');
  next.click();next.click();next.click();
 });
 await expect.poll(()=>page.evaluate(()=>__mgWaveFrontState?.radii.p||0)).toBeGreaterThan(180);
 const pointsVisible=await page.evaluate(()=>{
  const canvas=map.getCanvas();
  const point=map.project(destinoGeodesico(53.67,158.22,__mgWaveFrontState.radii.p,0));
  return point.x>=0&&point.x<=canvas.clientWidth&&point.y>=0&&point.y<=canvas.clientHeight;
 });
 expect(pointsVisible).toBe(true);
});
