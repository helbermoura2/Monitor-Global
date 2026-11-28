import test from 'node:test';
import assert from 'node:assert/strict';
import {categoryRequest,validateCategoryOrder,orderVerifiedLines,selectNationalOrder} from '../../android-mobile/app/src/main/assets/phone-meteo-ai-contract.mjs';
test('only fixed national categories are admitted; no locations or free text',()=>{
 assert.equal(categoryRequest('comparison',['-23.55,-46.63']),null);
 assert.equal(categoryRequest('comparison',['coverage','coverage']),null);
 assert.equal(categoryRequest('profile',['spread']),null);
 assert.equal(categoryRequest('__proto__',['cape']),null);
 assert.deepEqual(categoryRequest('ensemble',['accumulation','quantiles']),{kind:'ensemble',ids:['quantiles','accumulation']});
});
test('AI can reorder all facts but cannot suppress, duplicate, introduce or rewrite any',()=>{
 const facts=[{id:'cape',text:'CAPE 100 J/kg'},{id:'shear',text:'Cisalhamento indisponível'}];
 const req=categoryRequest('profile',facts.map(x=>x.id));
 for(const bad of [['cape'],['cape','cape'],['cape','alerta'],['shear','CAPE 9999']])assert.equal(validateCategoryOrder(req,bad),null);
 assert.deepEqual(orderVerifiedLines('profile',facts,['shear','cape']),['Cisalhamento indisponível','CAPE 100 J/kg']);
 assert.deepEqual(orderVerifiedLines('profile',facts,['alerta']),['CAPE 100 J/kg','Cisalhamento indisponível']);
});
test('disabled, single fact, malformed and failed providers fall back without losing facts',async()=>{
 let calls=0;const select=async()=>{calls++;throw Error('quota');};
 assert.equal((await selectNationalOrder('profile',['cape','cin'],{select})).mode,'rules-local');
 assert.equal((await selectNationalOrder('profile',['cape'],{enabled:true,select})).mode,'rules-local');
 assert.equal(calls,0);
 assert.deepEqual((await selectNationalOrder('profile',['cape','cin'],{enabled:true,select})).ids,['cape','cin']);
 assert.equal(calls,1);
 assert.equal((await selectNationalOrder('profile',['cape','cin'],{enabled:true,select:async()=>({provider:'gemini',ids:['cape']})})).mode,'rules-local');
});
test('optional provider receives only a canonical set of categories',async()=>{
 const result=await selectNationalOrder('comparison',['spread','coverage'],{enabled:true,select:async request=>{
  assert.deepEqual(request,{kind:'comparison',ids:['coverage','spread']});
  return {provider:'gemini',ids:['spread','coverage']};
 }});
 assert.equal(result.mode,'gemini');
 assert.deepEqual(result.ids,['spread','coverage']);
});
