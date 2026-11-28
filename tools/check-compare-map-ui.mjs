// Isolated UI integration check. Actual NetCDF bytes, controlled catalog and base map.
// The fixture is not a current weather report. No production service is modified.
import {chromium,expect} from '@playwright/test';
import {readFile,stat} from 'node:fs/promises';
import {resolve} from 'node:path';
import assert from 'node:assert/strict';
import zlib from 'node:zlib';
const base=resolve('android-mobile/app/src/main/assets');
const origin='https://appassets.androidplatform.net',prefix='/assets/v66/';
const now=Date.now(),point={lon:-46.633,lat:-23.55};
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
 let satelliteCalls=0;const errors=[],diagnostics=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log('pageerror:',e.message);});
 page.on('console',m=>{if(['error','warning'].includes(m.type()))diagnostics.push(m.text().slice(0,300));});
 page.on('requestfailed',r=>diagnostics.push(r.url().slice(0,200)+' '+r.failure()?.errorText));
 await page.addInitScript(now=>{window.__testNow=now;Date.now=()=>window.__testNow;let lib;Object.defineProperty(window,'maplibregl',{configurable:true,get:()=>lib,set:value=>{lib=value;const Original=value.Map;value.Map=class extends Original{constructor(o){super(o);(window.__maps??=[]).push(this);if(!window.__map)window.__map=this;}};}});},now);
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
  if(u.hostname==='gibs.earthdata.nasa.gov'){satelliteCalls++;return route.fulfill({status:503,headers:cors,body:'offline fixture; no fake satellite data'});}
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
 await page.evaluate(p=>window.__map.jumpTo({center:[p.lon,p.lat],zoom:6}),point);
 await page.locator('#layers-toggle').click();await page.locator('#compare-toggle').click();
 await expect(page.locator('#compare-pane')).toBeVisible();
 await expect(page.locator('#compare-status')).toContainText('Câmeras sincronizadas',{timeout:30000});
 assert.equal(await page.evaluate(()=>window.__maps.length),2);
 await page.evaluate(()=>window.__maps[0].jumpTo({center:[-48,-22],zoom:7}));
 await page.waitForFunction(()=>Math.abs(window.__maps[1].getCenter().lng+48)<1e-5&&Math.abs(window.__maps[1].getZoom()-7)<1e-5);
 await page.evaluate(()=>window.__maps[1].jumpTo({center:[-51,-24],zoom:6}));
 await page.waitForFunction(()=>Math.abs(window.__maps[0].getCenter().lng+51)<1e-5&&Math.abs(window.__maps[0].getZoom()-6)<1e-5);
 await page.locator('#compare-close').click();await expect(page.locator('#compare-pane')).toBeHidden();assert.equal(await page.locator('#compare-map canvas').count(),0);
 await page.locator('#layers-toggle').click();await page.locator('#compare-toggle').click();
 await expect(page.locator('#compare-status')).toContainText('Câmeras sincronizadas',{timeout:30000});
 await page.evaluate(()=>{window.MonitorMap.pause();window.MonitorMap.resume();});
 await expect(page.locator('#compare-pane')).toBeHidden();assert.equal(await page.locator('#compare-map canvas').count(),0);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({twoMaps:true,bidirectionalCamera:true,closeReleasesCanvas:true,pauseReleasesCanvas:true,sourceOffline:true,satelliteCalls,mode:'isolated camera/lifecycle check; no fake observations'}));
}finally{await browser.close();}
