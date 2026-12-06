const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
let parseHTML;
try {({parseHTML}=require('linkedom'));}
catch {({parseHTML}=require('../../../.tools/editor-dom/node_modules/linkedom'));}
const root='src/main/resources/editor/';
const C=require('../../main/resources/editor/core.js');
const Sim=require('../../main/resources/editor/simulation.js');

test('optional exit hides opening controls and removes its binding when disabled',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();click(app.document,'2. Место проведения');const group=[...app.document.querySelectorAll('fieldset')].find(e=>e.querySelector('legend')?.textContent==='Выход из арены');assert.ok(group);const input=group.querySelector('input[value="NO"]');input.checked=true;input.dispatchEvent(new app.window.Event('change'));const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.equal(d.event['exit-required'],false);assert.equal(d.event['exit-opens-on-complete'],false);assert.ok(!C.requirements(d).some(p=>p.key==='exit'));assert.ok(![...app.document.querySelectorAll('legend')].some(l=>l.textContent==='Когда открывать выход'));
});

test('block picker opens as a categorized searchable dialog and selected block opens its own inspector',async()=>{
 const app=boot();const {document,window}=app;click(document,'Схема связей');click(document,'Во весь экран');click(document,'+ Добавить блок');await Promise.resolve();let picker=document.querySelector('.graph-picker');assert.equal(picker.open,true);assert.equal(picker.querySelectorAll('.graph-goal-category').length,5);const search=picker.querySelector('input');search.value='добыть';search.dispatchEvent(new window.Event('input'));assert.equal([...picker.querySelectorAll('button')].find(b=>b.textContent==='Закрыть список блоков').hidden,false);[...picker.querySelectorAll('button')].find(b=>b.textContent===C.GOALS.MINE_BLOCK).click();await Promise.resolve();let inspector=document.querySelector('.graph-inspector');assert.equal(inspector.open,true);assert.ok(inspector.querySelector('.goals'));assert.notEqual(document.querySelector('.graph-picker').open,true);inspector.dispatchEvent(new window.Event('cancel',{cancelable:true}));await Promise.resolve();assert.notEqual(document.querySelector('.graph-inspector').open,true);assert.ok(document.querySelector('.graph-fullscreen'));assert.equal(app.requests.length,0);
});

test('connection sockets have separate rails and cannot inherit the obsolete shared absolute position',()=>{
 const {document}=boot();click(document,'Схема связей');assert.equal(document.querySelectorAll('.graph-node > .graph-port').length,0);assert.ok(document.querySelectorAll('.graph-node-inputs .graph-port').length>=2);assert.ok(document.querySelectorAll('.graph-node-outputs .graph-port').length>=2);for(const socket of document.querySelectorAll('.graph-node .graph-port')){assert.ok(socket.textContent.length<=4);assert.ok(socket.getAttribute('aria-label'));}const css=fs.readFileSync(root+'editor.css','utf8');assert.ok(!css.includes('left:-30px;top:62px'));assert.ok(!css.includes('.graph-board .graph-node{height:220px}'));
});

test('graph picker exposes categorized goals and edits them in a dialog without a permanent sidebar',()=>{
 const app=boot();click(app.document,'Схема связей');const library=app.document.querySelector('.graph-library');assert.equal(library.querySelectorAll('.graph-goal-library button').length,Object.keys(C.GOALS).length);assert.ok(![...library.querySelectorAll('button')].some(b=>['Объединить ветки','Запустить параллельно'].includes(b.textContent)));const layout=app.document.querySelector('.graph-layout');assert.equal(layout.querySelector('.graph-properties'),null);assert.equal(layout.querySelector('.graph-library'),null);assert.equal(app.document.querySelector('.graph-properties').tagName,'DIALOG');[...library.querySelectorAll('button')].find(b=>b.textContent===C.GOALS.MINE_BLOCK).click();const draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(draft.event['quest-chain'].at(-1).objectives[0].target,'STONE');assert.ok(app.document.querySelector('.graph-properties .goals'));assert.equal(app.requests.length,0);
});

test('direct outputs and all inputs execute without synthetic routing blocks',()=>{
 const d=C.create('global_mine',[]);d.event['quest-chain']=[];d.event.graph={enabled:true,nodes:[{id:'start',type:'START'},{id:'a',type:'DELAY',seconds:1},{id:'b',type:'DELAY',seconds:3},{id:'counter',type:'SET_VARIABLE','input-mode':'ALL','variable-key':'hits','variable-operation':'ADD','variable-value':1},{id:'win',type:'SUCCESS'}],edges:[['start','a'],['start','b'],['a','counter'],['b','counter'],['counter','win']].map(([from,to])=>({from,to,port:'next'}))};assert.deepEqual(C.validate(d),[]);const sim=new Sim.Simulation(d,C);sim.tick(1);assert.equal(sim.result,null);assert.equal(sim.variables.hits,undefined);sim.tick(2);assert.equal(sim.result,true);assert.equal(sim.variables.hits,1);assert.equal(C.bundle([d]).version,2);const counter=d.event.graph.nodes[3];delete counter['input-mode'];counter.join='ALL';const legacy=new Sim.Simulation(d,C);legacy.tick(1);assert.equal(legacy.result,true);
});

test('spatial options, modifiers, rating rewards and spawn ranges round-trip through the editor',()=>{
 const d=C.create('waves',[]);d['arena-settings']={'initial-min':2,'initial-max':4};d['arena-options']={modifiers:{mode:'RANDOM',random:{chance:.5,'min-count':1,'max-count':2,types:{darkness:{enabled:true,chance:.25}}}},'loot-cleanup-delay-seconds':45,'control-points':[{id:'tower',radius:8}],portals:[{id:'gate',type:'DYNAMIC',positions:3,destination:'POINT'}]};d.mobs[0]['extra-spawns']=2;d.event.rewards.participation={money:5,commands:[]};d.event.rewards.top={'1':{money:50,commands:['give {player} diamond 1']}};assert.deepEqual(C.validate(d),[]);const keys=C.requirements(d).map(p=>p.key);assert.ok(keys.includes('entry_custom_gate_3'));assert.ok(keys.includes('destination_gate'));assert.ok(keys.includes('control_tower'));assert.ok(keys.includes('mob_'+C.pointKey(d.mobs[0].id)+'_extra_2'));const bundle=C.bundle([d]);assert.equal(bundle.version,2);const copy=C.parse(JSON.stringify(bundle))[0];assert.deepEqual(copy['arena-options'],d['arena-options']);assert.equal(copy.event.rewards.top['1'].money,50);assert.equal(C.parse(JSON.stringify(C.archive([copy])))[0]['arena-settings']['initial-max'],4);
});

test('new optional forms export values and paired spawn ranges without a server',()=>{
 const app=boot(JSON.stringify(C.archive([C.create('boss',[])])));click(app.document,'Схема связей');[...app.document.querySelectorAll('.graph-node-head')].find(b=>b.getAttribute('aria-label')==='Настроить узел start').click();field(app.document,'Очки за босса','25');click(app.document,'4. Мобы и боссы');field(app.document,'Мобов в начале — минимум','3');field(app.document,'Мобов в начале — максимум','9');const d=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(d.event.scoring['boss-kill'],25);assert.equal(d['arena-settings']['initial-min'],3);assert.equal(d['arena-settings']['initial-max'],9);assert.deepEqual(C.validate(d),[]);assert.equal(app.requests.length,0);
});

test('invalid optional rules and coordinate injection cannot be exported or freeze the point plan',()=>{
 const d=C.create('waves',[]);d['arena-options']={'entry-portal':{location:{x:1}}};assert.ok(C.validate(d).length);d['arena-options']={'control-points':[{id:'main',radius:4}]};assert.ok(C.validate(d).length);d['arena-options']={};d.mobs[0]['extra-spawns']=1e12;assert.ok(C.validate(d).length);assert.ok(C.requirements(d).length<100);d.mobs[0]['extra-spawns']=0;d.event.rewards.participation={money:-1,commands:[]};assert.ok(C.validate(d).length);
});

test('opening random modifiers does not enable types excluded by an existing configuration',()=>{
 const d=C.create('boss',[]);d['arena-options']={modifiers:{mode:'RANDOM',random:{chance:1,'min-count':0,'max-count':2,types:{darkness:{chance:.25}}}}};const app=boot(JSON.stringify(C.archive([d])));field(app.document,'Название для игроков','Сохранить прежние модификаторы');const copy=C.parse(app.storage.get('voidrift:editor:v1'))[0];const types=copy['arena-options'].modifiers.random.types;assert.equal(types.darkness.chance,.25);assert.equal(Object.entries(types).filter(([id,t])=>t.enabled!==false).length,1);assert.equal(types['extra-mobs'].enabled,false);
});

test('legacy modifier aliases preserve their chance and allowed list when opened',()=>{const d=C.create('boss',[]);d['arena-options']={modifiers:{mode:'RANDOMIZED','roll-chance':.25,'min-count':1,'max-count':2,types:['DARKNESS','EXTRA_MOBS']}};const copy=C.parse(JSON.stringify(C.archive([d])))[0];assert.equal(copy['arena-options'].modifiers.mode,'RANDOM');assert.equal(copy['arena-options'].modifiers.random.chance,.25);assert.deepEqual(copy['arena-options'].modifiers.random.allowed,['darkness','extra-mobs']);assert.deepEqual(C.validate(copy),[]);});

test('one scenario retains task identity, independent copies and rewards in both views',()=>{
 const d=C.create('global_mine',[]);C.ensureScenario(d);const original=C.orderedScenario(d)[1],copy=C.duplicateScenarioStep(d,original.id);assert.notEqual(copy.stage,original.stage);d.event['quest-chain'].find(s=>s['graph-id']===copy.stage).objectives[0].amount=123;assert.notEqual(d.event['quest-chain'][0].objectives[0].amount,123);
 const reward=C.appendScenarioStep(d,'REWARD');reward.reward.delivery='CHEST';reward.reward['location-mode']='POINT';assert.ok(C.requirements(d).some(p=>p.key==='reward_'+reward.id));assert.deepEqual(C.validate(d),[]);C.moveScenarioStep(d,reward.id,-1);C.removeScenarioStep(d,copy.id);assert.equal(d.event['quest-chain'].length,1);assert.deepEqual(C.validateGraph(d),[]);
 original['timeout-seconds']=5;const before=JSON.stringify(d.event.graph);assert.equal(C.orderedScenario(d),null);assert.throws(()=>C.appendScenarioStep(d,'DELAY'));assert.equal(JSON.stringify(d.event.graph),before);
});

test('offline simulation waits, branches, changes variables and records rewards without effects',()=>{
 const d=C.create('global_mine',[]);C.ensureScenario(d);C.appendScenarioStep(d,'WAIT_CONDITION').conditions={operator:'ALL',rules:[{fact:'score',compare:'GTE',value:10},{operator:'NOT',rules:[{fact:'permission',key:'event.blocked',value:true}]}]};C.appendScenarioStep(d,'SET_VARIABLE')['variable-value']=true;C.appendScenarioStep(d,'REWARD');
 const sim=new Sim.Simulation(d,C);sim.complete();sim.tick(60);assert.equal(sim.result,null);sim.facts.score=10;sim.facts['permission:event.blocked']=false;sim.advance();assert.equal(sim.result,true);assert.equal(sim.variables['quest.value'],true);sim.complete();sim.tick(60);assert.equal(sim.trace.filter(s=>s.includes('Пробная награда')).length,1);
});

test('DOM task editing stays inline and simulation and version restore never contact a server',()=>{
 const app=boot();const {document}=app;click(document,'+ Награда');field(document,'Деньги при прохождении шага','25');click(document,'Сохранить версию');field(document,'Деньги при прохождении шага','30');click(document,'Отменить правку');let d=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(d.event.graph.nodes.find(n=>n.type==='REWARD').reward.money,25);click(document,'Вернуть правку');d=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(d.event.graph.nodes.find(n=>n.type==='REWARD').reward.money,30);
 click(document,'Схема связей');const goal=[...document.querySelectorAll('.graph-node-head')].find(b=>b.getAttribute('aria-label')==='Настроить узел goal_1');goal.click();assert.ok(document.querySelector('.graph-properties .goals'));assert.ok(![...document.querySelectorAll('label')].some(l=>l.textContent==='Какой этап выполнить'));click(document,'Во весь экран');assert.ok(document.querySelector('.graph-fullscreen'));click(document,'Простая настройка');click(document,'Начать пробное прохождение');click(document,'Выполнить активные задания');assert.ok(document.querySelector('.simulation-trace').textContent.includes('Пробная награда'));assert.equal(app.requests.length,0);d=C.parse(app.storage.get('voidrift:editor:v1'))[0];const exported=C.bundle([d]).drafts[0];assert.equal(exported._versions,undefined);assert.equal(exported._editorMode,undefined);
});

test('admission and graph values reject unsupported or unsafe configurations before export',()=>{
 const d=C.create('global_mine',[]);d.event.admission={lives:1.5};assert.ok(C.validate(d).some(e=>e.includes('Участие')));d.event.admission={conditions:{fact:'variable',key:'quest.x',value:1}};assert.ok(C.validate(d).some(e=>e.includes('до входа')));delete d.event.admission;C.ensureScenario(d);const n=C.appendScenarioStep(d,'SET_VARIABLE');n['variable-key']='__proto__.polluted';assert.ok(C.validateGraph(d).length);n['variable-key']='quest.x';n['variable-value']=[1];assert.ok(C.validateGraph(d).length);n['variable-value']=1;d.event.graph.variables={initial:Infinity};assert.ok(C.validateGraph(d).length);
});
test('opening migrated legacy reward ranges does not replace them with a fixed roll count',()=>{
 const d=C.create('boss',[]);delete d.boss.rolls;d.boss['min-rolls']=2;d.boss['max-rolls']=4;d.boss['roll-mode']='WEIGHTED';d.boss.table.push({material:'STONE',amount:1,weight:0});
 const copy=C.parse(JSON.stringify(C.archive([d])))[0];assert.equal(copy.boss.rolls,undefined);assert.equal(copy.boss['max-rolls'],4);assert.deepEqual(C.validate(copy),[]);const out=C.bundle([copy]).drafts[0];assert.equal(out.boss.rolls,undefined);assert.equal(out.boss.table[1].weight,0);
});
test('alternative condition exits cannot deadlock an all-input merge',()=>{
 const d=C.create('custom',[]);d.event.graph={enabled:true,nodes:[{id:'start',type:'START'},{id:'test',type:'CONDITION'},{id:'merge',type:'MERGE'},{id:'goal',type:'GOAL',stage:'task'},{id:'win',type:'SUCCESS'}],edges:[{from:'start',to:'test',port:'next'},{from:'test',to:'merge',port:'yes'},{from:'test',to:'merge',port:'no'},{from:'merge',to:'goal',port:'next'},{from:'goal',to:'win',port:'next'}]};d.event['quest-chain'][0]['graph-id']='task';
 assert.ok(C.validateGraph(d).some(s=>s.includes('взаимоисключающие')));d.event.graph.nodes[2].join='ANY';assert.deepEqual(C.validateGraph(d),[]);
});
test('execution graph exports stable stage references and rejects broken links and cycles',()=>{
 const d=C.create('boss',[]);d.event.graph=C.createGraph(d);assert.deepEqual(C.validate(d),[]);
 const graph=d.event.graph,goal=graph.nodes.find(n=>n.type==='GOAL');const stage=d.event['quest-chain'][0];assert.equal(goal.stage,stage['graph-id']);
 const restored=C.parse(JSON.stringify(C.bundle([d])))[0];assert.deepEqual(restored.event.graph,graph);
 const edge=graph.edges[0];edge.to='missing';assert.throws(()=>C.bundle([d]));edge.to=goal.id;
 graph.edges[1].to=goal.id;assert.ok(C.validateGraph(d).some(s=>s.includes('циклы')));graph.enabled=false;assert.deepEqual(C.validateGraph(d),[]);assert.ok(C.bundle([d]).drafts[0].event.graph.nodes.length);
});

test('DOM graph constructor connects nodes, validates and supports undo without a server',()=>{
 const app=boot(JSON.stringify(C.archive([C.create('boss',[])]))),{document,window}=app;
 click(document,'Схема связей');assert.equal(document.querySelectorAll('.graph-node').length,3);
 click(document,'Подождать');assert.equal(document.querySelectorAll('.graph-node').length,4);
 field(document,'Сколько ждать, секунд','8');let draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];const delay=draft.event.graph.nodes.find(n=>n.type==='DELAY');assert.equal(delay.seconds,8);
 field(document,'Добавить выход: Дальше','success');
 const head=[...document.querySelectorAll('.graph-node-head')].find(b=>b.getAttribute('aria-label')==='Настроить узел goal_1');head.click();click(document,'Убрать: Дальше → success');field(document,'Добавить выход: Дальше',delay.id);
 draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.deepEqual(C.validateGraph(draft),[]);assert.equal(document.querySelectorAll('.graph-wires path').length,3);
 click(document,'Отменить');draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.ok(C.validateGraph(draft).length);click(document,'Повторить');draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.deepEqual(C.validateGraph(draft),[]);
 const persisted=boot(app.storage.get('voidrift:editor:v1'));assert.equal(persisted.document.querySelectorAll('.graph-node').length,4);assert.equal(app.requests.length,0);
});
test('typed chests preserve independent chances, point types and inactive boss delivery branches',()=>{
 const d=C.create('boss',[]);
 d['chest-types']={rare:{name:'Rare',visual:'SOP_CUSTOM_BLOCKS',model:'fantasy_chest','roll-mode':'CHANCE',rolls:2,table:[{material:'DIAMOND',amount:3,chance:25,weight:1}],rewards:{money:5,commands:[]}}};
 d.boss.types={rare:1};d.boss.table=[];d.boss['location-mode']='POINT';
 assert.deepEqual(C.validate(d),[]);assert.ok(C.requirements(d).some(p=>p.key==='boss_loot'));
 d.boss.mode='DROP';d.boss.table=[{material:'DIAMOND',amount:1,weight:1,chance:0}];d.boss['drop-access']='PERSONAL';d.boss['drop-location']='PLAYER';
 assert.deepEqual(C.validate(d),[]);assert.ok(!C.requirements(d).some(p=>p.key==='boss_loot'));
 const copy=C.parse(JSON.stringify(C.bundle([d])))[0];assert.equal(copy.boss.types.rare,1);assert.equal(copy['chest-types'].rare.table[0].chance,25);
 copy.boss['drop-access']='PUBLIC';assert.ok(C.validate(copy).some(s=>s.includes('требует личного')));
 copy.boss['drop-location']='POINT';assert.ok(C.requirements(copy).some(p=>p.key==='boss_drop'));
 copy.chests={enabled:true,mode:'POINTS',placements:[{id:'tower',type:'rare'}],access:'SHARED',rolls:1};copy.loot=[];
 assert.deepEqual(C.validate(copy),[]);assert.ok(C.requirements(copy).some(p=>p.key==='loot_tower'));
 copy.chests.placements.push({id:'cave'});assert.ok(C.validate(copy).some(s=>s.includes('предметы для сундука')));
 copy.chests.mode='DYNAMIC';copy.chests.types={rare:1};assert.deepEqual(C.validate(copy),[]);assert.ok(!C.requirements(copy).some(p=>p.key.startsWith('loot')));
 copy['chest-types'].rare.table[0].chance=101;assert.throws(()=>C.bundle([copy]));
});

test('DOM chest catalog and contextual boss delivery work offline and survive refresh',()=>{
 const draft=C.create('boss',[]),app=boot(JSON.stringify(C.archive([draft]))),{document}=app;click(document,'5. Награды и сундуки');
 field(document,'ID нового типа','rare');click(document,'Добавить тип');field(document,'Внешний вид','SOP_CUSTOM_BLOCKS');field(document,'ID блока SopCustomBlocks','fantasy_chest');
 field(document,'Способ выдачи','DROP');field(document,'Кто может подобрать','PERSONAL');field(document,'Где появляются предметы','PLAYER');
 assert.ok(![...document.querySelectorAll('label')].some(l=>l.textContent==='Где появляется сундук'));
 field(document,'Способ выдачи','CHEST');field(document,'Где появляется сундук','POINT');
 const choices=[...document.querySelectorAll('fieldset.type-pool')];assert.equal(choices.length,1);
 const weight=choices[0].querySelector('input');weight.value='10';weight.dispatchEvent(new document.defaultView.Event('change'));
 const copy=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(copy.boss.types.rare,10);assert.equal(copy.boss['drop-location'],'PLAYER');assert.equal(copy['chest-types'].rare.model,'fantasy_chest');
 assert.equal(app.requests.length,0);assert.ok(C.requirements(copy).some(p=>p.key==='boss_loot'));
});
test('all templates export and match the Java contract fixture',()=>{
 const drafts=C.TEMPLATES.filter(t=>t[0]!=='blank').map(t=>C.create(t[0],[]));
 const fixture=JSON.parse(fs.readFileSync(root+'templates.json','utf8'));
 assert.deepEqual(C.parse(JSON.stringify(C.bundle(drafts))),fixture.drafts);
 for(const d of drafts)assert.deepEqual(C.requirements(d).map(p=>p.key),fixture.expectedPoints[d.id]);
});
test('incomplete ideas survive archive, but cannot export to server',()=>{
 const d=C.create('global_mine',[]);d.event['duration-seconds']=NaN;
 assert.throws(()=>C.bundle([d]));
 const restored=C.parse(JSON.stringify(C.archive([d])));
 assert.equal(restored[0].event['duration-seconds'],null);
 assert.ok(C.validate(restored[0]).length);
});
test('invalid identities, global spatial goals and incompatible mechanics fail export',()=>{
 const d=C.create('global_mine',[]);
 assert.throws(()=>C.bundle([d,C.clone(d)]));
 d.event['quest-chain'][0].objectives=[{type:'KILL_BOSS',amount:1}];
 assert.throws(()=>C.bundle([d]));
 const w=C.create('waves',[]);w.event['quest-chain'][0].objectives=[{type:'MINE_BLOCK',amount:1}];
 assert.throws(()=>C.bundle([w]));
});
test('duplicate variants are independent and symbolic points deduplicate',()=>{
 const d=C.create('custom',[]),copy=C.clone(d);copy.id=C.uniqueId(d.id,[d]);
 copy.event['quest-chain'][0].message='changed';
 assert.notEqual(copy.id,d.id);assert.notEqual(copy.event['quest-chain'][0].message,d.event['quest-chain'][0].message);
 d.event['quest-chain'].push(C.stage('again','REACH_LOCATION',1,'@finish'));
 assert.equal(C.requirements(d).filter(p=>p.key==='goal_finish').length,1);
});
function boot(saved=JSON.stringify(C.archive([C.create('global_mine',[])])),hash='',connect=false) {
 const {window}=parseHTML(fs.readFileSync(root+'index.html','utf8'));
 const storage=new Map(saved?[['voidrift:editor:v1',saved]]:[]),downloads=[];
 window.localStorage={getItem:k=>storage.get(k)||null,setItem:(k,v)=>storage.set(k,v)};
 window.location={hash,pathname:'/index.html',protocol:'file:'};window.history={replaceState:(a,b,h)=>window.location.hash=h};
 const requests=[];window.fetch=(...args)=>{requests.push(args);return Promise.reject(new Error('Network disabled for portable editor test'));};
 window.URL={createObjectURL:blob=>{downloads.push(blob);return'blob:test'},revokeObjectURL:()=>{}};
 window.Blob=Blob;window.setTimeout=()=>{};
 window.HTMLElement.prototype.focus=function(){};
 window.HTMLElement.prototype.showModal=function(){this.open=true};
 window.HTMLElement.prototype.close=function(){this.open=false};
 // linkedom intentionally lacks the browser's select.value setter.
 Object.defineProperty(window.HTMLSelectElement.prototype,'value',{
  get(){return [...this.options].find(o=>o.selected)?.value||''},
  set(v){for(const o of this.options)o.selected=false;const option=[...this.options].find(o=>o.value===v);if(option)option.selected=true}, configurable:true
 });
 const context=vm.createContext(window);
 vm.runInContext(fs.readFileSync(root+'core.js','utf8'),context);
 vm.runInContext(fs.readFileSync(root+'graph-ui.js','utf8'),context);
 if(connect)vm.runInContext(fs.readFileSync(root+'connection.js','utf8'),context);
 vm.runInContext(fs.readFileSync(root+'simulation.js','utf8'),context);
 vm.runInContext(fs.readFileSync(root+'scenario-ui.js','utf8'),context);
 vm.runInContext(fs.readFileSync(root+'app.js','utf8'),context);
 return{window,document:window.document,storage,downloads,requests};
}

test('portable file editor boots and exports without a web server or network request',()=>{
 const app=boot(undefined,'',true);
 assert.equal(app.window.RiftConnection.available,false);
 assert.match(app.document.getElementById('mode-state').textContent,/Автономный режим/);
 assert.equal([...app.document.querySelectorAll('button')].some(b=>b.textContent==='Загрузить с сервера'),false);
 app.document.getElementById('export-all').click();
 assert.equal(app.downloads.length,1);
 assert.equal(app.requests.length,0);
 for(const tag of app.document.querySelectorAll('script[src],link[rel=stylesheet]'))assert.doesNotMatch(tag.getAttribute('src')||tag.getAttribute('href'),/^(https?:|\/\/)/);
});

test('explicit connected editor shows its own mode without auto-requesting the API',()=>{
 const app=boot(undefined,'#access='+'a'.repeat(43),true);
 assert.equal(app.window.RiftConnection.available,true);
 assert.match(app.document.getElementById('mode-state').textContent,/Сеанс подключения/);
 assert.equal([...app.document.querySelectorAll('button')].some(b=>b.textContent==='Загрузить с сервера'),true);
 assert.equal(app.requests.length,0);
});
function click(document,text){const b=[...document.querySelectorAll('button')].find(b=>b.textContent===text);assert.ok(b,'button '+text);b.click();}
function field(document,label,value){const l=[...document.querySelectorAll('label')].find(l=>l.textContent===label);assert.ok(l,'field '+label);const input=document.getElementById(l.getAttribute('for'));input.value=value;input.dispatchEvent(new document.defaultView.Event('change'));}
test('DOM editor creates copies, edits stages, deletes and undoes without losing library',()=>{
 const {document,storage}=boot();
 assert.equal(document.querySelectorAll('.draft-entry').length,1);
 click(document,'Копия варианта');assert.equal(document.querySelectorAll('.draft-entry').length,2);
 field(document,'Название для игроков','Новый вариант');
 click(document,'+ Задание');assert.equal(document.querySelectorAll('.stage').length,2);
 click(document,'↑ Выше'); // first stage safely stays in place
 click(document,'Удалить');assert.equal(document.querySelectorAll('.draft-entry').length,1);
 click(document,'Отменить');assert.equal(document.querySelectorAll('.draft-entry').length,2);
 const restored=C.parse(storage.get('voidrift:editor:v1'));
 assert.equal(restored[1].event['display-name'],'Новый вариант');assert.equal(restored[1].event['quest-chain'].length,2);
});
test('DOM validation blocks export, library still saves and reloads invalid fields',()=>{
 const app=boot();field(app.document,'Время всего события, секунд','');
 app.document.getElementById('export-all').click();assert.equal(app.downloads.length,0);
 assert.ok(app.document.getElementById('notice').textContent.includes('Длительность'));
 app.document.getElementById('save-library').click();assert.equal(app.downloads.length,1);
 const saved=app.storage.get('voidrift:editor:v1');const reloaded=boot(saved,'%malformed');
 assert.equal(reloaded.document.getElementById('validation').hidden,false);
});
test('DOM templates create arenas and show an ordered spawn plan; fields have names',()=>{
 const {document}=boot();document.getElementById('new-draft').click();
 assert.equal(document.getElementById('templates').open,true);
 document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 assert.equal(document.querySelectorAll('#plan-content li').length,6);
 assert.ok(document.getElementById('plan-content').textContent.includes('Босс: Зомби'));
 for(const input of document.querySelectorAll('#editor input:not([type=radio]),#editor select,#editor textarea'))
   assert.ok([...document.querySelectorAll('label')].some(l=>l.getAttribute('for')===input.id),'label '+input.id);
});
test('DOM wizard shows one step at a time and reaches every common module',()=>{
 const {document}=boot();document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 const labels=['1. Идея события','3. Этапы события','2. Место проведения','4. Мобы и боссы','5. Награды и сундуки','6. Условия запуска','7. Проверка и сохранение'];
 for(let index=0;index<labels.length;index++) {
  click(document,labels[index]);
  assert.equal(document.querySelectorAll('.step-nav [aria-current=step]').length,1);
  assert.equal(document.querySelector('.step-nav [aria-current=step]').textContent,labels[index]);
  assert.ok(document.getElementById('step-heading').textContent.length>0);
  for(const section of document.querySelectorAll('#editor > .section:not([hidden])')) {
   const title=section.querySelector('h3')?.textContent;
   if(index===3)assert.ok(['Мобы и боссы','Лимиты и пополнение мобов'].includes(title));
   if(index===4)assert.ok(['Сундуки с подсказками','Каталог типов сундуков','Добыча из сундука','Сундуки на арене','Награда за босса','Завершение и награды','Награды за участие и рейтинг'].includes(title));
  }
 }
 assert.ok([...document.querySelectorAll('button')].some(b=>b.textContent==='Скачать этот вариант'));
});
test('DOM custom mobs, boss reward policies and random pool round-trip to export',()=>{
 const {document,storage,downloads}=boot();document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 click(document,'4. Мобы и боссы');field(document,'Источник моба','ELITEMOBS');field(document,'Какой моб EliteMobs','CUSTOM');field(document,'Файл моба EliteMobs','void_guard.yml');
 click(document,'5. Награды и сундуки');field(document,'Кто заслужил награду','TOP_DAMAGE');field(document,'Мест в топе','2');
 click(document,'6. Условия запуска');field(document,'Расписание после включения','RANDOM_POOL');field(document,'Вес события в пуле','7');
 document.getElementById('export-all').click();assert.equal(downloads.length,1);
 const drafts=C.parse(storage.get('voidrift:editor:v1')),boss=drafts.find(d=>d.id==='boss');
 assert.equal(boss.mobs[0].provider,'ELITEMOBS');assert.equal(boss.mobs[0].id,'void_guard.yml');
 assert.equal(boss.boss.recipients,'TOP_DAMAGE');assert.equal(boss.boss['top-count'],2);assert.equal(boss.event['random-pool'].weight,7);
 assert.ok(C.requirements(boss).some(p=>p.key==='mob_void_guard_yml'));
});
test('corrupt boss libraries recover with a clear error and root server goals migrate',()=>{
 const draft=C.create('boss',[]);draft.boss.table=[null];
 assert.throws(()=>C.parse(JSON.stringify(C.archive([draft]))),/босса/);
 const old=C.create('global_mine',[]);old.event.objectives=old.event['quest-chain'][0].objectives;delete old.event['quest-chain'];delete old.boss;
 const restored=C.parse(JSON.stringify({format:'voidrift-editor',version:1,drafts:[old]}));
 assert.equal(restored[0].event['quest-chain'].length,1);assert.ok(restored[0].boss);assert.equal(restored[0].event.objectives,undefined);
});
test('every implemented objective is available in the shared catalog',()=>{
 const source=fs.readFileSync('src/main/java/me/reil/voidrift/objective/ObjectiveType.java','utf8');
 const declared=[...source.matchAll(/^\s*([A-Z][A-Z_]+)\s*(?:[,;]|\/\/)/gm)].map(m=>m[1]);
 assert.deepEqual(Object.keys(C.GOALS).sort(),declared.sort());assert.equal(declared.length,32);
});
test('custom template composes wave spawning, resources, control and boss rewards',()=>{
 const d=C.create('custom',[]);d.mobs=[{id:'ZOMBIE',boss:false,wave:0,weight:1}];
 d.event.mechanics={'mob-spawning':'WAVE_SURVIVAL',resources:true,control:true,pvp:true};
 d.event['quest-chain']=[C.stage('Two waves','CLEAR_WAVES',2)];
 assert.deepEqual(C.validate(d),[]);assert.ok(C.requirements(d).some(p=>p.key==='control'));
 assert.equal(C.bundle([d]).drafts[0].event.mechanics.resources,true);
 d.event.mechanics['mob-spawning']='NONE';assert.ok(C.validate(d).some(e=>e.includes('Волны')));
});
test('the same modules and full goal catalog appear in each arena template',()=>{
 for(const t of C.TEMPLATES.filter(t=>t[1]==='ARENA'&&t[2]!=='ISLAND_WAR')) {
  const {document}=boot(JSON.stringify(C.archive([C.create(t[0],[])])));
  if(t[0]==='blank'){field(document,'Место проведения','GLOBAL');click(document,'+ Задание');}
  const goalLabel=[...document.querySelectorAll('label')].find(l=>l.textContent==='Что сделать');
  assert.equal(document.getElementById(goalLabel.getAttribute('for')).options.length,32,t[0]);
  assert.ok([...document.querySelectorAll('h3')].some(h=>h.textContent==='Дополнительные действия'),t[0]);
  click(document,'4. Мобы и боссы');assert.ok([...document.querySelectorAll('label')].some(l=>l.textContent==='Способ появления мобов'),t[0]);
  click(document,'5. Награды и сундуки');assert.ok([...document.querySelectorAll('h3')].some(h=>h.textContent==='Награда за босса'),t[0]);
 }
});

test('every template exposes every scenario and every editable goal including global templates',()=>{
 for(const t of C.TEMPLATES){
  const {document}=boot(JSON.stringify(C.archive([C.create(t[0],[])])));
  const label=[...document.querySelectorAll('label')].find(l=>l.textContent==='Тип события');
  assert.deepEqual([...document.getElementById(label.getAttribute('for')).options].map(o=>o.value),Object.keys(C.TYPES),t[0]);
  if(t[2]==='ISLAND_WAR')continue;
  if(t[0]==='blank'){field(document,'Место проведения','GLOBAL');click(document,'+ Задание');}
  const goalLabel=[...document.querySelectorAll('label')].find(l=>l.textContent==='Что сделать');
  assert.deepEqual([...document.getElementById(goalLabel.getAttribute('for')).options].map(o=>o.value),Object.keys(C.GOALS),t[0]);
 }
});

test('choosing an arena scenario from a global template updates the same draft',()=>{
 for(const type of Object.keys(C.TYPES)){
  const app=boot();field(app.document,'Тип события',type);
  const drafts=C.parse(app.storage.get('voidrift:editor:v1'));
  assert.equal(drafts.length,1);assert.equal(drafts[0].id,'global_mine');assert.equal(drafts[0].event.type,type);
  if(!['CUSTOM','TIMED_CHALLENGE','RESOURCE_RACE'].includes(type))assert.equal(drafts[0].event.scope,'ARENA');
 }
});

test('fresh editor and the first catalog entry are truly blank and incomplete ideas remain saveable',()=>{
 assert.equal(C.TEMPLATES[0][0],'blank');
 const draft=C.create('blank',[]);
 assert.deepEqual(draft.event['quest-chain'],[]);assert.deepEqual(draft.mobs,[]);assert.deepEqual(draft.loot,[]);
 assert.throws(()=>C.bundle([draft]));assert.equal(C.parse(JSON.stringify(C.archive([draft]))).length,1);
 const app=boot(null);assert.equal(app.document.querySelectorAll('.stage').length,0);
 field(app.document,'Место проведения','GLOBAL');click(app.document,'+ Задание');assert.equal(app.document.querySelectorAll('.stage').length,1);
});

test('blank place is explicitly undecided and no arena or spawn fields appear until selected',()=>{
 const draft=C.create('blank',[]);assert.equal(draft.event.scope,'UNSET');assert.deepEqual(C.requirements(draft),[]);
 const {document,storage}=boot(null);
 assert.ok(document.querySelector('.scope-label').textContent.includes('НЕ ВЫБРАНО'));
 assert.equal(document.querySelectorAll('#plan-content li').length,0);
 field(document,'Место проведения','GLOBAL');
 assert.equal(C.parse(storage.get('voidrift:editor:v1'))[0].event.scope,'GLOBAL');
 assert.ok(document.querySelector('.scope-label').textContent.includes('БЕЗ АРЕНЫ'));
});

test('EliteMobs supports normal species with a level and keeps the boss role separate',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 click(app.document,'4. Мобы и боссы');field(app.document,'Источник моба','ELITEMOBS');
 field(app.document,'Вид элитного моба Minecraft','SKELETON');field(app.document,'Уровень элитного моба','25');field(app.document,'Роль','mob');
 const draft=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');
 assert.equal(draft.mobs[0].id,'SKELETON');assert.equal(draft.mobs[0]['elite-level'],25);assert.equal(draft.mobs[0].boss,false);
 field(app.document,'Какой моб EliteMobs','CUSTOM');field(app.document,'Файл моба EliteMobs','guard.yml');
 const restored=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');
 assert.equal(restored.mobs[0]['elite-level'],undefined);assert.equal(restored.mobs[0].boss,false);
});

test('reward editor explains random rewards and exports no island XP',()=>{
 const draft=C.create('boss',[]);draft.event.rewards['island-xp']=500;draft.boss.rewards['island-xp']=50;
 const exported=C.bundle([draft]).drafts[0];assert.equal(exported.event.rewards['island-xp'],undefined);assert.equal(exported.boss.rewards['island-xp'],undefined);
 const {document}=boot(JSON.stringify(C.archive([draft])));click(document,'5. Награды и сундуки');
 assert.ok(!document.getElementById('editor').textContent.includes('Опыт острова'));
 assert.ok(document.getElementById('editor').textContent.includes('Сколько выборов из списка'));
 assert.ok(document.getElementById('editor').textContent.includes('Повторы возможны'));
});
test('new templates start at the first step and survive refresh with their own selected ID',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();click(app.document,'5. Награды и сундуки');
 app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='waves')].click();
 assert.equal(app.window.location.hash,'#waves');assert.equal(app.document.querySelector('.step-nav [aria-current=step]').textContent,'1. Идея события');
 const reloaded=boot(app.storage.get('voidrift:editor:v1'),app.window.location.hash);
 assert.equal(reloaded.document.getElementById('scenario-heading').textContent,'Три волны');
});
test('changing scope updates the same draft and preserves inactive arena settings',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 field(app.document,'Место проведения','GLOBAL');
 let drafts=C.parse(app.storage.get('voidrift:editor:v1')),draft=drafts.find(d=>d.id==='boss');
 assert.equal(drafts.length,2);assert.equal(draft.event.scope,'GLOBAL');assert.equal(draft.mobs.length,1);assert.equal(app.window.location.hash,'#boss');
 field(app.document,'Место проведения','ARENA');
 drafts=C.parse(app.storage.get('voidrift:editor:v1'));draft=drafts.find(d=>d.id==='boss');assert.equal(drafts.length,2);assert.equal(draft.event.type,'BOSS_FIGHT');assert.deepEqual(C.validate(draft),[]);
});
test('mining configuration says what to mine, which tool and required enchantment level',()=>{
 const app=boot();field(app.document,'Какой блок добыть','DIAMOND_ORE');field(app.document,'Сколько блоков','32');
 field(app.document,'Предмет или инструмент','IRON_PICKAXE');field(app.document,'Требования к зачарованиям','SPECIFIC');field(app.document,'Зачарование','minecraft:fortune');field(app.document,'Уровень','3');
 field(app.document,'Какой уровень подходит','EXACT');
 let rule=app.document.querySelector('.stage-rule').textContent;
 assert.ok(rule.includes('Алмазная руда'));assert.ok(rule.includes('32'));assert.ok(rule.includes('Железной киркой'));assert.ok(rule.includes('Удача ровно 3'));
 const draft=C.parse(app.storage.get('voidrift:editor:v1'))[0],item=draft.event['quest-chain'][0].objectives[0]['item-condition'];
 assert.equal(item.material,'IRON_PICKAXE');assert.equal(item.enchantments[0].comparison,'EXACT');assert.equal(item.enchantments[0].level,3);assert.deepEqual(C.validate(draft),[]);
});
test('time limit explains the missing task and asks for a real primary goal',()=>{
 const app=boot();field(app.document,'Что сделать','COMPLETE_BEFORE');
 assert.ok(app.document.querySelector('.goal-explanation').textContent.includes('основные цели'));
 assert.ok(app.document.querySelector('.stage-rule').textContent.includes('Добавь основную цель'));
 assert.ok(app.document.getElementById('validation').textContent.includes('основная цель'));
 click(app.document,'+ Добавить цель в задание');
 assert.ok(app.document.querySelector('.stage-rule').textContent.includes('Лимит: 60'));
 assert.ok(!app.document.querySelector('.stage-rule').textContent.includes('Добавь основную цель'));
});
test('multiple enchantments serialize all/any and survive reload; incompatible no-enchant rules fail',()=>{
 const app=boot();field(app.document,'Требования к зачарованиям','SPECIFIC');click(app.document,'+ Добавить зачарование');
 const choices=[...app.document.querySelectorAll('fieldset')].find(f=>f.querySelector('legend')?.textContent==='Если выбрано несколько зачарований');
 const any=choices.querySelector('input[value=ANY]');any.checked=true;any.dispatchEvent(new app.window.Event('change'));
 const draft=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(draft.event['quest-chain'][0].objectives[0]['item-condition']['enchantments-match'],'ANY');
 const reload=boot(app.storage.get('voidrift:editor:v1'));assert.equal(reload.document.querySelectorAll('.enchantment-row').length,2);
 draft.event['quest-chain'][0].objectives[0]['item-condition'].enchanted=false;assert.throws(()=>C.bundle([draft]));
});
test('the starting catalog covers every arena wizard preset and every event type',()=>{
 const enumSource=fs.readFileSync('src/main/java/me/reil/voidrift/wizard/ArenaTemplate.java','utf8');
 const presets=[...enumSource.matchAll(/^\s*([A-Z_]+)\(/gm)].map(m=>m[1]);
 const ids={COMBAT:'combat',WAVE_SURVIVAL:'waves',BOSS_FIGHT:'boss',RESOURCE_RACE:'resources',PVP_ARENA:'pvp',TIMED_CHALLENGE:'timed',CAPTURE_POINT:'capture',CAPTURE_POINT_PVE:'capture_pve',ESCORT:'escort',KING_OF_THE_HILL:'hill',LOOT_HUNT:'loot',BOSS_RUSH:'rush',DUNGEON_RUN:'dungeon',EXTRACTION:'extraction',CUSTOM:'custom'};
 for(const preset of presets)assert.ok(C.TEMPLATES.some(t=>t[0]===ids[preset]),preset);
 const eventSource=fs.readFileSync('src/main/java/me/reil/voidrift/event/EventType.java','utf8');
 const types=[...eventSource.matchAll(/^\s*([A-Z_]+)\s*[,;]/gm)].map(m=>m[1]);types.push('CUSTOM');
 for(const type of types)assert.ok(C.TEMPLATES.some(t=>t[2]===type),type);
 assert.equal(C.TEMPLATES.length,20);
});
test('scenario-specific controls appear only for enabled actions and changing type preserves edits',()=>{
 const app=boot();assert.ok(![...app.document.querySelectorAll('label')].some(l=>l.textContent==='Очков за один разрушенный блок'));
 field(app.document,'Тип события','RESOURCE_RACE');assert.ok([...app.document.querySelectorAll('label')].some(l=>l.textContent==='Очков за один разрушенный блок'));
 field(app.document,'Тип события','CUSTOM');assert.ok([...app.document.querySelectorAll('label')].some(l=>l.textContent==='Какой блок добыть'));
 assert.equal(app.document.querySelectorAll('.draft-entry').length,1);
});
test('mob providers expose their own fields, models only belong to vanilla mobs, wave index only to waves',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();click(app.document,'4. Мобы и боссы');
 const hasLabel=text=>[...app.document.querySelectorAll('label')].some(l=>l.textContent===text);
 assert.ok(hasLabel('Вид моба Minecraft'));assert.ok(hasLabel('Модель FMM'));assert.ok(!hasLabel('На какой волне появляется'));
 field(app.document,'Источник моба','ELITEMOBS');assert.ok(hasLabel('Уровень элитного моба'));field(app.document,'Какой моб EliteMobs','CUSTOM');assert.ok(hasLabel('Файл моба EliteMobs'));assert.ok(!hasLabel('Модель FMM'));assert.ok(!hasLabel('Вид моба Minecraft'));
 field(app.document,'Источник моба','VANILLA');assert.ok(hasLabel('Модель FMM'));
});
test('island wars have no fake arena, mob or reward fields',()=>{
 const {document}=boot(JSON.stringify(C.archive([C.create('island_war',[])])));
 assert.equal(document.querySelectorAll('.stage').length,0);assert.equal(C.requirements(C.create('island_war',[])).length,0);
 click(document,'4. Мобы и боссы');assert.ok(document.getElementById('editor').textContent.includes('игроки и их острова'));
 assert.ok(![...document.querySelectorAll('label')].some(l=>l.textContent==='Источник моба'));
});

test('native wizard and browser share the full scenario, goal and template catalogs',()=>{
 const native=JSON.parse(fs.readFileSync('src/main/resources/wizard/catalog.json','utf8'));
 assert.deepEqual(native.types,C.TYPES);assert.deepEqual(native.goals,C.GOALS);
 assert.deepEqual(native.templates.map(t=>t.draft.id),C.TEMPLATES.map(t=>t[0]));
 assert.ok(native.items.DIAMOND);assert.equal(native.tools.ANY,C.TOOLS['']);
});

test('graph clipboard is a snapshot and survives deletion without changing existing links',()=>{
 const d=C.create('global_mine',[]);C.ensureScenario(d);const original=d.event.graph.nodes.find(n=>n.type==='GOAL');const task=d.event['quest-chain'].find(s=>s['graph-id']===original.stage);task.objectives[0].amount=17;const payload=C.copyGraphNode(d,original.id);task.objectives[0].amount=99;C.removeScenarioStep(d,original.id);const edges=JSON.stringify(d.event.graph.edges);const pasted=C.pasteGraphNode(d,payload);assert.equal(d.event['quest-chain'].find(s=>s['graph-id']===pasted.stage).objectives[0].amount,17);assert.equal(JSON.stringify(d.event.graph.edges),edges);C.pasteGraphNode(d,payload);assert.equal(new Set(d.event['quest-chain'].map(s=>s['graph-id'])).size,d.event['quest-chain'].length);assert.throws(()=>C.copyGraphNode(d,'start'));
});
test('graph undo and redo include inspector values and preserve the graph view',()=>{
 const app=boot();click(app.document,'+ Награда');click(app.document,'Схема связей');app.document.querySelector('[data-kind=REWARD] .graph-node-head').click();field(app.document,'Деньги при прохождении шага','37');click(app.document,'Отменить');let d=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(d.event.graph.nodes.find(n=>n.type==='REWARD').reward.money,0);assert.ok(app.document.querySelector('.graph-editor'));click(app.document,'Повторить');d=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(d.event.graph.nodes.find(n=>n.type==='REWARD').reward.money,37);assert.equal(app.requests.length,0);
});
test('new graph blocks appear in the visible workspace and connect the pending output',()=>{
 const app=boot();click(app.document,'Схема связей');const before=C.parse(app.storage.get('voidrift:editor:v1'))[0].event.graph.nodes.length;const start=app.document.querySelector('[data-kind="START"]');start.querySelector('[data-output="next"]').click();click(app.document,'+ Добавить блок');const picker=app.document.querySelector('.graph-picker');[...picker.querySelectorAll('button')].find(b=>b.textContent===C.GRAPH_TYPES.DELAY).click();const d=C.parse(app.storage.get('voidrift:editor:v1'))[0],n=d.event.graph.nodes.at(-1);assert.equal(d.event.graph.nodes.length,before+1);assert.ok(d.event.graph.edges.some(e=>e.to===n.id&&e.from==='start'));assert.ok(n.x>=40&&n.y>=40);
});

test('basics group identity, location, limits and admission while scoring and rewards use their own steps',()=>{
 const {document,window}=boot();click(document,'1. Идея события');const groups=[...document.querySelectorAll('.basic-group legend')].map(e=>e.textContent);assert.deepEqual(groups,['1. Что за событие','2. Где проходит','3. Продолжительность и размер группы']);assert.ok(document.querySelector('.basic-technical label').textContent==='Постоянный ID');assert.notEqual(document.querySelector('.basic-technical').open,true);const section=title=>[...document.querySelectorAll('#editor > .section')].find(e=>e.querySelector('h3')?.textContent===title);assert.equal(section('Основное').hidden,false);assert.equal(section('Дополнительные действия').hidden,true);assert.equal(section('Награды за участие и рейтинг').hidden,true);assert.equal(section('Оформление и объявления').hidden,false);
 const details=section('Оформление и объявления').querySelector('details');details.open=true;details.dispatchEvent(new window.Event('toggle'));assert.ok([...details.querySelectorAll('label')].some(l=>l.textContent==='Описание для игроков'));assert.ok(![...details.querySelectorAll('label')].some(l=>l.textContent.includes('наградами')));click(document,'3. Этапы события');assert.equal(section('Дополнительные действия').hidden,false);click(document,'5. Награды и сундуки');const rewards=section('Награды за участие и рейтинг');assert.equal(rewards.hidden,false);const options=rewards.querySelector('details');options.open=true;options.dispatchEvent(new window.Event('toggle'));assert.ok([...options.querySelectorAll('label')].some(l=>l.textContent==='Перерыв между итоговыми наградами игрока'));assert.ok(![...options.querySelectorAll('label')].some(l=>l.textContent==='Описание для игроков'));
});

test('constructor imports complete JSON and exports server and editable files without network',async()=>{
 const app=boot();click(app.document,'3. Этапы события');const file=app.document.getElementById('file');let opened=false;file.click=()=>{opened=true;};click(app.document,'Импорт JSON');assert.equal(opened,true);const raw=fs.readFileSync('src/main/resources/examples/abyss_awakening.json','utf8');file.files=[{size:Buffer.byteLength(raw),text:async()=>raw}];await file.onchange();const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='abyss_awakening');assert.ok(d);assert.equal(d.event['quest-chain'].length,6);assert.ok(d['chest-types'].abyss_relic);click(app.document,'Сохранить проект JSON');click(app.document,'Экспорт для сервера');assert.equal(app.downloads.length,2);file.files=[{size:Buffer.byteLength(raw),text:async()=>raw}];await file.onchange();assert.equal(app.document.getElementById('import-choice').open,true);click(app.document,'Добавить как варианты');assert.equal(C.parse(app.storage.get('voidrift:editor:v1')).filter(d=>d.id.startsWith('abyss_awakening')).length,2);assert.equal(app.requests.length,0);
});

test('block editor exposes file controls inside fullscreen and opens imported events as graphs',async()=>{
 const app=boot();click(app.document,'Схема связей');click(app.document,'Во весь экран');const bar=app.document.querySelector('.graph-fullscreen .graph-toolbar .graph-transfer');assert.ok(bar);let opened=false;const file=app.document.getElementById('file');file.click=()=>{opened=true;};[...bar.querySelectorAll('button')].find(b=>b.textContent==='Импорт JSON').click();assert.equal(opened,true);[...bar.querySelectorAll('button')].find(b=>b.textContent==='Экспорт JSON').click();assert.equal(app.downloads.length,1);const raw=fs.readFileSync('src/main/resources/examples/abyss_awakening.json','utf8');file.files=[{size:Buffer.byteLength(raw),text:async()=>raw}];await file.onchange();assert.ok(app.document.querySelector('.graph-editor'));assert.equal(app.document.querySelector('#scenario-heading').textContent,'Пробуждение Бездны');assert.equal(app.requests.length,0);
});

test('independent groups of the same species round-trip with separate point keys and v3',()=>{
 const d=C.create('boss',[]);d.mobs=[{id:'ZOMBIE','group-id':'gate','group-name':'Стража ворот','spawn-mode':'ROUND_ROBIN','extra-spawns':2,boss:false,weight:1,wave:0},{id:'ZOMBIE','group-id':'hall','group-name':'Страж зала','spawn-mode':'ALL','extra-spawns':1,boss:true,weight:1,wave:0}];assert.deepEqual(C.validate(d),[]);const keys=C.requirements(d).map(p=>p.key);for(const key of ['mob_gate','mob_gate_extra_1','mob_gate_extra_2','mob_hall','mob_hall_extra_1'])assert.ok(keys.includes(key));assert.equal(C.bundle([d]).version,3);assert.equal(C.parse(JSON.stringify(C.bundle([d])))[0].mobs[1]['group-id'],'hall');assert.ok(C.requirements(d).find(p=>p.key==='mob_gate_extra_1').label.includes('точка 2 из 3'));d.mobs[1]['group-id']='gate';assert.ok(C.validate(d).length);
});
test('web group controls show total points and copying keeps species with a fresh stable identity',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();click(app.document,'4. Мобы и боссы');field(app.document,'Количество точек спавна','3');field(app.document,'Как выбирать точки','ROUND_ROBIN');click(app.document,'Копировать группу');const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.equal(d.mobs.length,2);assert.equal(d.mobs[0].id,d.mobs[1].id);assert.notEqual(C.mobKey(d.mobs[0]),C.mobKey(d.mobs[1]));assert.equal(d.mobs[1]['extra-spawns'],2);assert.equal(d.mobs[1]['spawn-mode'],'ROUND_ROBIN');assert.deepEqual(C.validate(d),[]);
});


test('guided wizard orders location before stages and keeps one stage expanded',()=>{
 const d=C.create('boss',[]);C.ensureScenario(d);C.appendScenarioStep(d,'DELAY');
 const app=boot(JSON.stringify(C.archive([d])));const {document}=app;
 assert.deepEqual([...document.querySelectorAll('.step-nav button')].map(b=>b.textContent),['1. Идея события','2. Место проведения','3. Этапы события','4. Мобы и боссы','5. Награды и сундуки','6. Условия запуска','7. Проверка и сохранение']);
 click(document,'3. Этапы события');click(document,'Простая настройка');
 assert.equal(document.querySelectorAll('.stage-body').length,1);
 click(document,'+ Мобы в начале этапа');
 const saved=C.parse(app.storage.get('voidrift:editor:v1'))[0],order=C.orderedScenario(saved);
 assert.equal(order[1].type,'SPAWN_MOBS');assert.equal(order[2].type,'GOAL');
 assert.equal(document.querySelectorAll('.stage-body').length,1);
 assert.ok(document.querySelector('#event-preview').textContent.includes('Создать'));
 assert.equal(app.requests.length,0);
});

test('explicit spawns and each custom chest block survive format 4 round trip',()=>{
 const d=C.create('boss',[]);C.ensureScenario(d);const goal=C.orderedScenario(d).find(n=>n.type==='GOAL');
 const action=C.insertScenarioAction(d,goal.id,'SPAWN_MOBS');action.count=12;action['spawn-mode']='REFILL';action['until-node']=goal.id;
 d['chest-types']={};for(const id of ['common','rare','legendary','mythic'])d['chest-types'][id]={name:id,visual:'SOP_CUSTOM_BLOCKS',model:'voidrift_'+id,rolls:1,table:[{material:'DIAMOND',weight:1,chance:100,amount:1}]};
 assert.deepEqual(C.validateGraph(d),[]);
 const payload=C.bundle([d]);assert.equal(payload.version,4);
 const restored=C.parse(JSON.stringify(payload))[0];
 for(const id of Object.keys(d['chest-types'])){assert.equal(restored['chest-types'][id].visual,'SOP_CUSTOM_BLOCKS');assert.equal(restored['chest-types'][id].model,'voidrift_'+id);}
 assert.equal(restored.event.graph.nodes.find(n=>n.id===action.id)['until-node'],goal.id);
 action['until-node']='missing';assert.ok(C.validateGraph(d).some(e=>e.includes('натиск')));
});

test('SopCustomBlocks type editor keeps its block ID separate from legacy VoidRift models',()=>{
 const d=C.create('boss',[]);d['chest-types']={rare:{name:'Rare',visual:'SOP_CUSTOM_BLOCKS',model:'voidrift_rare',rolls:1,table:[{material:'DIAMOND',weight:1,chance:100,amount:1}]}};
 const app=boot(JSON.stringify(C.archive([d])));click(app.document,'5. Награды и сундуки');
 field(app.document,'ID блока SopCustomBlocks','My_Rare_Chest');
 const saved=C.parse(app.storage.get('voidrift:editor:v1'))[0];assert.equal(saved['chest-types'].rare.model,'My_Rare_Chest');assert.deepEqual(C.validate(saved),[]);assert.equal(saved['chest-types'].rare.visual,'SOP_CUSTOM_BLOCKS');
 assert.equal(app.requests.length,0);
});


test('Black Tide has a linear guided route and uses only staged chests and staged enemies',()=>{
 const raw=fs.readFileSync('src/main/resources/examples/black-tide.json','utf8');const d=C.parse(raw)[0];assert.deepEqual(C.validate(d),[]);
 assert.equal(d.id,'black_tide');assert.equal(d.event.enabled,false);assert.equal(d.event['quest-progress'],'TEAM');
 const order=C.orderedScenario(d);assert.ok(order);assert.equal(order.filter(n=>n.type==='SPAWN_MOBS').length,4);
 const points=C.requirements(d);assert.ok(!points.some(p=>p.key==='loot'));assert.equal(points.filter(p=>p.key.startsWith('reward_')).length,2);
 const journal=order.find(n=>n.type==='REWARD');const journalGoal=order[order.indexOf(journal)+1];assert.deepEqual(d.event['quest-chain'].find(s=>s['graph-id']===journalGoal.stage).objectives[0],{type:'CUSTOM',amount:1,target:'book:port_manifest'});assert.equal(d['chest-types'].manifest.table[0].material,'WRITTEN_BOOK');
 assert.equal(d['chest-types'].manifest.table[0].amount,1);assert.equal(d['chest-types'].manifest.table[0].book.pages.length,3);assert.equal(d['chest-types'].manifest.visual,'SOP_CUSTOM_BLOCKS');
 assert.equal(order.filter(n=>n.type==='SPAWN_MOBS'&&n['spawn-mode']==='REFILL').length,2);
 assert.ok(d.event['quest-chain'].some(s=>s.objectives.some(g=>g.type==='ALL_MOBS_DEAD')));
});


test('dormant explicit spawn graphs do not hide automatic spawn settings',()=>{
 const d=C.create('boss',[]);C.ensureScenario(d);C.appendScenarioStep(d,'SPAWN_MOBS');
 assert.equal(C.explicitSpawns(d),true);d.event.graph.enabled=false;assert.equal(C.explicitSpawns(d),false);
});

test('hint chest preset creates a personal book location without replacing existing points',()=>{
 const d=C.create('blank',[]);C.changeScope(d,'ARENA');
 const id=C.addHintChest(d);assert.equal(d.chests.mode,'POINTS');
 assert.equal(d['chest-types'][id].table[0].material,'WRITTEN_BOOK');
 assert.deepEqual(C.hintBookErrors(d['chest-types'][id].table[0]),[]);assert.equal(C.bundleVersion([d]),5);
 const second=C.addHintChest(d);assert.notEqual(id,second);assert.equal(d.chests.placements.length,2);
 const row=d['chest-types'][id].table[0];row.book.pages=[];assert.ok(C.hintBookErrors(row).length);
});

test('book editor exposes pages and per-player receipt controls',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 click(app.document,'5. Награды и сундуки');click(app.document,'+ Сундук с личной книгой');
 assert.ok(app.document.body.textContent.includes('Повторная выдача'));
 assert.ok(app.document.body.textContent.includes('Страница 1'));
 assert.ok(app.document.body.textContent.includes('Добавить этап открытия этой книги'));
});

test('city investigation round-trips all riddles and preserves parallel and optional branches',()=>{
 const d=C.parse(fs.readFileSync('src/main/resources/examples/city-without-dawn.json','utf8'))[0];
 assert.deepEqual(C.validate(d),[]);assert.equal(C.bundle([d]).version,8);assert.equal(C.orderedScenario(d),null);
 const copy=C.parse(JSON.stringify(C.bundle([d])))[0];assert.deepEqual(copy.event.puzzles,d.event.puzzles);
 assert.equal(d.event['quest-chain'].length,27);assert.equal(d.chests.placements.length,4);
 const joined=d.event.graph.nodes.find(n=>n['input-mode']==='ALL');assert.ok(joined);
 assert.equal(d.event.graph.edges.filter(e=>e.to===joined.id).length,3);
 assert.ok(d.event.graph.nodes.some(n=>n.type==='CONDITION'&&n.conditions?.key==='secret_found'));
 copy.event.puzzles.circuit.answers=[];assert.ok(C.validate(copy).some(e=>e.includes('ответ')));
});
test('web puzzle settings create a usable answer goal and persist accepted answers',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 click(app.document,'3. Этапы события');field(app.document,'ID новой головоломки','city_code');click(app.document,'+ Головоломка с ответом');
 field(app.document,'Вопрос','Какой код?');field(app.document,'Допустимые ответы','1739');click(app.document,'Добавить задание ответа');
 const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.deepEqual(d.event.puzzles.city_code.answers,['1739']);
 assert.ok(d.event['quest-chain'].some(s=>s.objectives.some(g=>g.target==='answer:city_code'&&g.amount===1)));
 assert.deepEqual(C.puzzleErrors(d.event.puzzles),[]);
});


test('journal and navigation modes round-trip in version seven and reject unsupported values',()=>{
 const d=C.parse(fs.readFileSync('src/main/resources/examples/city-without-dawn.json','utf8'))[0];
 delete d.event['scenario-display'];
 d.event['navigation-mode']='HUD';d.event['hint-display']='JOURNAL';
 assert.deepEqual(C.validate(d),[]);const bundle=C.bundle([d]);assert.equal(bundle.version,7);
 const restored=C.parse(JSON.stringify(bundle))[0];assert.equal(restored.event['navigation-mode'],'HUD');assert.equal(restored.event['hint-display'],'JOURNAL');
 d.event['navigation-mode']='WRONG';d.event['hint-display']='WRONG';assert.ok(C.validate(d).filter(x=>/Навигация|Подсказки/.test(x)).length>=2);
});


test('basic editor exposes journal and HUD alternatives and persists the selected modes',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 const group=label=>[...app.document.querySelectorAll('fieldset')].find(e=>e.querySelector('legend')?.textContent===label);
 const nav=group('Навигация к текущей цели');assert.ok(nav);
 const hud=nav.querySelector('input[value="HUD"]');assert.ok(hud);hud.checked=true;hud.dispatchEvent(new app.window.Event('change'));
 const journal=group('Книги и дневник').querySelector('input[value="JOURNAL"]');journal.checked=true;journal.dispatchEvent(new app.window.Event('change'));
 const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.equal(d.event['navigation-mode'],'HUD');assert.equal(d.event['hint-display'],'JOURNAL');
});


test('current scenario messages can use a persistent panel without changing book delivery',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 const group=[...app.document.querySelectorAll('fieldset')].find(e=>e.querySelector('legend')?.textContent==='Текст текущего этапа');assert.ok(group);
 const panel=group.querySelector('input[value="PANEL"]');panel.checked=true;panel.dispatchEvent(new app.window.Event('change'));
 const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.equal(d.event['scenario-display'],'PANEL');assert.equal(C.bundle([d]).version,8);
 const copy=C.parse(JSON.stringify(C.bundle([d])))[0];assert.equal(copy.event['scenario-display'],'PANEL');d.event['scenario-display']='WRONG';assert.ok(C.validate(d).some(e=>e.includes('Текст сценария')));
});

test('stage transition cue exposes all modes and round-trips with format 9',()=>{
 const app=boot();app.document.querySelectorAll('.template')[C.TEMPLATES.findIndex(t=>t[0]==='boss')].click();
 const group=[...app.document.querySelectorAll('fieldset')].find(e=>e.querySelector('legend')?.textContent==='Сигнал смены задания');assert.ok(group);
 for(const mode of ['DEFAULT','NONE','TITLE','SOUND','BOTH']){
  const radio=group.querySelector(`input[value="${mode}"]`);assert.ok(radio);radio.checked=true;radio.dispatchEvent(new app.window.Event('change'));
  const d=C.parse(app.storage.get('voidrift:editor:v1')).find(d=>d.id==='boss');assert.equal(d.event['stage-notification'],mode);
  assert.equal(C.bundle([d]).version,9);assert.equal(C.parse(JSON.stringify(C.bundle([d])))[0].event['stage-notification'],mode);
 }
 const d=C.create('boss',[]);d.event['stage-notification']='BAD';assert.ok(C.validate(d).some(e=>e.includes('Сигнал смены задания')));
});
