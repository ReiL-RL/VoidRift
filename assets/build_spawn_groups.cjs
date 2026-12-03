const fs=require('node:fs');
const C=require('../src/main/resources/editor/core.js');
const d=C.create('dungeon',[]);d.id='spawn_groups_demo';d.event['display-name']='Стража двух залов';d.event.description='Две группы зомби с разными позициями; затем два босса. Все точки отметь на своей карте.';
d.mobs=[{id:'ZOMBIE','group-id':'gate','group-name':'Стража ворот','spawn-mode':'ROUND_ROBIN','extra-spawns':2,boss:false,wave:0,weight:1},{id:'ZOMBIE','group-id':'hall','group-name':'Стража зала','spawn-mode':'ALL','extra-spawns':1,boss:false,wave:0,weight:1},{id:'SKELETON','group-id':'guardians','group-name':'Два хранителя','spawn-mode':'ALL','extra-spawns':1,boss:true,wave:0,weight:1}];
d.event['quest-chain']=[C.stage('Победите 8 стражей в двух залах.','KILL_MOBS',8,'ZOMBIE'),C.stage('Победите обоих хранителей.','KILL_BOSS',2,'SKELETON')];
d['arena-settings']={'max-mobs':8,interval:5,'initial-min':4,'initial-max':4,'cycle-min':2,'cycle-max':2,'boss-count':2};
const errors=C.validate(d);if(errors.length)throw Error(errors.join('\n'));
fs.writeFileSync('src/main/resources/examples/spawn-groups.json',JSON.stringify(C.bundle([d]),null,2)+'\n');
console.log('Spawn groups example: format '+C.bundle([d]).version+', '+C.requirements(d).length+' point bindings');
