const {test,expect}=require('@playwright/test');test.use({serviceWorkers:'block',reducedMotion:'reduce'});
for(const width of [1280,390])test('sequência do epicentro à pintura respeita pausas, guarda o evento e não usa frentes P/S '+width,async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.setViewportSize({width,height:844});await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);await page.evaluate(()=>{pausarBuscas();map._render=()=>{};map.easeTo=o=>{map.jumpTo(o);return map;};});
 await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));
 await page.evaluate(()=>{
  clearTimeout(cycleTimeout);pendingNewCameraQuakes.clear();pendingQuakeRevisions.clear();activeAlertingIds.clear();isFirstLoad=false;isFirstDisplay=false;globalAlerts=[];
  globalEvents=[{id:'past-tour',type:'earthquake',source:'QA',place:'Sismo passado',coords:[-70,-20],mag:3.4,depth:10,time:Date.now()-12*3600000}];
  window.__cameraCalls=[];window.__paintCalls=[];
  SeismicFocus.move=(c,camera,ms)=>{__cameraCalls.push({...camera,duration:ms,padding:{top:0,right:0,bottom:0,left:0}});};map.easeTo=o=>__cameraCalls.push(o);map.flyTo=o=>__cameraCalls.push(o);map.stop=()=>{};
  SeismicImpact.start=(c,full)=>__paintCalls.push({start:c,full});SeismicImpact.reveal=(r,full)=>__paintCalls.push({r,full});SeismicImpact.finish=()=>__paintCalls.push({finish:true});SeismicImpact.bounds=()=>[-71,-21,-69,-19];
  window.__mgSoftCycle=true;window.__mgRotationDisplay=true;showEventDetails(0,false);window.__mgRotationDisplay=false;
 });
 expect(await page.evaluate(()=>__mgPaintTourState.stage)).toBe('epicenter-enter');expect(await page.evaluate(()=>PresentationLimits.state())).toBe(null);
 const stages=[];for(const [ms,stage]of [[6000,'epicenter-hold'],[5000,'paint-opening'],[12000,'area-hold'],[5000,'epicenter-return'],[4000,'epicenter-second-hold'],[7000,'area-final-opening'],[10000,'area-final-hold']]){
  await page.clock.runFor(ms);stages.push(await page.evaluate(()=>__mgPaintTourState?.stage));expect(stages.at(-1)).toBe(stage);expect(await page.evaluate(()=>eventoSelecionadoId)).toBe('past-tour');
 }
 const check=await page.evaluate(()=>({remaining:SeismicPaintTour.remaining(),calls:__cameraCalls,paint:__paintCalls,startState:__mgPaintTourState,layers:['wave-front-p-line','wave-front-s-line'].map(id=>map.getLayoutProperty(id,'visibility'))}));
 expect(check.paint[0].full).toBe(true);expect(check.remaining).toBe(7000);expect(check.startState.past).toBe(true);expect(check.layers).toEqual(['none','none']);expect(check.paint.some(c=>c.finish)).toBe(true);expect(check.calls.some(c=>c.bounds?.join(',')==='-71,-21,-69,-19')).toBe(true);
 const area=check.calls.find(c=>c.bounds?.join(',')==='-71,-21,-69,-19'),focus=check.calls.find(c=>!c.bounds&&c.zoom>=8);expect(area.zoom).toBeLessThan(focus.zoom-1);expect(area.padding).toEqual({top:0,right:0,bottom:0,left:0});expect(area.center[0]).toBeGreaterThan(-71);expect(area.center[0]).toBeLessThan(-69);expect(area.center[1]).toBeGreaterThan(-22);expect(area.center[1]).toBeLessThan(-18);
 await page.clock.runFor(7000);expect(await page.evaluate(()=>__mgPaintTourState)).toBe(null);
});
test('troca de seleção cancela todos os movimentos pendentes da pintura',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);await page.evaluate(()=>{pausarBuscas();map._render=()=>{};map.easeTo=o=>{map.jumpTo(o);return map;};});await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));
 const before=await page.evaluate(()=>{clearTimeout(cycleTimeout);window.__tourMoves=[];map.easeTo=o=>__tourMoves.push(o);SeismicImpact.start=()=>{};SeismicImpact.bounds=()=>[-71,-21,-69,-19];const q={id:'cancel-tour',coords:[-70,-20],mag:4,depth:10,time:Date.now()};eventoSelecionadoId=q.id;EventStore.setSelected(q.id);SeismicPaintTour.start(q,7);eventoSelecionadoId='different';EventStore.setSelected('different');clearTimeout(cycleTimeout);return __tourMoves.length;});await page.clock.runFor(60000);expect(await page.evaluate(()=>__tourMoves.length)).toBe(before);expect(await page.evaluate(()=>SeismicPaintTour.remaining())).toBe(0);
});
test('pintura real inclui as faixas fracas nos limites do enquadramento',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.evaluate(()=>{pausarBuscas();clearTimeout(cycleTimeout);map._render=()=>{};map.easeTo=o=>{map.jumpTo(o);return map;};globalAlerts=[];isFirstLoad=false;isFirstDisplay=false;globalEvents=[{id:'real-paint-past',type:'earthquake',source:'QA',coords:[-47,-23],mag:3.4,depth:5,time:Date.now()-12*3600000,place:'Sismo passado Brasil'}];window.__mgSoftCycle=true;window.__mgRotationDisplay=true;showEventDetails(0,false);window.__mgRotationDisplay=false;});
 await page.waitForFunction(()=>SeismicImpact.bounds('real-paint-past'),{},{timeout:15000});
 const r=await page.evaluate(async()=>{const c={id:'real-paint-past',lng:-47,lat:-23,mag:3.4,depth:5},data=await SeismicImpact.snapshot(c),b=SeismicImpact.bounds(c.id);let outside=0,weak=0;for(const f of data.features){if(f.properties.pga<2.1)weak++;for(const poly of f.geometry.coordinates)for(const ring of poly)for(const [x,y]of ring)if(x<b[0]-.00001||x>b[2]+.00001||y<b[1]-.00001||y>b[3]+.00001)outside++;}SeismicPaintTour.stop();clearTimeout(cycleTimeout);return {outside,weak,features:data.features.length};});
 expect(r.features).toBeGreaterThan(0);expect(r.weak).toBeGreaterThan(0);expect(r.outside).toBe(0);
});
test('destaque ao vivo exige M6 e impacto, respeita a origem e expira',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());
 await page.emulateMedia({reducedMotion:'no-preference'});
 await page.goto('/',{waitUntil:'domcontentloaded'});
 await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.clock.install();
 await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));
 const quake=await page.evaluate(()=>{
  pausarBuscas();clearTimeout(cycleTimeout);map._render=()=>{};
  globalAlerts=[];
  const q={id:'new-m6',type:'earthquake',source:'QA',coords:[-70,-20],mag:6.2,depth:10,time:Date.now()-60000,place:'Novo forte'};
  globalEvents=[q];eventoSelecionadoId=q.id;window.__mgQuakePresentationMode='new';
  SeismicFocus.move=()=>{};
  SeismicPaintTour.start(q,7);
  return q;
 });
 const visibility=()=>page.evaluate(()=>['p','s','pkp'].map(phase=>map.getLayoutProperty('wave-front-'+phase+'-line','visibility')));
 expect(await visibility()).toEqual(['none','none','none']);
 expect(await page.evaluate(()=>SeismicPaintTour.remaining())).toBe(210000);
 const eligibility=await page.evaluate(q=>{
  const weak=SeismicPaintTour.liveReason({...q,mag:5.9,sourceMmi:7,sourceFelt:3});
  const offshore=SeismicPaintTour.liveReason({...q,sourceMmi:7});
  const expired=SeismicPaintTour.liveReason({...q,time:Date.now()-600000,sourceMmi:7,sourceFelt:3});
  globalAlerts=[{type:'tsunami',official:true,hazardNature:'warning',sev:4,coords:q.coords,time:Date.now(),originTime:q.time}];
  const tsunami=SeismicPaintTour.liveReason(q);
  globalAlerts=[];
  window.exposicaoPopulacionalDoEvento=()=>({status:'available',ranges:[{population:100},{population:10},{population:3}]});
  const exposure=SeismicPaintTour.liveReason(q);
  delete window.exposicaoPopulacionalDoEvento;
  Object.assign(globalEvents[0],{sourceMmi:6,sourceFelt:3});
  return {weak,offshore,expired,tsunami,exposure};
 },quake);
 expect(eligibility).toEqual({weak:'',offshore:'',expired:'',tsunami:'Aviso oficial de tsunami associado',exposure:expect.stringContaining('intensidade VI')});
 await page.clock.runFor(1000);
 expect(await visibility()).toEqual(['visible','visible','none']);
 await expect(page.locator('.wave-front-status')).toContainText('M6.2');
 expect(await page.evaluate(()=>__mgWaveFrontState.originTime)).toBe(quake.time);
 expect(await page.evaluate(()=>__mgWaveFrontState.elapsedS)).toBe(61);
 await page.clock.runFor(90000);
 expect(await visibility()).toEqual(['none','none','none']);
 await expect(page.locator('.wave-front-status')).toHaveCount(0);
});
test('M5 só entra com evidência de tremor forte em localidade',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());
 await page.goto('/',{waitUntil:'domcontentloaded'});
 await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.clock.install();
 await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));
 const begin=kind=>page.evaluate(kind=>{
  pausarBuscas();clearTimeout(cycleTimeout);map._render=()=>{};
  const q={id:kind,type:'earthquake',source:'QA',coords:[-44,-15],mag:kind==='grid'?5.2:5.6,depth:9,time:Date.now()-60000,sourceMmi:7,sourceFelt:10};
  globalAlerts=[];globalEvents=[q];eventoSelecionadoId=q.id;window.__mgQuakePresentationMode='new';
  SeismicFocus.move=()=>{};SeismicImpact.start=()=>{};
  RuptureShaking.query=async()=>null;
  EventProducts.shaking=async()=>({grid:{nx:2,ny:2,x0:-45,x1:-44,y0:-16,y1:-15,values:[3,4,5,7]}});
  fetchLugaresPopulosos=async()=>[{lng:kind==='grid'?-44:-46,lat:-15,pop:300}];
  EventProducts.felt=async()=>({data:{features:[{properties:{cdi:7,nresp:kind==='dyfi'?3:1}}]}});
  SeismicPaintTour.start(q,7);
 },kind);
 await begin('offshore');
 await page.clock.runFor(1000);
 await expect(page.locator('.wave-front-status')).toHaveCount(0);
 await begin('dyfi');
 await page.clock.runFor(1000);
 await expect(page.locator('.wave-front-status')).toContainText('Relatos agrupados pelo USGS');
 await begin('grid');
 await page.clock.runFor(1000);
 await expect(page.locator('.wave-front-status')).toContainText('Mapa oficial');
});
for(const [width,ageMinutes] of [[1280,1080],[390,1080],[1280,10],[390,10]])test('M2,4 histórico no aleatório já chega pintado em azul e mantém a área até sair '+width+' idade '+ageMinutes+' min',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.setViewportSize({width,height:844});await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.evaluate(ageMinutes=>{pausarBuscas();map._render=()=>{};map.easeTo=o=>{map.jumpTo(o);return map;};clearTimeout(cycleTimeout);pendingNewCameraQuakes.clear();pendingQuakeRevisions.clear();activeAlertingIds.clear();isFirstLoad=false;isFirstDisplay=false;globalAlerts=[];globalEvents=[{id:'past-australia-small',type:'earthquake',source:'QA',coords:[117.04,-31.15],mag:2.4,depth:3,time:Date.now()-ageMinutes*60000,place:'Oeste da Austrália'}];},ageMinutes);
 await page.clock.install();await page.clock.pauseAt(await page.evaluate(()=>Date.now()+1000));
 await page.evaluate(()=>{window.__mgSoftCycle=true;window.__mgRotationDisplay=true;showEventDetails(0,false);window.__mgRotationDisplay=false;});
 await page.waitForFunction(()=>__mgSeismicImpactState?.id==='past-australia-small'&&__mgSeismicImpactState.features>0);
 const read=()=>page.evaluate(()=>({stage:__mgPaintTourState?.stage,impact:__mgSeismicImpactState.stage,filter:map.getFilter('quake-impact-fill'),visible:map.getLayoutProperty('quake-impact-fill','visibility'),colors:map.getSource('quake-impact').serialize().data.features.map(f=>f.properties.color)}));
 await expect.poll(async()=>{await page.clock.runFor(50);return (await read()).colors.length;}).toBeGreaterThan(0);
 const initial=await read();expect(initial.stage).toBe('epicenter-enter');expect(initial.impact).toBe('impact');expect(initial.filter==null).toBe(true);expect(initial.visible).toBe('visible');
 expect(initial.colors.length).toBeGreaterThan(0);expect(initial.colors.every(c=>{const [r,g,b]=c.match(/\d+/g).map(Number);return b>g&&g>r;})).toBe(true);
 await page.clock.runFor(11000);expect((await read()).impact).toBe('impact');expect((await read()).filter==null).toBe(true);
 await page.clock.runFor(38000);expect((await read()).stage).toBe('area-final-hold');expect((await read()).visible).toBe('visible');
 await page.evaluate(()=>{SeismicPaintTour.stop();clearTimeout(cycleTimeout);globalAlerts=[{id:'next-weather',type:'storm',source:'QA',time:Date.now(),coords:[-100,50],place:'Outro evento'}];showAlertDetails(globalAlerts[0],false);});expect(await page.evaluate(()=>Boolean(map.getSource('quake-impact')))).toBe(false);
});
test('sismo fraco profundo informa quando o modelo não tem área em terra para pintar',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());await page.goto('/',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.evaluate(()=>{pausarBuscas();clearTimeout(cycleTimeout);map._render=()=>{};map.easeTo=o=>{map.jumpTo(o);return map;};globalAlerts=[];isFirstLoad=false;isFirstDisplay=false;globalEvents=[{id:'deep-small',type:'earthquake',source:'QA',coords:[117.04,-31.15],mag:1.9,depth:77,time:Date.now()-18*3600000,place:'Histórico profundo'}];window.__mgSoftCycle=true;showEventDetails(0,false);});
 await expect(page.locator('.seismic-impact-status')).toContainText('Nenhuma faixa acima do limiar desenhável em terra');
 await page.evaluate(()=>SeismicImpact.finish());await expect(page.locator('.seismic-impact-status')).toContainText('Nenhuma faixa acima do limiar desenhável em terra');expect(await page.evaluate(()=>map.getSource('quake-impact').serialize().data.features.length)).toBe(0);
});

test('a troca para um sismo novo passa pelo globo mesmo quando chega um mapa de intensidade',async({page})=>{
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());
 await page.goto('/',{waitUntil:'domcontentloaded'});
 await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.clock.install();
 await page.clock.pauseAt(await page.evaluate(()=>Date.now()+10000));
 const start=await page.evaluate(()=>{
  pausarBuscas();clearTimeout(cycleTimeout);map._render=()=>{};
  globalAlerts=[];
  const previous={id:'camera-previous',type:'earthquake',coords:[-70,-20],mag:5.1,depth:10,time:Date.now()-3600000,place:'Anterior',source:'QA'};
  const next={...previous,id:'camera-next',coords:[158,53],mag:6.2,time:Date.now()-60000,sourceMmi:6,sourceFelt:3,place:'Novo'};
  globalEvents=[previous,next];
  eventoSelecionadoId=previous.id;
  EventCamera.enter(previous.id,SeismicFocus.epicenter({lng:-70,lat:-20},7));
  window.__qaCameraMoves=[];
  const jump=map.jumpTo.bind(map);
  map.easeTo=options=>{__qaCameraMoves.push({kind:'journey',zoom:options.zoom});return jump(options);};
  SeismicFocus.move=()=>__qaCameraMoves.push({kind:'direct'});
  showEventDetails(1,true);
  SeismicPaintTour.ready({id:next.id,lng:158,lat:53,mag:6.2,depth:10});
  return {stage:EventCamera.state()?.stage,moves:__qaCameraMoves,origin:__mgWaveFrontState?.originTime,expectedOrigin:next.time};
 });
 expect(start.stage).toBe('out');
 expect(start.moves).toEqual([{kind:'journey',zoom:expect.any(Number)}]);
 expect(start.origin).toBe(start.expectedOrigin);
 await page.clock.runFor(6000);
 expect(await page.evaluate(()=>EventCamera.state()?.stage)).toBe('travel');
 await page.clock.runFor(6000);
 expect(await page.evaluate(()=>EventCamera.state()?.stage)).toBe('approach');
 await page.clock.runFor(6000);
 const result=await page.evaluate(()=>({finished:EventCamera.state()?.finished,moves:__qaCameraMoves}));
 expect(result.finished).toBe(true);
 expect(result.moves.map(move=>move.kind)).toEqual(['journey','journey','journey']);
 expect(result.moves[0].zoom).toBeCloseTo(result.moves[1].zoom,5);
 expect(result.moves[2].zoom).toBeGreaterThan(result.moves[1].zoom);
});
