import test from 'node:test';import assert from 'node:assert/strict';
import {parseCemadenPayload,MAX_CEMADEN_BYTES} from '../../tools/cemaden-data-envelope.mjs';
const body=[{atualizado:'2026-11-28 18:00:00',estacao:[{id:'fixture',chuva:0}]}];
test('only JSON or a single JSONP wrapper is parsed as data',()=>{
 for(const input of [JSON.stringify(body),'estacoes('+JSON.stringify(body)+')','  estacoes('+JSON.stringify(body)+');\n'])assert.deepEqual(parseCemadenPayload(input),body[0]);
});
test('reject executable expressions, trailing code, wrong schema and oversized inputs',()=>{
 for(const input of ['estacoes([]);alert(1)','estacoes([{estacao:[]}])','estacoes((()=>[] )())','<html>error</html>','{}','[{"estacao":null}]','estacoes([])',' '.repeat(MAX_CEMADEN_BYTES+1)])assert.throws(()=>parseCemadenPayload(input));
});
