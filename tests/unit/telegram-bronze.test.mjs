import {test} from 'node:test';
import assert from 'node:assert/strict';
import {renderAlertImage,decodePng,patchAlertTsunami} from '../../worker/image-rendering.mjs';
import {telegramCardVersion,imageRefreshDue,TUAL_CARD_VERSION} from '../../telegram-image-refresh.mjs';
const B=globalThis.QuakeTelegramBronzeLayout;
function recorder(){
 const texts=[],flags=[],logos=[],telegramIcons=[];
 const p={
  measure:(s,z)=>String(s).length*z*.52,
  text:(s,x,y,size)=>texts.push({s:String(s),x,y,size}),
  flag:(kind,code,x,y,w,h)=>flags.push({kind,code,x,y,w,h}),
  officialLogo:(...args)=>logos.push(args),
  telegramIcon:(...args)=>telegramIcons.push(args),
  rect(){},roundRect(){},dot(){},arc(){},gradient(){},
 };
 return {p,texts,flags,logos,telegramIcons};
}
const quake={mag:6.7,lat:-7.9,lon:130.1,place:'Tanimbar região das ilhas, Indonésia',imageCountryCode:'ID',timeIso:'2026-11-16T21:11:00Z',depth:10,source:'GEOFON',reviewStatus:'unknown',mmi:'IX',imageMapAvailable:true};
test('approved bronze M6 layout uses one magnitude badge and a flag immediately after the country',()=>{
 assert(B&&B.version==='telegram-imperial-bronze-v1');
 const a=recorder();B.draw(a.p,quake);
 assert.equal(a.texts.filter(t=>t.s==='M6,7').length,1);
 assert(!a.texts.some(t=>/EPICENTRO|Tanimbar · M6/.test(t.s)),'Do not repeat magnitude in the map');
 assert.deepEqual(a.flags.map(x=>[x.kind,x.code]),[['country','ID']]);
 const title=a.texts.find(t=>t.s.includes('Indonésia'));
 assert(title,'Country must be displayed');
 assert(a.flags[0].x>title.x,'Flag follows country name, not in a floating box');
 assert.equal(a.logos.length,1,'The full official eye (with inscriptions) is displayed once');
 assert.equal(a.telegramIcons.length,1,'Telegram paper-plane icon is rendered next to the contiguous handle');
 assert(a.texts.some(t=>t.s==='@argosorbis'));
 assert(a.texts.some(t=>t.s==='argosorbis.com.br'));
 assert(a.texts.some(t=>t.s==='GEOFON'));
 assert(!a.texts.some(t=>t.s==='Tual'),'No frozen locality from sample imagery');
});
test('other countries and long source names remain dynamic; bronze is sticky below M6',()=>{
 const a=recorder();B.draw(a.p,{...quake,mag:7.1,place:'off the east coast of Honshu, Japan',imageCountryCode:'JP',source:'PROVIDER-TEST-LONG-STRING'});
 assert(a.flags.some(f=>f.code==='JP'));assert(a.texts.some(t=>t.s==='M7,1'));
 assert(!a.texts.some(t=>t.s==='Indonésia'));
 assert.equal(telegramCardVersion(6),TUAL_CARD_VERSION);
 assert.equal(telegramCardVersion({mag:3.2,lat:-15.8,lon:-47.9}),TUAL_CARD_VERSION);
 assert.equal(telegramCardVersion({mag:3.2,lat:-33.4,lon:-70.6}),'telegram-glass-v19');
 assert.equal(telegramCardVersion(5.9),'telegram-glass-v19','a fresh sub-M6 outside Brazil never enters the channel');
 // Helber 2026-12-18: nasceu M6+, rebaixado para 5,9 ou abaixo mantém o bronze.
 assert.equal(telegramCardVersion({mag:5.9,initialMag:6.6,lat:-9.5,lon:119.5}),TUAL_CARD_VERSION);
 assert.equal(telegramCardVersion({mag:5.8,initialMag:6.6,lat:-9.5,lon:119.5}),TUAL_CARD_VERSION,'Mar de Savu M6,6 -> M5,8 keeps bronze');
 assert.equal(telegramCardVersion({mag:5.8,cardImageVersion:TUAL_CARD_VERSION,lat:-9.5,lon:119.5}),TUAL_CARD_VERSION);
 const now=Date.now(),record={id:'b',delivery:'sent',messageType:'photo',messageId:101,mag:6.7,timeIso:new Date(now-120000).toISOString(),imageShakingCheckedAt:now-5000,imageExposureCheckedAt:now-31000,cardImageVersion:TUAL_CARD_VERSION};
 assert.equal(imageRefreshDue(record,now),false,'Do not rerender every minute just because the bronze version differs from glass');
 assert.equal(imageRefreshDue({...record,cardImageVersion:'telegram-glass-v19'},now),true);
 // Regressão Mar de Savu: registro nasceu M6,6, revisão derrubou para
 // M5,8 e o card virou glass — o refresh regenera em bronze; já em
 // bronze, a mesma revisão não troca a identidade nem força refresh.
 const savu={...record,mag:6.6,initialMag:6.6,currentEvent:{mag:5.8,lat:-9.5,lon:119.5},cardImageVersion:'telegram-glass-v19'};
 assert.equal(imageRefreshDue(savu,now),true,'glass card from a downgraded M6+ regenerates as bronze');
 assert.equal(imageRefreshDue({...savu,cardImageVersion:TUAL_CARD_VERSION},now),false,'bronze stays bronze below M6');
});
test('only confirmed active tsunami warnings appear in the reserved bronze region',()=>{
 const missing=recorder();B.drawTsunami(missing.p,{state:'cancelled'});assert.equal(missing.texts.length,0);
 const warning=recorder();B.drawTsunami(warning.p,{state:'warning',source:'PTWC',areas:'Vanuatu'});
 assert(warning.texts.some(x=>x.s==='AVISO OFICIAL DE TSUNAMI'));
 assert(warning.texts.some(x=>x.s==='Vanuatu'));
 assert.equal(B.TSUNAMI_Y,930);
});
test('M6+ bronze PNG is generated offline at official Telegram size, with protected cancellation',async()=>{
 const saved=globalThis.fetch;
 globalThis.fetch=async(url)=>{assert(!String(url).includes('api.telegram.org'));return new Response('Offline fixture',{status:503});};
 try{
  const png=await renderAlertImage({...quake,id:'imperial-bronze-test',test:true,imageTsunami:{state:'warning',source:'PTWC',areas:'Costa de teste'}});
  const image=await decodePng(png);assert.equal(image.width,1024);assert.equal(image.height,1536);
  const cancelled=await patchAlertTsunami(png,{state:'cancelled'},TUAL_CARD_VERSION);
  const after=await decodePng(cancelled);
  let changes=0;
  for(let y=0;y<image.height;y++){
   for(let x=0;x<image.width;x++){const i=(y*image.width+x)*4;
    if(image.rgba[i]!==after.rgba[i]||image.rgba[i+1]!==after.rgba[i+1]||image.rgba[i+2]!==after.rgba[i+2]){
     changes++;assert(y>=1000&&y<1068,'Tsunami-only update must not alter map, logo or statistics');
    }
   }
  }
  assert(changes>100);
 }finally{globalThis.fetch=saved;}
});

test('Brazil below M6 and worldwide M6 use matching Tual artwork with different event fields',async()=>{
 const saved=globalThis.fetch;
 globalThis.fetch=async(url)=>{assert(!String(url).includes('api.telegram.org'));return new Response('',{status:503});};
 try {
  const brazil={...quake,mag:3.1,lat:-20.02,lon:-48.94,place:'Frutal/MG, Brasil',countryCode:'BR',depth:0};
  const outside={...quake,mag:6,lat:-33.4,lon:-70.6,place:'Chile',countryCode:'CL'};
  const images=[];
  for (const ev of [brazil,outside]) {
   const png=await renderAlertImage({...ev,imageTsunami:{state:'none'}});
   const image=await decodePng(png);
   assert.deepEqual([image.width,image.height],[1024,1536]);
   images.push(image.rgba);
  }
  const row=1510*1024*4;
  assert.deepEqual(images[0].subarray(row,row+4096),images[1].subarray(row,row+4096));
  const title=235*1024*4;
  const titleEnd=285*1024*4;
  assert(images[0].subarray(title,titleEnd).some((channel,i)=>channel!==images[1][title+i]));
 } finally {
  globalThis.fetch=saved;
 }
});

test('Tual v3: severity seal, honest missing depth, flag and no decorative rings',async()=>{
 const {tualLayout}=await import('../../worker/telegram-tual-layout.mjs');
 const rec=()=>{const texts=[],flags=[],arcs=[];
  return {texts,flags,arcs,p:{measure:(s,z)=>String(s).length*z*.52,
   text:(s,x,y,size)=>texts.push({s:String(s),x,y,size}),
   flag:(kind,code)=>flags.push({kind,code}),rect(){},roundRect(){},dot(){},gradient(){},
   arc:(x,y,r)=>arcs.push(r)}};};
 const small=rec();tualLayout.draw(small.p,{...quake,mag:2.4,place:'Nova Lima/MG, Brasil',imageCountryCode:'BR',depth:0});
 assert(small.texts.some(t=>t.s==='LEVE'),'M2.4 seal is LEVE');
 assert(small.texts.some(t=>t.s==='Não informada'),'depth 0 sentinel is shown as missing, not 0 km');
 assert(!small.texts.some(t=>t.s==='0 km'));
 assert.deepEqual(small.flags,[{kind:'country',code:'BR'}],'country flag beside the place');
 const big=rec();tualLayout.draw(big.p,{...quake,mag:6.1,place:'Sul da Elevação do Pacífico Leste',imageCountryCode:'',depth:10});
 assert(big.texts.some(t=>t.s==='FORTE'),'M6.1 seal is FORTE');
 assert.equal(big.flags.length,0,'oceanic event gets no invented flag');
 assert(big.arcs.every(r=>r<=24),'no decorative reach rings, only medallion/epicenter arcs');
 const missing=rec();tualLayout.draw(missing.p,{...quake,imageMapAvailable:false});
 assert(missing.texts.some(t=>t.s==='Mapa indisponível na fonte'));
 assert.equal(TUAL_CARD_VERSION,'telegram-imperial-bronze-tual-v4');
});

test('Tual v4: isoline circles are clipped inside the map, labels and seal legible',async()=>{
 const {tualLayout,TUAL_MAP_RECT}=await import('../../worker/telegram-tual-layout.mjs');
 const arcs=[],texts=[],boxes=[];
 const p={measure:(s,z)=>String(s).length*z*.52,
  text:(s,x,y,size)=>texts.push({s:String(s),x,y,size}),
  flag(){},rect(){},dot(){},gradient(){},
  roundRect:(x,y,w,h)=>boxes.push({x,y,w,h}),
  arc:(x,y,r,t,start,sweep)=>arcs.push({x,y,r,start,sweep})};
 // Mar de Savu geometry: outer estimated circle far taller than the map.
 const contours=[{roman:'III',color:'#66c0ef',radius:316,x:590,y:466},
  {roman:'IV',color:'#82d6ff',radius:185,x:505,y:563},
  {roman:'V',color:'#55f20f',radius:90,x:464,y:630}];
 tualLayout.draw(p,{...quake,mag:5.9,initialMag:6.6,place:'Mar de Savu, Indonésia',imageCountryCode:'ID',depth:91,
  imageFrame:{minLon:114,maxLon:126},imageContours:contours,shaking:{status:'available'}});
 const ratio=(1024/800)/(1536/1440),epiY=TUAL_MAP_RECT.y+TUAL_MAP_RECT.height*348/711;
 const circles=arcs.filter(a=>a.r>24);
 assert(circles.length>50,'clipped circles still draw their in-map segments');
 for(const a of circles){
  assert(a.sweep<=2,'circles draw in small segments, never a full 360 arc over the bronze');
  const mid=(a.start+a.sweep/2)*Math.PI/180;
  const mx=a.x+a.r/ratio*Math.cos(mid),my=a.y+a.r*Math.sin(mid);
  assert(mx>=TUAL_MAP_RECT.x&&mx<=TUAL_MAP_RECT.x+TUAL_MAP_RECT.width,'segment inside map horizontally');
  assert(my>=TUAL_MAP_RECT.y&&my<=TUAL_MAP_RECT.y+TUAL_MAP_RECT.height,'segment inside map vertically: '+my);
 }
 for(const roman of ['III','IV','V']){
  const t=texts.find(t=>t.s===roman);assert(t,roman+' label drawn');
  assert(t.x>=TUAL_MAP_RECT.x&&t.y>=TUAL_MAP_RECT.y&&t.y+16<=TUAL_MAP_RECT.y+TUAL_MAP_RECT.height,roman+' label inside the map');
  assert(!(t.x<TUAL_MAP_RECT.x+410&&t.y>TUAL_MAP_RECT.y+TUAL_MAP_RECT.height-160),roman+' label clear of legend/scale');
 }
 const forte=texts.find(t=>t.s==='FORTE');assert(forte,'severity seal drawn');
 assert(forte.y>=404&&forte.size>=19,'FORTE sits inside its seal, large enough to read');
 const legend=boxes.find(b=>b.y===TUAL_MAP_RECT.y+TUAL_MAP_RECT.height-122);
 const scale=boxes.find(b=>b.y===TUAL_MAP_RECT.y+TUAL_MAP_RECT.height-64);
 assert(legend&&scale&&legend.y+legend.h<scale.y,'legend stacked above scale with a gap, boxes do not merge');
 // A v3 bronze card from a downgraded M6+ regenerates as v4, never glass.
 assert.equal(telegramCardVersion({mag:5.9,cardImageVersion:'telegram-imperial-bronze-tual-v3',lat:-9.5,lon:119.5}),TUAL_CARD_VERSION);
});
