#!/usr/bin/env node
/* Real Chromium/WebGL startup check. All assets come from the APK; tiles stay offline. */
'use strict';
const fs=require('node:fs'),path=require('node:path'),os=require('node:os'),zlib=require('node:zlib'),assert=require('node:assert/strict'),{execFileSync}=require('node:child_process');
const {chromium}=require('@playwright/test');
const args=process.argv.slice(2);
function option(name){const i=args.indexOf(name);if(i<0)return null;if(!args[i+1]||args[i+1].startsWith('--'))throw new Error(name+' exige um valor');return args[i+1];}
const apk=option('--apk'),assetRoot=option('--asset-root');
const build=fs.readFileSync(path.join(__dirname,'../app/build.gradle'),'utf8').match(/versionCode\s+(\d+)/)[1],assetPrefix='/assets/v'+build+'/';
if(Boolean(apk)===Boolean(assetRoot))throw new Error('Use --apk arquivo.apk OU --asset-root pasta/contendo/phone-map.html');
const output=path.resolve(option('--output-dir')||path.join(__dirname,'../app/build/reports/map-browser'));
fs.mkdirSync(output,{recursive:true});
function tilePng(width=256,height=256){
 const raw=Buffer.alloc(height*(1+width*4));
 for(let y=0;y<height;y++)for(let x=0;x<width;x++){const i=y*(1+width*4)+1+x*4,shade=((x>>5)+(y>>5))%2;raw[i]=20+shade*14;raw[i+1]=55+shade*14;raw[i+2]=80+shade*14;raw[i+3]=255;}
 function crc(bytes){let c=0xffffffff;for(const b of bytes){c^=b;for(let bit=0;bit<8;bit++)c=(c>>>1)^((c&1)?0xedb88320:0);}return(c^0xffffffff)>>>0;}
 function chunk(name,data){const type=Buffer.from(name),length=Buffer.alloc(4),checksum=Buffer.alloc(4);length.writeUInt32BE(data.length);checksum.writeUInt32BE(crc(Buffer.concat([type,data])));return Buffer.concat([length,type,data,checksum]);}
 const header=Buffer.alloc(13);header.writeUInt32BE(width);header.writeUInt32BE(height,4);header[8]=8;header[9]=6;
 return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',header),chunk('IDAT',zlib.deflateSync(raw)),chunk('IEND',Buffer.alloc(0))]);
}
let temporary=null,browser=null;
(async()=>{
 let assets;
 if(apk){temporary=fs.mkdtempSync(path.join(os.tmpdir(),'monitor-map-apk-'));execFileSync('python3',['-c',`import pathlib,sys,zipfile
destination=pathlib.Path(sys.argv[2])
with zipfile.ZipFile(sys.argv[1]) as archive:
 for entry in archive.infolist():
  p=pathlib.PurePosixPath(entry.filename)
  if not p.parts or p.parts[0]!='assets' or '..' in p.parts or entry.is_dir(): continue
  target=destination.joinpath(*p.parts);target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(archive.read(entry))
`,path.resolve(apk),temporary]);assets=path.join(temporary,'assets');}else assets=path.resolve(assetRoot);
 for(const file of ['phone-map.html','phone-map.js','phone-map.css','vendor/maplibre-gl.js','vendor/maplibre-gl.css'])assert.ok(fs.existsSync(path.join(assets,file)),'asset real do APK: '+file);
 const launch={headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--use-angle=swiftshader','--enable-unsafe-swiftshader']};
 if(process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH)launch.executablePath=process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;else launch.channel='chrome';
 browser=await chromium.launch(launch);
 const page=await browser.newPage({viewport:{width:412,height:740},deviceScaleFactor:2,hasTouch:true});
 const errors=[],unexpected=[],workers=[];let tiles=0,plates=0;const png=tilePng(),satellitePng=tilePng(1200,1200);
 page.on('pageerror',error=>errors.push(error.message));
 page.on('console',message=>{if(message.type()==='error')errors.push(message.text());});
 page.on('worker',worker=>workers.push(worker.url()));
 await page.route('**/*',async route=>{
  const u=new URL(route.request().url());
  if(u.origin==='https://appassets.androidplatform.net'&&u.pathname==='/favicon.ico')return route.fulfill({status:204});
  if(u.origin==='https://appassets.androidplatform.net'&&u.pathname.startsWith(assetPrefix)){
   const file=path.resolve(assets,decodeURIComponent(u.pathname.slice(assetPrefix.length)));
   if(!file.startsWith(assets+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){unexpected.push(u.pathname);return route.fulfill({status:404,body:'Recurso ausente no APK'});}
   const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.ttf':'font/ttf','.png':'image/png'}[path.extname(file)]||'application/octet-stream';
   return route.fulfill({status:200,contentType:mime,body:fs.readFileSync(file)});
  }
  if(u.origin==='https://server.arcgisonline.com'&&/^\/ArcGIS\/rest\/services\/(World_Imagery|World_Shaded_Relief|Reference\/World_Boundaries_and_Places)\/MapServer\/tile\//.test(u.pathname)){tiles++;return route.fulfill({status:200,contentType:'image/png',headers:{'Access-Control-Allow-Origin':'*'},body:png});}
  // PB2002 plates are an optional external layer in the app (failure only
  // hides the layer). Serve a local fixture so this check never depends on
  // raw.githubusercontent.com being reachable from CI.
  if(u.href==='https://raw.githubusercontent.com/fraxen/tectonicplates/master/GeoJSON/PB2002_boundaries.json'){
   plates++;
   return route.fulfill({status:200,contentType:'application/geo+json',headers:{'Access-Control-Allow-Origin':'*'},body:JSON.stringify({type:'FeatureCollection',features:[{type:'Feature',properties:{Name:'fixture'},geometry:{type:'LineString',coordinates:[[-50,-20],[-40,-10]]}}]})});
  }
  if(u.hostname==='gibs.earthdata.nasa.gov'){
   if(u.pathname.includes('/wmts/')){const end=Math.floor(Date.now()/600000)*600000-1200000,start=end-3000000,iso=n=>new Date(n).toISOString().replace('.000Z','Z');return route.fulfill({status:200,contentType:'text/xml',headers:{'Access-Control-Allow-Origin':'*'},body:'<Domains><DimensionDomain><Domain>'+iso(start)+'/'+iso(end)+'/PT10M</Domain></DimensionDomain></Domains>'});}
   if(u.pathname.includes('/wms/')||u.pathname.includes('/legends/'))return route.fulfill({status:200,contentType:'image/png',headers:{'Access-Control-Allow-Origin':'*'},body:satellitePng});
  }
  unexpected.push(u.href);return route.abort();
 });
 try{
  await page.goto('https://appassets.androidplatform.net'+assetPrefix+'phone-map.html');
  await page.waitForFunction(()=>window.MonitorMap&&document.querySelector('.maplibregl-canvas')&&document.querySelectorAll('.maplibregl-ctrl-group').length>0&&document.getElementById('notice').hidden,null,{timeout:20000});
  const state=await page.evaluate(()=>{const canvas=document.querySelector('.maplibregl-canvas');return {canvasWidth:canvas.width,canvasHeight:canvas.height,webgl2:!!canvas.getContext('webgl2'),version:maplibregl.getVersion(),controls:document.querySelectorAll('.maplibregl-ctrl-group').length,attribution:document.querySelector('.maplibregl-ctrl-attrib').textContent};});
  assert.ok(state.canvasWidth>0&&state.canvasHeight>0);assert.ok(state.webgl2,'canvas possui contexto WebGL2 real');assert.ok(state.controls>0);assert.ok(tiles>0,'raster solicita e decodifica os tiles locais');assert.match(state.attribution,/Esri/);
  // Native event layers: assert on rendered features (geometry + projected
  // point + magnitude label), never on DOM marker positions.
  // CI renders WebGL in software (SwiftShader): a frame can take far
  // longer than on a phone, so every render-dependent wait gets the
  // same generous budget and waits on the condition itself, never on
  // a fixed sleep. Assertions are unchanged.
  const RENDER_TIMEOUT=15000;
  const inspect=()=>page.evaluate(()=>MonitorMap.inspect());
  async function waitRendered(label,layer='argos-events-label'){
   await page.waitForFunction(({label,layer})=>MonitorMap.inspect()?.features.some(f=>f.label===label&&f.layer===layer&&f.x>=-40&&f.x<=452&&f.y>=-40&&f.y<=780),{label,layer},{timeout:RENDER_TIMEOUT});
  }
  async function rendered(label,layer='argos-events-circle'){
   await waitRendered(label,layer);
   const data=await inspect();
   return data.features.find(f=>f.label===label&&f.layer===layer&&f.x>=-40&&f.x<=452&&f.y>=-40&&f.y<=780);
  }
  async function clickRendered(label){
   const feature=await rendered(label);
   assert.ok(feature,'feature renderizada: '+label);
   await page.mouse.click(feature.x,feature.y);
  }
  // Rendered geometry comes back through GeoJSON vector-tile encoding,
  // which quantizes coordinates to the tile grid (half-step ~3.4e-4 deg
  // of longitude at the focus zoom 7), so epicenter coordinates are
  // compared with a 5e-4 deg tolerance (~55 m) instead of strict
  // equality. That is far below marker scale and still catches any
  // real drift of the drawn point away from its epicenter.
  function assertEpicenter(feature,longitude,latitude,message){
   assert.ok(Math.abs(feature.longitude-longitude)<=5e-4&&Math.abs(feature.latitude-latitude)<=5e-4,
    (message||'geometria no epicentro')+': esperado '+longitude+','+latitude+' obtido '+feature.longitude+','+feature.latitude);
  }
  async function renderedCircles(){
   const data=await inspect();
   return data.features.filter(f=>f.layer==='argos-events-circle'&&f.x>=-40&&f.x<=452&&f.y>=-40&&f.y<=780);
  }
  assert.equal(await page.locator('.marker').count(),0,'sem marcadores DOM de evento');
  assert.equal(await page.locator('.brazil-satellite-control input[type=checkbox]').isChecked(),false,'satélite desligado por padrão no mapa de sismos');
  await page.locator('.brazil-satellite-control input[type=checkbox]').check();
  await page.waitForFunction(()=>document.querySelector('.brazil-satellite-control')?.dataset.ready==='true',null,{timeout:15000});
  await page.screenshot({path:path.join(output,'map-empty.png')});
  await page.locator('.brazil-satellite-control summary').click({timeout:RENDER_TIMEOUT});
  assert.equal(await page.locator('.brazil-satellite-control details').getAttribute('open'),'');
  await page.locator('.brazil-satellite-control').getByRole('button',{name:'Brasil',exact:true}).click();
  await page.evaluate(()=>{MonitorMap.pause();MonitorMap.resume();});
  assert.equal(await page.locator('.brazil-satellite-control').count(),1,'retomar não duplica os controles');
  await page.locator('.brazil-satellite-control summary').click();
  await page.evaluate(()=>{window.__mapSelected=null;window.__mapInjected=false;window.MonitorMapBridge={selectEvent(id){window.__mapSelected=id;}};window.MonitorMap.setEvents([{id:'map-test',kind:'earthquake',title:'M6,0 · Exemplo <img src=x onerror="window.__mapInjected=true">',longitude:85,latitude:27,magnitude:6}]);window.MonitorMap.focus({longitude:85,latitude:27});});
  await clickRendered('M6,0');
  assert.equal(await page.locator('#event-sheet-title').evaluate(el=>el===document.activeElement),true);
  await page.getByRole('button',{name:'Ver detalhes',exact:true}).click();
  await page.waitForFunction(()=>window.__mapSelected==='map-test',null,{timeout:RENDER_TIMEOUT});assert.equal(await page.locator('#event-sheet img').count(),0);assert.equal(await page.evaluate(()=>window.__mapInjected),false);
  await page.screenshot({path:path.join(output,'map-ready.png')});
  await page.locator('#event-sheet-close').click();
  await page.getByRole('button',{name:'Só mapa',exact:true}).click();
  assert.equal(await page.locator('.argos-map-filters').isVisible(),false);
  assert.equal(await page.locator('.maplibregl-ctrl-attrib').isVisible(),true);
  await page.getByRole('button',{name:'Mostrar controles'}).click();
  assert.equal(await page.locator('.argos-map-filters').isVisible(),true);
  // Informational/closed tsunami bulletins belong in history, never among active map alerts.
  await page.evaluate(()=>{
   const base={title:'Boletim de teste',longitude:-47,latitude:-15,eventTime:Date.now(),source:'PTWC'};
   MonitorMap.setEvents([
    {...base,id:'no-threat',kind:'tsunami',state:'noThreat'},
    {...base,id:'ended',kind:'tsunami',state:'ended'},
    {...base,id:'active',kind:'tsunami',state:'warning'}
   ]);MonitorMap.focus(base);
  });
  await waitRendered('Tsunami','argos-events-circle');assert.equal((await renderedCircles()).length,1,'apenas o aviso oficial ativo aparece no mapa');
  assert.equal(await page.locator('.admin-boundary-controls:not([open])').count(),1,'limites iniciam recolhidos');
  assert.equal(await page.locator('.argos-map-filters:not([open])').count(),1,'filtros iniciam recolhidos');
  await page.evaluate(()=>MonitorMap.setEvents([{id:'quiet',kind:'tsunami',state:'noThreat',title:'Sem ameaça',longitude:-47,latitude:-15,eventTime:Date.now(),source:'PTWC'}]));
  await page.waitForFunction(()=>MonitorMap.inspect()?.features.length===0,null,{timeout:RENDER_TIMEOUT});assert.equal((await renderedCircles()).length,0,'boletim sem ameaça não recebe marcador');
  assert.match(await page.locator('#empty').textContent(),/Nenhum aviso ativo de tsunami/);
  await page.evaluate(()=>{
   MonitorMap.setEvents([
    {id:'date-line-west',kind:'earthquake',title:'Sismo a oeste da linha',longitude:178,latitude:0,magnitude:5.5},
    {id:'date-line-east',kind:'earthquake',title:'Sismo a leste da linha',longitude:-178,latitude:0,magnitude:5.6}
   ]);
  });
  const filters=page.locator('.argos-map-filters');
  async function useMapFilterAction(name){
   await filters.locator('summary').click();
   await filters.getByRole('button',{name,exact:true}).click();
  }
  async function dateLineMarkersVisible(){
   await page.waitForFunction(()=>{
    const features=MonitorMap.inspect()?.features.filter(f=>f.layer==='argos-events-circle'&&f.x>=0&&f.x<=innerWidth)||[];
    const labels=new Set(features.map(f=>f.label));
    return labels.has('M5,5')&&labels.has('M5,6');
   },null,{timeout:RENDER_TIMEOUT});
  }
  await useMapFilterAction('Enquadrar eventos');
  await dateLineMarkersVisible();
  // frameEvents anima fitBounds por 250 ms até o teto zoom 5: capturar o
  // 'before' no meio da animação (e disparar os touchMove sem ritmo num
  // frame lento do SwiftShader, que coalesce os eventos) fazia o arrasto
  // andar menos de 50 px e o wait abaixo estourar. Espera a câmera assentar
  // no zoom final e ritma os movimentos como o pan de mouse mais abaixo
  // (steps), sem mudar a asserção.
  await page.waitForFunction(()=>MonitorMap.inspect()?.zoom>4.9,null,{timeout:RENDER_TIMEOUT});
  const before=await rendered('M5,6');
  const touch=await page.context().newCDPSession(page);
  await touch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:255,y:475}]});
  for(let x=245;x>=185;x-=10){
   await touch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y:475}]});
   await page.waitForTimeout(60);
  }
  await touch.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
  await page.waitForFunction(initialX=>{
   const feature=MonitorMap.inspect()?.features.find(f=>f.label==='M5,6'&&f.layer==='argos-events-circle'&&f.x>=0&&f.x<initialX-50);
   return Boolean(feature);
  },before.x,{timeout:RENDER_TIMEOUT});
  await useMapFilterAction('Visão mundial');
  await page.waitForFunction(()=>{
   const features=MonitorMap.inspect()?.features.filter(f=>f.layer==='argos-events-circle'&&f.x>=0&&f.x<=innerWidth)||[];
   const west=features.find(f=>f.label==='M5,5'),east=features.find(f=>f.label==='M5,6');
   return west&&east&&Math.abs(west.x-east.x)>innerWidth*.8;
  },null,{timeout:RENDER_TIMEOUT});
  await dateLineMarkersVisible();
  await page.evaluate(()=>{
   // Piso 0 só no Brasil: sem countryCode 'BR' estes M2,1/M2,8 caem na
   // regra mundial M5+ e somem do mapa. O estrangeiro M4,4 na mesma
   // coordenada prova a regra inversa — não entra nem no cluster.
   const base={kind:'earthquake',longitude:-46.635,latitude:-23.555,countryCode:'BR'};
   MonitorMap.setEvents([
    {...base,id:'sp-one',title:'Primeiro sismo em SP',magnitude:2.1},
    {...base,id:'sp-two',title:'Segundo sismo em SP',magnitude:2.8},
    {...base,id:'foreign-small',title:'Sismo estrangeiro pequeno',magnitude:4.4,countryCode:'PE'}
   ]);
   MonitorMap.focus(base);
  });
  assert.match(await page.locator('#reference').textContent(),/^2 eventos exibidos · Brasil: todos \(USP\/RSBR, 72 h\) · Mundo: M5\+ \(USGS, 7 dias\)$/,'contagem coerente: Brasil piso 0 entra, estrangeiro abaixo de M5 fica fora');
  await clickRendered('2 · M2,8');
  await page.getByRole('button',{name:'Abrir registro · Segundo sismo em SP'}).click();
  await page.waitForFunction(()=>window.__mapSelected==='sp-two');
  await page.locator('#event-sheet-close').click();
  await clickRendered('2 · M2,8');
  await page.getByRole('button',{name:'Abrir registro · Primeiro sismo em SP'}).click();
  await page.waitForFunction(()=>window.__mapSelected==='sp-one');
  await page.locator('#event-sheet-expand').click();
  assert.equal(await page.locator('#event-sheet-expand').getAttribute('aria-expanded'),'true');
  const previousPosition=await rendered('2 · M2,8');
  await page.evaluate(()=>{
   const base={kind:'earthquake',longitude:-46.635,latitude:-23.555,countryCode:'BR'};
   MonitorMap.setEvents([
    {...base,id:'sp-one',title:'Primeiro sismo em SP',magnitude:2.1},
    {...base,id:'sp-two',title:'Segundo sismo em SP',magnitude:2.8},
    {...base,id:'br-new',title:'Novo sismo no Brasil',longitude:-50,latitude:-25,magnitude:3.2}
   ]);
  });
  const groupAfter=await rendered('2 · M2,8');
  assert.ok(Math.abs(groupAfter.x-previousPosition.x)<=1&&Math.abs(groupAfter.y-previousPosition.y)<=1,'grupo ancorado no epicentro');
  assertEpicenter(groupAfter,-46.635,-23.555,'grupo continua no epicentro');
  assert.match(await page.locator('#reference').textContent(),/^3 eventos exibidos ·/,'contagem acompanha o desenhado');
  assert.equal(await page.locator('#event-sheet-expand').getAttribute('aria-expanded'),'true');
  await page.locator('#event-sheet-close').click();
  await page.setViewportSize({width:320,height:640});
  await page.evaluate(()=>{
   document.documentElement.style.fontSize='23px';
   const event={id:'long-title',kind:'earthquake',title:'M5,0 · '+('LocalidadeExtremamenteLonga'.repeat(10)),longitude:-46.635,latitude:-23.555,magnitude:5};
   MonitorMap.setEvents([event]);MonitorMap.focus(event);
  });
  await clickRendered('M5,0');
  await page.waitForFunction(()=>{
   const sheet=document.getElementById('event-sheet'),content=document.getElementById('event-sheet-content');
   const bounds=sheet.getBoundingClientRect();
   return !sheet.hidden&&bounds.left>=0&&bounds.right<=innerWidth&&content.scrollWidth<=content.clientWidth+1;
  });
  await page.locator('#event-sheet-title').press('Escape');
  assert.equal(await page.locator('#event-sheet').isVisible(),false);
  await page.setViewportSize({width:412,height:740});
  // Native features stay fixed to their epicenter: after pan and zoom the
  // rendered geometry is still the epicenter, its projected point moves
  // with the geography, and clicking that point opens the same event.
  // Every quake carries its magnitude label (collision only hides smaller
  // labels when zoomed out; zooming in reveals them all).
  await page.evaluate(()=>{
   MonitorMap.setEvents([
    {id:'pan-a',kind:'earthquake',title:'Sismo A',longitude:-46.6,latitude:-23.5,magnitude:5.1,countryCode:'BR'},
    {id:'pan-b',kind:'earthquake',title:'Sismo B',longitude:-46.1,latitude:-23.5,magnitude:5.2,countryCode:'BR'}
   ]);
   MonitorMap.focus({longitude:-46.35,latitude:-23.5});
  });
  await waitRendered('M5,1');await waitRendered('M5,2');
  assert.equal(await page.locator('.marker').count(),0,'sem marcadores DOM');
  const panBefore=await rendered('M5,1');
  assertEpicenter(panBefore,-46.6,-23.5);
  // Pan right, not left: the zoom-in below doubles the feature's offset
  // from the screen center, so panning left first (x ~75) pushed M5,1
  // off-screen after zoom (x ~-56) and waitRendered timed out waiting
  // for a feature that could never be in the viewport (run #612).
  // Panning right keeps it on screen through the zoom (x ~161 -> ~247
  // -> ~288), so the anchoring assertions below stay meaningful.
  await page.mouse.move(120,370);await page.mouse.down();await page.mouse.move(206,370,{steps:8});await page.mouse.up();
  await page.waitForFunction(initialX=>{
   const feature=MonitorMap.inspect()?.features.find(f=>f.label==='M5,1'&&f.layer==='argos-events-circle');
   return feature&&feature.x>initialX+50;
  },panBefore.x,{timeout:RENDER_TIMEOUT});
  const panAfter=await rendered('M5,1');
  assertEpicenter(panAfter,-46.6,-23.5,'geometria continua no epicentro após pan');
  assert.ok(panAfter.x>panBefore.x+50,'ponto projetado acompanha a geografia no pan');
  await page.mouse.click(panAfter.x,panAfter.y);
  await page.waitForFunction(()=>document.getElementById('event-sheet-content').textContent.includes('Sismo A'),null,{timeout:RENDER_TIMEOUT});
  await page.locator('#event-sheet-close').click();
  const zoomBefore=await inspect();
  // Zoom through the real navigation control: a synthetic wheel event
  // over the canvas never moved the camera in CI (run #609 timed out
  // here), while the button is the same path a user taps. Wait for
  // almost the full +1 step so the click point below is settled.
  await page.locator('.maplibregl-ctrl-zoom-in').click();
  await page.waitForFunction(z=>MonitorMap.inspect()?.zoom>z+.9,zoomBefore.zoom,{timeout:RENDER_TIMEOUT});
  const zoomAfter=await rendered('M5,1');
  assertEpicenter(zoomAfter,-46.6,-23.5,'geometria continua no epicentro após zoom');
  await page.mouse.click(zoomAfter.x,zoomAfter.y);
  await page.waitForFunction(()=>document.getElementById('event-sheet-content').textContent.includes('Sismo A'),null,{timeout:RENDER_TIMEOUT});
  await page.locator('#event-sheet-close').click();
  // Collision at world zoom: the larger magnitude label wins the space.
  await page.evaluate(()=>{
   MonitorMap.setEvents([
    {id:'big',kind:'earthquake',title:'Sismo maior',longitude:-46.6,latitude:-23.5,magnitude:6.5,countryCode:'BR'},
    {id:'small',kind:'earthquake',title:'Sismo menor',longitude:-46.4,latitude:-23.5,magnitude:5,countryCode:'BR'}
   ]);
  });
  await useMapFilterAction('Visão mundial');
  // A condicao pode valer no meio da animacao do fitBounds e o
  // inspect seguinte cair na recarga do tile GeoJSON do novo zoom
  // (features vazias por um frame no SwiftShader): espera a camera
  // assentar (zoom estavel) com a condicao valendo e devolve os
  // rotulos desse mesmo snapshot, sem segunda leitura corrida.
  const worldLabels=await (await page.waitForFunction(()=>{
   const state=MonitorMap.inspect();if(!state)return false;
   const labels=state.features.filter(f=>f.layer==='argos-events-label').map(f=>f.label);
   const now=performance.now();
   if(window.__worldZoom!==state.zoom){window.__worldZoom=state.zoom;window.__worldZoomAt=now;return false;}
   return now-window.__worldZoomAt>=500&&labels.includes('M6,5')&&!labels.includes('M5,0')?labels:false;
  },null,{timeout:RENDER_TIMEOUT})).jsonValue();
  assert.ok(worldLabels.includes('M6,5'),'maior magnitude visível em zoom afastado');
  assert.ok(!worldLabels.includes('M5,0'),'colisão esconde a menor em zoom afastado');
  await page.locator('.argos-map-filters summary').click();
  assert.equal(await page.locator('#map-plates').isChecked(),false,'placas desligadas por padrão');
  await page.locator('#map-plates').check();
  for(let i=0;i<150&&plates===0;i++)await page.waitForTimeout(100);
  assert.ok(plates>0,'camada de placas solicitada ao ligar e servida pela fixture local');assert.deepEqual(unexpected,[],'nenhuma rede fora dos recursos controlados');assert.deepEqual(errors,[],'sem erros JavaScript, CSP ou worker');
  // A missing optional module must leave explicit feedback, rather than silently show only the basemap.
  await page.addInitScript(()=>Object.defineProperty(window,'BrazilSatellite',{get:()=>undefined,set:()=>{},configurable:true}));
  await page.goto('https://appassets.androidplatform.net'+assetPrefix+'phone-map.html');
  await page.waitForFunction(()=>document.getElementById('notice').textContent.includes('iniciar o satélite'));
  assert.equal(await page.locator('#retry').isVisible(),true);
  assert.equal(await page.locator('#empty').isVisible(),false,'a lista vazia não encobre a falha de inicialização');
  assert.equal(await page.locator('.maplibregl-canvas').count(),1,'mapa base permanece disponível');
  assert.deepEqual(unexpected,[],'somente recursos autorizados, incluindo o namespace desta versão');
  assert.deepEqual(errors,[],'a falha do módulo permanece controlada');
  const report={passed:true,assetPrefix,...state,tiles,workers:workers.length,tileMode:'fixture PNG local; sem acesso à rede externa'};fs.writeFileSync(path.join(output,'report.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));
 }catch(error){await page.screenshot({path:path.join(output,'map-failure.png')}).catch(()=>{});const report={passed:false,errors,unexpected,tiles,workers,error:String(error)};fs.writeFileSync(path.join(output,'report.json'),JSON.stringify(report,null,2));console.error(JSON.stringify(report));throw error;}
})().catch(error=>{console.error(error.stack||error);process.exitCode=1;}).finally(async()=>{if(browser)await browser.close();if(temporary)fs.rmSync(temporary,{recursive:true,force:true});});
