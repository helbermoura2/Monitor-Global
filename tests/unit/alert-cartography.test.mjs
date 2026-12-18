import test from 'node:test';import assert from 'node:assert/strict';import {referencePlaces,contextFrame,drawMapReferences} from '../../worker/alert-cartography.mjs';
test('references use returned GeoNames coordinates and omit unavailable locations',async()=>{const old=globalThis.fetch;let calls=0;globalThis.fetch=async()=>{calls++;return Response.json({geonames:{features:[{properties:{name:'Nagqu',admin1_name:'Tibet',country_name:'China'},geometry:{coordinates:[92.05729,31.47678]}},{properties:{name:'bad'},geometry:{coordinates:['bad',null]}}]}});};try{const ev={lat:32.3357,lon:93.7138};const a=await referencePlaces(ev);assert.equal(a.length,1);assert.equal(a[0].lon,92.05729);await referencePlaces(ev);assert.equal(calls,1);const f=contextFrame(ev);assert(f.minLon<ev.lon&&f.maxLon>ev.lon);assert(f.minLat<ev.lat&&f.maxLat>ev.lat);}finally{globalThis.fetch=old;}});
test('cartography annotations stay inside the card and no place is invented',()=>{const texts=[],p={measure:(s,z)=>s.length*z*.5,dot(){},rect(){},roundRect(){},text:(s,x,y,size)=>texts.push({s,x,y,size})};const f={minLon:92,maxLon:95,minLat:30,maxLat:34};drawMapReferences(p,f,{lat:32,lon:93.5},[]);assert(!texts.some(t=>t.s.includes('Nagqu')));assert(texts.every(t=>t.y>=globalThis.QuakeCardLayout.MAP_Y&&t.y<globalThis.QuakeCardLayout.MAP_Y+globalThis.QuakeCardLayout.MAP_HEIGHT));assert(texts.some(t=>t.s.endsWith('km')));assert(texts.every(t=>t.x>=0&&t.y>=0&&t.x+p.measure(t.s,t.size)<=800));});
test('remote M6+ cascade widens radius and lowers population floor until real cities appear',async()=>{
 const old=globalThis.fetch;const queries=[];
 globalThis.fetch=async(url)=>{const u=new URL(url);queries.push([u.searchParams.get('maxradiuskm'),u.searchParams.get('minpopulation')]);
  const radius=Number(u.searchParams.get('maxradiuskm'));
  const features=radius<900?[]:Array.from({length:5},(_,i)=>({properties:{name:i?'City'+i:'Nemuro',admin1_name:'Hokkaido',country_name:'Japan'},geometry:{coordinates:[145.58+i,43.33+i]}}));
  return Response.json({geonames:{features}});};
 try{
  const places=await referencePlaces({lat:50.9,lon:156.5,mag:7.2});
  assert.equal(places.length,5);assert.equal(places[0].name,'Nemuro');
  assert.deepEqual(queries,[['400','10000'],['900','1000']]);
  // Non-M6 keeps the single original query.
  queries.length=0;
  await referencePlaces({lat:10,lon:20,mag:5.5});
  assert.deepEqual(queries,[['400','10000']]);
 }finally{globalThis.fetch=old;}
});
