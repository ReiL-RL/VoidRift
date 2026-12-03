const fs=require('node:fs');
const C=require('../src/main/resources/editor/core.js');
const names=JSON.parse(fs.readFileSync('assets/wizard_minecraft_names.json','utf8'));
fs.mkdirSync('src/main/resources/wizard',{recursive:true});
fs.writeFileSync('src/main/resources/wizard/catalog.json',JSON.stringify({
 "graph-types":C.GRAPH_TYPES,"condition-facts":C.CONDITION_FACTS,"condition-comparisons":C.CONDITION_COMPARISONS,
 "event-fields":C.EVENT_FIELDS.map(fields=>({fields})),
 modifiers:C.MODIFIERS,
 "portal-fields":C.PORTAL_FIELDS.map(fields=>({fields})),
 "goal-defaults":Object.fromEntries(Object.keys(C.GOALS).map(k=>[k,C.goalDefault(k)])),
 "portal-types":C.PORTAL_TYPES,"spawn-fields":C.SPAWN_FIELDS.map(fields=>({fields})),
 types:C.TYPES,goals:C.GOALS,spawning:C.SPAWNING,tools:Object.fromEntries(Object.entries(C.TOOLS).map(([k,v])=>[k||'ANY',v])),enchantments:{...names.enchantments,_OTHER:C.ENCHANTMENTS._OTHER},
 mobs:{...C.MOB_NAMES,...names.mobs},items:names.items,blocks:{...C.BLOCK_NAMES,...names.items},globalGoals:C.GLOBAL_GOALS,itemGoals:C.ITEM_GOALS,
 templates:C.TEMPLATES.map(t=>({name:t[3],description:t[4],draft:C.create(t[0],[])}))
},null,2)+'\n');
