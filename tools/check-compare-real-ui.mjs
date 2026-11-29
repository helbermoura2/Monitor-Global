// Real CAPPI and IR data replay in two independent MapLibre maps.
// The fixture is not a current weather report. No production service is modified.
import {chromium,expect} from '@playwright/test';
import {readFile,stat} from 'node:fs/promises';
import {resolve} from 'node:path';
import assert from 'node:assert/strict';
import zlib from 'node:zlib';
const base=resolve('android-mobile/app/src/main/assets');
const origin='https://appassets.androidplatform.net',prefix='/assets/v66/';
const bundle=resolve(process.argv[2]||'missing'),sample=JSON.parse(await readFile('/tmp/argos-inpe-cappi15l.json','utf8')),ir=JSON.parse(await readFile('/tmp/argos-compare-ir.json','utf8'));
const actual=await readFile('/tmp/argos-raw-cappi15l.nc'),image=await readFile('/tmp/argos-compare-ir.png'),now=ir.clock;
const [w,s,e,n]=sample.bounds,point={lon:(w+e)/2,lat:(s+n)/2};
const href=sample.products.cappi15l.href;
const catalog={type:'FeatureCollection',features:[{type:'Feature',id:sample.id,collection:'br-weather-radar-cappi-1',bbox:sample.bounds,properties:{radar:sample.radar,owner:sample.owner,datetime:new Date(sample.time).toISOString()},assets:{cappi15l:{href,type:'application/octet-stream'}}}],links:[]};
assert.equal(sample.time,ir.radarTime);assert(now-sample.time<90*60000&&now-ir.time<90*60000);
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
 let satelliteCalls=0,radarDownloads=0;const errors=[],diagnostics=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log('pageerror:',e.message);});
 page.on('console',m=>{if(['error','warning'].includes(m.type()))diagnostics.push(m.text().slice(0,300));});
 page.on('requestfailed',r=>diagnostics.push(r.url().slice(0,200)+' '+r.failure()?.errorText));
 await page.addInitScript(now=>{window.__testNow=now;Date.now=()=>window.__testNow;let lib;Object.defineProperty(window,'maplibregl',{configurable:true,get:()=>lib,set:value=>{lib=value;const Original=value.Map;value.Map=class extends Original{constructor(o){super(o);(window.__maps??=[]).push(this);if(!window.__map)window.__map=this;}};}});},now);
 await page.route('**/*',async route=>{
  const u=new URL(route.request().url()),cors={'Access-Control-Allow-Origin':'*'};
  if(u.origin===origin&&u.pathname==='/favicon.ico')return route.fulfill({status:204});
  if(u.origin===origin&&u.pathname.startsWith(prefix)){
   const name=u.pathname.slice(prefix.length);
   if(name==='vendor/cappi/inpe-cappi-worker.mjs')return route.fulfill({contentType:'text/javascript',path:bundle});
   if(name.includes('..'))return route.abort();
   for(const dir of dirs){
    const path=resolve(dir,name.startsWith('vendor/')||name.startsWith('data/')?name.split('/').slice(1).join('/'):name);
    try{if((await stat(path)).isFile())return route.fulfill({path, ...(/\.(m?js)$/.test(name)?{contentType:'text/javascript'}:name.endsWith('.css')?{contentType:'text/css'}:{})});}catch{}
   }
   diagnostics.push('Missing fixture asset: '+name);return route.fulfill({status:404,body:'unavailable fixture asset'});
  }
  if(u.hostname==='data.inpe.br'&&u.pathname==='/bdc/stac/v1/search')return route.fulfill({headers:cors,json:catalog});
  if(u.href===href){radarDownloads++;return route.fulfill({headers:cors,contentType:'application/octet-stream',body:actual});}
  if(u.hostname==='gibs.earthdata.nasa.gov'){
   if(u.searchParams.get('REQUEST')==='DescribeDomains')return route.fulfill({headers:cors,contentType:'application/xml',body:'<Domains><Domain>'+new Date(ir.time).toISOString().replace('.000Z','Z')+'</Domain></Domains>'});
   if(u.searchParams.get('REQUEST')==='GetMap'&&u.searchParams.get('TIME')===new Date(ir.time).toISOString().replace('.000Z','Z')&&u.searchParams.get('LAYERS')==='GOES-East_ABI_Band13_Clean_Infrared'){satelliteCalls++;return route.fulfill({headers:cors,contentType:'image/png',body:image});}
   return route.fulfill({status:404,headers:cors});
  }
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
 await page.locator('#layers-toggle').click();await page.locator('#meteo-history-toggle').click();await page.locator('#meteo-history-enabled').check();await page.locator('#meteo-history-close').click();
 await page.evaluate(p=>window.__map.jumpTo({center:[p.lon,p.lat],zoom:5}),point);
 await page.locator('#layers-toggle').click();await page.locator('#inpe-catalog-toggle').click();
 const details=page.locator('#inpe-catalog-results details').first();await details.waitFor();if(await details.getAttribute('open')===null)await details.locator('summary').click();await details.getByLabel('Altitude CAPPI').selectOption('3000');await details.getByRole('button',{name:'Exibir no mapa'}).click();
 await page.waitForFunction(()=>window.__map.getLayer('br-inpe-cappi-layer')&&window.__map.isSourceLoaded('br-inpe-cappi'),{},{timeout:45000});
 await expect(page.locator('#inpe-map-label')).toContainText('3 km');assert.equal(radarDownloads,1);
 await page.locator('#layers-toggle').click();await page.locator('#compare-toggle').click();
 await expect(page.locator('#compare-pane')).toBeVisible();
 await expect(page.locator('#compare-status')).toContainText('Câmeras sincronizadas',{timeout:30000});
 assert.equal(await page.evaluate(()=>window.__maps.length),2);
 try{await page.waitForFunction(()=>window.__maps[0].getLayer('br-inpe-cappi-layer')&&window.__maps[1].getLayer('br-satellite-layer')&&window.__maps[1].isSourceLoaded('br-satellite-source'),{},{timeout:60000});}
 catch(error){console.log(JSON.stringify({radarDownloads,satelliteCalls,errors,diagnostics:diagnostics.slice(-20),state:await page.evaluate(()=>({radar:!!window.__maps?.[0]?.getLayer('br-inpe-cappi-layer'),satellite:!!window.__maps?.[1]?.getLayer('br-satellite-layer'),status:document.querySelector('#compare-frame-label')?.textContent,radarLabel:document.querySelector('#inpe-map-label')?.textContent}))}));throw error;}
 await expect(page.locator('#compare-frame-label')).toContainText('Infravermelho');
 const satelliteLabel=await page.locator('#compare-frame-label').textContent(),radarLabel=await page.locator('#inpe-map-label').textContent();
 assert(satelliteCalls>=1);
 const stored=await page.evaluate(()=>JSON.parse(localStorage.getItem('argos-meteo-history-v1')||'[]'));
 assert(stored.some(x=>x.kind==='radar'&&x.time===sample.time));assert(stored.some(x=>x.kind==='satellite'&&x.time===ir.time));assert(stored.every(x=>!('lat' in x)&&!('lon' in x)&&!('image' in x)));
 const br=t=>new Intl.DateTimeFormat('pt-BR',{timeZone:'America/Sao_Paulo',hour:'2-digit',minute:'2-digit',hour12:false}).format(new Date(t));
 assert(satelliteLabel.includes(br(ir.time)));assert(radarLabel.includes(br(sample.time)));
 await page.evaluate(()=>window.__maps[0].jumpTo({center:[-48,-22],zoom:7}));
 await page.waitForFunction(()=>Math.abs(window.__maps[1].getCenter().lng+48)<1e-5&&Math.abs(window.__maps[1].getZoom()-7)<1e-5);
 await page.evaluate(()=>window.__maps[1].jumpTo({center:[-51,-24],zoom:6}));
 await page.waitForFunction(()=>Math.abs(window.__maps[0].getCenter().lng+51)<1e-5&&Math.abs(window.__maps[0].getZoom()-6)<1e-5);
 await page.locator('#compare-close').click();await expect(page.locator('#compare-pane')).toBeHidden();assert.equal(await page.locator('#compare-map canvas').count(),0);assert.equal(await page.evaluate(()=>!!window.__map.getLayer('br-inpe-cappi-layer')),true);
 await page.locator('#layers-toggle').click();await page.locator('#compare-toggle').click();
 await expect(page.locator('#compare-status')).toContainText('Câmeras sincronizadas',{timeout:30000});
 await page.evaluate(()=>{window.MonitorMap.pause();window.MonitorMap.resume();});
 await expect(page.locator('#compare-pane')).toBeHidden();assert.equal(await page.locator('#compare-map canvas').count(),0);
 await page.locator('#layers-toggle').click();await page.locator('#meteo-history-toggle').click();await expect(page.locator('#meteo-history-list')).toContainText('CAPPI');await expect(page.locator('#meteo-history-list')).toContainText('GOES-19');await page.locator('#meteo-history-filter').selectOption('radar');await expect(page.locator('#meteo-history-list')).not.toContainText('GOES-19');await page.locator('#meteo-history-clear').click();await expect(page.locator('#meteo-history-status')).toContainText('0 registro(s)');
 assert.deepEqual(errors,[]);console.log(JSON.stringify({historyOptIn:true,historyClear:true,twoMaps:true,bidirectionalCamera:true,closeReleasesCanvas:true,pauseReleasesCanvas:true,realCappi:true,realInfrared:true,radarDownloads,satelliteCalls,radarTime:sample.time,satelliteTime:ir.time,mode:'isolated replay with original observation times'}));
}finally{await browser.close();}
