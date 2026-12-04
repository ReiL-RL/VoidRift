const fs=require('node:fs');
const C=require('../src/main/resources/editor/core.js');
const d=C.create('boss',[]);d.id='city_without_dawn';
Object.assign(d.event,{type:'CUSTOM','display-name':'Город без рассвета',description:'Найдите три свидетельства, раскройте шифр погасшего города, восстановите питание и остановите Смотрителя последнего часа. Есть необязательная тайна и улучшенный финал.','duration-seconds':3000,'min-players':1,'max-players':4,'quest-progress':'TEAM',schedule:'MANUAL',enabled:false,'exit-required':true,'exit-opens-on-complete':true,'return-mode':'SPAWN','navigation-compass':true,'block-natural-spawns':true,'vanilla-mob-drops':false,'finish-mode':'OBJECTIVE','winner-mode':'COMPLETERS',mechanics:{'mob-spawning':'DUNGEON_RUN'},admission:{'join-window-seconds':600,'max-entries':6,lives:5},preview:{enabled:true,seconds:5},rewards:{money:0,commands:[]}});
d['arena-settings']={'max-mobs':14,'boss-count':1,interval:2};d['arena-options']={modifiers:{mode:'DISABLED'},'loot-cleanup-delay-seconds':0};
d.mobs=[
 {id:'ZOMBIE',provider:'VANILLA','group-id':'square_watch','group-name':'Патруль у входа',name:'&7Безмолвный горожанин',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'HUSK',provider:'VANILLA','group-id':'grid_workers','group-name':'Сторожа электросети',name:'&8Обугленный рабочий',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'PILLAGER',provider:'VANILLA','group-id':'grid_archers','group-name':'Стрелки на набережной',name:'&7Сторож линии',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'HUSK',provider:'VANILLA','group-id':'outage_workers','group-name':'Натиск при включении',name:'&8Тень электросети',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'STRAY',provider:'VANILLA','group-id':'outage_archers','group-name':'Стрелки во время сбоя',name:'&bХолодный наблюдатель',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'ZOMBIE',provider:'VANILLA','group-id':'park_shadows','group-name':'Засада на дорожке парка',name:'&2Тень аллеи',weight:1,wave:0,boss:false,'spawn-mode':'ROUND_ROBIN','extra-spawns':1},
 {id:'voidrift_city_warden.yml',provider:'ELITEMOBS','group-id':'last_hour_warden','group-name':'Смотритель последнего часа',weight:1,wave:0,boss:true,'spawn-mode':'RANDOM'}
];
const item=(material,amount=1,chance=100)=>({material,amount,chance,weight:1});
const book=(id,title,author,pages)=>({...item('WRITTEN_BOOK'),book:{id,title,author,pages,repeat:'RUN'}});
const profile=(name,table,model='voidrift_crate_common',money=0)=>({name,visual:'SOP_CUSTOM_BLOCKS',model,'roll-mode':'CHANCE',rolls:1,table,rewards:{money,commands:[]}});
d['chest-types']={
 archive:profile('Архив городской сети',[book('city_archive','Архив: цвета и цифры','Архивист',[
 'Код не записывали целиком. Его собирали из четырёх цветов.\n\nЖёлтый — 1.\nКрасный — 7.\nСиний — 3.\nЗелёный — 9.',
 'У каждого свидетеля осталась только часть порядка включения. Найдите журнал аптекаря на центральной улице и запись у стадиона. После трёх свидетельств введите код: /event answer circuit <код>.'
 ])]),
 clinic:profile('Журнал аптекаря',[book('city_clinic','Журнал аптекаря','Дежурный аптекарь',[
 'Когда гасли окна, зелёная линия оставалась последней. Красную я видел уже после первого сигнала. Значит, красный цвет не открывал цепь, а зелёный её замыкал.',
 'Это свидетельство о порядке цветов. Цифры хранятся в городском архиве. Ещё одну запись оставили у стадиона. Все четыре цвета используются ровно один раз.'
 ])]),
 station:profile('Запись смотрителя стадиона',[book('city_station','Запись у стадиона','Смотритель трибун',[
 'Первой мигнула жёлтая линия. Синий свет появился позднее красного. Потом город замолчал, а стрелки застыли.',
 'Не пытайтесь угадать цифры. Сопоставьте эту запись с архивом сети и журналом аптекаря. Порядок единственный: четыре разных цвета, каждый ровно один раз.'
 ])]),
 legacy:profile('Заброшенный тайник парка',[book('city_legacy','Неофициальная запись','Иллар',[
 'Я отказался переводить часы на ноль. Пока живёт память о людях, рассвет ещё возможен. Смотритель приказал стереть моё имя из официального архива.',
 'Моё имя — Иллар. Если будете у старого памятника, назовите его: /event answer legacy Иллар. Это необязательная тайна; она меняет последний трофей.'
 ])],'voidrift_crate_rare'),
 engineering:profile('Комплект восстановления',[book('city_engineering','Запуск городской сети','Инженер',[
 'Поставьте верстак из этого ящика. Соберите одни контрольные часы и три красных факела. Материалы в ящике личные — другому участнику они не исчезнут.',
 'Часы: красная пыль в центре, четыре золотых слитка сверху, снизу, слева и справа. Красный факел: красная пыль над палкой. Нужны три факела.',
 'Когда детали будут готовы, начнётся включение. Выживите 90 секунд. Подкрепления прекратятся после включения; затем зачистите оставшихся врагов. Найдите хронику у высокой круглой башни в центре города.'
 ]),item('GOLD_INGOT',4),item('REDSTONE',4),item('STICK',3),item('CRAFTING_TABLE')]),
 chronicle:profile('Хроника у башни',[book('city_chronicle','Песня будущего утра','Неизвестный поэт',[
 'Ржавые стрелки замерли над площадью.\nАллеи помнят шаги тех, кто ушёл.\nСвет растворился в холодных окнах.\nСнова молчит городская сеть.\nВетер уносит последние голоса.\nЕсли услышишь их — не сворачивай.\nТолько начало покажет дорогу.',
 'Семь строк прячут слово. Сам смысл предложений не откроет ворота: посмотри, с чего начинается каждая строка.\n\n/event answer morning <слово>'
 ])],'voidrift_crate_rare'),
 gate:profile('Механизм у памятника',[book('city_gate','Обратный ход','Иллар',[
 'Тот же контур, который питал город, удерживает Смотрителя. Нужны четыре цифры первого кода, но теперь часы идут в обратную сторону.',
 'Не меняйте сами цифры и не складывайте их. Измените только порядок чтения.\n\n/event answer gate <код>\n\nПосле верного ответа будьте готовы к бою.'
 ])],'voidrift_crate_rare'),
 city_rare:profile('Трофей освобождённого города',[item('DIAMOND',2),item('IRON_INGOT',10),item('COOKED_BEEF',12),item('GOLD_INGOT',4,50)],'voidrift_crate_rare',300),
 city_legendary:profile('Наследие хранителя рассвета',[item('DIAMOND',4),item('IRON_INGOT',12),item('COOKED_BEEF',16),item('GOLD_INGOT',6),item('ANCIENT_DEBRIS',1,10)],'voidrift_crate_legendary',500)
};
d.event.puzzles={
 circuit:{question:'В каком порядке включались четыре цвета? Введите четыре цифры.',answers:['1739'],'cooldown-seconds':8,hint:'Жёлтый первый, зелёный последний, красный раньше синего. Подставьте цифры из архива.','success-message':'Контур узнал код. Ищите узел сети на южной набережной.'},
 morning:{question:'Какое слово прячут семь строк хроники?',answers:['рассвет','rassvet'],'cooldown-seconds':8,hint:'Прочитайте первые буквы семи строк сверху вниз.','success-message':'Слово принято. Открылся путь через мост в городской парк.'},
 gate:{question:'Введите код обратного хода у старого памятника.',answers:['9371'],'cooldown-seconds':8,hint:'Первый код был 1739. Теперь прочитайте его справа налево.','success-message':'Последний затвор открыт. Смотритель приближается.'},
 legacy:{question:'Необязательная тайна: кто отказался переводить часы на ноль?',answers:['иллар','illar'],'cooldown-seconds':8,hint:'Ищите неофициальный журнал на западной дорожке городского парка. Компас не отмечает этот тайник.','success-message':'Город вспомнил Иллара. В финале доступен улучшенный трофей.'}
};
d.chests={enabled:true,mode:'POINTS',access:'PERSONAL',rolls:1,placements:[{id:'archive_cache',type:'archive'},{id:'clinic_cache',type:'clinic'},{id:'station_cache',type:'station'},{id:'legacy_cache',type:'legacy'}],types:{}};
d.boss={enabled:false,mode:'NONE',recipients:'PARTICIPANTS',rewards:{money:0,commands:[]},table:[],types:{}};d.loot=[];
d.event['quest-chain']=[];delete d.event.graph;C.ensureScenario(d);
const index={};
const say=(key,message)=>{const n=C.appendScenarioStep(d,'MESSAGE');n.message=message;index[key]=n.id;return n;};
const goal=(key,message,objectives)=>{const n=C.appendScenarioStep(d,'GOAL');const s=d.event['quest-chain'].find(s=>s['graph-id']===n.stage);s.message=message;s.objectives=objectives;index[key]=n.id;return n;};
const spawn=(key,group,count,refill=false)=>{const n=C.appendScenarioStep(d,'SPAWN_MOBS');Object.assign(n,{'mob-group':group,count,'spawn-mode':refill?'REFILL':'ONCE'});index[key]=n.id;return n;};
const chest=(key,type,message)=>{const n=C.appendScenarioStep(d,'REWARD');n.message=message;n.reward={delivery:'CHEST',recipients:'PARTICIPANTS',access:'PERSONAL','location-mode':'POINT',types:{[type]:1},table:[],money:0,commands:[]};index[key]=n.id;return n;};
const reach=(key,message)=>goal(key,message,[{type:'REACH_LOCATION',amount:1,target:'@'+key}]);
say('intro','&6Город без рассвета &8• &7На улицах остановилось время. Пять жизней на игрока. Сначала найдите входную площадь; затем исследуйте город. /event puzzle — активные шифры, /event hint ID — подсказка.');
reach('square','&eГлава I. Пройдите на небольшую площадь перед высокой круглой башней. Компас ведёт к цели.');
spawn('spawn_square','square_watch',6);
goal('clear_square','&cПобедите шесть безмолвных горожан. Эта группа конечная, без пополнения.',[{type:'KILL_MOBS',amount:6,target:'ZOMBIE'}]);
goal('square_safe','&7Убедитесь, что все появившиеся противники побеждены.',[{type:'ALL_MOBS_DEAD',amount:1}]);
const before=say('investigation','&eГлава II. Найдите и откройте три личных журнала: архив на северо-востоке, аптекарь на центральной улице и смотритель у стадиона на юго-западе. Порядок свободный.');
const evidence=[
 goal('archive_read','&bОткройте запись городского архива.',[{type:'CUSTOM',amount:1,target:'book:city_archive'}]),
 goal('clinic_read','&bОткройте журнал аптекаря.',[{type:'CUSTOM',amount:1,target:'book:city_clinic'}]),
 goal('station_read','&bОткройте запись у стадиона.',[{type:'CUSTOM',amount:1,target:'book:city_station'}])
];
const joined=say('evidence_join','&6Все три свидетельства найдены. Сопоставьте порядок цветов с цифрами.');joined['input-mode']='ALL';
goal('circuit_code','&eГлава III. Решите логическую задачу: /event answer circuit <код>. В журналах есть все необходимые сведения.',[{type:'CUSTOM',amount:1,target:'answer:circuit'}]);
reach('power','&eГлава IV. Доберитесь до узла сети на южной набережной города.');
spawn('spawn_workers','grid_workers',8);spawn('spawn_archers','grid_archers',4);
goal('clear_power','&cОсвободите узел: восемь сторожей и четыре стрелка. Новые здесь не появляются.',[{type:'KILL_MOBS',amount:12}]);
goal('power_safe','&7Зачистите оставшихся противников у сети.',[{type:'ALL_MOBS_DEAD',amount:1}]);
chest('engineering_cache','engineering','&aПоявился личный ящик инженера. Возьмите книгу и комплект деталей.');
goal('engineering_read','&bОткройте инструкцию инженера. Материалы в том же ящике.',[{type:'CUSTOM',amount:1,target:'book:city_engineering'}]);
goal('workbench','&eУстановите один верстак рядом с узлом. Поставленные блоки восстановятся после события.',[{type:'PLACE_BLOCK',amount:1,target:'CRAFTING_TABLE'}]);
goal('components','&eСоберите на верстаке одни контрольные часы и три красных факела. Рецепты записаны инженером.',[{type:'CRAFT_ITEM',amount:1,target:'CLOCK'},{type:'CRAFT_ITEM',amount:3,target:'REDSTONE_TORCH'}]);
say('power_boot','&6Глава V. Запуск занимает 90 секунд. Выживите: одновременно не больше шести теней и двух стрелков. После запуска подкрепления прекратятся.');
const workers=spawn('spawn_outage_workers','outage_workers',6,true),archers=spawn('spawn_outage_archers','outage_archers',2,true);
const hold=goal('power_booting','&cВыживите во время включения городской сети: 90 секунд.',[{type:'SURVIVE_TIME',amount:90}]);workers['until-node']=hold.id;archers['until-node']=hold.id;
goal('outage_clear','&eПитание восстановлено. Подкреплений больше нет — победите оставшихся врагов.',[{type:'ALL_MOBS_DEAD',amount:1}]);
reach('tower','&eГлава VI. Вернитесь к высокой круглой башне в центре города.');
chest('chronicle_cache','chronicle','&bУ башни появилась личная хроника. В ней семь строк и ключ к пути через мост.');
goal('chronicle_read','&bОткройте хронику у башни и изучите семь строк.',[{type:'CUSTOM',amount:1,target:'book:city_chronicle'}]);
goal('morning_word','&eНайдите спрятанное слово: /event answer morning <слово>.',[{type:'CUSTOM',amount:1,target:'answer:morning'}]);
reach('bridge','&eГлава VII. Найдите начало длинного моста к городскому парку на юге.');
reach('park','&eПерейдите по мосту и доберитесь до дорожки парка.');
spawn('spawn_park','park_shadows',6);
goal('clear_park','&cПобедите шесть теней аллеи.',[{type:'KILL_MOBS',amount:6,target:'ZOMBIE'}]);
goal('park_safe','&7Не оставляйте появившихся врагов за спиной.',[{type:'ALL_MOBS_DEAD',amount:1}]);
reach('monument','&eГлава VIII. Доберитесь до площадки перед большим памятником в восточной части парка. Необязательный тайник находится на западной дорожке.');
chest('gate_cache','gate','&bПеред памятником появился ящик с инструкцией обратного хода.');
goal('gate_read','&bОткройте инструкцию у памятника.',[{type:'CUSTOM',amount:1,target:'book:city_gate'}]);
goal('gate_code','&eВспомните первый код и решите последний шифр: /event answer gate <код>.',[{type:'CUSTOM',amount:1,target:'answer:gate'}]);
say('boss_warning','&6Глава IX. Смотритель последнего часа идёт к площадке. Подготовьте команду: он появится через восемь секунд.');
const delay=C.appendScenarioStep(d,'DELAY');delay.seconds=8;
spawn('spawn_warden','last_hour_warden',1);
const finalGoal=goal('warden','&cПобедите Смотрителя последнего часа у памятника.',[{type:'KILL_BOSS',amount:1,target:'voidrift_city_warden.yml'}]);
const graph=d.event.graph,extra=type=>{const n=C.newScenarioNode(d,type);graph.nodes.push(n);return n;};
const secret=extra('GOAL');index.secret=secret.id;let s=d.event['quest-chain'].find(s=>s['graph-id']===secret.stage);s.message='&5Необязательная тайна. Найдите забытое имя: /event answer legacy <имя>.';s.objectives=[{type:'CUSTOM',amount:1,target:'answer:legacy'}];
const mark=extra('SET_VARIABLE');Object.assign(mark,{'variable-key':'secret_found','variable-operation':'SET','variable-value':true});
const secretMessage=extra('MESSAGE');secretMessage.message='&5Город вспомнил Иллара. Эта тайна улучшит финальный личный трофей.';
const mainDone=extra('SET_VARIABLE');Object.assign(mainDone,{'variable-key':'main_done','variable-operation':'SET','variable-value':true});
const secretWait=extra('WAIT_CONDITION');secretWait.conditions={fact:'variable',key:'main_done',compare:'EQ',value:true};
const choice=extra('CONDITION');choice.conditions={fact:'variable',key:'secret_found',compare:'EQ',value:true};index.reward_choice=choice.id;
const rare=extra('REWARD'),legendary=extra('REWARD');
for(const [n,type] of [[rare,'city_rare'],[legendary,'city_legendary']]){n.message='&aГород освобождён. Заберите личный трофей у памятника и выйдите через разлом. При закрытии оставшихся вернёт на спаун.';n.reward={delivery:'CHEST',recipients:'PARTICIPANTS',access:'PERSONAL','location-mode':'POINT',types:{[type]:1},table:[],money:0,commands:[]};}
index.final_rare=rare.id;index.final_legendary=legendary.id;
const success=graph.nodes.find(n=>n.type==='SUCCESS');
const removeFrom=new Set([before.id,...evidence.map(n=>n.id),finalGoal.id]);graph.edges=graph.edges.filter(e=>!removeFrom.has(e.from));
const edge=(from,to,port='next')=>graph.edges.push({from:from.id||from,to:to.id||to,port});
for(const n of evidence){edge(before,n);edge(n,joined);}edge(graph.nodes.find(n=>n.type==='START'),secret);edge(secret,mark);edge(mark,secretMessage);edge(secretMessage,secretWait);edge(secretWait,choice);
edge(finalGoal,mainDone);edge(mainDone,choice);edge(choice,legendary,'yes');edge(choice,rare,'no');edge(rare,success);edge(legendary,success);
// Layout: vertical main route with evidence branches and an independent optional secret.
let y=80;for(const n of graph.nodes){n.x=520;n.y=y;y+=190;}
evidence.forEach((n,i)=>{n.x=220+i*330;n.y=before.y+190;});joined.y=before.y+410;
secret.x=1450;secret.y=160;mark.x=1450;mark.y=350;secretMessage.x=1450;secretMessage.y=540;secretWait.x=1450;secretWait.y=730;
rare.x=240;legendary.x=800;rare.y=legendary.y=choice.y+220;success.x=520;success.y=rare.y+230;
const P=(x,y,z,world='Amberlight',yaw=0)=>({world,x:x+.5,y,z:z+.5,yaw,pitch:0});
const bindings={arena_min:{world:'Amberlight',x:-420,y:60,z:-590,yaw:0,pitch:0},arena_max:{world:'Amberlight',x:90,y:165,z:-80,yaw:0,pitch:0},entry:{world:'world',x:-57.5,y:96,z:-5.5,yaw:-140,pitch:0},arrival:P(-304,72,-516),exit:P(-47,70,-131),
 goal_square:P(-300,73,-510),goal_power:P(-84,72,-424),goal_tower:P(-291,72,-488),goal_bridge:P(-146,68,-376),goal_park:P(-163,67,-206),goal_monument:P(-30,71,-131),
 loot_archive_cache:P(-132,70,-547),loot_clinic_cache:P(-227,70,-496),loot_station_cache:P(-329,69,-386),loot_legacy_cache:P(-221,67,-150),
 mob_square_watch:P(-308,72,-519),mob_square_watch_extra_1:P(-291,72,-514),mob_grid_workers:P(-89,72,-424),mob_grid_workers_extra_1:P(-84,72,-438),mob_grid_archers:P(-84,70,-418),mob_grid_archers_extra_1:P(-76,72,-445),mob_outage_workers:P(-89,72,-424),mob_outage_workers_extra_1:P(-84,72,-438),mob_outage_archers:P(-84,70,-418),mob_outage_archers_extra_1:P(-76,72,-445),mob_park_shadows:P(-164,67,-194),mob_park_shadows_extra_1:P(-162,67,-211),mob_last_hour_warden:P(-30,71,-131)};
bindings['reward_'+index.engineering_cache]=P(-71,72,-445);bindings['reward_'+index.chronicle_cache]=P(-280,72,-484);bindings['reward_'+index.gate_cache]=P(-10,71,-133);bindings['reward_'+rare.id]=P(-20,71,-132);bindings['reward_'+legendary.id]=P(-20,71,-132);
const errors=C.validate(d);if(errors.length)throw Error(errors.join('\n'));
const needed=new Set(C.requirements(d).map(p=>p.key));if(needed.size!==Object.keys(bindings).length||Object.keys(bindings).some(k=>!needed.has(k)))throw Error('Binding mismatch: '+[...needed].filter(k=>!bindings[k]).join(','));
fs.writeFileSync('src/main/resources/examples/city-without-dawn.json',JSON.stringify(C.bundle([d]),null,2)+'\n');
fs.writeFileSync('assets/city-without-dawn-amberlight-bindings.json',JSON.stringify(bindings,null,2)+'\n');
fs.writeFileSync('assets/city-without-dawn-flow.json',JSON.stringify(index,null,2)+'\n');
console.log('Built City Without Dawn:',graph.nodes.length,'nodes,',d.event['quest-chain'].length,'goals,',needed.size,'positions.');
