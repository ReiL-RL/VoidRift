const fs=require('node:fs');
const C=require('../src/main/resources/editor/core.js');
const d=C.create('boss',[]);
d.id='black_tide';
Object.assign(d.event,{type:'CUSTOM','display-name':'Чёрный прилив',description:'Освободите порт, восстановите грузовой журнал и вызовите капитана Морвейна. Совместное прохождение для 1–4 игроков.','quest-progress':'TEAM','duration-seconds':720,'min-players':1,'max-players':4,enabled:false,schedule:'MANUAL','exit-required':true,'exit-opens-on-complete':true,'finish-mode':'OBJECTIVE','winner-mode':'COMPLETERS',mechanics:{'mob-spawning':'DUNGEON_RUN'},admission:{'join-window-seconds':180,'max-entries':3,lives:3},preview:{enabled:true,seconds:5},rewards:{money:0,commands:[]}});
d['arena-settings']={'max-mobs':12,'boss-count':1,interval:2};
d['arena-options']={modifiers:{mode:'DISABLED'},'loot-cleanup-delay-seconds':0};
d.mobs=[
 {id:'HUSK',provider:'VANILLA','group-id':'quay_raiders','group-name':'Налётчики на причале',name:'&7Солёный мертвец',boss:false,weight:1,wave:0,'extra-spawns':1,'spawn-mode':'ROUND_ROBIN'},
 {id:'HUSK',provider:'VANILLA','group-id':'signal_raiders','group-name':'Подкрепление со стороны контейнеров',name:'&7Матрос Чёрного прилива',boss:false,weight:1,wave:0,'extra-spawns':1,'spawn-mode':'ROUND_ROBIN'},
 {id:'PILLAGER',provider:'VANILLA','group-id':'signal_archers','group-name':'Стрелки у груза',name:'&8Портовый стрелок',boss:false,weight:1,wave:0,'extra-spawns':1,'spawn-mode':'ROUND_ROBIN'},
 {id:'voidrift_black_tide_captain.yml',provider:'ELITEMOBS','group-id':'captain','group-name':'Капитан Морвейн',boss:true,weight:1,wave:0,'spawn-mode':'RANDOM'}
];
d.chests={enabled:false,mode:'STATIC',access:'SHARED',rolls:1};d.boss={enabled:false,mode:'NONE',recipients:'PARTICIPANTS',rewards:{money:0,commands:[]},table:[],types:{}};d.loot=[];
d.event['quest-chain']=[];delete d.event.graph;C.ensureScenario(d);
const goal=(key,message,objectives)=>{const n=C.appendScenarioStep(d,'GOAL');const s=d.event['quest-chain'].find(s=>s['graph-id']===n.stage);s.message=message;s.objectives=objectives;return n;};
const say=message=>{const n=C.appendScenarioStep(d,'MESSAGE');n.message=message;return n;};
const spawn=(group,count,refill=false)=>{const n=C.appendScenarioStep(d,'SPAWN_MOBS');Object.assign(n,{'mob-group':group,count,'spawn-mode':refill?'REFILL':'ONCE'});return n;};
say('&3Чёрный прилив &8• &7Три жизни на игрока. Сначала освободите причал, затем найдите накладную у склада.');
goal('quay','&b1. Выйдите к причалу северо-восточнее входа: &fX −479, Z −685&b.',[{type:'REACH_LOCATION',amount:1,target:'@quay'}]);
spawn('quay_raiders',8);
goal('clear_quay','&b2. Победите &f8 налётчиков&b на причале. Подкреплений здесь не будет.',[{type:'KILL_MOBS',amount:8,target:'HUSK'}]);
goal('warehouse','&b3. Проверьте восточную сторону большого склада: &fX −486, Z −714&b.',[{type:'REACH_LOCATION',amount:1,target:'@warehouse'}]);
d['chest-types']={manifest:{name:'Грузовой журнал',visual:'SOP_CUSTOM_BLOCKS',model:'voidrift_crate_common','roll-mode':'CHANCE',rolls:1,table:[{material:'WRITTEN_BOOK',amount:1,chance:100,weight:1,book:{id:'port_manifest',title:'Грузовой журнал',author:'Портовый диспетчер',repeat:'RUN',pages:['Последняя запись.\n\nК причалу пришёл Чёрный прилив. Капитан Морвейн закрыл проход к кораблям и оставил стрелков у грузов.','{player}, передай сигнал бедствия!\n\nЗа большим складом, среди контейнеров, осталась площадка связи. Удерживайте её, пока идёт передача.','После сигнала зачистите оставшихся врагов. Капитан выйдет к причалу у борта корабля. Не подходите к нему, пока команда не готова.']}}],rewards:{money:0,commands:[]}}};
const manifest=C.appendScenarioStep(d,'REWARD');manifest.message='&eУ склада появился ящик с документами: &fX −486, Z −718&e. Каждый может взять свою книгу. Заберите её и откройте ПКМ в руке.';
manifest.reward={delivery:'CHEST',recipients:'PARTICIPANTS',access:'PERSONAL','location-mode':'POINT',types:{manifest:1},table:[],money:0,commands:[]};
goal('manifest','&b4. Возьмите личный &fгрузовой журнал&b из ящика и откройте книгу ПКМ в руке.',[{type:'CUSTOM',amount:1,target:'book:port_manifest'}]);
goal('signal','&b5. Доберитесь до площадки между контейнерами: &fX −464, Z −758&b. Там можно передать сигнал.',[{type:'REACH_LOCATION',amount:1,target:'@signal'}]);
const defence=spawn('signal_raiders',4,true),archers=spawn('signal_archers',2,true);
const hold=goal('signal_defence','&b6. Передача сигнала займёт &f30 секунд&b. Отбейте натиск: одновременно до четырёх матросов и двух стрелков.',[{type:'SURVIVE_TIME',amount:30}]);
defence['until-node']=hold.id;archers['until-node']=hold.id;
goal('last_raiders','&b7. Сигнал отправлен, подкрепления прекратились. Победите оставшихся противников.',[{type:'ALL_MOBS_DEAD',amount:1}]);
say('&6Из корабля выходит капитан Морвейн. Он ждёт у груза: &fX −411, Z −753&6. Держитесь дальше от воды и пользуйтесь щитом!');
const delay=C.appendScenarioStep(d,'DELAY');delay.seconds=8;
spawn('captain',1);
const boss=goal('captain','&c8. Победите капитана Морвейна до истечения времени события. Награду получит вся оставшаяся команда.',[{type:'KILL_BOSS',amount:1,target:'voidrift_black_tide_captain.yml'}]);
for(const [id,name,money,diamond,chance] of [['common','Обычный',100,0,0],['rare','Редкий',200,1,100],['legendary','Легендарный',350,3,100],['mythic','Мифический',500,5,100]]){
 const table=[{material:'IRON_INGOT',amount:6,weight:1,chance:100},{material:'COOKED_BEEF',amount:8,weight:1,chance:100}];if(diamond)table.push({material:'DIAMOND',amount:diamond,weight:1,chance});if(id==='mythic')table.push({material:'NETHERITE_SCRAP',amount:1,weight:1,chance:25});
 d['chest-types'][id]={name:name+' портовый трофей',visual:'SOP_CUSTOM_BLOCKS',model:'voidrift_crate_'+id,'roll-mode':'CHANCE',rolls:1,table,rewards:{money,commands:[]}};
}
const trophy=C.appendScenarioStep(d,'REWARD');trophy.message='&aПорт освобождён! Личный трофей ждёт у груза: &fX −418, Z −757&a. Заберите его и выходите через разлом у X −425, Z −765.';
trophy.reward={delivery:'CHEST',recipients:'PARTICIPANTS',access:'PERSONAL','location-mode':'POINT',types:{common:35,rare:45,legendary:17,mythic:3},table:[],money:0,commands:[]};
d.event["return-mode"]="SPAWN";d.event["vanilla-mob-drops"]=false;d.event["block-natural-spawns"]=true;d.event["navigation-compass"]=true;
const errors=C.validate(d);if(errors.length)throw Error(errors.join('\n'));
fs.writeFileSync('src/main/resources/examples/black-tide.json',JSON.stringify(C.bundle([d]),null,2)+'\n');
const pos=(x,y,z,yaw=0)=>({world:'Amberlight',x,y,z,yaw,pitch:0});
const bindings={arena_min:pos(-540,60,-778),arena_max:pos(-365,120,-636),entry:{...pos(-55.5,96,0.5,-90),world:'world'},arrival:pos(-491.5,69,-676.5,-135),exit:pos(-425.5,69,-765.5),goal_quay:pos(-479.5,69,-685.5),goal_warehouse:pos(-486.5,69,-714.5),goal_signal:pos(-464.5,69,-758.5),mob_quay_raiders:pos(-476.5,69,-689.5),mob_quay_raiders_extra_1:pos(-469.5,69,-700.5),mob_signal_raiders:pos(-460.5,69,-759.5),mob_signal_raiders_extra_1:pos(-453.5,69,-762.5),mob_signal_archers:pos(-470.5,69,-758.5),mob_signal_archers_extra_1:pos(-450.5,69,-764.5),mob_captain:pos(-411.5,69,-753.5),['reward_'+manifest.id]:pos(-486.5,69,-718.5),['reward_'+trophy.id]:pos(-418.5,69,-757.5)};
fs.mkdirSync('.tools',{recursive:true});fs.writeFileSync('assets/black-tide-amberlight-bindings.json',JSON.stringify(bindings,null,2)+'\n');
console.log('Built Black Tide: staged combat, quest chest, timed defence, captain and personal trophies.');
