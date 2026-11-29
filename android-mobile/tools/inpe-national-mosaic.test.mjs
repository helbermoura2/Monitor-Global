import test from 'node:test';
import assert from 'node:assert/strict';
import {nationalTiles,discoverNational,createMosaic,freshSnapshots,nationalCandidates,BOUNDS} from '../app/src/main/assets/inpe-national-model.mjs';
import {dbzColor} from '../app/src/main/assets/inpe-radar-grid.mjs';
const now=Date.UTC(2026,10,29,15);
const frame=(radar,time,id=radar)=>({id,radar,owner:'DECEA',time,products:{cappi3km:{href:'https://data.inpe.br/bdc/data/br-weather-radar-cappi/decea/'+radar+'/cappi/cappi3km_nc/2026/11/'+id+'.nc'}}});
const grid=(bounds,values)=>({coordinates:[[bounds[0],bounds[3]],[bounds[2],bounds[3]],[bounds[2],bounds[1]],[bounds[0],bounds[1]]],rgba:new Uint8ClampedArray(values.flatMap(v=>dbzColor(v)))});
test('all Brazil tiles bounded and cover the national envelope',()=>{
 const tiles=nationalTiles();
 assert.equal(tiles.length,30);
 assert.ok(tiles.every(([w,s,e,n])=>e-w<=10&&n-s<=10));
 const [w,s,e,n]=BOUNDS;
 assert.equal(tiles.reduce((sum,[a,b,c,d])=>sum+(c-a)*(d-b),0),(e-w)*(n-s));
 for(const [x,y] of [[-73,-7],[-34.8,-7],[-53,-33.7],[-60,5]])assert.ok(tiles.some(([a,b,c,d])=>x>=a&&x<=c&&y>=b&&y<=d));
});
test('deduplicate overlapping catalog searches; newest valid 3 km wins; split partial response',async()=>{
 let calls=0;
 const a=frame('macae',now-1000,'new'),b=frame('chapeco',now-2000),stale=frame('macae',now-6000000,'old');
 const r=await discoverNational({now,lookup:async()=>({radars:[{radar:a.radar,owner:a.owner,frames:[stale,a]},{radar:b.radar,owner:b.owner,frames:[b]},{radar:'unknown',owner:'DECEA',frames:[{id:'unknown',radar:'unknown',owner:'DECEA',time:now,products:{}}]}],partial:++calls===1})});
 assert.equal(r.radars.length,3);assert.equal(r.calls,32);assert.equal(r.partial,false);
 assert.equal(r.radars.find(x=>x.radar==='macae').frame.id,'new');
 assert.equal(r.radars.find(x=>x.radar==='unknown').frame,undefined);
});
test('partial coverage and cancellation are never reported complete',async()=>{
 const r=await discoverNational({now,budget:2,lookup:async()=>({radars:[],partial:false})});
 assert.equal(r.calls,2);assert.equal(r.partial,true);
 const c=new AbortController();c.abort();const canceled=await discoverNational({now,signal:c.signal});assert.equal(canceled.calls,0);assert.equal(canceled.partial,true);
 const failed=await discoverNational({now,budget:1,lookup:async()=>{throw Error('unavailable');}});assert.equal(failed.failed,1);assert.equal(failed.partial,true);
});
test('max dBZ on overlapping observations, transparent gaps, order independent',()=>{
 const bounds=[-50,-22,-48,-20],a=grid(bounds,[20,50,-99,-99]),b=grid(bounds,[40,10,-99,30]);
 const m=createMosaic(2,bounds),n=createMosaic(2,bounds);m.add(a);m.add(b);n.add(b);n.add(a);
 assert.deepEqual(m.rgba(),n.rgba());assert.deepEqual([...m.rgba()],[...dbzColor(40),...dbzColor(50),...dbzColor(-99),...dbzColor(30)]);
});
test('georeferenced disjoint radar observations stay in their own areas',()=>{
 const m=createMosaic(4,[-54,-24,-50,-20]);
 m.add(grid([-54,-24,-52,-20],[40,40,40,40]));m.add(grid([-52,-24,-50,-20],[20,20,20,20]));
 const bytes=m.rgba();for(let y=0;y<4;y++)for(let x=0;x<4;x++)assert.deepEqual([...bytes.slice((y*4+x)*4,(y*4+x+1)*4)],dbzColor(x<2?40:20));
});
test('animation keeps at most four real nonexpired snapshots',()=>{
 const snaps=Array.from({length:6},(_,i)=>({oldest:now-(6-i)*600000}));
 assert.equal(freshSnapshots(snaps,now).length,4);
 assert.equal(freshSnapshots([{oldest:now-91*60000},{oldest:now+120000}],now).length,0);
});

test('national radar fallback uses alternate product and older valid frames only',()=>{
 const a=frame('macae',now-1000,'new'),b=frame('macae',now-2000,'older'),stale=frame('macae',now-91*60000,'stale');
 a.products.cappi15l={href:a.products.cappi3km.href.replace('cappi3km_nc','cappi15l')};
 const candidates=nationalCandidates([stale,b,a],now);
 assert.deepEqual(candidates.map(x=>[x.frame.id,x.selection.product]),[['new','cappi3km'],['new','cappi15l'],['older','cappi3km']]);
});
