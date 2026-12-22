#!/usr/bin/env node
'use strict';
const fs=require('node:fs'),path=require('node:path'),os=require('node:os'),zlib=require('node:zlib'),assert=require('node:assert/strict'),{execFileSync}=require('node:child_process'),{chromium,expect}=require('@playwright/test');
const apk=process.argv[process.argv.indexOf('--apk')+1];if(!apk)throw Error('Use --apk arquivo.apk');
const output=path.resolve('android-mobile/app/build/reports/brazil-browser'),temporary=fs.mkdtempSync(path.join(os.tmpdir(),'phone-brazil-check-'));fs.mkdirSync(output,{recursive:true});
const version=fs.readFileSync('android-mobile/app/build.gradle','utf8').match(/versionCode\s+(\d+)/)[1],prefix='/assets/v'+version+'/',origin='https://appassets.androidplatform.net';
function png(rain,w=256,offset=0){
 const raw=Buffer.alloc(w*(1+4*w));for(let y=0;y<w;y++)for(let x=0;x<w;x++){const i=y*(1+4*w)+1+4*x,d=Math.hypot(x-120-offset,y-125),c=rain?(d<32?[255,68,0]:d<55?[255,220,0]:d<95?[40,190,60]:[0,0,0]):[232+(x>>4)%2*8,238+(y>>4)%2*8,232];raw.set(c,i);raw[i+3]=rain==='coverage'?0:rain==='tracker'?(d<32?255:0):rain?(d<32?255:d<95?185:0):255;}
 function crc(b){let c=0xffffffff;for(const x of b){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}return(c^0xffffffff)>>>0;}
 function chunk(n,b){const t=Buffer.from(n),l=Buffer.alloc(4),c=Buffer.alloc(4);l.writeUInt32BE(b.length);c.writeUInt32BE(crc(Buffer.concat([t,b])));return Buffer.concat([l,t,b,c]);}
 const h=Buffer.alloc(13);h.writeUInt32BE(w);h.writeUInt32BE(w,4);h[8]=8;h[9]=6;return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',h),chunk('IDAT',zlib.deflateSync(raw)),chunk('IEND',Buffer.alloc(0))]);
}
function pngPixel(data,x,y){
 let offset=8,width=0,height=0,depth=0,type=0,parts=[];
 while(offset+12<=data.length){
  const length=data.readUInt32BE(offset);offset+=4;
  const name=data.toString('ascii',offset,offset+4);offset+=4;
  const chunk=data.subarray(offset,offset+length);offset+=length+4;
  if(name==='IHDR'){width=chunk.readUInt32BE(0);height=chunk.readUInt32BE(4);depth=chunk[8];type=chunk[9];}
  if(name==='IDAT')parts.push(chunk);
  if(name==='IEND')break;
 }
 const bpp=type===6?4:type===2?3:0;
 if(!width||!height||depth!==8||!bpp)throw Error('Unsupported screenshot PNG');
 const raw=zlib.inflateSync(Buffer.concat(parts)),stride=width*bpp,decoded=Buffer.alloc(height*stride);
 const paeth=(a,b,c)=>{const p=a+b-c,pa=Math.abs(p-a),pb=Math.abs(p-b),pc=Math.abs(p-c);return pa<=pb&&pa<=pc?a:pb<=pc?b:c;};
 for(let row=0;row<height;row++){
  const start=row*(stride+1),filter=raw[start],base=row*stride;
  for(let col=0;col<stride;col++){
   const value=raw[start+1+col],left=col>=bpp?decoded[base+col-bpp]:0,up=row?decoded[base-stride+col]:0,upperLeft=row&&col>=bpp?decoded[base-stride+col-bpp]:0;
   let predictor=0;
   if(filter===1)predictor=left;else if(filter===2)predictor=up;else if(filter===3)predictor=Math.floor((left+up)/2);else if(filter===4)predictor=paeth(left,up,upperLeft);else if(filter!==0)throw Error('Unsupported PNG filter '+filter);
   decoded[base+col]=(value+predictor)&255;
  }
 }
 const px=Math.max(0,Math.min(width-1,Math.round(x))),py=Math.max(0,Math.min(height-1,Math.round(y))),i=py*stride+px*bpp;
 return [decoded[i],decoded[i+1],decoded[i+2],bpp===4?decoded[i+3]:255];
}

let browser;
(async()=>{
 execFileSync('python3',['-c',`import pathlib,sys,zipfile
dest=pathlib.Path(sys.argv[2])
with zipfile.ZipFile(sys.argv[1]) as archive:
 for e in archive.infolist():
  p=pathlib.PurePosixPath(e.filename)
  if not p.parts or p.parts[0]!='assets' or '..' in p.parts or e.is_dir(): continue
  target=dest.joinpath(*p.parts);target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(archive.read(e))
`,path.resolve(apk),temporary]);
 const launch={headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--use-angle=swiftshader','--enable-unsafe-swiftshader']};if(process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH)launch.executablePath=process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;else launch.channel='chrome';browser=await chromium.launch(launch);
 const page=await browser.newPage({viewport:{width:390,height:760},deviceScaleFactor:1});let mode='hold',metadataCalls=0,releaseFirst;const errors=[],tiles=[],unexpected=[],base=png(false),rain=png(true),coverage=png('coverage'),trackerRain=png('tracker'),shiftedRain=png('tracker',256,2),now=Date.now(),stamp=Math.floor(now/600000)*600;
 const metadata={version:'2.0',host:'https://tilecache.rainviewer.com',radar:{past:[{time:stamp-600,path:'/v2/radar/9a4fd3f6a0e5'},{time:stamp,path:'/v2/radar/ead16661a2c1'}]}};
 const day=new Date(now-3*3600000).toISOString().slice(0,10),start=Date.parse(day+'T00:00:00Z'),hours=Array.from({length:168},(_,i)=>new Date(start+i*3600000).toISOString().slice(0,16));const forecast={latitude:-23.555,longitude:-46.635,timezone:'America/Sao_Paulo',hourly:{time:hours,temperature_2m:hours.map(()=>22),wind_speed_10m:hours.map(()=>9),wind_direction_10m:hours.map(()=>90),precipitation:hours.map(()=>.1),pressure_msl:hours.map(()=>1013)}};
 forecast.hourly.weather_code=hours.map(()=>96);
 forecast.hourly.precipitation_probability=hours.map(()=>55);
 forecast.daily={time:hours.filter((_,i)=>i%24===0).map(value=>value.slice(0,10)),
  temperature_2m_min:Array(7).fill(18),temperature_2m_max:Array(7).fill(28),weather_code:Array(7).fill(61),
  precipitation_sum:Array(7).fill(8.5),precipitation_probability_max:Array(7).fill(55),wind_speed_10m_max:Array(7).fill(18)};
 const legacy={...forecast,hourly:Object.fromEntries(Object.entries(forecast.hourly).map(([key,values])=>[key,values.slice(0,72)]))};
 delete legacy.daily;
 let forecastCalls=0;
 await page.addInitScript(({legacy,day,now})=>{
  if(location.hostname!=='appassets.androidplatform.net')return;
  localStorage.setItem('mg-brazil-city-v2',JSON.stringify({entries:{3550308:{at:now-1000,payload:legacy}}}));
  localStorage.setItem('mg-brazil-last-attempt-v1',JSON.stringify({day,cities:{3550308:now-1000}}));
  localStorage.setItem('mg-brazil-budget-v1',JSON.stringify({day,used:8}));
 },{legacy,day,now});
 page.on('console',message=>{
  if(message.type()==='error'&&message.text().includes('data:image/png;base64,'))errors.push('Regional rain raster was blocked');
 });
 page.on('pageerror',e=>errors.push(e.message));await page.addInitScript(()=>{window.__radarOffset=0;const NativeDate=Date;window.Date=class extends NativeDate {static now(){return NativeDate.now()+window.__radarOffset;}};let library;Object.defineProperty(window,'maplibregl',{configurable:true,get:()=>library,set:value=>{library=value;const Original=value.Map;value.Map=class extends Original{constructor(o){super(o);window.__map=this;}};}});});
 await page.route('**/*',async route=>{const u=new URL(route.request().url()),cors={'Access-Control-Allow-Origin':'*'};
  if(u.origin===origin&&u.pathname==='/favicon.ico')return route.fulfill({status:204});
  if(u.origin===origin&&u.pathname.startsWith(prefix)){const file=path.join(temporary,'assets',u.pathname.slice(prefix.length));if(fs.existsSync(file)&&fs.statSync(file).isFile())return route.fulfill({path:file});return route.fulfill({status:404,body:'missing packaged asset'});}
  if(u.hostname==='server.arcgisonline.com')return route.fulfill({headers:cors,contentType:'image/png',body:base});
  if(u.hostname==='data.inpe.br'&&u.searchParams.get('collections')==='GOES19-L2-CMI-1')return route.fulfill({headers:cors,contentType:'application/json',body:JSON.stringify({features:[]})});
  if(u.hostname==='gibs.earthdata.nasa.gov'&&u.pathname.startsWith('/legends/'))return route.fulfill({headers:cors,contentType:'image/png',body:base});
  if(u.hostname==='gibs.earthdata.nasa.gov'&&u.searchParams.get('REQUEST')==='DescribeDomains'){
   const frame=new Date(stamp*1000).toISOString().replace('.000Z','Z');
   return route.fulfill({headers:cors,contentType:'text/xml',body:'<Domain>'+frame+'</Domain>'});
  }
  if(u.hostname==='gibs.earthdata.nasa.gov'&&u.searchParams.get('REQUEST')==='GetMap')return route.fulfill({headers:cors,contentType:'image/png',body:png(false,1200)});

  if(u.hostname==='raw.githubusercontent.com'&&u.pathname.endsWith('/goes-19-lightning.json'))return route.fulfill({headers:cors,json:{
   version:1,source:'NOAA GOES-19 GLM',start:now-15*60000,end:now,files:45,expected:45,resolution:.25,cells:[[-47.8125,-24.5271,31]],
   hour:{start:now-60*60000,end:now,files:180,expected:180,cells:[[-47.8125,-24.5271,88]]}
  }});
  if(u.hostname==='raw.githubusercontent.com'&&u.pathname.endsWith('/cemaden-alerts.json'))return route.fulfill({headers:cors,json:{
   version:1,source:'https://painelalertas.cemaden.gov.br/wsAlertas2',checkedAt:now,alerts:[{status:1,lat:-23.55,lng:-46.63,city:'São Paulo',uf:'SP',level:'Alto',event:'Risco hidrológico'}]
  }});
  if(u.hostname==='api.open-meteo.com'&&u.searchParams.get('models')==='gfs_global'){
   const times=Array.from({length:192},(_,i)=>new Date(start+i*3600000).toISOString().slice(0,16));
   const lat=u.searchParams.get('latitude').split(',').map(Number),lon=u.searchParams.get('longitude').split(',').map(Number);
   return route.fulfill({headers:cors,json:lat.map((latitude,i)=>({latitude,longitude:lon[i],timezone:'America/Sao_Paulo',
    hourly:{time:times,precipitation:times.map((_,h)=>i===0?null:(h%8)+i/10)}}))});
  }
  if(u.hostname==='api.open-meteo.com'&&u.searchParams.get('models')==='best_match,gfs_global,icon_global,ecmwf_ifs025'){
   return route.fulfill({headers:cors,json:{latitude:-23.555,longitude:-46.635,timezone:'America/Sao_Paulo',daily:{time:forecast.daily.time,
    precipitation_sum_best_match:Array(7).fill(81.6),precipitation_sum_gfs_global:Array(7).fill(3.9),precipitation_sum_icon_global:Array(7).fill(9.4),precipitation_sum_ecmwf_ifs025:Array(7).fill(72.2)}}});
  }
  if(u.pathname==='/national-weather-monitor'){
   if(mode==='national-offline')return route.fulfill({headers:cors,json:{policy:'national-meteo-v1',forecast:{status:'unavailable',samples:[]},radar:{status:'unavailable',pairs:[]}}});
   return route.fulfill({headers:cors,json:{policy:'national-meteo-v1',forecast:{at:now,validUntil:now+6*3600000,status:'sampled',valid:2,total:2,complete:2,environmentValid:2,samples:[{lat:-30,lon:-51,potential:[{at:now+3600000,profiles:[{model:'ncep_gfs_seamless',cape:1700,shear850500:18.4}]}],signals:[{at:now+3600000,code:96,agreement:'both',hailModels:['icon_seamless','ncep_gfs_seamless']}]},{lat:-3,lon:-60,signals:[{at:now+3600000,code:95,agreement:'single',stormModels:['ncep_gfs_seamless']}]}]},radar:{at:now,status:'partial',pairs:[{radar:'fixture',bounds:[-52,-31,-50,-29],at:now-600000}]}}});
  }
  if(u.hostname==='api.open-meteo.com'&&u.searchParams.get('hourly')==='weather_code'){
   const first=Math.ceil(Date.now()/3600000)*3600;
   return route.fulfill({headers:cors,json:{latitude:Number(u.searchParams.get('latitude')),longitude:Number(u.searchParams.get('longitude')),utc_offset_seconds:0,
    hourly_units:{weather_code:'wmo code'},hourly:{time:Array.from({length:24},(_,i)=>first+i*3600),weather_code:[96,95,...Array(22).fill(0)]}}});
  }
  if(u.hostname==='api.open-meteo.com'){forecastCalls++;return route.fulfill({headers:cors,contentType:'application/json',body:JSON.stringify(forecast)});}
  if(u.hostname==='api.rainviewer.com'){metadataCalls++;if(mode==='hold'&&metadataCalls===1)await new Promise(r=>releaseFirst=r);try{return await route.fulfill({status:mode==='fail'?503:200,headers:cors,contentType:'application/json',body:JSON.stringify(mode==='empty'?{...metadata,radar:{past:[]}}:metadata)});}catch{return;}}
  if(u.hostname==='tilecache.rainviewer.com'&&u.pathname.startsWith('/v2/coverage/0/'))return route.fulfill({headers:cors,contentType:'image/png',body:coverage});
  if(u.hostname==='tilecache.rainviewer.com'&&mode==='tracker')return route.fulfill({headers:cors,contentType:'image/png',body:u.pathname.includes('ead16661a2c1')?shiftedRain:trackerRain});
  if(u.hostname==='tilecache.rainviewer.com'){assert.match(u.pathname,/^\/v2\/radar\/[A-Za-z0-9_-]{1,64}\/256\/[0-7]\/\d{1,3}\/\d{1,3}\/2\/1_1\.png$/);tiles.push(u.pathname);return route.fulfill({headers:cors,contentType:'image/png',body:rain});}
  unexpected.push(u.hostname+u.pathname);return route.abort();
 });
 await page.goto(origin+prefix+'phone-brazil.html');
 // Headline (cache legado) nao depende do WebGL: espera separado do estilo
 // do mapa, com estado literal no erro para o log do CI dizer o que faltou
 // (SwiftShader lento ja estourou os 30s padrao neste primeiro load).
 try{
  await page.waitForFunction(()=>document.querySelector('#headline').textContent.includes('22'),null,{timeout:30000});
  await page.waitForFunction(()=>window.__map?.isStyleLoaded(),null,{timeout:60000});
 }catch(error){
  const state=await page.evaluate(()=>({headline:document.querySelector('#headline')?.textContent,styleLoaded:!!window.__map?.isStyleLoaded(),hasMap:!!window.__map})).catch(()=>null);
  await page.screenshot({path:path.join(output,'brazil-load-failure.png')}).catch(()=>{});
  throw Error('Brazil page did not deliver headline/map style: '+JSON.stringify({state,errors,unexpected})+' ('+error.message+')');
 }
 // Regressao: export orfao (funcao removida com o radar antigo) no
 // objeto MonitorMap lancava ReferenceError e derrubava a pagina inteira.
 assert.equal(await page.evaluate(()=>typeof window.MonitorMap?.showObservedRadar),'function','MonitorMap exports must all be defined');
 assert.equal(await page.evaluate(()=>'showObservedRadarMosaic' in window.MonitorMap),false,'removed mosaic export must stay gone');
 const mapHeight=(await page.locator('#brazil-map').boundingBox()).height;
 assert.ok(mapHeight>=page.viewportSize().height*.55,'map takes most of first viewport, controls remain outside');
 const initialMap=await page.locator('#brazil-map').boundingBox(),initialToolbar=await page.locator('.brazil-toolbar').boundingBox(),initialActions=await page.locator('.map-actions').boundingBox();
 assert.ok(initialToolbar.y+initialToolbar.height<=initialMap.y+2,'toolbar must not overlap map');
 assert.ok(initialActions.y>=initialMap.y+initialMap.height-2,'footer must not overlap map');
 assert.equal(await page.locator('.map-stage .map-dock').count(),0,'detail controls must live outside map stage');
 assert.equal(await page.locator('.brazil-map-panel #map-city-card.phone-map-sheet').count(),1);
 assert.ok(await page.locator('#map-context').evaluate(el=>parseFloat(getComputedStyle(el).minHeight)===0),'context must not force an empty viewport');
 assert.ok(await page.locator('#map-details-panel').evaluate(el=>parseFloat(getComputedStyle(el).minHeight)===0));
 assert.ok((await page.locator('#map-playback').boundingBox()).y>=initialMap.y+initialMap.height-2,'playback outside map');
 await page.locator('#layers-toggle').click();assert.equal(await page.locator('#brazil-map').isVisible(),false,'Central is its own screen');
 await page.locator('#meteo-center-close').click();assert.equal(await page.locator('#brazil-map').isVisible(),true);
 await page.locator('#layers-toggle').click();await page.locator('#national-monitor-toggle').click();
 await page.waitForFunction(()=>window.__map.getLayer('national-monitor-points')&&window.__map.getLayer('national-monitor-potential'));assert.equal(await page.evaluate(()=>!!window.__map.getLayer('national-monitor-pairs')),false,'radar pair regions must not be drawn');
 assert.match(await page.locator('#national-monitor-status').innerText(),/2\/2 pontos válidos/);
 const nationalDetail=await page.locator('#national-monitor-detail').innerText();
 assert.match(nationalDetail,/Possibilidade de granizo: 1/);
 assert.doesNotMatch(nationalDetail,/Possibilidade de trovoada/);
 assert.match(nationalDetail,/ICON \+ GFS \(concordância\)/);
 assert.doesNotMatch(nationalDetail,/pares de radar|contorno azul/i);
 assert.match(nationalDetail,/previsão válida até/);
 assert.match(nationalDetail,/Cobertura de CAPE e cisalhamento: 2\/2 pontos/);
 assert.match(nationalDetail,/Ambiente favorável: 1/);
 assert.match(nationalDetail,/CAPE 1700 J\/kg/);
 assert.equal(await page.evaluate(()=>window.__map.getLayer('national-monitor-potential')?.type),'fill');
 await page.locator('#national-monitor-close').click();assert.equal(await page.evaluate(()=>!!window.__map.getSource('national-weather-monitor')),false);
 await page.locator('#layers-toggle').click();await page.locator('#supercell-triage-toggle').click();
 await page.waitForFunction(()=>document.querySelector('#national-monitor-status').textContent.includes('1 ponto(s) favorável'));
 assert.match(await page.locator('#national-monitor-title').innerText(),/TRIAGEM POR MODELO/);
 assert.match(await page.locator('#national-monitor-legend').innerText(),/rotação ainda requer dados Doppler/);
 const triageDetail=await page.locator('#national-monitor-detail').innerText();
 assert.match(triageDetail,/CAPE 1700 J\/kg/);
 assert.doesNotMatch(triageDetail,/granizo|pares de radar/i);
 await page.locator('#national-monitor-close').click();
 // Regression: transparent observed-radar image composites over the light
 // Esri basemap without an opaque rectangle, and readout controls stay fixed.
 const national=await page.evaluate(()=>{
  const m=window.__map;m.jumpTo({center:[-53,-15],zoom:2.65});
  const c=document.createElement('canvas');c.width=c.height=64;const ctx=c.getContext('2d');ctx.fillStyle='#ff0000';ctx.fillRect(20,20,10,10);
  const ok=window.MonitorMap.showObservedRadar(c.toDataURL('image/png'),[[-77,7],[-25,7],[-25,-35],[-77,-35]],'Observed radar QA');
  return {ok,source:m.getStyle().sources['br-radar-observed']?.type};
 });
 assert.ok(national.ok,'showObservedRadar must accept the observed image: '+JSON.stringify(national));
 // A imagem da prova e 64x64 (quadrada potencia de dois, como o mosaico
 // real 256/1024): nesse tamanho a fonte image do MapLibre amostra
 // textura incompleta e o transparente vira preto opaco, entao o radar
 // observado decodifica para canvas nao-potencia-de-dois. Espera a fonte
 // existir/carregar. Sem motion o showObservedRadar nao faz fitBounds
 // (o retorno de returnToMap sai cedo sem enquadrar), entao a camera
 // fica no jumpTo acima (zoom 2.65) e nao ha zoom novo para esperar;
 // as assercoes de pixel abaixo ficam intactas. No timeout, o estado
 // literal vai para o log do CI dizer qual condicao faltou.
 try{
  await page.waitForFunction(()=>window.__map.getSource('br-radar-observed')&&window.__map.getLayer('br-radar-observed-layer')&&window.__map.isSourceLoaded('br-radar-observed')&&window.__map.areTilesLoaded()&&!window.__map.isMoving(),null,{timeout:15000});
 }catch(error){
  const state=await page.evaluate(()=>({source:window.__map.getStyle().sources['br-radar-observed']?.type??null,layer:!!window.__map.getLayer('br-radar-observed-layer'),sourceLoaded:window.__map.isSourceLoaded('br-radar-observed'),tilesLoaded:window.__map.areTilesLoaded(),zoom:window.__map.getZoom(),moving:window.__map.isMoving()})).catch(()=>null);
  throw Error('Observed radar canvas source never settled: '+JSON.stringify(state)+' ('+error.message+')');
 }
 assert.equal(await page.evaluate(()=>window.__map.getStyle().sources['br-radar-observed']?.type),'canvas','square power-of-two observed image must avoid the incomplete-texture image source');
 const overlayPoints=await page.evaluate(()=>{
  const m=window.__map,tl=m.project([-77,7]),tr=m.project([-25,7]),bl=m.project([-77,-35]);
  const p=(x,y)=>({x:tl.x+(tr.x-tl.x)*(x/64)+(bl.x-tl.x)*(y/64),y:tl.y+(tr.y-tl.y)*(x/64)+(bl.y-tl.y)*(y/64)});
  return {clear:p(32.5,32.5),red:p(25,25)};
 });
 const mapBox=await page.locator('#brazil-map').boundingBox();
 const composite=await page.screenshot({clip:{x:mapBox.x,y:mapBox.y,width:mapBox.width,height:mapBox.height}});
 const clearPixel=pngPixel(composite,overlayPoints.clear.x,overlayPoints.clear.y),redPixel=pngPixel(composite,overlayPoints.red.x,overlayPoints.red.y);
 assert.ok(clearPixel[0]>180&&clearPixel[1]>180&&clearPixel[2]>180,'Transparent radar pixels must reveal the light basemap: '+clearPixel);
 assert.ok(redPixel[0]>180&&redPixel[1]<100&&redPixel[2]<100,'Observed radar echo must remain visible: '+redPixel);
 const panelLayout=await page.locator('#radar-panels').evaluate(el=>{const r=el.getBoundingClientRect(),s=getComputedStyle(el);return {position:s.position,top:r.top,bottom:r.bottom,height:r.height,viewport:innerHeight};});
 assert.equal(panelLayout.position,'fixed');assert.ok(panelLayout.height>0&&panelLayout.top>=0&&panelLayout.bottom<=panelLayout.viewport-8,'Radar controls must remain inside the visible screen: '+JSON.stringify(panelLayout));
 await page.evaluate(()=>{window.MonitorMap.clearObservedRadar();window.__map.jumpTo({center:[-53,-15],zoom:2.65});});
 assert.equal(await page.evaluate(()=>!!window.__map.getSource('br-radar-observed')),false);
 const showStorm=async features=>page.evaluate(features=>{
  const m=window.__map,image=document.createElement('canvas').toDataURL('image/png');
  m.jumpTo({center:[-53,-15],zoom:2.65});
  return window.MonitorMap.showObservedRadar(image,[[-43,-21],[-40,-21],[-40,-24],[-43,-24]],'Storm Tracker QA',{type:'FeatureCollection',features});
 },features);
 const motion=[{type:'Feature',geometry:{type:'LineString',coordinates:[[-42.2,-22.2],[-41.8,-22.4]]},properties:{}},
  {type:'Feature',geometry:{type:'Point',coordinates:[-41.8,-22.4]},properties:{label:'40 km/h · L'}}];
 assert.equal(await showStorm(motion),true);
 await expect.poll(()=>page.evaluate(()=>window.__map.getZoom())).toBeGreaterThan(5);
 await expect.poll(()=>page.evaluate(()=>Math.abs(window.__map.getCenter().lng+42))).toBeLessThan(.2);
 assert.equal(await page.evaluate(()=>document.querySelector('.brazil-main').scrollTop),0);
 assert.equal(await showStorm([]),true);
 await expect.poll(()=>page.evaluate(()=>Math.abs(window.__map.getCenter().lng+41.5))).toBeLessThan(.2);
 await page.evaluate(()=>{window.MonitorMap.clearObservedRadar();window.__map.jumpTo({center:[-53,-15],zoom:2.65});});
 await page.locator('#map-details').click();
 assert.ok(await page.locator('#map-return').evaluate(el=>el===document.activeElement));
 assert.equal(forecastCalls,0,'Map 24 h can still use a compatible three-day cache');
 await page.evaluate(()=>{window.weeklyModes=[];window.MonitorMapBridge={weeklyVisible:value=>window.weeklyModes.push(value)};});
 await page.locator('#map-week').click();
 await expect(page.locator('#week-days details')).toHaveCount(7);
 assert.equal(forecastCalls,1,'Weekly view refreshes legacy cache even if it was just populated');
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('mg-brazil-budget-v1')).used),9);
 const firstDay=page.locator('#week-days details').first();
 assert.match(await firstDay.locator('.week-temperatures').innerText(),/Mín. 18° · Máx. 28°/);
 assert.equal(await firstDay.locator('.week-chance').innerText(),'55% de chance');
 assert.equal(await firstDay.locator('.week-amount').innerText(),'8,5 mm previstos');
 assert.equal(await firstDay.getAttribute('open'),null);
 await firstDay.locator('summary').click();
 assert.notEqual(await firstDay.getAttribute('open'),null);
 assert.match(await page.locator('#week-days details').first().innerText(),/8,5 mm.*18 km\/h/s);
 await firstDay.getByRole('button',{name:'Comparar modelos'}).click();
 await expect(firstDay.locator('.week-comparison-result')).toContainText('ECMWF: 72,2 mm');
 await expect(firstDay.locator('.week-comparison-result')).toContainText('3,9 a 81,6 mm');
 await expect(firstDay.locator('.week-comparison-result')).toContainText('Grande divergência');
 await expect(firstDay.locator('.week-comparison-result')).toContainText('Consulta anterior do cartão: 8,5 mm');
 await firstDay.getByRole('button',{name:'Ver chuva no mapa'}).click();
 await page.waitForFunction(()=>{const source=window.__map.getSource('argos-regional-rain');return source?.image&&window.__map.isSourceLoaded('argos-regional-rain');});
 const regionalDay=page.locator('#region-rain-day'),regionalFrame=page.locator('#region-rain-frame');
 assert.equal(await regionalDay.locator('option').count(),7);
 await regionalDay.selectOption(forecast.daily.time.at(-1));
 await regionalFrame.evaluate(el=>{el.value='23';el.dispatchEvent(new Event('input'));});
 await expect(page.locator('#region-rain-status')).toContainText('23:00–24:00 BRT');
 await expect(page.locator('#region-rain-status')).toContainText('cobertura parcial');
 assert.equal(await page.evaluate(()=>window.__map.getStyle().sources['argos-regional-rain'].type),'image');
 assert.match(await page.locator('.region-rain-marker .value').innerText(),/mm$/);
 assert.equal(await regionalFrame.getAttribute('max'),'23');
 await page.locator('#region-rain-play').click();
 await expect(regionalFrame).toHaveValue('0');
 await page.locator('#region-rain-back').click();
 await page.locator('#week-map').click();
 assert.deepEqual(await page.evaluate(()=>window.weeklyModes),[true,false,true,false]);
 await page.locator('#map-details').click();
 await page.locator('#map-return').click();
 assert.equal(await page.locator('.brazil-main').evaluate(el=>el.scrollTop),0);
 await page.screenshot({path:path.join(output,'full-weather-map-fixture.png')});
 await page.locator('.brazil-dot').click();
 const cityCard=page.locator('#map-city-card');
 await cityCard.waitFor();
 const mapAtSelection=await page.locator('#brazil-map').boundingBox(),sheetAtSelection=await cityCard.boundingBox();
 assert.ok(Math.abs(mapAtSelection.y+mapAtSelection.height-(sheetAtSelection.y+sheetAtSelection.height)-8)<2,'ficha fica na base do mapa');
 assert.equal(await page.locator('.brazil-main').evaluate(el=>el.scrollTop),0,'abrir cidade mantém o mapa na tela');
 assert.match(await cityCard.innerText(),/São Paulo.*SP/s);
 assert.match(await page.locator('#map-city-total').innerText(),/mm previstos/);
 assert.equal(await page.locator('#map-city-chart #city-rain-summary').count(),0);
 await page.locator('#map-city-more > summary').click();
 await page.locator('#map-city-chart #rain24-bars').waitFor();
 assert.match(await page.locator('#rain24-impact').innerText(),/drenagem/);
 await page.locator('#map-city-close').click();
 assert.equal(await cityCard.isVisible(),false);
 // Exercise the MapLibre contextmenu handler deterministically. Native Android
 // long-press delivery is device-specific and is verified separately on hardware.
 await page.evaluate(()=>{
  const map=window.__map,point=map.project(map.getCenter());
  map.fire('contextmenu',{point,lngLat:map.unproject(point)});
 });
 const pointSelection=page.locator('#map-selection-content');
 await pointSelection.getByText('Coordenadas do ponto').waitFor();
 assert.match(await pointSelection.innerText(),/-?\d+\.\d{6},\s*-?\d+\.\d{6}/);
 await page.locator('#map-selection-expand').click();
 assert.equal(await page.locator('#map-selection-expand').getAttribute('aria-expanded'),'true');
 await page.locator('#map-selection-title').press('Escape');
 assert.equal(await page.locator('#map-selection').isVisible(),false);
 await page.locator('.brazil-toolbar [data-layer=wind]').click();
 assert.equal(await page.locator('.brazil-toolbar [data-layer=wind]').getAttribute('aria-pressed'),'true');
 await page.locator('#layers-toggle').click();
 await page.locator('#model-toggle').click();
 assert.equal(await page.locator('#layer-menu').isVisible(),false);
 const hourly=page.locator('#city-rain-summary');
 await hourly.waitFor();
 assert.match(await hourly.innerText(),/Chuva · próximas 24 h/);
 assert.match(await page.locator('#rain24-volume').innerText(),/[0-9]+,[0-9] mm/);
 assert.equal(await page.locator('#frame').getAttribute('max'),'24');
 const initialFrame=await page.locator('#time-label').innerText();
 await page.locator('#frame').evaluate(input=>{input.value='1';input.dispatchEvent(new Event('input'));});
 assert.notEqual(await page.locator('#time-label').innerText(),initialFrame);
 await page.locator('#forecast-now').click();
 assert.equal(await page.locator('#time-label').innerText(),initialFrame);
 await hourly.scrollIntoViewIfNeeded();
 await page.screenshot({path:path.join(output,'forecast-24h-fixture.png'),fullPage:true});
 await page.locator('#radar-toggle').click();await page.waitForFunction(()=>document.querySelector('[data-radar=status]').textContent.includes('Consultando'));
 await expect.poll(()=>metadataCalls).toBe(1);mode='ok';await page.evaluate(()=>{MonitorMap.pause();MonitorMap.resume();});releaseFirst?.();await page.waitForFunction(()=>!document.querySelector('[data-radar=play]').disabled&&window.__map.getSource('br-historical-radar')&&window.__map.isSourceLoaded('br-historical-radar'));
 assert.equal(metadataCalls,2,'resume must retry interrupted request, not wait ten minutes');assert(tiles.length>0);assert.equal(await page.locator('#overlay-panel .brazil-satellite-control').isVisible(),false);assert.match(await page.locator('.radar-control > strong').innerText(),/RADAR/);
 const before=await page.evaluate(()=>__map.getSource('br-historical-radar').tiles[0]);await page.locator('[data-radar=play]').click();await page.waitForFunction(previous=>__map.getSource('br-historical-radar').tiles[0]!==previous,before);assert.match(await page.locator('[data-radar=play]').innerText(),/Pausar/);
 await page.evaluate(()=>MonitorMap.pause());const callsAtPause=metadataCalls;await page.waitForTimeout(300);assert.equal(metadataCalls,callsAtPause);await page.evaluate(()=>MonitorMap.resume());await page.waitForFunction(()=>__map.getSource('br-historical-radar')&&__map.isSourceLoaded('br-historical-radar'));assert.equal(metadataCalls,callsAtPause,'valid cache survives pause');
 await page.waitForFunction(()=>document.querySelector('[data-radar=status]').textContent.includes('Quadro observado'));
 await page.screenshot({path:path.join(output,'radar-packaged-fixture.png'),fullPage:true});
 mode='fail';await page.evaluate(()=>window.__radarOffset+=6000);await page.locator('[data-radar=refresh]').click();await page.waitForFunction(()=>document.querySelector('[data-radar=status]').textContent.includes('Falha na atualização'));assert.equal(await page.locator('[data-radar=play]').isDisabled(),false);
 mode='ok';await page.evaluate(()=>window.__radarOffset+=6000);await page.locator('[data-radar=refresh]').click();await page.waitForFunction(()=>document.querySelector('[data-radar=status]').textContent.includes('Quadro observado'));assert.equal(await page.locator('[data-radar=play]').isDisabled(),false);
 await page.locator('#radar-toggle').click();assert.equal(await page.locator('#overlay-panel').isVisible(),false);assert.equal(await page.locator('.forecast-caption').isVisible(),true);
 await page.locator('#satellite-toggle').click();
 await page.waitForFunction(()=>document.querySelector('.br-satellite-status')?.textContent.includes('BRT')&&window.__map.getLayer('br-satellite-layer'));
 assert.equal(await page.locator('.brazil-map-panel .frame-badge').count(),0,'the observed timestamp appears only in the observation controls');
 assert.match(await page.locator('#time-label').innerText(),/BRT/,'forecast retains its own time');
 assert.equal(await page.locator('.radar-control').isVisible(),false);
 await page.screenshot({path:path.join(output,'satellite-packaged-fixture.png'),fullPage:true});
 const goesSelect=page.getByLabel('Produto GOES-19');
 for(const band of ['b08','b09','b10']){
  await goesSelect.selectOption(band);await page.waitForFunction(()=>document.querySelector('.br-satellite-status').textContent.includes('sem quadro recente'));
  assert.equal(await page.locator('[data-action=play]').isDisabled(),true);assert.equal(await page.locator('[data-action=frame]').isDisabled(),true);
  assert.equal(await page.locator('[data-vapor-scale]').isVisible(),true);
  assert.equal(await page.evaluate(()=>!!window.__map.getLayer('br-satellite-layer')),false);
 }
 for(const [key,label] of [['color','GeoColor'],['air','RGB Air Mass'],['ir','Infravermelho']]){
  await goesSelect.selectOption(key);
  await page.waitForFunction(label=>document.querySelector('.br-satellite-status')?.textContent.includes(label+' · ')&&document.querySelector('.br-satellite-status')?.textContent.includes('BRT')&&window.__map.getLayer('br-satellite-layer'),label);
  assert.equal(await page.locator('.br-satellite-legend').isVisible(),key==='ir');
 }

 await page.locator('#severe-toggle').click();
 await page.waitForFunction(()=>document.querySelector('#severe-lightning-status').textContent.includes('88 detecções')&&
  document.querySelector('#severe-notice-status').textContent.includes('1 alerta municipal')&&
  window.__map.getSource('br-historical-radar')&&window.__map.getLayer('br-satellite-layer'));
 assert.equal(await page.locator('.forecast-caption').isVisible(),false);
 const lightningLayer='br-severe-lightning';
 await page.waitForFunction(id=>{
  const map=window.__map;
  return map.getLayer(id)?.type==='symbol'&&map.hasImage('argos-lightning-bolt')&&Array.isArray(map.getPaintProperty(id,'icon-opacity'))&&
   map.queryRenderedFeatures({layers:[id]}).length>0;
 },lightningLayer);
 const pulse=await page.evaluate(id=>JSON.stringify(window.__map.getPaintProperty(id,'icon-opacity')),lightningLayer);
 await page.waitForFunction(({id,previous})=>JSON.stringify(window.__map.getPaintProperty(id,'icon-opacity'))!==previous,{id:lightningLayer,previous:pulse});
 await page.emulateMedia({reducedMotion:'reduce'});
 await page.waitForFunction(id=>window.__map.getPaintProperty(id,'icon-opacity')===.78,lightningLayer);
 await page.emulateMedia({reducedMotion:'no-preference'});
 await page.waitForFunction(id=>Array.isArray(window.__map.getPaintProperty(id,'icon-opacity')),lightningLayer);
 await page.evaluate(()=>MonitorMap.pause());
 assert.equal(await page.evaluate(id=>window.__map.getPaintProperty(id,'icon-opacity'),lightningLayer),.78);
 await page.evaluate(()=>MonitorMap.resume());
 await page.waitForFunction(()=>document.querySelector('#severe-cell-status').textContent.includes('1 área com eco intenso'));
 await page.evaluate(()=>{
  document.querySelector('.brazil-main').scrollTop=0;
  window.__map.jumpTo({center:[-47.8125,-24.5271],zoom:5});
 });
 await page.waitForFunction(()=>{
  const map=window.__map,point=map.project([-47.8125,-24.5271]);
  return map.queryRenderedFeatures(point,{layers:['br-storm-cells']}).length>0;
 });
 const cell=await page.evaluate(()=>window.__map.project([-47.8125,-24.5271]));
 const bounds=await page.locator('#brazil-map').boundingBox();
 await page.mouse.click(bounds.x+cell.x,bounds.y+cell.y);
 const selection=page.locator('#map-selection');
 await selection.filter({hasText:'Célula em atenção'}).waitFor();
 assert.match(await selection.innerText(),/45 dBZ/);
 assert.equal(await selection.evaluate(element=>getComputedStyle(element).backgroundColor),'rgb(16, 16, 16)');
 assert.equal(await page.locator('#brazil-map .maplibregl-popup').count(),0);
 await page.screenshot({path:path.join(output,'severe-selection-fixture.png'),fullPage:true});
 await page.locator('#map-selection-close').click();
 assert.equal(await selection.isVisible(),false);
 await page.evaluate(()=>window.__map.jumpTo({center:[-47.0608,-22.9056],zoom:5}));
 await page.waitForFunction(()=>{
  const map=window.__map,point=map.project([-47.0608,-22.9056]);
  return map.getLayer('argos-uf-hit')&&map.queryRenderedFeatures(point,{layers:['argos-uf-hit']}).length;
 });
 await page.locator('#brazil-map').scrollIntoViewIfNeeded();
 const callsBeforeObservedTap=forecastCalls;
 const region=await page.evaluate(()=>window.__map.project([-47.0608,-22.9056]));
 const regionBounds=await page.locator('#brazil-map').boundingBox();
 await page.mouse.click(regionBounds.x+region.x,regionBounds.y+region.y);
 await page.locator('#map-city-title').filter({hasText:'Campinas'}).waitFor();
 assert.equal(forecastCalls,callsBeforeObservedTap,'navigating observed radar must not consume forecast requests');
 assert.equal(await page.locator('#city-request').isVisible(),true);
 assert.equal(await page.locator('#map-city-card').isVisible(),true);
 assert.equal(await selection.isVisible(),false);
 assert.equal(await page.locator('#brazil-map .maplibregl-popup').count(),0);
 assert.equal(await page.locator('.argos-tap-marker').count(),1);
 await page.locator('#map-city-close').click();
 assert.equal(await page.locator('#map-city-card').isVisible(),false);
 await page.screenshot({path:path.join(output,'severe-weather-fixture.png'),fullPage:true});
 assert.equal(await page.locator('#brazil-map #severe-map-readout').count(),0);
 assert.equal(await page.locator('.brazil-map-panel .maplibregl-ctrl-attrib').count(),0);
 assert.equal(await page.locator('#map-reading #radar-key').isVisible(),true);
 const compactHeight=(await page.locator('#brazil-map').boundingBox()).height;
 await page.locator('#map-expand').click();
 assert.equal(await page.locator('.brazil-toolbar').isVisible(),false);
 assert.ok((await page.locator('#brazil-map').boundingBox()).height>=compactHeight,'only-map mode frees toolbar space');
 assert.equal(await page.locator('.map-dock').isVisible(),false);
 await page.locator('#map-expand').click();
 assert.equal(await page.locator('.brazil-toolbar').isVisible(),true);
 await page.locator('#severe-toggle').click();
 assert.equal(await page.locator('#severe-panel').isVisible(),false);
 await page.locator('#layers-toggle').click();
 await page.locator('#model-toggle').click();
 assert.equal(await page.locator('.forecast-caption').isVisible(),true);
 const previousMode=mode;mode='national-offline';
 await page.locator('#layers-toggle').click();await page.locator('#national-monitor-toggle').click();
 await page.locator('#national-monitor-local').click();
 await page.locator('#hail-query').click();
 await expect(page.locator('#hail-values')).toContainText('Tempestade com granizo leve');
 await expect(page.locator('#hail-values')).not.toContainText('Sinal de trovoada');
 assert.equal(await page.locator('#hail-values [data-hail]').count(),1);
 assert.equal(await page.locator('#national-monitor-panel').isVisible(),false);
 await page.locator('#hail-close').click();mode=previousMode;
 await page.evaluate(()=>{MonitorMap.setHomeCity('3550308',true);MonitorMap.showSevereOverview();});
 await expect(page.locator('#severe-model-status')).toContainText('Possibilidade de granizo');
 await expect(page.locator('#severe-model-status')).toContainText('Open-Meteo');
 await page.evaluate(()=>MonitorMap.setHomeCity('4106902'));
 await page.waitForFunction(()=>MonitorMap.selectedCity().name==='Curitiba · PR');
 await page.evaluate(()=>MonitorMap.showMainRadar());
 await page.waitForFunction(()=>document.querySelector('#radar-toggle').getAttribute('aria-pressed')==='true');
 await page.evaluate(()=>MonitorMap.showSevereOverview());
 await expect(page.locator('#severe-overview-city')).toHaveText('Curitiba · PR');
 await expect(page.locator('#severe-overview-title')).toBeFocused();
 await page.locator('#severe-return-map').click();
 await expect(page.locator('#severe-toggle')).toBeFocused();
 await page.evaluate(()=>MonitorMap.showSevereOverview());
 await page.locator('#severe-hail-forecast').click();
 await expect(page.locator('#hail-point')).toContainText('Curitiba · PR');
 await page.locator('#hail-close').click();
 mode='tracker';
 // O fluxo de Curitiba acima deixa o mapa centrado nela com zoom>=5, e o
 // tracker, por desenho, busca no centro do mapa nesse caso. A cobertura
 // aqui e a nacional: voltar a visao do Brasil antes de abrir o tracker.
 await page.evaluate(()=>window.__map.jumpTo({center:[-53,-15],zoom:2.65}));
 await page.evaluate(()=>{window.__radarOffset=0;document.getElementById('storm-tracker-toggle').click();});
 await expect(page.locator('#radar-map-label')).toContainText('Storm Tracker · RainViewer',{timeout:30000});
 await expect(page.locator('#tracker-query-point')).toContainText('Brasil');
 assert.equal(await page.evaluate(()=>window.__map.getStyle().sources['br-radar-observed'].type),'raster');
 assert.ok(await page.locator('.radar-motion-marker').count(),'tracker renders the observed motion markers nationwide');
 assert.equal(await page.locator('#map-city-card').isVisible(),false);
 assert.equal(await page.locator('.brazil-dot').isVisible(),false);
 assert.equal(await page.locator('#storm-tracker-details').getAttribute('open'),null);
 await page.locator('#storm-tracker-details summary').click();
 await expect(page.locator('#storm-tracker-source')).toContainText('áreas comparadas');
 await page.evaluate(()=>document.querySelector('.brazil-dot').click());
 assert.equal(await page.locator('#map-city-card').isVisible(),true);
 assert.equal(await page.locator('#radar-map-readout').isVisible(),false);
 await page.locator('#map-city-close').click();
 assert.equal(await page.locator('#radar-map-readout').isVisible(),true);
 const trackerMarker=page.getByRole('button',{name:/Detalhes do deslocamento/}).first();
 await trackerMarker.click();
 await expect(page.locator('#map-selection-title')).toHaveText('Deslocamento observado');
 await expect(page.locator('#map-selection-content')).toContainText('Quadros comparados');
 await expect(page.locator('#map-selection-content')).toContainText('km/h');
 await expect(page.locator('#map-selection-content')).toContainText('RainViewer');
 assert.equal(await page.locator('#map-city-card').isVisible(),false);
 await page.locator('#map-selection-close').click();
 await expect(trackerMarker).toBeFocused();
 const markerBox=await trackerMarker.boundingBox();
 await page.mouse.click(markerBox.x+markerBox.width/2,markerBox.y-7);
 await expect(page.locator('#map-selection-title')).toHaveText('Deslocamento observado');
 await page.locator('#map-selection-close').click();
 await page.locator('#radar-map-brazil').click();
 await expect.poll(()=>page.evaluate(()=>window.__map.getZoom())).toBeLessThanOrEqual(4);

 await page.evaluate(({url,at})=>MonitorMap.showObservedRadar(url,
  [[-47,-23],[-46,-23],[-46,-24],[-47,-24]],'Radar observado de teste',
  {type:'FeatureCollection',features:[{type:'Feature',geometry:{type:'Point',coordinates:[-46.63,-23.55]},
   properties:{label:'35 km/h · L',speed:35,direction:'L',peakDbz:50,observedAt:at,intervalMinutes:10}}]},
  'RainViewer',false,'Storm Tracker · RainViewer'),{url:'data:image/png;base64,'+rain.toString('base64'),at:now});
 await page.getByRole('button',{name:/Detalhes do deslocamento/}).first().click();
 await expect(page.locator('.storm-detail-location')).toHaveText('São Paulo · SP');
 await expect(page.locator('#map-selection figcaption')).toContainText('Radar observado');
 await expect.poll(()=>page.locator('#map-selection canvas').evaluate(canvas=>canvas.getContext('2d').getImageData(0,0,canvas.width,canvas.height).data.some((value,index)=>index%4===3&&value>0))).toBe(true);

 const live={attempted:process.argv.includes('--live-proof')};if(live.attempted){const r=await fetch('https://api.rainviewer.com/public/weather-maps.json',{signal:AbortSignal.timeout(12000)});assert(r.ok,'live metadata unavailable');const data=await r.json();const frames=await page.evaluate(d=>PhoneBrazilRadar.parseMetadata(d,Date.now()),data);assert(frames.length>0,'packaged parser must accept current real metadata');const frame=frames.at(-1),url=await page.evaluate(f=>PhoneBrazilRadar.tileUrl(f).replace('{z}','5').replace('{x}','11').replace('{y}','18'),frame),tile=await fetch(url,{signal:AbortSignal.timeout(12000)});assert(tile.ok,'real Sao Paulo tile unavailable');const bytes=Buffer.from(await tile.arrayBuffer());assert(bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])),'provider must return PNG');Object.assign(live,{passed:true,frames:frames.length,frameTime:frame.time,provider:'RainViewer',tileBytes:bytes.length,coverage:'PNG receipt does not assert local coverage or rain'});}
 assert.deepEqual(errors,[]);assert.deepEqual(unexpected,[]);const report={passed:true,renderer:'Chromium WebGL2 with packaged APK assets',metadataCalls,radarTileCalls:tiles.length,opaqueFrameIds:true,abortResume:true,manualRecovery:true,separateObservedTimestamp:true,live};fs.writeFileSync(path.join(output,'report.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));await browser.close();browser=null;
})().catch(async error=>{console.error(error);if(browser)await browser.close();process.exitCode=1;}).finally(()=>fs.rmSync(temporary,{recursive:true,force:true}));
