(function (root) {
  "use strict";
  const TYPES = { CUSTOM: "Свой сценарий", WAVE_SURVIVAL: "Волны мобов", BOSS_FIGHT: "Бой с боссом", BOSS_RUSH: "Боссы подряд", DUNGEON_RUN: "Данж с этапами", RESOURCE_RACE: "Гонка ресурсов", TIMED_CHALLENGE: "Испытание на время", CAPTURE_POINT: "Удержание точки", KING_OF_THE_HILL: "Царь горы", LOOT_HUNT: "Охота за добычей", EXTRACTION: "Найти и вынести" };
  const GOALS = { KILL_MOBS: "Победить мобов", KILL_BOSS: "Победить босса", CLEAR_WAVES: "Зачистить волны", REACH_WAVE: "Дойти до волны", MINE_BLOCK: "Добыть блоки", PLACE_BLOCK: "Поставить блоки", COLLECT_ITEM: "Подобрать предметы", COLLECT_FROM_CHEST: "Забрать предметы из сундука", SCORE_POINTS: "Набрать очки", SURVIVE_TIME: "Продержаться, секунд", COMPLETE_BEFORE: "Успеть за время, секунд", NO_DEATH: "Обойтись без смертей", DEAL_DAMAGE: "Нанести урон", TAKE_DAMAGE: "Получить урон", TRAVEL_DISTANCE: "Пройти расстояние, блоков", REACH_LOCATION: "Дойти до отмеченной точки", USE_PORTAL: "Использовать портал", USE_ITEM: "Использовать предмет", EAT_FOOD: "Съесть еду", CRAFT_ITEM: "Скрафтить предмет", ENCHANT_ITEM: "Зачаровать предмет", CUSTOM: "Получить сигнал своего механизма" };
  const GLOBAL_GOALS = Object.keys(GOALS).filter(k => !["KILL_BOSS", "CLEAR_WAVES", "REACH_WAVE", "COLLECT_FROM_CHEST", "USE_PORTAL"].includes(k));
  Object.assign(TYPES, { PVP_ARENA: "PvP-арена", ESCORT: "Сопровождение по целям" });
  TYPES.ISLAND_WAR="Война островов SkyBound";
  Object.assign(GOALS, { KILL_ELITE: "Победить элитных мобов", KILL_STREAK: "Серия убийств без смерти", LAST_HIT_BOSS: "Нанести последний удар боссу", ALL_MOBS_DEAD: "Зачистить всех появившихся мобов", COLLECT_FROM_MOB: "Получить добычу с мобов", SCORE_TOP: "Попасть в топ по очкам", ENTER_ZONE: "Войти на арену", PLAYERS_IN_EVENT: "Собрать участников одновременно", REVIVE_PLAYER: "Возродить игрока — внешний API", SPEED_KILL: "Победить босса за время, секунд" });
  GLOBAL_GOALS.splice(0, GLOBAL_GOALS.length, ...Object.keys(GOALS).filter(k => !["KILL_BOSS", "KILL_ELITE", "LAST_HIT_BOSS", "SPEED_KILL", "CLEAR_WAVES", "REACH_WAVE", "ALL_MOBS_DEAD", "COLLECT_FROM_CHEST", "COLLECT_FROM_MOB", "USE_PORTAL", "ENTER_ZONE"].includes(k)));
  const SPAWNING = { INHERIT: "По правилам выбранного сценария", NONE: "Мобы не появляются", DUNGEON_RUN: "Мобы и боссы по этапам", WAVE_SURVIVAL: "Волны мобов и боссов", BOSS_FIGHT: "Босс и его помощники", BOSS_RUSH: "Боссы по очереди" };
  GOALS.COMPLETE_BEFORE = "Лимит времени на этап";
  const ITEM_GOALS = ["MINE_BLOCK","KILL_MOBS","KILL_BOSS","KILL_ELITE","KILL_STREAK","LAST_HIT_BOSS","SPEED_KILL"];
  const TOOLS = { "": "Любым предметом", ANY_PICKAXE: "Любой киркой", ANY_SWORD: "Любым мечом", ANY_AXE: "Любым топором", ANY_SHOVEL: "Любой лопатой", ANY_HOE: "Любой мотыгой", ANY_RANGED: "Луком, арбалетом или трезубцем", AIR: "Пустой рукой", WOODEN_PICKAXE: "Деревянной киркой", STONE_PICKAXE: "Каменной киркой", IRON_PICKAXE: "Железной киркой", GOLDEN_PICKAXE: "Золотой киркой", DIAMOND_PICKAXE: "Алмазной киркой", NETHERITE_PICKAXE: "Незеритовой киркой", WOODEN_SWORD: "Деревянным мечом", STONE_SWORD: "Каменным мечом", IRON_SWORD: "Железным мечом", GOLDEN_SWORD: "Золотым мечом", DIAMOND_SWORD: "Алмазным мечом", NETHERITE_SWORD: "Незеритовым мечом", BOW: "Луком", CROSSBOW: "Арбалетом", TRIDENT: "Трезубцем", SHEARS: "Ножницами", _OTHER: "Другим предметом — указать ID" };
  const ENCHANTMENTS = {"minecraft:fortune":"Удача","minecraft:silk_touch":"Шёлковое прикосновение","minecraft:efficiency":"Эффективность","minecraft:unbreaking":"Прочность","minecraft:mending":"Починка","minecraft:sharpness":"Острота","minecraft:smite":"Небесная кара","minecraft:bane_of_arthropods":"Бич членистоногих","minecraft:looting":"Добыча","minecraft:fire_aspect":"Заговор огня","minecraft:sweeping":"Разящий клинок","minecraft:power":"Сила","minecraft:punch":"Откидывание","minecraft:flame":"Горящая стрела","minecraft:infinity":"Бесконечность","minecraft:quick_charge":"Быстрая перезарядка","minecraft:multishot":"Тройной выстрел","minecraft:piercing":"Пронзающая стрела","minecraft:loyalty":"Верность","minecraft:impaling":"Пронзатель","minecraft:riptide":"Тягун","minecraft:channeling":"Громовержец",_OTHER:"Другое зачарование — указать ID"};
  const MOB_NAMES={ZOMBIE:"Зомби",SKELETON:"Скелеты",SPIDER:"Пауки",CAVE_SPIDER:"Пещерные пауки",CREEPER:"Криперы",ENDERMAN:"Эндермены",BLAZE:"Ифриты",WITHER_SKELETON:"Скелеты-иссушители",SLIME:"Слизни",WITCH:"Ведьмы",DROWNED:"Утопленники"};
  const BLOCK_NAMES={STONE:"Камень",COBBLESTONE:"Булыжник",DIRT:"Земля",GRASS_BLOCK:"Дёрн",OAK_LOG:"Дубовое бревно",COAL_ORE:"Угольная руда",IRON_ORE:"Железная руда",GOLD_ORE:"Золотая руда",DIAMOND_ORE:"Алмазная руда",EMERALD_ORE:"Изумрудная руда",REDSTONE_ORE:"Редстоуновая руда",LAPIS_ORE:"Лазуритовая руда",NETHER_QUARTZ_ORE:"Кварцевая руда",ANCIENT_DEBRIS:"Древние обломки",OBSIDIAN:"Обсидиан"};
  function describeGoal(goal) {
    let text=goal.type==="MINE_BLOCK"?"разрушить блоки: "+(BLOCK_NAMES[goal.target]||goal.target||"любые")+" × "+goal.amount:
      ["KILL_MOBS","KILL_BOSS","KILL_ELITE","LAST_HIT_BOSS","KILL_STREAK"].includes(goal.type)?"победить: "+(MOB_NAMES[goal.target]||goal.target||"любые мобы")+" × "+goal.amount:(GOALS[goal.type]||goal.type)+": "+goal.amount;
    const item=goal["item-condition"];
    if(item?.material)text+="; "+(TOOLS[item.material]||item.material);
    if(item?.enchanted===false)text+="; без зачарований";
    else if(item?.enchantments?.length)text+="; "+item.enchantments.map(rule=>(ENCHANTMENTS[rule.id]||rule.id)+" "+(rule.comparison==="EXACT"?"ровно ":"не ниже ")+rule.level).join(item["enchantments-match"]==="ANY"?" или ":" и ");
    else if(item?.enchanted)text+="; с любым зачарованием";
    return text;
  }
  function stageRule(stage) {
    const goals=stage.objectives.filter(g=>!["NO_DEATH","COMPLETE_BEFORE"].includes(g.type));
    const clocks=stage.objectives.filter(g=>g.type==="COMPLETE_BEFORE");
    let text=goals.length?"Нужно "+goals.map(describeGoal).join(stage["complete-on"]==="ANY"?" ИЛИ ":" И "):"Добавь основную цель: что именно должен сделать игрок";
    if(clocks.length)text+=". Лимит: "+Math.min(...clocks.map(g=>g.amount))+" секунд с начала этапа";
    if(stage.objectives.some(g=>g.type==="NO_DEATH"))text+=". При этом нельзя умирать";
    return text+".";
  }
  function mobMechanic(draft) { const mode = draft.event.mechanics?.["mob-spawning"] || "INHERIT"; return mode === "INHERIT" ? draft.event.type : mode; }
  function controlEnabled(event) { return event.mechanics?.control ?? ["CAPTURE_POINT", "KING_OF_THE_HILL"].includes(event.type); }
  const TEMPLATES = [
    ["blank", "UNSET", "CUSTOM", "Свой сценарий — с нуля", "Пустая заготовка: сам выбери сценарий, цели, этапы и мобов"],
    ["global_mine", "GLOBAL", "CUSTOM", "Шахтёрская смена", "Добыть железо за 15 минут"],
    ["global_hunt", "GLOBAL", "CUSTOM", "Ночной дозор", "Победить зомби в мире островов"],
    ["global_collect", "GLOBAL", "CUSTOM", "Алмазный сбор", "Подобрать нужное количество алмазов"],
    ["waves", "ARENA", "WAVE_SURVIVAL", "Три волны", "Начать с простого боя с волнами"],
    ["boss", "ARENA", "BOSS_FIGHT", "Страж разлома", "Победить одного босса"],
    ["rush", "ARENA", "BOSS_RUSH", "Испытание стражей", "Три босса по очереди"],
    ["dungeon", "ARENA", "DUNGEON_RUN", "Две комнаты", "Зачистка, затем финальный босс"],
    ["loot", "ARENA", "LOOT_HUNT", "Затерянный клад", "Найти добычу в отмеченном сундуке"],
    ["custom", "ARENA", "CUSTOM", "Свой сценарий", "Любые цели, этапы и сочетания модулей"]
  ];
  const clone = value => JSON.parse(JSON.stringify(value));
  TEMPLATES.push(
    ["combat","ARENA","CUSTOM","Обычный PvE-разлом","Зачистить арену от обычных мобов"],
    ["resources","ARENA","RESOURCE_RACE","Гонка ресурсов","Набирать очки за добычу и предметы"],
    ["pvp","ARENA","PVP_ARENA","PvP-арена","Сражение игроков, очки и серии убийств"],
    ["timed","ARENA","TIMED_CHALLENGE","Испытание на время","Выполнить конкретную задачу до истечения времени"],
    ["capture","ARENA","CAPTURE_POINT","Удержание точки","Получать очки, находясь в отмеченной зоне"],
    ["capture_pve","ARENA","CAPTURE_POINT","Точка и мобы","Удерживать позицию и отбиваться от мобов"],
    ["escort","ARENA","ESCORT","Маршрут / сопровождение","Контрольные точки, выход или сигнал внешнего NPC"],
    ["hill","ARENA","KING_OF_THE_HILL","Царь горы","Соперничать за место в центре зоны"],
    ["extraction","ARENA","EXTRACTION","Забрать артефакт и выйти","Найти особый предмет и выбраться через портал"],
    ["island_war","ARENA","ISLAND_WAR","Война островов","Сердца островов и команды SkyBound"]
  );
  function hasArena(draft){return draft.event.scope==="ARENA"&&draft.event.type!=="ISLAND_WAR";}
  function changeType(draft,type) {
    if(draft.event.type===type)return;
    const snapshot=d=>({mobs:clone(d.mobs),loot:clone(d.loot),boss:clone(d.boss),chests:clone(d.chests),chain:clone(d.event["quest-chain"]),graph:d.event.graph?clone(d.event.graph):null,mechanics:clone(d.event.mechanics||{})});
    draft._scenarioCache||={};draft._scenarioCache[draft.event.type]=snapshot(draft);
    if(type==="ISLAND_WAR"&&draft.event.scope!=="ARENA")changeScope(draft,"ARENA");
    if(draft.event.scope==="GLOBAL"&&!["CUSTOM","TIMED_CHALLENGE","RESOURCE_RACE"].includes(type))changeScope(draft,"ARENA");
    const template=TEMPLATES.find(t=>t[2]===type&&t[1]===draft.event.scope)||TEMPLATES.find(t=>t[2]===type);
    if(!template)throw new Error("Для этого сценария нет начальных настроек.");
    const initial=create(template[0],[]),next=draft._scenarioCache[type]||snapshot(initial);
    draft.event.type=type;draft.mobs=clone(next.mobs);draft.loot=clone(next.loot);draft.boss=clone(next.boss);draft.chests=clone(next.chests);draft.event["quest-chain"]=clone(next.chain);draft.event.mechanics=clone(next.mechanics);
    if(next.graph)draft.event.graph=clone(next.graph);else delete draft.event.graph;
    draft.event["exit-required"]=hasArena(draft);draft.event["exit-opens-on-complete"]=false;
  }
  function changeScope(draft,scope) {
    if(["ARENA","GLOBAL"].includes(scope))draft._placeChosen=true;
    if(draft.event.scope===scope)return;
    if(draft.event.type==="ISLAND_WAR"&&scope==="GLOBAL")throw new Error("Война островов проходит на родных островах SkyBound.");
    const e=draft.event;e.scope=scope;
    if(scope==="GLOBAL") {
      draft._arenaExit={required:e["exit-required"],opens:e["exit-opens-on-complete"]};
      draft._arenaType=e.type;
      if(!["CUSTOM","TIMED_CHALLENGE","RESOURCE_RACE"].includes(e.type))e.type="CUSTOM";
      e["exit-required"]=false;e["exit-opens-on-complete"]=false;e.participation="AUTO";
    }else {
      e["exit-required"]=draft._arenaExit?.required??true;e["exit-opens-on-complete"]=draft._arenaExit?.opens??false;e.participation="MANUAL";
      if(e.type==="CUSTOM"&&draft._arenaType)e.type=draft._arenaType;
    }
  }
  function serverDraft(draft) {
    const result=clone(draft);delete result._arenaExit;delete result._arenaType;delete result._scenarioCache;
    delete result._placeChosen;delete result._editorMode;delete result._previousGraph;delete result._versions;
    delete result.event.rewards["island-xp"];delete result.boss.rewards["island-xp"];
    if(result.event.scope==="GLOBAL"){result.mobs=[];result.loot=[];result.boss.enabled=false;result.chests.enabled=false;result.event.mechanics={"mob-spawning":"NONE",resources:result.event.mechanics?.resources??result.event.type==="RESOURCE_RACE",pvp:false,control:false};}
    if(result.event.type==="ISLAND_WAR") {result.mobs=[];result.loot=[];result.boss.enabled=false;result.chests.enabled=false;result.event["quest-chain"]=[];result.event.objectives=[];result.event["exit-required"]=false;result.event["exit-opens-on-complete"]=false;result.event.mechanics={"mob-spawning":"NONE",resources:false,pvp:false,control:false};}
    return result;
  }
  const pointKey = id => String(id).replaceAll(".", "_");
  function extend(draft) {
    const modifier=draft["arena-options"]?.modifiers;if(modifier&&typeof modifier==="object"){const aliases={NONE:"DISABLED",OFF:"DISABLED",STATIC:"FIXED",RANDOMIZED:"RANDOM",DEFAULT:"INHERIT"};modifier.mode=aliases[modifier.mode]||modifier.mode||"INHERIT";if(!modifier.fixed&&modifier.list)modifier.fixed=clone(modifier.list);if(modifier.mode==="RANDOM"&&!modifier.random){const raw={};for(const key of ["chance","roll-chance","min-count","max-count","allowed","types"])if(Object.hasOwn(modifier,key))raw[key]=clone(modifier[key]);if(Object.keys(raw).length)modifier.random=raw;}const random=modifier.random;if(random&&typeof random==="object"){if(random.chance===undefined&&random["roll-chance"]!==undefined)random.chance=random["roll-chance"];if(Array.isArray(random.types)){random.allowed||=random.types;delete random.types;}const canonical=id=>String(id).toLowerCase().replaceAll("_","-");if(Array.isArray(random.allowed))random.allowed=random.allowed.map(canonical);if(random.types&&typeof random.types==="object"&&!Array.isArray(random.types))random.types=Object.fromEntries(Object.entries(random.types).map(([id,value])=>[canonical(id),value]));}for(const key of ["fixed","list"])if(Array.isArray(modifier[key]))modifier[key]=modifier[key].map(id=>String(id).toLowerCase().replaceAll("_","-"));}

    const bossRange=draft.boss&&draft.boss.rolls==null&&("min-rolls" in draft.boss||"max-rolls" in draft.boss),chestRange=draft.chests&&draft.chests.rolls==null&&("min-rolls" in draft.chests||"max-rolls" in draft.chests);
    if(/^blank(?:_\d+)?$/.test(draft.id)&&draft.event.scope==="ARENA"&&!draft._placeChosen&&!draft.event["quest-chain"]?.length&&!draft.mobs.length)draft.event.scope="UNSET";
    draft.boss = Object.assign({ enabled: false, mode: "CHEST", access: "PERSONAL", recipients: "CONTRIBUTORS", "top-count": 1, "min-damage-percent": 1, rolls: 2, table: [], "roll-mode":"WEIGHTED", "location-mode":"DEATH", "drop-access":"PUBLIC", "drop-location":"DEATH", "overflow-location":"PLAYER" }, draft.boss || {});
    draft.boss.rewards = Object.assign({ money: 0, commands: [] }, draft.boss.rewards || {});
    draft.chests ||= { enabled: ["LOOT_HUNT", "EXTRACTION"].includes(draft.event.type) || (draft.event["quest-chain"] || []).some(s => s.objectives?.some(g => g.type === "COLLECT_FROM_CHEST")), access: "SHARED", mode: "STATIC", rolls: 1 };
    draft.chests=Object.assign({mode:"STATIC",access:"SHARED",rolls:1,count:3,"roll-mode":"WEIGHTED"},draft.chests);
    if(bossRange)delete draft.boss.rolls;if(chestRange)delete draft.chests.rolls;
    for(const rows of [draft.loot,draft.boss.table])for(const row of rows||[]){row.amount??=1;row.weight??=1;}
    draft["chest-types"] ||= {};
    draft.event["random-pool"] ||= { weight: 1, "cooldown-seconds": 3600, "min-online": 1 };
    draft.event.mechanics ||= { "mob-spawning": draft.event.type === "CUSTOM" && draft.mobs.length ? "DUNGEON_RUN" : "INHERIT" };
    return draft;
  }
  const stage = (message, type, amount, target) => ({ message, "complete-on": "ALL", objectives: [{ type, amount, ...(target ? { target } : {}) }] });
  function uniqueId(base, drafts) {
    base = String(base).toLowerCase().replace(/[^a-z0-9_-]/g, "_").slice(0, 40) || "scenario";
    let id = base, n = 2;
    while (drafts.some(d => d.id === id)) id = base + "_" + n++;
    return id;
  }
  function create(templateId, drafts) {
    const t = TEMPLATES.find(t => t[0] === templateId);
    if (!t) throw new Error("Неизвестный шаблон");
    const global = t[1] === "GLOBAL";
    const event = { "display-name": t[3], scope: t[1], type: t[2], participation: global ? "AUTO" : "MANUAL", worlds: global ? ["skybound_islands"] : [], "duration-seconds": global ? 900 : 600, "schedule": "MANUAL", "interval-seconds": 1800, "min-players": 1, "max-players": global ? 1000 : 10, "exit-required": !global, "exit-opens-on-complete": false, "finish-mode": "OBJECTIVE", "winner-mode": "COMPLETERS", "quest-progress": "PLAYER", rewards: { money: 0, "island-xp": 0, commands: [] }, "quest-chain": [] };
    const draft = { id: uniqueId(t[0], drafts || []), event, mobs: [], loot: [] };
    switch (templateId) {
      case "blank": event["exit-required"]=false;event.mechanics={"mob-spawning":"NONE",resources:false,pvp:false,control:false};break;
      case "global_mine": event["quest-chain"] = [stage("Добудь 128 железной руды.", "MINE_BLOCK", 128, "IRON_ORE")]; break;
      case "global_hunt": event["quest-chain"] = [stage("Победи 25 зомби.", "KILL_MOBS", 25, "ZOMBIE")]; break;
      case "global_collect": event["quest-chain"] = [stage("Подбери 8 алмазов.", "COLLECT_ITEM", 8, "DIAMOND")]; break;
      case "waves": draft.mobs = [{ id: "ZOMBIE", boss: false, wave: 0, weight: 1 }]; event["quest-chain"] = [stage("Зачистите три волны.", "CLEAR_WAVES", 3)]; event["quest-progress"] = "TEAM"; break;
      case "boss": draft.mobs = [{ id: "ZOMBIE", boss: true, wave: 0, weight: 1 }]; event["quest-chain"] = [stage("Победите стража.", "KILL_BOSS", 1)]; event["quest-progress"] = "TEAM"; break;
      case "rush": draft.mobs = ["ZOMBIE", "SKELETON", "WITHER_SKELETON"].map(id => ({ id, boss: true, wave: 0, weight: 1 })); event["quest-chain"] = [stage("Победите трёх стражей.", "KILL_BOSS", 3)]; event["quest-progress"] = "TEAM"; break;
      case "dungeon": draft.mobs = [{ id: "ZOMBIE", boss: false, wave: 0, weight: 1 }, { id: "SKELETON", boss: true, wave: 0, weight: 1 }]; event["quest-chain"] = [stage("Зачистите комнату: 10 зомби.", "KILL_MOBS", 10, "ZOMBIE"), stage("Победите финального стража.", "KILL_BOSS", 1, "SKELETON")]; event["quest-progress"] = "TEAM"; break;
      case "loot": draft.loot = [{ material: "BREAD", amount: 3, weight: 1 }]; event["quest-chain"] = [stage("Забери три предмета из сундука.", "COLLECT_FROM_CHEST", 3)]; break;
      case "combat": draft.mobs=[{id:"ZOMBIE",boss:false,wave:0,weight:1}];event.mechanics={"mob-spawning":"DUNGEON_RUN"};event["quest-chain"]=[stage("Победи 15 зомби.","KILL_MOBS",15,"ZOMBIE")];break;
      case "resources": event["quest-chain"]=[stage("Набери 100 очков за ресурсы.","SCORE_POINTS",100)];event["finish-mode"]="TIMER";event["winner-mode"]="TOP_SCORE";break;
      case "pvp": event["quest-chain"]=[stage("Набери 10 очков за PvP.","SCORE_POINTS",10)];event["min-players"]=2;break;
      case "timed": event["quest-chain"]=[stage("Пройди 100 блоков за две минуты.","TRAVEL_DISTANCE",100)];event["quest-chain"][0].objectives.push({type:"COMPLETE_BEFORE",amount:120});break;
      case "capture": event["quest-chain"]=[stage("Удерживай точку и набери 60 очков.","SCORE_POINTS",60)];break;
      case "capture_pve": draft.mobs=[{id:"ZOMBIE",boss:false,wave:0,weight:1}];event.mechanics={"mob-spawning":"DUNGEON_RUN"};event["quest-chain"]=[stage("Удерживай точку и набери 100 очков.","SCORE_POINTS",100)];break;
      case "escort": event["quest-chain"]=[stage("Пройди к контрольной точке.","REACH_LOCATION",1,"@checkpoint"),stage("Выйди через портал.","USE_PORTAL",1,"exit")];break;
      case "hill": event["quest-chain"]=[stage("Набери больше очков удержания.","SCORE_POINTS",120)];event["finish-mode"]="TIMER";event["winner-mode"]="TOP_SCORE";event.control={"contested-stops-scoring":true};break;
      case "extraction": draft.loot=[{material:"BREAD",amount:1,weight:1}];event["quest-chain"]=[stage("Забери артефакт из сундука.","COLLECT_FROM_CHEST",1,"artifact"),stage("Выйди с артефактом.","USE_PORTAL",1,"exit")];break;
      case "island_war": event["quest-chain"]=[];event["exit-required"]=false;break;
      default: event["quest-chain"] = [stage("Продержись минуту. Замени эту задачу своими целями.", "SURVIVE_TIME", 60)]; break;
    }
    extend(draft);
    if (draft.mobs.some(m => m.boss)) { draft.boss.enabled = true; draft.boss.table = [{ material: "IRON_INGOT", amount: 3, weight: 1 }]; }
    return draft;
  }
  function requirements(draft) {
    const e = draft.event, points = [];
    if(e.type==="ISLAND_WAR"||!["ARENA","GLOBAL"].includes(e.scope))return points;
    const add = (key, label) => { if (!points.some(p => p.key === key)) points.push({ key, label }); };
    if (e.scope !== "GLOBAL") {
      add("arena_min", "Нижний угол границ арены"); add("arena_max", "Верхний противоположный угол границ арены"); add("entry", "Входной портал"); add("arrival", "Место появления игрока");
      if (e["exit-required"] !== false) add("exit", "Выходной портал");
      (draft.mobs || []).forEach(m => add("mob_" + mobKey(m), (m.boss ? "Босс: " : "Мобы: ") + mobLabel(m)+" — точка 1 из "+(1+(m["extra-spawns"]||0))));
      if (controlEnabled(e)) add("control", "Точка удержания");
      if (draft.chests?.enabled&&draft.chests.mode!=="DYNAMIC") {
        if(draft.chests.placements?.length)draft.chests.placements.forEach(p=>add("loot_"+p.id,"Сундук: "+p.id));
        else add("loot","Сундук с добычей");
      }
      if(draft.boss?.enabled&&draft.boss.mode==="CHEST"&&draft.boss["location-mode"]==="POINT")add("boss_loot","Сундук босса: место появления");
      if(draft.boss?.enabled&&draft.boss.mode==="DROP"&&draft.boss["drop-location"]==="POINT")add("boss_drop","Дроп босса: место появления");
    }
    (e["quest-chain"] || []).forEach(s => (s.objectives || []).forEach(g => {
      if (g.type === "REACH_LOCATION" && String(g.target || "").startsWith("@")) add("goal_" + g.target.slice(1), "Дойти до точки: " + g.target.slice(1));
    }));
    if(hasArena(draft))for(const p of spatialPoints(draft))add(p.key,p.label);

    if(graphEnabled(draft))for(const n of draft.event.graph.nodes||[])if(n.type==="REWARD"&&["CHEST","DROP"].includes(n.reward?.delivery)&&n.reward?.["location-mode"]==="POINT")add("reward_"+n.id,"Место награды шага: "+n.id);
    return points;
  }
  function validate(draft) {
    const errors = [], e = draft && draft.event;
    if (!draft || !/^[a-z0-9][a-z0-9_-]{0,47}$/.test(draft.id || "")) errors.push("ID: 1–48 строчных латинских букв, цифр, _ или -.");
    if (!e || !TYPES[e.type]) return errors.concat("Выбери поддерживаемый тип сценария.");
    if(!["ARENA","GLOBAL"].includes(e.scope))errors.push("Выбери место проведения: отдельная арена или обычные миры.");
    errors.push(...puzzleErrors(e.puzzles));
    if(!["ORIGIN","SPAWN"].includes(e["return-mode"]??"ORIGIN"))errors.push("Выбери возврат к месту входа или на спаун.");
    if (!String(e["display-name"] || "").trim()) errors.push("Укажи название сценария.");
    if (!Number.isInteger(e["duration-seconds"]) || e["duration-seconds"] < 1 || e["duration-seconds"] > 604800) errors.push("Длительность: целое число от 1 до 604800 секунд.");
    if (e["winner-mode"] === "TOP_SCORE" && e["finish-mode"] !== "TIMER") errors.push("Победители по очкам требуют завершения по таймеру.");
    if (e.scope === "GLOBAL" && !["CUSTOM", "TIMED_CHALLENGE", "RESOURCE_RACE"].includes(e.type)) errors.push("Этот тип требует арены.");
    if (e.type === "EXTRACTION" && e["exit-opens-on-complete"]) errors.push("Для эвакуации выход должен быть открыт до выполнения цели.");
    if (!Number.isInteger(e["min-players"]) || e["min-players"] < 1 || !Number.isInteger(e["max-players"]) || e["max-players"] < e["min-players"] || e["max-players"] > 1000) errors.push("Проверь минимальное и максимальное число игроков (1–1000).");
    if(e.type==="ISLAND_WAR"){if(e.scope==="GLOBAL")errors.push("Война островов требует SkyBound и родных островов участников.");return errors;}
    if(e.control?.radius!==undefined&&(!Number.isFinite(e.control.radius)||e.control.radius<1||e.control.radius>256))errors.push("Радиус удержания точки: от 1 до 256 блоков.");
    if(e.admission){for(const [key,max] of [["join-window-seconds",604800],["max-entries",1000],["lives",1000]])if(!Number.isInteger(e.admission[key]??0)||(e.admission[key]??0)<0||(e.admission[key]??0)>max)errors.push("Участие: "+key+" — целое число 0–"+max);if(e.admission.conditions){errors.push(...validateConditions(e.admission.conditions));const visit=r=>{if(r?.fact==="variable")errors.push("Переменная прохождения недоступна до входа.");for(const child of r?.rules||[])visit(child);};visit(e.admission.conditions);}}
    errors.push(...validateExtended(draft),...validateSpatial(draft));
    if(requirements(draft).length>256)errors.push("Не более 256 точек привязки.");
    const chain = e["quest-chain"];
    const scenarioRule=graphEnabled(draft)&&draft.event.graph.nodes?.some(n=>!["START","SUCCESS","FAILURE","PARALLEL","MERGE"].includes(n.type));
    if (!Array.isArray(chain) || !chain.length&&!scenarioRule || chain.length > 32) errors.push("Добавь задание, паузу, условие или награду. Заданий — до 32.");
    (chain || []).forEach((s, index) => {
      if (!Array.isArray(s.objectives) || !s.objectives.length) errors.push("В этапе " + (index + 1) + " нет целей.");
      if (!(s.objectives || []).some(g => !["NO_DEATH", "COMPLETE_BEFORE"].includes(g.type))) errors.push("В этапе " + (index + 1) + " нужна основная цель, а не только ограничение.");
      (s.objectives || []).forEach(g => {
        if (!GOALS[g.type]) errors.push("Неизвестная цель этапа " + (index + 1));
        if (!Number.isInteger(g.amount) || g.amount < 1 || g.amount > 2147483647) errors.push("Количество цели: положительное целое число.");
        if (["NO_DEATH", "ALL_MOBS_DEAD", "REACH_LOCATION"].includes(g.type) && g.amount !== 1) errors.push(GOALS[g.type] + ": количество должно быть 1.");
        if (["CUSTOM", "REACH_LOCATION"].includes(g.type) && !String(g.target || "").trim()) errors.push("Для цели «" + GOALS[g.type] + "» укажи объект.");
        if (e.scope === "GLOBAL" && !GLOBAL_GOALS.includes(g.type)) errors.push(GOALS[g.type] + " требует арены.");
        if (g.type === "REACH_LOCATION" && String(g.target || "").startsWith("@") && !/^@[a-z0-9_-]{1,32}$/.test(g.target)) errors.push("Имя точки: @ и 1–32 латинских буквы, цифры, _ или -.");
        if (e.scope !== "GLOBAL" && ["KILL_MOBS", "KILL_BOSS", "KILL_ELITE", "KILL_STREAK", "LAST_HIT_BOSS", "SPEED_KILL", "COLLECT_FROM_MOB"].includes(g.type) && !draft.mobs.length) errors.push("Добавь мобов для боевой цели.");
        if (e.scope !== "GLOBAL" && ["KILL_BOSS", "LAST_HIT_BOSS", "SPEED_KILL"].includes(g.type) && !draft.mobs.some(m => m.boss)) errors.push("Для цели босса отметь хотя бы одного моба как босса.");
        if (["CLEAR_WAVES", "REACH_WAVE"].includes(g.type) && mobMechanic(draft) !== "WAVE_SURVIVAL") errors.push("Для этой цели выбери «Волны мобов и боссов» на шаге «Мобы и боссы».");
        if (g.type === "KILL_ELITE" && !draft.mobs.some(m => m.provider === "ELITEMOBS")) errors.push("Для элитных убийств добавь моба EliteMobs.");
        if (g.type === "SCORE_TOP" && (e["finish-mode"] !== "TIMER" || !graphEnabled(draft)&&index !== chain.length - 1)) errors.push("Место в топе определяется по таймеру; в последовательном режиме — в последнем этапе.");
        if (g.type === "REVIVE_PLAYER" && !e.integrations?.revive) errors.push("Возрождение требует подключённой внешней системы: подтверди интеграцию.");
        if(g.type==="CUSTOM"&&String(g.target||"").startsWith("answer:")&&(g.amount!==1||!Object.hasOwn(e.puzzles||{},String(g.target).slice(7))))errors.push("Для цели ответа настрой головоломку answer:ID, количество 1.");
        if(g.type==="CUSTOM"&&String(g.target||"").startsWith("book:")&&(g.amount!==1||!/^book:[a-z0-9][a-z0-9_-]{0,47}$/.test(g.target)))errors.push("Открытие книги: book:ID_книги, количество 1.");
        if (g.type === "USE_PORTAL" && g.target === "exit" && e["exit-required"] === false) errors.push("Для цели выхода включи выходной портал на шаге «Арена».");
        if(g.target==="_OTHER")errors.push("Укажи ID выбранного моба или блока.");
        const item=g["item-condition"];
        if(item) {
          if(!ITEM_GOALS.includes(g.type))errors.push("Для этой цели нельзя задавать требования к предмету.");
          if(item.material&&!/^[A-Z][A-Z0-9_]*$/.test(item.material)||item.material==="_OTHER")errors.push("Выбери предмет или укажи его точный ID.");
          if(item.enchanted===false&&item.enchantments?.length)errors.push("Предмет без зачарований не может требовать конкретное зачарование.");
          if((item.enchantments||[]).length>16)errors.push("Не больше 16 требований к зачарованиям в одной цели.");
          for(const rule of item.enchantments||[])if(!/^[a-z0-9._-]+:[a-z0-9/._-]+$/.test(rule.id)||!Number.isInteger(rule.level)||rule.level<1||rule.level>32767||!["EXACT","AT_LEAST"].includes(rule.comparison))errors.push("Проверь ID, уровень и способ сравнения зачарования.");
        }
      });
    });
    if (e.type === "WAVE_SURVIVAL" && !draft.mobs.length) errors.push("Добавь мобов для волн.");
    const kinds=(chain||[]).flatMap(s=>(s.objectives||[]).map(g=>g.type));
    if (e.scope !== "GLOBAL" && draft.mobs.length && !["WAVE_SURVIVAL", "BOSS_FIGHT", "BOSS_RUSH", "DUNGEON_RUN"].includes(mobMechanic(draft))) errors.push("Для добавленных мобов выбери способ спавна на шаге «Мобы и боссы».");
    if (hasArena(draft)&&["WAVE_SURVIVAL", "BOSS_FIGHT", "BOSS_RUSH"].includes(mobMechanic(draft)) && !draft.mobs.length) errors.push("Для выбранного способа появления добавь мобов или боссов.");
    const needed={WAVE_SURVIVAL:["CLEAR_WAVES","REACH_WAVE","SURVIVE_TIME"],BOSS_RUSH:["KILL_BOSS"],RESOURCE_RACE:["SCORE_POINTS","MINE_BLOCK","COLLECT_ITEM"],CAPTURE_POINT:["SCORE_POINTS"],KING_OF_THE_HILL:["SCORE_POINTS"],LOOT_HUNT:["COLLECT_ITEM","COLLECT_FROM_CHEST","SCORE_POINTS"],EXTRACTION:["COLLECT_ITEM","COLLECT_FROM_CHEST","SCORE_POINTS"]};
    if(e.scope!=="GLOBAL"&&needed[e.type]&&!needed[e.type].some(k=>kinds.includes(k)))errors.push("Для этой механики нужна цель: "+needed[e.type].map(k=>GOALS[k]).join(" / "));
    if(e.type==="EXTRACTION"&&!kinds.includes("USE_PORTAL"))errors.push("Для эвакуации добавь цель выхода через портал.");
    if(e.schedule==="INTERVAL"&&(!Number.isInteger(e["interval-seconds"])||e["interval-seconds"]<30))errors.push("Интервал запуска — минимум 30 секунд.");
    if (new Set((draft.mobs || []).map(m => mobKey(m).toLowerCase())).size !== draft.mobs.length) errors.push("ID групп мобов должны различаться; один вид может входить в разные группы.");
    const hasPool=settings=>settings?.types&&Object.keys(settings.types).length>0;
    const usesTypes=settings=>hasPool(settings)||(settings?.mode!=="DYNAMIC"&&settings?.placements?.length>0&&settings.placements.every(p=>p.type));
    if (hasArena(draft)&&draft.chests?.enabled&&!usesTypes(draft.chests)&&!(draft.loot || []).length) errors.push("Добавь предметы для сундука.");
    for (const n of [e.rewards.money]) if (!Number.isFinite(n) || n < 0) errors.push("Награды не могут быть отрицательными.");
    for(const item of draft.loot||[])if(!/^[A-Z][A-Z0-9_]*$/.test(item.material)||!Number.isInteger(item.amount)||item.amount<1||item.amount>64||!Number.isInteger(item.weight)||item.weight<0||item.weight>10000)errors.push("Проверь предмет, количество (1–64) и вес (1–10000) добычи.");
    const boss = draft.boss;
    if (hasArena(draft)&&boss?.enabled) {
      if (e.scope === "GLOBAL" || !draft.mobs.some(m => m.boss)) errors.push("Для награды за босса добавь босса на арене.");
      if (boss.mode !== "NONE" && !(boss.mode==="CHEST"&&hasPool(boss))&&!boss.table?.length) errors.push("Добавь предметы награды за босса.");
      if (!Number.isFinite(boss["min-damage-percent"]) || boss["min-damage-percent"] < 0 || boss["min-damage-percent"] > 100) errors.push("Порог участия по урону: 0–100%.");
      for (const item of boss.table || []) if (!/^[A-Z][A-Z0-9_]*$/.test(item.material) || !Number.isInteger(item.amount) || item.amount < 1 || item.amount > 64 || !Number.isInteger(item.weight) || item.weight < 0 || item.weight > 10000) errors.push("Проверь предметы награды за босса.");
    }
    for (const mob of draft.mobs || []) {
      const provider = mob.provider || "VANILLA";
      if (!["VANILLA", "ELITEMOBS", "MYTHICMOBS"].includes(provider)) errors.push("Выбери источник моба.");
      if(mob["elite-level"]!==undefined&&(provider!=="ELITEMOBS"||!Number.isInteger(mob["elite-level"])||mob["elite-level"]<1||mob["elite-level"]>1000||!/^[A-Z][A-Z0-9_]*$/.test(mob.id)))errors.push("Обычный моб EliteMobs: укажи вид Minecraft и уровень 1–1000.");
      if (!/^[A-Za-z0-9_-][A-Za-z0-9_.-]{0,95}$/.test(mob.id)) errors.push("Проверь ID моба / файл босса.");
      if(mob.id==="_OTHER")errors.push("Укажи ID выбранного вида моба.");
      if (provider !== "VANILLA" && mob["model-id"]) errors.push("Для EliteMobs/MythicMobs модель задаётся в конфиге самого моба.");
      if (!Number.isInteger(mob.wave) || mob.wave < 0 || mob.wave > 10000) errors.push("Волна моба: целое число 0–10000.");
    }
    if (new Set(draft.mobs.map(m => mobKey(m).toLowerCase())).size !== draft.mobs.length) errors.push("Имена точек спавна мобов должны различаться.");
    if (draft.chests?.enabled === false && (["LOOT_HUNT", "EXTRACTION"].includes(e.type) || kinds.includes("COLLECT_FROM_CHEST")) && !(graphEnabled(draft)&&(e.graph?.nodes||[]).some(n=>n.type==="REWARD"&&n.reward?.delivery==="CHEST"))) errors.push("Сценарий требует сундук: включи сундуки на арене.");
    if (e.schedule === "RANDOM_INTERVAL" && (!Number.isInteger(e["random-interval-min-seconds"]) || e["random-interval-min-seconds"] < 30 || !Number.isInteger(e["random-interval-max-seconds"]) || e["random-interval-max-seconds"] < e["random-interval-min-seconds"])) errors.push("Случайный интервал: минимум 30 секунд, максимум не меньше минимума.");
    if (e.schedule === "RANDOM_POOL") for (const [key, max] of [["weight", 10000], ["cooldown-seconds", 31536000], ["min-online", 1000]]) if (!Number.isInteger(e["random-pool"]?.[key]) || e["random-pool"][key] < 1 || e["random-pool"][key] > max) errors.push("Проверь вес, перерыв и минимум игроков случайного пула.");
    errors.push(...validateChests(draft),...validateGraph(draft));
    return [...new Set(errors)];
  }
  function validateChests(draft) {
    const errors=[],catalog=draft["chest-types"]||{},b=draft.boss||{},ch=draft.chests||{};
    const object=v=>v&&typeof v==="object"&&!Array.isArray(v);
    const integer=(n,min,max)=>Number.isInteger(n)&&n>=min&&n<=max;
    const number=(n,min,max)=>Number.isFinite(n)&&n>=min&&n<=max;
    const table=(items,label)=>{
      if(!Array.isArray(items)||items.length>128){errors.push(label+": список до 128 предметов.");return;}
      for(const row of items)if(!row||!/^[A-Z][A-Z0-9_]*$/.test(row.material)||!integer(row.amount??1,1,64)||!integer(row.weight??1,0,10000)||!number(row.chance??100,0,100))errors.push(label+": проверь предмет, количество, вес и шанс 0–100%.");
    };
    if(!object(catalog)||Object.keys(catalog).length>32){errors.push("Каталог: максимум 32 типа сундуков.");return errors;}
    for(const [id,p] of Object.entries(catalog)) {
      if(!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(id)||!object(p)){errors.push("Проверь ID и настройки типа сундука.");continue;}
      if(!String(p.name??id).length||String(p.name??id).length>100)errors.push(id+": название 1–100 символов.");
      if(!["VANILLA","FANTASY","MODEL","SOP_CUSTOM_BLOCKS"].includes(p.visual??"VANILLA"))errors.push(id+": выбери внешний вид.");
      if(p.visual==="MODEL"&&!/^[a-z0-9][a-z0-9_-]{0,63}$/.test(p.model||"")||p.visual==="SOP_CUSTOM_BLOCKS"&&!/^[A-Za-z0-9][A-Za-z0-9_-]{0,95}$/.test(p.model||""))errors.push(id+": укажи ID модели или блока SopCustomBlocks.");
      if(!["WEIGHTED","CHANCE"].includes(p["roll-mode"]??"WEIGHTED")||!integer(p.rolls??2,1,54))errors.push(id+": проверь способ выбора и число наград.");
      for(const row of Array.isArray(p.table)?p.table:[])errors.push(...hintBookErrors(row));
      table(p.table||[],id);const r=p.rewards||{};
      if(!number(r.money??0,0,1e9)||!Array.isArray(r.commands||[])||(r.commands||[]).length>32||(r.commands||[]).some(s=>typeof s!=="string"||!s.trim()||s.length>1024||s.includes("\n")))errors.push(id+": проверь деньги и команды.");
      if(!p.table?.length&&!r.money&&!r.commands?.length)errors.push(id+": добавь предметы, деньги или команды.");
    }
    for(const settings of [b,ch]) {
      if(settings.rolls!=null&&!integer(settings.rolls,1,54))errors.push("Число выборов наград: целое от 1 до 54.");
      if(settings.types!=null&&(!object(settings.types)||Object.entries(settings.types).some(([id,w])=>!Object.hasOwn(catalog,id)||!integer(w,1,10000))))errors.push("Выбор типов: нужны существующие ID и веса 1–10000.");
      if(settings["roll-mode"]!=null&&!["WEIGHTED","CHANCE"].includes(settings["roll-mode"]))errors.push("Выбери способ розыгрыша предметов.");
    }
    if(!["STATIC","POINTS","DYNAMIC"].includes(ch.mode??"STATIC")||!integer(ch.count??3,1,64)||!integer(ch.rolls??1,1,54))errors.push("Проверь способ размещения, количество сундуков и выборов наград.");
    if(ch.enabled&&ch.mode==="POINTS"&&!ch.placements?.length)errors.push("Добавь хотя бы одну точку сундука.");
    if(ch.placements!=null) {
      if(!Array.isArray(ch.placements)||ch.placements.length>64)errors.push("Точки сундуков: список до 64 точек.");
      else {const seen=new Set();for(const p of ch.placements){if(!p||!/^[a-z0-9][a-z0-9_-]{0,31}$/.test(p.id)||seen.has(p.id)||p.type&&!Object.hasOwn(catalog,p.type))errors.push("Проверь уникальные ID точек и их типы сундуков.");seen.add(p?.id);}}
    }
    if(!["DEATH","RANDOM","POINT"].includes(b["location-mode"]??"DEATH")||!["DEATH","RANDOM","POINT","PLAYER"].includes(b["drop-location"]??"DEATH")||!["PUBLIC","RECIPIENTS","PERSONAL"].includes(b["drop-access"]??"PUBLIC")||!["PLAYER","DEATH"].includes(b["overflow-location"]??"PLAYER"))errors.push("Проверь место появления и доступ к награде босса.");
    if(b.enabled&&b.mode==="DROP"&&b["drop-location"]==="PLAYER"&&b["drop-access"]!=="PERSONAL")errors.push("Дроп возле каждого игрока требует личного доступа.");
    for(const row of [...(draft.loot||[]),...(b.table||[])])errors.push(...hintBookErrors(row));
    table(draft.loot||[],"Добыча");table(b.table||[],"Награда босса");
    return errors;
  }
  const SPAWN_MODES={RANDOM:"Случайная точка",ROUND_ROBIN:"По очереди",ALL:"Во всех точках за цикл"};
  function mobKey(m){return m["group-id"]||pointKey(m.id);}
  function mobLabel(m){return m["group-name"]||m.name||MOB_NAMES[m.id]||m.id;}
  function newGroupId(d){let n=1;while(d.mobs.some(m=>mobKey(m)==="group_"+n))n++;return "group_"+n;}
  function explicitSpawns(d){return graphEnabled(d)&&(d.event.graph.nodes||[]).some(n=>n.type==="SPAWN_MOBS");}
  function bundleVersion(drafts){if(drafts.some(d=>d.event?.["stage-notification"]!==undefined))return 9;if(drafts.some(d=>d.event?.["scenario-display"]!==undefined))return 8;if(drafts.some(d=>d.event?.["navigation-mode"]!==undefined||d.event?.["hint-display"]!==undefined))return 7;if(drafts.some(d=>Object.keys(d.event?.puzzles||{}).length))return 6;if(drafts.some(d=>hasHintBook(d)||d.event?.["return-mode"]||d.event?.["vanilla-mob-drops"]===false||d.event?.["navigation-compass"]||d.event?.["block-natural-spawns"]))return 5;if(drafts.some(d=>(d.event.graph?.nodes||[]).some(n=>n.type==="SPAWN_MOBS")||Object.values(d["chest-types"]||{}).some(p=>p.visual==="SOP_CUSTOM_BLOCKS")))return 4;if(drafts.some(d=>d.mobs.some(m=>m["group-id"]||m["group-name"]||m["spawn-mode"])))return 3;return drafts.some(d=>Object.keys(d["arena-options"]||{}).length||(d.mobs||[]).some(m=>m["extra-spawns"]||m.name)||(d.event.graph?.nodes||[]).some(n=>Object.hasOwn(n,"input-mode")||n.reward?.["min-rolls"]!==undefined)||Object.values(d["chest-types"]||{}).some(p=>p["min-rolls"]!==undefined))?2:1;}
  function bundle(drafts) {
    if (!Array.isArray(drafts) || !drafts.length || drafts.length > 64) throw new Error("В одном файле может быть 1–64 черновика.");
    const ids = new Set();
    drafts.forEach(d => { const errors = validate(d); if (errors.length) throw new Error(d.id + ": " + errors.join(" ")); if (ids.has(d.id)) throw new Error("Повторяется ID: " + d.id); ids.add(d.id); });
    return { format: "voidrift-drafts", version: bundleVersion(drafts), drafts: drafts.map(serverDraft) };
  }
  function parse(text) {
    const value = JSON.parse(text);
    if (!value || !["voidrift-drafts","voidrift-editor"].includes(value.format) || ![1,2,3,4,5,6,7,8,9].includes(value.version) || !Array.isArray(value.drafts) || value.drafts.length>256) throw new Error("Открой файл черновиков VoidRift версии 1–9.");
    for(const d of value.drafts) {
      if (d?.event && !d.event["quest-chain"] && Array.isArray(d.event.objectives)) { d.event["quest-chain"] = [{ message: "Задача события", "complete-on": d.event["complete-on"] || "ALL", objectives: d.event.objectives }]; delete d.event.objectives; }
      if (d?.boss && (typeof d.boss !== "object" || Array.isArray(d.boss) || d.boss.table != null && (!Array.isArray(d.boss.table) || !d.boss.table.every(item => item && typeof item.material === "string")) || d.boss.rewards != null && (typeof d.boss.rewards !== "object" || d.boss.rewards.commands != null && (!Array.isArray(d.boss.rewards.commands) || !d.boss.rewards.commands.every(c => typeof c === "string"))))) throw new Error("Повреждены настройки награды за босса.");
      if (d?.chests && (typeof d.chests !== "object" || Array.isArray(d.chests))) throw new Error("Повреждены настройки сундуков.");
      for(const stage of Array.isArray(d?.event?.["quest-chain"])?d.event["quest-chain"]:[])for(const goal of Array.isArray(stage?.objectives)?stage.objectives:[]) {
        const item=goal?.["item-condition"];
        if(item&&(typeof item!=="object"||Array.isArray(item)||item.enchantments!=null&&(!Array.isArray(item.enchantments)||!item.enchantments.every(rule=>rule&&typeof rule.id==="string"))))throw new Error("Повреждены требования к предмету или зачарованиям.");
      }
      if(!d||typeof d.id!=="string"||!d.event||!Array.isArray(d.event["quest-chain"])||!d.event["quest-chain"].every(s=>s&&Array.isArray(s.objectives)&&s.objectives.every(g=>g&&typeof g==="object"&&typeof g.type==="string"))||!Array.isArray(d.mobs)||!d.mobs.every(m=>m&&typeof m.id==="string")||!Array.isArray(d.loot)||!d.loot.every(l=>l&&typeof l.material==="string")||!d.event.rewards||!Array.isArray(d.event.rewards.commands)||!d.event.rewards.commands.every(c=>typeof c==="string")||!Array.isArray(d.event.worlds)||!d.event.worlds.every(w=>typeof w==="string"))throw new Error("Повреждена структура черновика.");
    }
    value.drafts.forEach(extend);
    if(value.format==="voidrift-drafts")bundle(value.drafts);
    return value.drafts;
  }
  function archive(drafts){return{format:"voidrift-editor",version:1,drafts:clone(drafts)};}
  const GRAPH_TYPES={START:"Старт",GOAL:"Задание",DELAY:"Подождать",CONDITION:"Проверить условие",WAIT_CONDITION:"Дождаться условия",REWARD:"Выдать награду",SPAWN_MOBS:"Появление мобов",SET_VARIABLE:"Изменить переменную",PARALLEL:"Запустить параллельно",MERGE:"Объединить ветки",MESSAGE:"Сообщение",SUCCESS:"Успех",FAILURE:"Провал"};
  function graphJoin(n){return n.type==="MERGE"?(n.join??"ALL"):(n["input-mode"]??"ANY");}
  function graphPorts(n){return ["SUCCESS","FAILURE"].includes(n.type)?[]:n.type==="CONDITION"?["yes","no"]:["GOAL","WAIT_CONDITION"].includes(n.type)&&n["timeout-seconds"]>0?["next","timeout"]:["next"];}
  function graphEnabled(d){return !!d.event.graph&&d.event.graph.enabled!==false;}
  function ensureStageIds(d) {const used=new Set();for(const s of d.event["quest-chain"]){if(!s["graph-id"]||used.has(s["graph-id"])){let i=1;while(used.has("stage_"+i)||d.event["quest-chain"].some(x=>x["graph-id"]==="stage_"+i))i++;s["graph-id"]="stage_"+i;}used.add(s["graph-id"]);}}
  function createGraph(d) {
    ensureStageIds(d);const nodes=[{id:"start",type:"START",x:40,y:80}],edges=[];let previous="start";
    d.event["quest-chain"].forEach((s,i)=>{const id="goal_"+(i+1);nodes.push({id,type:"GOAL",stage:s["graph-id"],x:40+(i+1)*280,y:80});edges.push({from:previous,to:id,port:"next"});previous=id;});
    nodes.push({id:"success",type:"SUCCESS",x:40+(nodes.length)*280,y:80});edges.push({from:previous,to:"success",port:"next"});return{enabled:true,nodes,edges};
  }
  function validateGraph(d) {
    if(!graphEnabled(d))return [];const g=d.event.graph,errors=[];
    if(g.enabled!=null&&typeof g.enabled!=="boolean")errors.push("Граф: enabled — true/false.");
    if(d.event.type==="ISLAND_WAR")return["Граф не применяется к войне островов."];
    if(!Array.isArray(g.nodes)||!g.nodes.length||g.nodes.length>128||!Array.isArray(g.edges)||g.edges.length>256)return["Граф: 1–128 узлов и до 256 связей."];
    if(g.variables!=null){if(typeof g.variables!=="object"||Array.isArray(g.variables)||Object.keys(g.variables).length>64)errors.push("Начальные переменные: до 64 значений.");else for(const [key,value] of Object.entries(g.variables)){errors.push(...validateConditions({fact:"variable",key,value:1}));if(value==null||!["number","string","boolean"].includes(typeof value)||Array.isArray(value)||typeof value==="number"&&!Number.isFinite(value)||typeof value==="string"&&value.length>1024)errors.push("Переменная: строка, число или да/нет.");}}
    const nodes=new Map(),incoming=new Map(),outgoing=new Map(),stages=new Map(),usedStages=new Set();
    for(const s of d.event["quest-chain"]){if(s["graph-id"]&&stages.has(s["graph-id"]))errors.push("Граф: ID этапов должны быть уникальны.");if(s["graph-id"])stages.set(s["graph-id"],s);}
    for(const n of g.nodes) {
      if(!n||!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(n.id)||!Object.hasOwn(GRAPH_TYPES,n.type)||nodes.has(n.id)){errors.push("Граф: неверный или повторный ID узла.");continue;}
      nodes.set(n.id,n);incoming.set(n.id,[]);outgoing.set(n.id,[]);
      if(n.type==="GOAL") {if(!stages.has(n.stage))errors.push("Граф: выбери существующий этап для "+n.id);if(usedStages.has(n.stage))errors.push("Граф: создай отдельную копию этапа для "+n.id);usedStages.add(n.stage);}
      for(const [key,fallback,min,max] of [["seconds",5,1,86400],["timeout-seconds",0,0,86400]]){const value=n[key]??fallback;if(!Number.isInteger(value)||value<min||value>max)errors.push("Граф: "+n.id+" · "+key+" от "+min+" до "+max);}
      if(n.type==="CONDITION"&&(!["SCORE","PARTICIPANTS","CHANCE"].includes(n.condition??"SCORE")||!Number.isFinite(n.value??1)||(n.value??1)<0||(n.value??1)>(n.condition==="CHANCE"?100:1e9)))errors.push("Граф: проверь условие "+n.id);
      if(n.conditions)errors.push(...validateConditions(n.conditions).map(e=>n.id+": "+e));
      if(n.type==="SPAWN_MOBS"){if(!hasArena(d)||!d.mobs.some(m=>mobKey(m)===n["mob-group"]))errors.push(n.id+": выбери существующую группу мобов на арене.");if(!Number.isInteger(n.count)||n.count<1||n.count>512)errors.push(n.id+": количество мобов 1–512.");if(!["ONCE","REFILL"].includes(n["spawn-mode"]||"ONCE"))errors.push(n.id+": выбери режим появления.");if(n["spawn-mode"]==="REFILL"&&!(g.nodes||[]).some(g=>g.id===n["until-node"]&&g.type==="GOAL"))errors.push(n.id+": выбери задание для окончания натиска.");}
      if(n.type==="REWARD")errors.push(...validateStepReward(n.reward,d).map(e=>n.id+": "+e));
      if(n.type==="SET_VARIABLE") {
        errors.push(...validateConditions({fact:"variable",key:n["variable-key"],value:1}).map(e=>n.id+": "+e));
        if(!["SET","ADD","REMOVE"].includes(n["variable-operation"]??"SET"))errors.push("Переменная: установить, увеличить или удалить.");
        if(Array.isArray(n["variable-value"]))errors.push("Переменная принимает одно значение, а не список.");
        if(n["variable-operation"]!=="REMOVE")errors.push(...validateConditions({fact:"world",value:Object.hasOwn(n,"variable-value")?n["variable-value"]:0}).map(e=>n.id+": "+e));
        if(n["variable-operation"]==="ADD"&&!Number.isFinite(n["variable-value"]))errors.push("Для увеличения переменной нужно число.");
      }
      if(!["ALL","ANY"].includes(graphJoin(n)))errors.push("Граф: объединение ALL / ANY.");
      if(String(n.message??"").length>1024)errors.push("Граф: сообщение до 1024 символов.");
    }
    const starts=g.nodes.filter(n=>n?.type==="START");if(starts.length!==1)errors.push("Граф: нужен ровно один старт.");
    if(usedStages.size!==d.event["quest-chain"].length)errors.push("Граф: подключи каждый этап узлом «Выполнить этап» или удали лишний этап.");
    if(!g.nodes.some(n=>n?.type==="SUCCESS"))errors.push("Граф: нужен выход успеха.");
    const seen=new Set();for(const edge of g.edges){const from=nodes.get(edge?.from),to=nodes.get(edge?.to),port=edge?.port??"next",key=edge?.from+":"+port+":"+edge?.to;if(!from||!to||!graphPorts(from).includes(port)||to.type==="START"||seen.has(key)){errors.push("Граф: неверная или повторная связь "+key);continue;}seen.add(key);outgoing.get(from.id).push({...edge,port});incoming.get(to.id).push(edge);}
    for(const n of nodes.values())for(const port of graphPorts(n)){const count=outgoing.get(n.id).filter(e=>e.port===port).length;if(!count)errors.push("Граф: свяжи выход «"+port+"» узла "+n.id+"; добавь хотя бы один переход.");}
    const visited=new Set(),visiting=new Set();const walk=id=>{if(visiting.has(id)){errors.push("Граф: циклы запрещены.");return;}if(visited.has(id))return;visiting.add(id);for(const e of outgoing.get(id)||[])walk(e.to);visiting.delete(id);visited.add(id);};if(starts.length===1)walk(starts[0].id);if(visited.size!==nodes.size)errors.push("Граф: есть узлы без пути от старта.");
    const descendants=(id,port)=>{const seen=new Set(),queue=(outgoing.get(id)||[]).filter(e=>e.port===port).map(e=>e.to);while(queue.length){const next=queue.shift();if(seen.has(next))continue;seen.add(next);for(const edge of outgoing.get(next)||[])queue.push(edge.to);}return seen;};
    for(const n of nodes.values())if(n.type==="SPAWN_MOBS"&&n["spawn-mode"]==="REFILL"&&!descendants(n.id,"next").has(n["until-node"]))errors.push(n.id+": натиск должен завершаться последующим заданием.");
    for(const fork of nodes.values())if(graphPorts(fork).length===2){const [a,b]=graphPorts(fork),left=descendants(fork.id,a),right=descendants(fork.id,b);for(const merge of nodes.values())if(graphJoin(merge)==="ALL"){let yes=false,no=false;for(const edge of incoming.get(merge.id)){if(edge.from===fork.id){yes ||= (edge.port??"next")===a;no ||= (edge.port??"next")===b;}else{yes ||= left.has(edge.from)&&!right.has(edge.from);no ||= right.has(edge.from)&&!left.has(edge.from);}}if(yes&&no)errors.push("Граф: узел "+merge.id+" ждёт взаимоисключающие выходы "+fork.id+". Выбери «После любого входа».");}}
    return [...new Set(errors)];
  }
  const CONDITION_FACTS={score:"Очки",participants:"Количество участников",elapsed:"Прошло секунд",remaining:"Осталось секунд",health:"Здоровье игрока",level:"Уровень опыта игрока",world:"Мир игрока",permission:"Право игрока",variable:"Переменная сценария",chance:"Случайный шанс, %"};
  function validateStepReward(r,d) {
    if(!r||typeof r!=="object"||Array.isArray(r))return["Добавь настройки награды шага."];
    const errors=[],integer=(n,min,max)=>Number.isInteger(n)&&n>=min&&n<=max;
    if(!["INVENTORY","DROP","CHEST","NONE"].includes(r.delivery??"INVENTORY"))errors.push("Выбери способ выдачи награды.");
    if(!["CURRENT","PARTICIPANTS","TOP_SCORE"].includes(r.recipients??"CURRENT")||!integer(r["top-count"]??1,1,1000))errors.push("Проверь получателей награды.");
    if(!["SHARED","PERSONAL"].includes(r.access??"PERSONAL")||!["PLAYER","POINT","RANDOM"].includes(r["location-mode"]??"PLAYER"))errors.push("Проверь доступ и место награды.");
    if(d.event.scope==="GLOBAL"&&r["location-mode"]==="RANDOM"&&["CHEST","DROP"].includes(r.delivery))errors.push("Для случайного места награды нужна арена.");
    if(!Number.isFinite(r.money??0)||(r.money??0)<0||(r.money??0)>1e9)errors.push("Деньги шага: 0–1000000000.");
    if(!Array.isArray(r.commands||[])||(r.commands||[]).length>32||(r.commands||[]).some(c=>typeof c!=="string"||!c.trim()||c.length>1024||c.includes("\n")||c.startsWith('/')))errors.push("Награда шага: до 32 команд, по одной в строке, без /.");
    if(!Array.isArray(r.table||[])||(r.table||[]).length>128)errors.push("Награда: список до 128 предметов.");
    else for(const row of r.table||[])if(!row||!/^[A-Z][A-Z0-9_]*$/.test(row.material)||!integer(row.amount??1,1,64)||!integer(row.weight??1,0,10000)||!Number.isFinite(row.chance??100)||(row.chance??100)<0||(row.chance??100)>100)errors.push("Проверь предмет, количество, вес и шанс награды.");
    if(!["WEIGHTED","CHANCE"].includes(r["roll-mode"]??"WEIGHTED")||!integer(r.rolls??1,1,54))errors.push("Проверь способ выбора и число наград.");
    if(r.types!=null&&(typeof r.types!=="object"||Array.isArray(r.types)||Object.entries(r.types).some(([id,w])=>!Object.hasOwn(d["chest-types"]||{},id)||!integer(w,1,10000))))errors.push("Выбери существующие типы сундуков и веса 1–10000.");
    for(const row of Array.isArray(r.table)?r.table:[])errors.push(...hintBookErrors(row));
    if(r.delivery!=="CHEST"&&(Array.isArray(r.table)?r.table:[]).some(row=>row?.book))errors.push("Личные книги-подсказки выдаются через сундук.");
    if(r.delivery==="CHEST"&&!Object.keys(r.types||{}).length&&!r.table?.length)errors.push("Для сундука шага выбери тип или добавь предметы.");
    if((r.delivery==="NONE"||r.delivery!=="CHEST"&&!r.table?.length)&&!r.money&&!r.commands?.length)errors.push("Добавь предметы, деньги или команды награды.");
    return [...new Set(errors)];
  }
  const CONDITION_COMPARISONS={EQ:"Равно",NE:"Не равно",GT:"Больше",GTE:"Не меньше",LT:"Меньше",LTE:"Не больше",CONTAINS:"Содержит",IN:"В списке",EXISTS:"Значение существует"};
  function legacyCondition(n){return{operator:"ALL",rules:[{fact:n.condition==="CHANCE"?"chance":n.condition==="PARTICIPANTS"?"participants":"score",compare:"GTE",value:n.value??1}]};}
  function validateConditions(rule) {
    const errors=[];let count=0;
    const visit=(r,depth)=>{
      if(!r||typeof r!=="object"||Array.isArray(r)||depth>5||++count>64){errors.push("Условия: максимум 5 уровней и 64 правила.");return;}
      if(r.operator){if(!["ALL","ANY","NOT"].includes(r.operator)||!Array.isArray(r.rules)||!r.rules.length||r.rules.length>32||r.operator==="NOT"&&r.rules.length!==1){errors.push("Группа условий должна содержать правила; «Не» — ровно одно.");return;}r.rules.forEach(child=>visit(child,depth+1));return;}
      if(!Object.hasOwn(CONDITION_FACTS,r.fact)||!Object.hasOwn(CONDITION_COMPARISONS,r.compare??"EQ"))errors.push("Условие: выбери показатель и сравнение.");
      if(["permission","variable"].includes(r.fact)&&(!/^[A-Za-z0-9_.:*\-]{1,160}$/.test(r.key||"")||r.key.split('.').some(p=>["__proto__","constructor","prototype"].includes(p))))errors.push("Укажи корректный ключ права или переменной.");
      const scalar=v=>v==null||typeof v==="string"&&v.length<=1024||typeof v==="boolean"||typeof v==="number"&&Number.isFinite(v);
      if(Array.isArray(r.value)?r.value.some(v=>!scalar(v)):!scalar(r.value))errors.push("Значение условия: строка, число, переключатель или список.");
      if(r.fact==="chance"&&(!Number.isFinite(r.value)||r.value<0||r.value>100))errors.push("Случайный шанс: от 0 до 100 процентов.");
      if(["GT","GTE","LT","LTE"].includes(r.compare)&&!Number.isFinite(r.value))errors.push("Для сравнения больше/меньше нужно число.");
      if(r.compare==="IN"&&!Array.isArray(r.value))errors.push("Для «в списке» укажи список значений.");
      if(r.compare!=="EXISTS"&&r.value==null)errors.push("Укажи значение условия.");
    };visit(rule,0);return [...new Set(errors)];
  }
  function ensureScenario(d) {
    if(d.event.type==="ISLAND_WAR")return null;
    if(!graphEnabled(d)){if(d.event.graph)d._previousGraph=clone(d.event.graph);d.event.graph=createGraph(d);}
    for(const n of d.event.graph.nodes||[])if(["CONDITION","WAIT_CONDITION"].includes(n.type)&&!n.conditions)n.conditions=legacyCondition(n);
    return d.event.graph;
  }
  function orderedScenario(d) {
    if(!graphEnabled(d))return null;const graph=d.event.graph,order=[],seen=new Set();let cursor=graph.nodes.find(n=>n.type==="START");
    while(cursor&&!seen.has(cursor.id)) {seen.add(cursor.id);order.push(cursor);if(!["START","GOAL","DELAY","MESSAGE","REWARD","WAIT_CONDITION","SET_VARIABLE","SPAWN_MOBS","SUCCESS"].includes(cursor.type))return null;const edges=graph.edges.filter(e=>e.from===cursor.id);if(cursor.type==="SUCCESS"){if(edges.length)return null;break;}if(edges.length!==1||(edges[0].port??"next")!=="next"||graphPorts(cursor).length!==1)return null;cursor=graph.nodes.find(n=>n.id===edges[0].to);}
    return order.length===graph.nodes.length&&order.at(-1)?.type==="SUCCESS"?order:null;
  }
  function relinkScenario(d,order){d.event.graph.nodes=order;d.event.graph.edges=order.slice(0,-1).map((n,i)=>({from:n.id,to:order[i+1].id,port:"next"}));}
  function goalDefault(type){if(!Object.hasOwn(GOALS,type))throw Error("Неизвестная цель");const amounts={COMPLETE_BEFORE:60,SURVIVE_TIME:60,SPEED_KILL:60,NO_DEATH:1,ALL_MOBS_DEAD:1,REACH_LOCATION:1,USE_PORTAL:1,ENTER_ZONE:1,CUSTOM:1,SCORE_TOP:1,PLAYERS_IN_EVENT:2,CLEAR_WAVES:3,REACH_WAVE:3,DEAL_DAMAGE:100,TAKE_DAMAGE:100,SCORE_POINTS:100};const g={type,amount:amounts[type]??10};const targets={MINE_BLOCK:"STONE",PLACE_BLOCK:"STONE",COLLECT_ITEM:"IRON_INGOT",COLLECT_FROM_CHEST:"IRON_INGOT",COLLECT_FROM_MOB:"ROTTEN_FLESH",CRAFT_ITEM:"CRAFTING_TABLE",USE_ITEM:"ENDER_PEARL",EAT_FOOD:"BREAD",ENCHANT_ITEM:"DIAMOND_PICKAXE",REACH_LOCATION:"@destination",CUSTOM:"task_signal"};if(targets[type])g.target=targets[type];return g;}
  function configureTask(d,n,type){const task=d.event["quest-chain"].find(s=>s["graph-id"]===n.stage);task.message=GOALS[type];task.objectives=[goalDefault(type)];return n;}
  function newScenarioNode(d,type) {
    const graph=ensureScenario(d);if(graph.nodes.length>=128)throw new Error("Максимум 128 шагов.");let index=1;while(graph.nodes.some(n=>n.id==="step_"+index))index++;const id="step_"+index,n={id,type,x:40+(graph.nodes.length%3)*290,y:40+Math.floor(graph.nodes.length/3)*280};
    if(type==="GOAL") {if(d.event["quest-chain"].length>=32)throw Error("Максимум 32 задания.");const task=stage("Выполни задание","TRAVEL_DISTANCE",10);let suffix=1;while(d.event["quest-chain"].some(s=>s["graph-id"]===id+"_task_"+suffix))suffix++;task["graph-id"]=id+"_task_"+suffix;d.event["quest-chain"].push(task);n.stage=task["graph-id"];}
    if(type==="DELAY")n.seconds=5;
    if(type==="SPAWN_MOBS"){n["mob-group"]=d.mobs.length?mobKey(d.mobs[0]):"";n.count=1;n["spawn-mode"]="ONCE";}
    if(type==="SET_VARIABLE"){n["variable-key"]="quest.value";n["variable-operation"]="SET";n["variable-value"]=0;}
    if(["CONDITION","WAIT_CONDITION"].includes(type))n.conditions=legacyCondition({});
    if(type==="MERGE")n.join="ALL";
    if(type==="REWARD")n.reward={delivery:"INVENTORY",recipients:"CURRENT",access:"PERSONAL","location-mode":"PLAYER",rolls:1,"roll-mode":"WEIGHTED",table:[{material:"IRON_INGOT",amount:1,weight:1,chance:100}],money:0,commands:[],types:{}};
    return n;
  }
  function insertScenarioAction(d,anchor,type,after=false){ensureScenario(d);const order=orderedScenario(d);if(!order)throw Error("Для развилок используй схему связей.");const at=order.findIndex(n=>n.id===anchor);if(at<1||order[at].type==="SUCCESS")throw Error("Выбери этап.");const n=newScenarioNode(d,type);if(type==="SPAWN_MOBS"&&!after&&order[at].type==="GOAL"){const goal=d.event["quest-chain"].find(s=>s["graph-id"]===order[at].stage)?.objectives?.find(g=>["KILL_MOBS","KILL_ELITE","KILL_BOSS","SURVIVE_TIME"].includes(g.type));if(goal){const boss=goal.type==="KILL_BOSS",pool=d.mobs.find(m=>!!m.boss===boss&&(!goal.target||m.id.toLowerCase()===goal.target.toLowerCase()));if(pool)n["mob-group"]=mobKey(pool);n.count=goal.type==="SURVIVE_TIME"?6:goal.amount;if(goal.type==="SURVIVE_TIME"){n["spawn-mode"]="REFILL";n["until-node"]=order[at].id;}}}order.splice(at+(after?1:0),0,n);relinkScenario(d,order);return n;}
  function appendScenarioStep(d,type) {ensureScenario(d);const order=orderedScenario(d);if(!order)throw new Error("Развилки сохраняются. Добавь шаг в режиме схемы.");if(!["GOAL","DELAY","MESSAGE","REWARD","WAIT_CONDITION","SET_VARIABLE","SPAWN_MOBS"].includes(type))throw Error("Для развилок используй схему связей.");const node=newScenarioNode(d,type);order.splice(-1,0,node);relinkScenario(d,order);return node;}
  function moveScenarioStep(d,id,delta) {const order=orderedScenario(d);if(!order)throw new Error("В сложной схеме порядок задают связи.");const at=order.findIndex(n=>n.id===id),to=at+delta;if(at<1||to<1||to>=order.length-1)return;[order[at],order[to]]=[order[to],order[at]];relinkScenario(d,order);}
  function removeScenarioStep(d,id) {const graph=d.event.graph,node=graph.nodes.find(n=>n.id===id);if(!node||["START","SUCCESS"].includes(node.type))throw new Error("Старт и итог нельзя удалить из простого сценария.");const order=orderedScenario(d);if(order)relinkScenario(d,order.filter(n=>n.id!==id));else{graph.nodes=graph.nodes.filter(n=>n.id!==id);graph.edges=graph.edges.filter(e=>e.from!==id&&e.to!==id);}if(node.type==="GOAL")d.event["quest-chain"]=d.event["quest-chain"].filter(s=>s["graph-id"]!==node.stage);}
  function copyGraphNode(d,id){const n=d.event.graph.nodes.find(n=>n.id===id);if(!n||["START","SUCCESS"].includes(n.type))throw Error("Выбери задание или действие для копирования.");return {node:clone(n),stage:n.type==="GOAL"?clone(d.event["quest-chain"].find(s=>s["graph-id"]===n.stage)):null};}
  function pasteGraphNode(d,payload){if(!payload?.node||["START","SUCCESS"].includes(payload.node.type)||!Object.hasOwn(GRAPH_TYPES,payload.node.type))throw Error("Нет скопированного действия.");if(payload.node.type==="GOAL"&&!payload.stage)throw Error("У задания отсутствуют настройки.");const n=newScenarioNode(d,payload.node.type),id=n.id,stageId=n.stage;Object.assign(n,clone(payload.node),{id,x:Math.min(100000,(payload.node.x||40)+260),y:Math.min(100000,(payload.node.y||40)+80)});if(stageId){const task=d.event["quest-chain"].find(s=>s["graph-id"]===stageId);Object.assign(task,clone(payload.stage),{"graph-id":stageId});n.stage=stageId;}d.event.graph.nodes.push(n);return n;}
  function duplicateScenarioStep(d,id) {const graph=d.event.graph,original=graph.nodes.find(n=>n.id===id);if(!original||["START","SUCCESS"].includes(original.type))throw new Error("Выбери шаг для копии.");const order=orderedScenario(d),node=newScenarioNode(d,original.type),copy=clone(original),newId=node.id,newStage=node.stage;
    Object.assign(node,copy,{id:newId,x:(original.x||40)+260,y:(original.y||40)+80});if(original.type==="GOAL"){const source=d.event["quest-chain"].find(s=>s["graph-id"]===original.stage),target=d.event["quest-chain"].find(s=>s["graph-id"]===newStage);Object.assign(target,clone(source),{"graph-id":newStage});node.stage=newStage;}
    if(order){order.splice(order.findIndex(n=>n.id===id)+1,0,node);relinkScenario(d,order);}else graph.nodes.push(node);return node;
  }
  const MODIFIERS={"double-damage":"Двойной урон","half-health":"Половина здоровья","speed-boost":"Ускорение","no-regen":"Без восстановления здоровья","double-loot":"Двойная добыча","extra-mobs":"Дополнительные мобы",darkness:"Темнота","slow-mobs":"Замедленные мобы"};
  const EVENT_FIELDS=[
    ["description","Описание для игроков","text",""],
    ["preview.enabled","Предупреждать перед началом","boolean",true],
    ["preview.seconds","Сколько секунд длится предупреждение: -1 — настройки сервера","number",-1,-1,3600],
    ["announcements.enabled","Объявлять о событии","boolean",true],
    ["announcements.warning-seconds","За сколько секунд предупреждать","numbers",[]],
    ["scoring.default-kill","Очки за обычного моба","number",1,0,1000000000],
    ["scoring.boss-kill","Очки за босса","number",5,0,1000000000],
    ["rewards.cooldown-seconds","Перерыв между итоговыми наградами игрока","number",0,0,31536000],
    ["rewards.every-completions","Награждать каждое N-е прохождение","number",1,0,1000000],
    ["rewards.flex-achievement","Достижение FlexAchievements за успех","text",""],
    ["extraction.artifact.material","Предмет артефакта эвакуации","text","NETHER_STAR"],
    ["extraction.artifact.name","Название артефакта","text","Артефакт"],
    ["extraction.artifact.lore","Описание артефакта по строкам","lines",[]],
    ["extraction.artifact.target","ID артефакта для цели","text","artifact"]
  ];
  const SPAWN_FIELDS=[
    ["max-mobs","Лимит живых обычных мобов",20],["scale","Мобов дополнительно за игрока",0],
    ["interval","Пауза между пополнениями, секунд",2],["initial-min","Мобов в начале — минимум",6],["initial-max","Мобов в начале — максимум",14],
    ["cycle-min","Мобов за пополнение — минимум",2],["cycle-max","Мобов за пополнение — максимум",7],
    ["boss-count","Число боссов: 0 — все настроенные",0],["boss-on-start","Босс появляется с начала события",true],
    ["minions-initial-min","Прислужников босса в начале — минимум",5],["minions-initial-max","Прислужников босса в начале — максимум",12],
    ["minions-cycle-min","Прислужников за пополнение — минимум",1],["minions-cycle-max","Прислужников за пополнение — максимум",6]
  ];
  function getPath(root,path){let value=root;for(const key of path.split('.')){if(!value||typeof value!=="object")return undefined;value=value[key];}return value;}
  function setPath(root,path,value){const parts=path.split('.');let at=root;for(const key of parts.slice(0,-1)){if(["__proto__","constructor","prototype"].includes(key))throw Error("Неверный путь");at[key]||={};at=at[key];}at[parts.at(-1)]=value;}
  function validateExtended(d){const errors=[];if(d.event["stage-notification"]!==undefined&&!["DEFAULT","NONE","TITLE","SOUND","BOTH"].includes(d.event["stage-notification"]))errors.push("Сигнал смены задания: DEFAULT / NONE / TITLE / SOUND / BOTH.");if(d.event["scenario-display"]!==undefined&&!["CHAT","PANEL","BOTH"].includes(d.event["scenario-display"]))errors.push("Текст сценария: CHAT / PANEL / BOTH.");if(d.event["navigation-mode"]!==undefined&&!["NONE","COMPASS","HUD"].includes(d.event["navigation-mode"]))errors.push("Навигация: NONE / COMPASS / HUD.");if(d.event["hint-display"]!==undefined&&!["CHAT","JOURNAL","BOTH"].includes(d.event["hint-display"]))errors.push("Подсказки: CHAT / JOURNAL / BOTH.");for(const [path,label,type,fallback,min,max] of EVENT_FIELDS){const value=getPath(d.event,path);if(value===undefined)continue;if(type==="number"&&(!Number.isInteger(value)||value<min||value>max)||type==="boolean"&&typeof value!=="boolean"||type==="text"&&(typeof value!=="string"||value.length>4096)||["numbers","lines"].includes(type)&&(!Array.isArray(value)||value.length>64||value.some(v=>type==="numbers"?!Number.isInteger(v)||v<0||v>604800:typeof v!=="string"||v.length>1024)))errors.push("Проверь: "+label);}
    const sets=[d.event.rewards,d.event.rewards?.participation,...Object.values(d.event.rewards?.top||{})];for(const set of sets)if(set){if(!Number.isFinite(set.money??0)||(set.money??0)<0||(set.money??0)>1e9||!Array.isArray(set.commands||[])||(set.commands||[]).length>128||(set.commands||[]).some(c=>typeof c!=="string"||!c.trim()||c.length>1024||c.includes("\n")))errors.push("Проверь деньги и команды награды.");}for(const map of [d.event.scoring?.mobs,d.event["resource-race"]?.blocks,d.event["resource-race"]?.items])if(map&&(typeof map!=="object"||Array.isArray(map)||Object.keys(map).length>256||Object.values(map).some(v=>!Number.isInteger(v)||v<0||v>1e9)))errors.push("Очки: до 256 правил с целым значением 0–1000000000.");
    for(const settings of [d.boss,d.chests,...Object.values(d["chest-types"]||{}),...(d.event.graph?.nodes||[]).filter(n=>n.reward).map(n=>n.reward)])if(settings&&settings.rolls==null&&(settings["min-rolls"]!==undefined||settings["max-rolls"]!==undefined)){const min=settings["min-rolls"],max=settings["max-rolls"];if(!Number.isInteger(min)||!Number.isInteger(max)||min<0||max>54||min>max)errors.push("Выборы наград: минимум и максимум 0–54 по порядку.");}
    const options=d["arena-options"]||{};if(options["loot-cleanup-delay-seconds"]!==undefined&&(!Number.isInteger(options["loot-cleanup-delay-seconds"])||options["loot-cleanup-delay-seconds"]<0||options["loot-cleanup-delay-seconds"]>86400))errors.push("Уборка сундуков: 0–86400 секунд.");const m=options.modifiers;if(m){if(!["INHERIT","DISABLED","FIXED","RANDOM"].includes(m.mode||"INHERIT"))errors.push("Выбери режим модификаторов.");for(const list of [m.fixed,m.random?.allowed])if(list!==undefined&&(!Array.isArray(list)||list.length>8||list.some(id=>!Object.hasOwn(MODIFIERS,id))))errors.push("Выбери известные модификаторы.");const r=m.random;if(r){if(!Number.isFinite(r.chance??1)||(r.chance??1)<0||(r.chance??1)>1)errors.push("Шанс модификаторов: 0–100%.");const min=r["min-count"]??0,max=r["max-count"]??2;if(!Number.isInteger(min)||!Number.isInteger(max)||min<0||max>8||min>max)errors.push("Проверь минимум и максимум модификаторов.");for(const [id,t] of Object.entries(r.types||{}))if(!Object.hasOwn(MODIFIERS,id)||!Number.isFinite(t.chance??1)||(t.chance??1)<0||(t.chance??1)>1)errors.push("Проверь шанс типа модификатора.");}}
    for(const mob of d.mobs||[]){if(mob["group-id"]!==undefined&&!/^[a-z0-9][a-z0-9_-]{0,31}$/.test(mob["group-id"]))errors.push("ID группы: 1–32 строчных латинских символа, цифры, _ или -.");if(mob["group-name"]!==undefined&&(typeof mob["group-name"]!=="string"||!mob["group-name"].trim()||mob["group-name"].length>128))errors.push("Название группы: 1–128 символов.");if(!Object.hasOwn(SPAWN_MODES,mob["spawn-mode"]||"RANDOM"))errors.push("Выбери известный способ спавна группы.");}for(const mob of d.mobs||[])if(!Number.isInteger(mob.weight??1)||(mob.weight??1)<0||(mob.weight??1)>10000||!Number.isInteger(mob.wave??0)||(mob.wave??0)<0||(mob.wave??0)>10000||mob.name!==undefined&&(typeof mob.name!=="string"||mob.name.length>1024))errors.push("Проверь вес, волну и имя моба.");
    const a=d["arena-settings"]||{};for(const [key,label,fallback] of SPAWN_FIELDS){const value=a[key];if(value===undefined)continue;if(typeof fallback==="boolean"?typeof value!=="boolean":!Number.isInteger(value)||value<0||value>(key==="interval"?3600:10000))errors.push("Проверь: "+label);}for(const [key] of SPAWN_FIELDS)if(key.endsWith("-min")){const max=key.replace(/-min$/,"-max");if((a[key]===undefined)!==(a[max]===undefined)||a[key]>a[max])errors.push("Минимум и максимум спавна задаются вместе и по порядку.");}return errors;
  }

  const PORTAL_TYPES={ENTRY:"Дополнительный вход",EXIT:"Дополнительный выход",INTERMEDIATE:"Переход внутри арены",DYNAMIC:"Вход в случайной позиции"};
  const PORTAL_FIELDS=[["trigger-radius","Радиус срабатывания портала","number",1.5,.25,32],["particle","Частицы портала","text","PORTAL"],["preview-seconds","Предпросмотр портала, секунд","number",10,0,3600],["preview-title","Заголовок предпросмотра","text",""],["preview-subtitle","Подзаголовок предпросмотра","text",""],["preview-sound","Звук предпросмотра","text","BLOCK_NOTE_BLOCK_PLING"],["preview-sound-volume","Громкость звука","number",1,0,10],["preview-sound-pitch","Высота звука","number",1,0,2]];
  function spatialPoints(d){const points=[],options=d["arena-options"]||{};for(const m of d.mobs||[])for(let i=1;i<=Math.max(0,Math.min(8,Number(m["extra-spawns"])||0));i++)points.push({key:"mob_"+mobKey(m)+"_extra_"+i,label:mobLabel(m)+" — точка "+(i+1)+" из "+(1+(m["extra-spawns"]||0))});for(const p of (Array.isArray(options["control-points"])?options["control-points"]:[]).slice(0,16).filter(p=>p&&typeof p==="object"))points.push({key:"control_"+p.id,label:"Точка удержания: "+p.id});for(const p of (Array.isArray(options.portals)?options.portals:[]).slice(0,16).filter(p=>p&&typeof p==="object")){for(let i=1;i<=Math.max(1,Math.min(16,Number(p.positions)||1));i++)points.push({key:(["ENTRY","DYNAMIC"].includes(p.type||"ENTRY")?"entry_custom_":"portal_")+p.id+"_"+i,label:"Портал "+p.id+" · позиция "+i});if(p.destination==="POINT")points.push({key:(p.type==="EXIT"?"entry_destination_":"destination_")+p.id,label:"Назначение портала "+p.id});}return points;}
  function validateSpatial(d){const errors=[],spawnKeys=new Set();for(const m of d.mobs||[]){const extra=m["extra-spawns"]??0;if(!Number.isInteger(extra)||extra<0||extra>8)continue;for(let i=0;i<=extra;i++){const key=("mob_"+mobKey(m)+(i?"_extra_"+i:"")).toLowerCase();if(spawnKeys.has(key))errors.push("Имена позиций разных групп совпадают. Измени ID группы.");spawnKeys.add(key);}}const options=d["arena-options"]||{},id=s=>/^[a-z0-9][a-z0-9_-]{0,31}$/.test(s||"");for(const [key] of Object.entries(options))if(!["modifiers","loot-cleanup-delay-seconds","entry-portal","exit-portal","portals","control-points"].includes(key))errors.push("Неизвестный параметр арены: "+key);
    for(const m of d.mobs||[])if(!Number.isInteger(m["extra-spawns"]??0)||(m["extra-spawns"]??0)<0||(m["extra-spawns"]??0)>8)errors.push("Дополнительные спавны: 0–8.");
    for(const key of ["portals","control-points"]){const list=options[key]||[];if(!Array.isArray(list)||list.length>16){errors.push(key+": список до 16 точек.");continue;}const seen=new Set();for(const p of list){if(!p||!id(p.id)||seen.has(p.id))errors.push("Укажи уникальный ID портала или точки.");seen.add(p?.id);if(key==="portals"){if(!["ENTRY","EXIT","INTERMEDIATE","DYNAMIC"].includes(p.type||"ENTRY")||!["ARRIVAL","RETURN","POINT"].includes(p.destination||"ARRIVAL"))errors.push("Проверь тип и назначение портала.");if(!Number.isInteger(p.positions??1)||(p.positions??1)<1||(p.positions??1)>(p.type==="DYNAMIC"?16:1))errors.push("Позиции портала: 1; динамического — 1–16.");}else if(p.id==="main"||!Number.isFinite(p.radius??4)||(p.radius??4)<1||(p.radius??4)>256)errors.push("Радиус удержания: 1–256.");}}
    for(const [key,p] of [["entry-portal",options["entry-portal"]],["exit-portal",options["exit-portal"]]])if(p!=null&&(typeof p!=="object"||Array.isArray(p)||Object.keys(p).some(key=>!PORTAL_FIELDS.some(f=>f[0]===key))))errors.push("Основной портал: только параметры срабатывания и оформления; координаты отмечаются в игре.");
    for(const p of [options["entry-portal"],options["exit-portal"],...(Array.isArray(options.portals)?options.portals:[])].filter(Boolean))for(const [key,label,type,fallback,min,max] of PORTAL_FIELDS)if(p[key]!==undefined&&(type==="number"?(!Number.isFinite(p[key])||p[key]<min||p[key]>max||key==="preview-seconds"&&!Number.isInteger(p[key])):typeof p[key]!=="string"||p[key].length>1024))errors.push("Проверь: "+label);return errors;
  }

  function puzzleErrors(raw){const errors=[];if(raw==null)return errors;if(typeof raw!=="object"||Array.isArray(raw)||Object.keys(raw).length>32)return ["Головоломки: раздел до 32 записей."];
    for(const [id,p] of Object.entries(raw)){if(!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(id)||!p||typeof p!=="object"||Array.isArray(p)){errors.push("Проверь ID головоломки.");continue;}
      if(typeof p.question!=="string"||!p.question.trim()||p.question.length>500)errors.push(id+": вопрос до 500 символов.");
      if(!Array.isArray(p.answers)||!p.answers.length||p.answers.length>16||p.answers.some(a=>typeof a!=="string"||!a.trim()||a.length>128))errors.push(id+": 1–16 допустимых ответов, до 128 символов.");
      for(const [key,max] of [["hint",1000],["success-message",256],["wrong-message",256]])if(p[key]!=null&&(typeof p[key]!=="string"||p[key].length>max))errors.push(id+": проверь текст "+key);
      if(!Number.isInteger(p["cooldown-seconds"]??5)||(p["cooldown-seconds"]??5)<1||(p["cooldown-seconds"]??5)>60)errors.push(id+": пауза ответа 1–60 секунд.");
    }return errors;
  }
  function hasHintBook(value){if(!value||typeof value!=="object")return false;if(value.book&&typeof value.book==="object")return true;return Object.values(value).some(v=>hasHintBook(v));}
  function bookIdUsed(value,id){if(!value||typeof value!=="object")return false;if(value.book?.id===id)return true;return Object.values(value).some(v=>bookIdUsed(v,id));}
  function nextHintBookId(d){let n=1;while(bookIdUsed(d,"hint_"+n))n++;return "hint_"+n;}
  function hintBook(id="hint_1") {return {id,title:"Забытый журнал",author:"Неизвестный автор",repeat:"RUN",pages:["{player}, найди следующую подсказку на этой локации."]};}
  function hintBookErrors(row){
    const b=row?.book;if(b==null)return [];const errors=[];
    if(row.material!=="WRITTEN_BOOK"||(row.amount??1)!==1)errors.push("Книга-подсказка: WRITTEN_BOOK, количество 1.");
    if(!b||typeof b!=="object"||Array.isArray(b)||!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(b.id||""))errors.push("Укажи ID книги: латиница, цифры, _ и -.");
    if(typeof b?.title!=="string"||!b.title.trim()||b.title.length>32||typeof b?.author!=="string"||!b.author.trim()||b.author.length>64)errors.push("Название книги: 1–32 символа, автор: 1–64.");
    if(!["PLAYTHROUGH","RUN","FOREVER"].includes(b?.repeat??"RUN"))errors.push("Выбери правило повторной выдачи книги.");
    if(!Array.isArray(b?.pages)||!b.pages.length||b.pages.length>50||b.pages.some(p=>typeof p!=="string"||p.length>2048))errors.push("Книга: 1–50 страниц, до 2048 символов на страницу.");return errors;
  }
  function addHintChest(d){extend(d);if(!hasArena(d))throw Error("Сначала выбери арену.");
    if(Object.keys(d["chest-types"]).length>=32||(d.chests.placements||[]).length>=64)throw Error("Достигнут лимит типов или точек сундуков.");
    if(d.chests.enabled&&d.chests.mode==="DYNAMIC")throw Error("Для случайных сундуков добавь книгу в тип сундука либо используй награду этапа в отмеченной точке.");
    let n=1;while(bookIdUsed(d,"hint_"+n)||d["chest-types"]["hint_"+n]||(d.chests.placements||[]).some(p=>p.id==="hint_"+n))n++;const id="hint_"+n;
    d["chest-types"][id]={name:"Сундук с подсказкой "+n,visual:"VANILLA","roll-mode":"CHANCE",rolls:1,table:[{material:"WRITTEN_BOOK",amount:1,chance:100,weight:1,book:hintBook(id)}],rewards:{money:0,commands:[]}};
    const mode=d.chests.enabled?d.chests.mode:"POINTS";d.chests.enabled=true;d.chests.mode=mode;d.chests.placements||=[];d.chests.placements.push({id,type:id});return id;
  }

  const api = { puzzleErrors, nextHintBookId, hintBook, hintBookErrors, addHintChest, explicitSpawns, insertScenarioAction, SPAWN_MODES, mobKey, mobLabel, newGroupId, bundleVersion, goalDefault, configureTask, PORTAL_TYPES, PORTAL_FIELDS, spatialPoints, validateSpatial, MODIFIERS, EVENT_FIELDS, SPAWN_FIELDS, getPath, setPath, validateExtended, CONDITION_FACTS, CONDITION_COMPARISONS, legacyCondition, validateConditions, validateStepReward, ensureScenario, orderedScenario, newScenarioNode, appendScenarioStep, moveScenarioStep, removeScenarioStep, duplicateScenarioStep, copyGraphNode, pasteGraphNode, GRAPH_TYPES, graphJoin, graphPorts, graphEnabled, ensureStageIds, createGraph, validateGraph, TYPES, GOALS, GLOBAL_GOALS, TEMPLATES, clone, stage, uniqueId, create, requirements, validate, bundle, parse, archive, extend, pointKey, SPAWNING, mobMechanic, controlEnabled, ITEM_GOALS, TOOLS, ENCHANTMENTS, MOB_NAMES, BLOCK_NAMES, stageRule, hasArena, changeScope, changeType };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  root.RiftEditor = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
