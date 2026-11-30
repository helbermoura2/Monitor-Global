import test from 'node:test';import assert from 'node:assert/strict';import {readFileSync} from 'node:fs';import {parseTsunamiAtom,getOfficialTsunamis} from '../../tsunami-official-worker.mjs';
const xml=readFileSync('tests/fixtures/tsunami/PHEBAtom.xml','utf8');
test('real Panama bulletin extracts coordinates, category and bulletin rather than CAP link',()=>{
 const [item]=parseTsunamiAtom(xml,'PTWC');assert.deepEqual(item.coords,[-80.75,7.54]);assert.equal(item.warningLevel,'Informativo');assert.equal(item.hazardNature,'bulletin');assert.equal(item.sev,0);assert.match(item.link,/\.txt$/);assert.equal(item.place,'PANAMA');
});
test('Warning, Watch, Advisory and cancellation are distinct; missing coordinates are not zero',()=>{
 for(const [category,label,sev] of [['Warning','Aviso',4],['Watch','Vigilância',2],['Advisory','Atenção',3],['Cancellation','Encerrado',0]]){
  const [item]=parseTsunamiAtom(xml.replace('Category:</strong> Information','Category:</strong> '+category).replace(/<geo:lat>[^<]*<\/geo:lat>/,''),'PTWC');assert.equal(item.warningLevel,label);assert.equal(item.sev,sev);assert.equal(item.coords,null);assert.equal(item.hazardNature,sev?'warning':'bulletin');
 }
 assert.equal(parseTsunamiAtom(xml.replace(/<updated>[^<]*<\/updated>/g,'<updated>invalid</updated>'),'PTWC').length,0);
});
test('empty healthy feed does not equal outage and a failed center cannot erase the other',async()=>{
 const saved=globalThis.fetch;globalThis.fetch=async url=>String(url).includes('PHEB')?new Response('<feed xmlns="http://www.w3.org/2005/Atom"></feed>'):new Response('',{status:503});
 try{const data=await getOfficialTsunamis();assert.equal(data.ok,true);assert.equal(data.items.length,0);assert.equal(data.sources[0].ok,true);assert.equal(data.sources[1].ok,false);}finally{globalThis.fetch=saved;}
});
test('Pacific threat product carries Panama 1–3m even when the general Atom says Information',async()=>{
 const {parseTsunamiProduct}=await import('../../tsunami-official-worker.mjs');const data=readFileSync('tests/fixtures/tsunami/PHEBWEPA40.js.txt','utf8');const [item]=parseTsunamiProduct(data,'WEPA40');assert.equal(item.warningLevel,'Ameaça internacional');assert.equal(item.hazardNature,'threat');assert.equal(item.sev,4);assert(item.affectedAreas.some(a=>a.name==='Panama'&&a.category==='1-3 meters'));assert.deepEqual(item.coords,[-80.75,7.54]);assert.match(item.link,/WEPA40.txt$/);
 const [old]=parseTsunamiProduct(data.replaceAll('1-3 meters','Cancellation').replaceAll('0.3-1 meters','Cancellation'),'WEPA40');assert.equal(old.warningLevel,'Encerrado');assert.equal(old.hazardNature,'bulletin');
 assert.throws(()=>parseTsunamiProduct('var x = (()=> { globalThis.hacked=true })();','WEPA40'));assert.equal(globalThis.hacked,undefined);
});
test('official NWS bulletin is a live Panama threat despite the international information-only disclaimer',async()=>{
 const {parseNwsTsunamiProduct}=await import('../../tsunami-official-worker.mjs');const p=JSON.parse(readFileSync('tests/fixtures/tsunami/NWS-WEPA40.json','utf8'));
 const [item]=parseNwsTsunamiProduct(p);assert.equal(item.hazardNature,'threat');assert.equal(item.warningLevel,'Ameaça internacional');assert.deepEqual(item.coords,[-80.8,7.5]);assert.match(item.detail,/1 TO 3 METERS/);assert.equal(item.cancelled,false);
 const [cancel]=parseNwsTsunamiProduct({...p,productText:p.productText.replace(/EVALUATION[\s\S]*?TSUNAMI THREAT FORECAST/,'EVALUATION\n----------\n THE TSUNAMI THREAT HAS NOW PASSED.\n\nTSUNAMI THREAT FORECAST')});assert.equal(cancel.cancelled,true);assert.equal(cancel.sev,0);
});
test('blocked tsunami.gov falls back to latest official NWS revision, not the older warning',async()=>{
 const saved=globalThis.fetch,p=JSON.parse(readFileSync('tests/fixtures/tsunami/NWS-WEPA40.json','utf8'));const now=new Date().toISOString();p.issuanceTime=now;
 globalThis.fetch=async url=>{url=String(url);if(url.includes('tsunami.gov'))return new Response('',{status:403});if(url.endsWith('/types/TIB'))return Response.json({'@graph':[]});if(url.endsWith('/types/TSU'))return Response.json({'@graph':[{...p,productText:undefined},{...p,id:'11111111-1111-1111-1111-111111111111',issuanceTime:'2026-10-06T00:00:00Z'}]});return Response.json(p);};
 try{const {getOfficialTsunamis}=await import('../../tsunami-official-worker.mjs?fallback-test');const data=await getOfficialTsunamis();assert.equal(data.ok,true);assert.equal(data.items.length,1);assert.equal(data.items[0].hazardNature,'threat');assert.equal(data.items[0].feedKey,'PTWC-WEPA40');assert.equal(data.items[0].originTime,Date.parse('2026-10-09T17:56:00Z'));assert.equal(data.items[0].originMag,7.6);}finally{globalThis.fetch=saved;}
});
test('local CHST and NTWC multiline origin fields resolve the same Panama quake in UTC',async()=>{
 const {parseNwsTsunamiProduct}=await import('../../tsunami-official-worker.mjs');
 for(const name of ['NWS-WEGM42','NWS-WEAK53']){
  const p=JSON.parse(readFileSync('tests/fixtures/tsunami/'+name+'.json','utf8'));
  const [item]=parseNwsTsunamiProduct(p);
  assert.equal(item.originTime,Date.parse('2026-10-09T20:26:00Z'));
  assert.equal(item.originMag,6.9);assert.deepEqual(item.coords,[-81.4,7.8]);
  assert.match(item.place,/panama/i);assert.equal(item.hazardNature,'bulletin');
  const [missing]=parseNwsTsunamiProduct({...p,productText:p.productText.replace(/\* Origin Time[^*]*/i,'')});
  assert.equal(missing.originTime,null);
 }
});
test('NWS coastal forecasts preserve per-region amplitudes and informative scope excludes the origin country',async()=>{
 const {parseNwsTsunamiProduct}=await import('../../tsunami-official-worker.mjs');
 const [warning]=parseNwsTsunamiProduct(JSON.parse(readFileSync('tests/fixtures/tsunami/NWS-WEPA40.json','utf8')));
 assert.equal(warning.affectedAreas.find(a=>a.name==='PANAMA').category,'1 TO 3 METERS');assert.equal(warning.affectedAreas.find(a=>a.name==='PERU').category,'LESS THAN 0.3 METERS');assert(warning.affectedAreas.some(a=>a.name==='WALLIS AND FUTUNA'));assert(warning.affectedAreas.length>40);
 const [info]=parseNwsTsunamiProduct(JSON.parse(readFileSync('tests/fixtures/tsunami/NWS-WEAK53.json','utf8')));assert.deepEqual(info.coverageAreas.map(a=>a.name),['Alaska','British Columbia','Washington','Oregon','California']);assert(!info.coverageAreas.some(a=>/panama/i.test(a.name)));
});
test('Spanish NTWC product uses the same origin and published regional scope as the English bulletin',async()=>{
 const {parseNwsTsunamiProduct}=await import('../../tsunami-official-worker.mjs');const [a]=parseNwsTsunamiProduct(JSON.parse(readFileSync('tests/fixtures/tsunami/NWS-WEAK63.json','utf8')));
 assert.equal(a.originTime,Date.parse('2026-10-09T20:26:00Z'));assert.deepEqual(a.coords,[-81.4,7.8]);assert.equal(a.originMag,6.9);assert.equal(a.place,'Panama');assert.equal(a.hazardNature,'bulletin');assert.equal(a.coverageAreas.length,5);
});

test('Vanuatu evaluation preserves official coastal scope without inventing wave height or inundation',async()=>{
 const {evaluationThreatAreas}=await import('../../tsunami-official-worker.mjs');
 const rows=evaluationThreatAreas('HAZARDOUS TSUNAMI WAVES FROM THIS EARTHQUAKE ARE POSSIBLE WITHIN 300 KM OF THE EPICENTER ALONG THE COASTS OF VANUATU.');
 assert.equal(rows.length,1);assert.equal(rows[0].name,'VANUATU');assert.equal(rows[0].radiusKm,300);assert.equal(rows[0].category,'Warning');assert.equal(rows[0].warningGeometry,undefined);
 assert.equal(evaluationThreatAreas('There is no tsunami danger for Alaska.').length,0);
});


test('product depth preserves explicit units and never treats missing or unknown units as kilometres',async()=>{
 const {parseTsunamiProduct}=await import('../../tsunami-official-worker.mjs'),text=readFileSync('tests/fixtures/tsunami/PHEBWEPA40.js.txt','utf8'),object=JSON.parse(text.slice(text.indexOf('{'),text.lastIndexOf('}')+1));
 for(const [depth,unit,expected]of [[33,'kilometers',33],[33000,'meters',33],[33,'unknown',null],[null,'meters',null]]){
  const [item]=parseTsunamiProduct('var p='+JSON.stringify({...object,eventDepth:depth,eventDepthType:unit})+';','WEPA40');assert.equal(item.originDepth,expected);
 }
});

test('repeated upstream 403 gets a bounded per-feed cooldown while NWS fallback keeps refreshing',async()=>{
 const saved=globalThis.fetch,realNow=Date.now,started=realNow();let clock=started,upstream=0,nws=0,recovered=false,phebFetches=0;
 Date.now=()=>clock;
 globalThis.fetch=async url=>{
  const value=String(url);
  if(value.includes('www.tsunami.gov')){
   upstream++;if(value.endsWith('/PHEBAtom.xml')){phebFetches++;if(recovered)return new Response('<feed xmlns="http://www.w3.org/2005/Atom"></feed>');}
   return new Response('',{status:403});
  }
  if(value.includes('api.weather.gov/products/types/')){nws++;return Response.json({'@graph':[]});}
  throw Error('Unexpected URL: '+value);
 };
 try{
  const {getOfficialTsunamis:read}=await import('../../tsunami-official-worker.mjs?feed-403-cooldown');
  const first=await read();assert.equal(upstream,6);assert.equal(nws,2);assert.equal(first.sources[0].httpStatus,403);
  clock+=21000;
  const held=await read();assert.equal(upstream,6,'blocked endpoints are not re-fetched at the next 20s refresh');
  assert.equal(nws,4,'official NWS fallback is still requested');assert(held.sources.slice(0,6).every(s=>s.httpStatus===403&&s.retryAfterSeconds>0));
  clock+=40000;
  await read();assert.equal(upstream,12,'first cooldown expires after at most 60s');
  clock+=21000;
  await read();assert.equal(upstream,12,'repeat 403 lengthens the cooldown to 120s');
  clock+=121000;recovered=true;
  const restored=await read();assert.equal(restored.sources[0].ok,true);assert.equal(restored.sources[0].httpStatus,undefined);
  clock+=21000;
  await read();assert.equal(phebFetches,4,'successful endpoint is polled at the normal cadence again');
 }finally{globalThis.fetch=saved;Date.now=realNow;}
});

test('Retry-After on 429 is bounded and successful product requests accept JavaScript',async()=>{
 const saved=globalThis.fetch,realNow=Date.now;let clock=realNow(),upstream=0,accept='';
 Date.now=()=>clock;
 globalThis.fetch=async(url,options={})=>{
  const value=String(url);
  if(value.includes('www.tsunami.gov')){
   upstream++;
   if(value.includes('/events/js/'))accept=options.headers?.Accept;
   return new Response('',{status:429,headers:{'Retry-After':'90'}});
  }
  if(value.includes('api.weather.gov/products/types/'))return Response.json({'@graph':[]});
  throw Error('Unexpected URL: '+value);
 };
 try{
  const {getOfficialTsunamis:read}=await import('../../tsunami-official-worker.mjs?feed-429-cooldown');
  await read();assert.equal(upstream,6);assert.match(accept,/application\/javascript/);
  clock+=61000;await read();assert.equal(upstream,6,'honours 90-second Retry-After');
  clock+=30000;await read();assert.equal(upstream,12,'retries after Retry-After elapsed');
 }finally{globalThis.fetch=saved;Date.now=realNow;}
});

test('upstream HTTP 503 is not treated as permanent rejection and keeps normal retry cadence',async()=>{
 const saved=globalThis.fetch,realNow=Date.now;let clock=realNow(),upstream=0;
 Date.now=()=>clock;
 globalThis.fetch=async url=>{
  if(String(url).includes('www.tsunami.gov')){upstream++;return new Response('',{status:503});}
  if(String(url).includes('api.weather.gov/products/types/'))return Response.json({'@graph':[]});
  throw Error('Unexpected URL: '+url);
 };
 try{
  const {getOfficialTsunamis:read}=await import('../../tsunami-official-worker.mjs?feed-transient-503');
  await read();assert.equal(upstream,6);
  clock+=21000;await read();assert.equal(upstream,12,'transient server outages retain 20s polling');
 }finally{globalThis.fetch=saved;Date.now=realNow;}
});
