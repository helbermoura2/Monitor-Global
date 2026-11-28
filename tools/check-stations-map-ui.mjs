// Isolated UI integration check. Actual NetCDF bytes, controlled catalog and base map.
// The fixture is not a current weather report. No production service is modified.
import {chromium,expect} from '@playwright/test';
import {readFile,stat} from 'node:fs/promises';
import {resolve} from 'node:path';
import assert from 'node:assert/strict';
import zlib from 'node:zlib';
const base=resolve('android-mobile/app/src/main/assets');
const origin='https://appassets.androidplatform.net',prefix='/assets/v66/';
const root='/tmp/argos-mobile-stations';
const auto=JSON.parse(await readFile(root+'/inmet-T.json','utf8')),manual=JSON.parse(await readFile(root+'/inmet-M.json','utf8')),metar=JSON.parse(await readFile(root+'/metar.json','utf8')),now=metar.at;
const cemaden=JSON.parse(await readFile(root+'/cemaden.json','utf8'));
const {parseCemadenPayload,normalizeRainGauges}=await import('../android-mobile/app/src/main/assets/phone-rain-gauges.mjs');
const gauges=normalizeRainGauges(parseCemadenPayload(cemaden.raw),cemaden.at);
const {normalizeInmetCatalog,normalizeMetar}=await import('../android-mobile/app/src/main/assets/phone-stations-model.mjs');
const catalogs=[...normalizeInmetCatalog(auto,'T'),...normalizeInmetCatalog(manual,'M')],reports=normalizeMetar(metar.body.reports,now);
assert(catalogs.length>100&&reports.length>0);
function png(rain,w=256){
 const raw=Buffer.alloc(w*(1+4*w));for(let y=0;y<w;y++)for(let x=0;x<w;x++){const i=y*(1+4*w)+1+4*x,d=Math.hypot(x-120,y-125),c=rain?(d<32?[255,68,0]:d<55?[255,220,0]:d<95?[40,190,60]:[0,0,0]):[21+(x>>4)%2*8,53+(y>>4)%2*8,66];raw.set(c,i);raw[i+3]=rain?(d<32?255:d<95?185:0):255;}
 function crc(b){let c=0xffffffff;for(const x of b){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}return(c^0xffffffff)>>>0;}
 function chunk(n,b){const t=Buffer.from(n),l=Buffer.alloc(4),c=Buffer.alloc(4);l.writeUInt32BE(b.length);c.writeUInt32BE(crc(Buffer.concat([t,b])));return Buffer.concat([l,t,b,c]);}
 const h=Buffer.alloc(13);h.writeUInt32BE(w);h.writeUInt32BE(w,4);h[8]=8;h[9]=6;return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',h),chunk('IDAT',zlib.deflateSync(raw)),chunk('IEND',Buffer.alloc(0))]);
}

const blank=png(false);
const dirs=[base,resolve('js'),resolve('css'),resolve('vendor'),resolve('data'),resolve('assets/weather')];
const browser=await chromium.launch({channel:'chrome',headless:true,args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
try{
 const page=await browser.newPage({viewport:{width:390,height:760},deviceScaleFactor:1});
 let catalogCalls=0,downloads=0,rainCalls=0;const errors=[],diagnostics=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log('pageerror:',e.message);});
 page.on('console',m=>{if(['error','warning'].includes(m.type()))diagnostics.push(m.text().slice(0,300));});
 page.on('requestfailed',r=>diagnostics.push(r.url().slice(0,200)+' '+r.failure()?.errorText));
 await page.addInitScript(now=>{window.__testNow=now;Date.now=()=>window.__testNow;let lib;Object.defineProperty(window,'maplibregl',{configurable:true,get:()=>lib,set:value=>{lib=value;const Original=value.Map;value.Map=class extends Original{constructor(o){super(o);window.__map=this;}};}});},now);
 await page.route('**/*',async route=>{
  const u=new URL(route.request().url()),cors={'Access-Control-Allow-Origin':'*'};
  if(u.origin===origin&&u.pathname==='/favicon.ico')return route.fulfill({status:204});
  if(u.origin===origin&&u.pathname.startsWith(prefix)){
   const name=u.pathname.slice(prefix.length);
   if(name.includes('..'))return route.abort();
   for(const dir of dirs){
    const path=resolve(dir,name.startsWith('vendor/')||name.startsWith('data/')?name.split('/').slice(1).join('/'):name);
    try{if((await stat(path)).isFile())return route.fulfill({path, ...(/\.(m?js)$/.test(name)?{contentType:'text/javascript'}:name.endsWith('.css')?{contentType:'text/css'}:{})});}catch{}
   }
   diagnostics.push('Missing fixture asset: '+name);return route.fulfill({status:404,body:'unavailable fixture asset'});
  }
  if(u.hostname==='apitempo.inmet.gov.br'){catalogCalls++;return route.fulfill({headers:cors,json:u.pathname.endsWith('/T')?auto:manual});}
  if(u.hostname==='black-sky-9ba0.terrestre.workers.dev'&&u.pathname==='/metar-observed'){downloads++;assert.equal(u.searchParams.get('format'),'mobile-v1');return route.fulfill({headers:cors,json:metar.body});}
  if(u.hostname==='black-sky-9ba0.terrestre.workers.dev'&&u.pathname==='/mobile-pluviometers'){rainCalls++;return route.fulfill({headers:cors,contentType:'text/plain',body:cemaden.raw});}
  if(u.hostname==='server.arcgisonline.com'||u.hostname==='tilecache.rainviewer.com')return route.fulfill({headers:cors,contentType:'image/png',body:blank});
  if(u.hostname==='api.rainviewer.com')return route.fulfill({headers:cors,json:{version:'2.0',host:'https://tilecache.rainviewer.com',radar:{past:[]}}});
  if(u.hostname==='api.open-meteo.com'){
   const day=new Date(now-3*3600000).toISOString().slice(0,10),start=Date.parse(day+'T00:00:00Z'),hours=Array.from({length:72},(_,i)=>new Date(start+i*3600000).toISOString().slice(0,16));
   return route.fulfill({headers:cors,json:{latitude:-23.555,longitude:-46.635,timezone:'America/Sao_Paulo',hourly:{time:hours,temperature_2m:hours.map(()=>22),wind_speed_10m:hours.map(()=>9),wind_direction_10m:hours.map(()=>90),precipitation:hours.map(()=>.1),pressure_msl:hours.map(()=>1013)}}});
  }
  return route.fulfill({status:503,headers:cors,body:'offline fixture'});
 });
 await page.goto(origin+prefix+'phone-brazil.html');
 try{await page.waitForFunction(()=>window.__map?.isStyleLoaded()&&window.MonitorMap?.inpeCenter());}catch(e){console.log(JSON.stringify({errors,diagnostics:diagnostics.slice(-30),state:await page.evaluate(()=>({map:!!window.__map,style:window.__map?.isStyleLoaded(),center:window.MonitorMap?.inpeCenter?.(),headline:document.querySelector('#brazil-status')?.textContent}))}));throw e;}
 await page.locator('#layers-toggle').click();await page.locator('#stations-toggle').click();
 await expect(page.locator('#stations-status')).toContainText('sem medições');
 await page.waitForFunction(()=>window.__map.getLayer('br-inmet-stations')&&window.__map.isSourceLoaded('br-inmet-stations'));
 assert.equal(catalogCalls,2);
 const station=catalogs.find(s=>s.uf==='SP'&&s.kind==='automatic')||catalogs[0];
 async function select(s){
  await page.evaluate(({lon,lat})=>window.__map.jumpTo({center:[lon,lat],zoom:9}),s);
  await page.waitForFunction(id=>window.__map.queryRenderedFeatures({layers:['br-inmet-stations']}).some(f=>f.properties.id===id),s.id);
  await page.evaluate(id=>{const m=window.__map,f=m.queryRenderedFeatures({layers:['br-inmet-stations']}).find(f=>f.properties.id===id);m.fire('click',{point:m.project(f.geometry.coordinates),lngLat:m.unproject(m.project(f.geometry.coordinates)),originalEvent:new MouseEvent('click')});},s.id);
 }
 // Dispatch actual rendered feature selection through MapLibre.
 await select(station);
 await expect(page.locator('#stations-detail')).toContainText(station.code);
 await expect(page.locator('#stations-detail')).toContainText('Medições recentes não disponíveis');
 await page.locator('#stations-source').selectOption('metar');
 await expect(page.locator('#stations-status')).toContainText('aeroportos');
 await page.waitForFunction(()=>window.__map.getLayer('br-inmet-stations')&&window.__map.isSourceLoaded('br-inmet-stations'));
 const report=reports.find(s=>s.code==='SBSP')||reports[0];await select(report);
 await expect(page.locator('#stations-detail')).toContainText(report.code);
 await expect(page.locator('#stations-detail')).toContainText('QNH');
 await expect(page.locator('#stations-detail')).toContainText('chuva acumulada não informada');
 assert.equal(downloads,1);
 await page.evaluate(at=>{window.__testNow=at;},cemaden.at);
 await page.locator('#stations-source').selectOption('cemaden');
 await expect(page.locator('#stations-status')).toContainText('pluviômetros');
 await page.waitForFunction(()=>window.__map.getLayer('br-inmet-stations')&&window.__map.isSourceLoaded('br-inmet-stations'));
 const isolated=s=>!gauges.items.some(x=>x.id!==s.id&&Math.hypot(x.lon-s.lon,x.lat-s.lat)<.02);
 const positive=gauges.items.find(s=>s.rain24Mm>0&&isolated(s)),missing=gauges.items.find(s=>s.rain24Mm===null&&isolated(s));
 assert(positive&&missing,'real positive and missing gauges required');
 await select(positive);await expect(page.locator('#stations-detail')).toContainText('Acumulado 24 h:');await expect(page.locator('#stations-detail')).toContainText('Horário individual');
 await select(missing);await expect(page.locator('#stations-detail')).toContainText('Sem dado de chuva');
 assert.equal(rainCalls,1);
 await page.locator('#stations-source').selectOption('inmet');
 await expect(page.locator('#stations-status')).toContainText('sem medições');assert.equal(catalogCalls,2);
 await page.locator('#stations-close').click();assert.equal(await page.evaluate(()=>!!window.__map.getLayer('br-inmet-stations')),false);
 await page.locator('#layers-toggle').click();await page.locator('#stations-toggle').click();
 await page.locator('#stations-source').selectOption('metar');await expect(page.locator('#stations-status')).toContainText('aeroportos');assert.equal(downloads,1);
 await page.evaluate(()=>{window.MonitorMap.pause();window.MonitorMap.resume();});await expect(page.locator('#stations-readout')).toBeHidden();
 assert.equal(await page.evaluate(()=>!!window.__map.getLayer('br-inmet-stations')),false);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({catalogs:catalogs.length,reports:reports.length,gauges:gauges.items.length,rainCalls,selected:true,cache:true,clear:true,paused:true,mode:'real-data isolated replay; Worker not deployed'}));
}finally{await browser.close();}
