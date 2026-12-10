import test from 'node:test';import assert from 'node:assert/strict';import vm from 'node:vm';import fs from 'node:fs';
const source=fs.readFileSync(new URL('../../android-mobile/app/src/main/assets/phone-brazil-radar.js',import.meta.url),'utf8');
class Element {constructor(){this.children=[];this.dataset={};this.listeners={};this.hidden=false;}setAttribute(k,v){this[k]=v;}append(...v){this.children.push(...v);}appendChild(v){this.children.push(v);}addEventListener(k,fn){this.listeners[k]=fn;}remove(){}click(){if(!this.disabled)this.listeners.click?.();}}
function harness(){let now=1794582924000,seq=0,metadataCalls=0,fetcher;const timers=new Map(),listeners={},sources=new Map(),layers=new Map(),changes=[];let ready=true;const tiles=[];
 const map={on:(e,f)=>(listeners[e]??=[]).push(f),off:(e,f)=>listeners[e]=listeners[e].filter(x=>x!==f),isStyleLoaded:()=>ready,getSource:id=>sources.get(id),getLayer:id=>layers.get(id),removeLayer:id=>layers.delete(id),removeSource:id=>sources.delete(id),addSource(id,s){tiles.push(s.tiles[0]);sources.set(id,{...s,setTiles:urls=>tiles.push(urls[0])});},addLayer:l=>layers.set(l.id,l)};
 const root={},document={createElement:()=>new Element()},host=new Element();class Clock extends Date {static now(){return now;}}
 vm.runInNewContext(source,{window:root,document,Date:Clock,Map,AbortController,setTimeout:(f,ms)=>{const id=++seq;timers.set(id,{f,ms});return id;},clearTimeout:id=>timers.delete(id),fetch:async(...args)=>{metadataCalls++;return fetcher(...args);}});
 const metadata=()=>({host:'https://tilecache.rainviewer.com',radar:{past:[{time:Math.floor(now/600000)*600-600,path:'/v2/radar/9a4fd3f6a0e5'},{time:Math.floor(now/600000)*600,path:'/v2/radar/ead16661a2c1'}]}});
 fetcher=async()=>({ok:true,headers:{get:()=>null},text:async()=>JSON.stringify(metadata())});const api=root.PhoneBrazilRadar.create(map,host,s=>changes.push(s)),panel=host.children[0],actions=panel.children[1];
 return {api,metadata,parse:root.PhoneBrazilRadar.parseMetadata,map,tiles,timers,listeners,changes,panel,play:actions.children[0],refresh:actions.children[1],status:panel.children[3],now:()=>now,advance:ms=>now+=ms,calls:()=>metadataCalls,fetch:f=>fetcher=f,ready:v=>ready=v,emit:(e,d)=>listeners[e]?.forEach(f=>f(d))};
}
const flush=async()=>{await new Promise(r=>setImmediate(r));};
test('the live provider opaque frame IDs are accepted without weakening the origin/path boundary',()=>{const h=harness(),d=h.metadata();assert.equal(h.parse(d,h.now()).length,2);for(const path of ['/v2/radar/1794582600','/v2/radar/Hash-Key_42'])assert.equal(h.parse({host:d.host,radar:{past:[{time:Math.floor(h.now()/1000),path}]}},h.now()).length,1);for(const path of ['/v2/radar/../secret','https://evil.example/v2/radar/123','/v2/radar/id?url=evil','/v2/radar/'+('x'.repeat(65))])assert.equal(h.parse({host:d.host,radar:{past:[{time:Math.floor(h.now()/1000),path}]}},h.now()).length,0);assert.equal(h.parse({...d,host:'https://evil.example'},h.now()).length,0);});
test('frames enable animation and change the actual raster source, not only the slider',async()=>{const h=harness();h.api.toggle(true);await flush();assert.equal(h.calls(),1);assert.equal(h.api.state.frames,2);assert.equal(h.play.disabled,false);assert.match(h.tiles.at(-1),/ead16661a2c1\/256/);h.play.click();assert.match(h.tiles.at(-1),/9a4fd3f6a0e5\/256/);assert.equal([...h.timers.values()].filter(t=>t.ms===900).length,1);h.api.setActive(false);assert.equal(h.timers.size,0);h.api.destroy();assert.equal(h.listeners.idle.length,0);});
test('aborted background request does not impose a ten-minute wait on resume',async()=>{const h=harness();let started=0;h.fetch((url,{signal})=>new Promise((resolve,reject)=>{started++;if(started===1)signal.addEventListener('abort',()=>reject(Error('aborted')));else resolve({ok:true,headers:{get:()=>null},text:async()=>JSON.stringify(h.metadata())});}));h.api.toggle(true);h.api.setActive(false);h.api.setActive(true);await flush();assert.equal(h.calls(),2);assert.equal(h.api.state.frames,2);assert.equal(h.play.disabled,false);});
test('manual refresh can recover from a failed metadata response without the success-cache lock',async()=>{const h=harness();h.fetch(async()=>({ok:false,headers:{get:()=>null}}));h.api.toggle(true);await flush();assert.equal(h.api.state.frames,0);assert.match(h.status.textContent,/indisponível/);h.advance(5001);h.fetch(async()=>({ok:true,headers:{get:()=>null},text:async()=>JSON.stringify(h.metadata())}));h.refresh.click();await flush();assert.equal(h.calls(),2);assert.equal(h.api.state.frames,2);});
test('pending style readiness retries paint and tile errors remain explicit',async()=>{const h=harness();h.ready(false);h.api.toggle(true);await flush();assert.equal(h.tiles.length,0);h.ready(true);h.emit('idle');assert.equal(h.tiles.length,1);h.emit('error',{sourceId:'br-historical-radar'});assert.match(h.status.textContent,/carregar a imagem/);h.api.toggle(false);assert.equal(h.panel.hidden,true);});
test('stale, future and absent frames cannot be called a dry forecast',()=>{const h=harness(),d=h.metadata();d.radar.past.forEach(p=>p.time-=4*3600);assert.equal(h.parse(d,h.now()).length,0);assert.equal(h.parse({host:d.host,radar:{past:[{time:Math.floor(h.now()/1000)+120,path:'/v2/radar/opaque'}]}},h.now()).length,0);assert.equal(h.parse({host:d.host,radar:{past:[]}},h.now()).length,0);});

test('nowcast frames join the timeline as forecast, never as observed',()=>{const h=harness(),d=h.metadata();d.radar.nowcast=[{time:Math.floor(h.now()/1000)+600,path:'/v2/radar/nowcast1'},{time:Math.floor(h.now()/1000)+1200,path:'/v2/radar/nowcast2'},{time:Math.floor(h.now()/1000)+7200,path:'/v2/radar/toofar'}];const frames=h.parse(d,h.now());assert.equal(frames.length,4);assert.equal(frames.at(-1).kind,'nowcast');assert.equal(frames[1].kind,'observed');});
test('invalid nowcast entries are dropped without losing observed frames',()=>{const h=harness(),d=h.metadata();d.radar.nowcast=[{time:Math.floor(h.now()/1000)+600,path:'https://evil.example/x'}];assert.equal(h.parse(d,h.now()).length,2);});

function blob(w,h,cx,cy,r){const g=new Uint8Array(w*h);for(let y=0;y<h;y++)for(let x=0;x<w;x++)if(Math.hypot(x-cx,y-cy)<=r)g[y*w+x]=1;return g;}
test('motion estimate recovers eastward cell movement and cardinal',()=>{const h=harness();const api=h.parse;const rootApi=api; // parseMetadata exposed; motion via create harness root below
 const a=blob(96,96,40,48,6),b=blob(96,96,44,46,6);
 // access pure helpers through a fresh load
 const src=fs.readFileSync(new URL('../../android-mobile/app/src/main/assets/phone-brazil-radar.js',import.meta.url),'utf8');const root={};vm.runInNewContext(src,{window:root});
 const m=root.PhoneBrazilRadar.estimateMotion(a,b,96,96,5,30);
 assert.ok(m);assert.ok(m.vx>30&&m.vx<50);assert.ok(m.vy>10&&m.vy<30);
 assert.equal(root.PhoneBrazilRadar.cardinalName(m.vx,m.vy),'nordeste');
 assert.equal(root.PhoneBrazilRadar.estimateMotion(new Uint8Array(96*96),b,96,96,5,30),null);
});
test('arrival estimate finds rain heading to centre and honest no-arrival',()=>{
 const src=fs.readFileSync(new URL('../../android-mobile/app/src/main/assets/phone-brazil-radar.js',import.meta.url),'utf8');const root={};vm.runInNewContext(src,{window:root});
 const west=blob(96,96,38,48,4); // ~50 km west of centre at 5 km/cell
 const hit=root.PhoneBrazilRadar.arrivalEstimate(west,96,96,5,40,0);
 assert.equal(hit.rainNow,false);assert.ok(hit.etaHours>0.5&&hit.etaHours<1.0);
 const away=root.PhoneBrazilRadar.arrivalEstimate(west,96,96,5,-40,0);
 assert.equal(away.etaHours,null);
 const here=root.PhoneBrazilRadar.arrivalEstimate(blob(96,96,48,48,3),96,96,5,40,0);
 assert.equal(here.rainNow,true);
});
test('projected frames step 15 min and stop at two hours ahead',()=>{
 const src=fs.readFileSync(new URL('../../android-mobile/app/src/main/assets/phone-brazil-radar.js',import.meta.url),'utf8');const root={};vm.runInNewContext(src,{window:root});
 const now=1796884200000,base=Math.floor(now/1000);
 const times=root.PhoneBrazilRadar.projectedFrameTimes(base,now);
 assert.equal(times.length,8);assert.equal(times.at(-1),base+7200);
 assert.equal(root.PhoneBrazilRadar.projectedFrameTimes(base+3600,now).length,4);
});
