from pathlib import Path
import json,zipfile
root=Path(__file__).resolve().parents[2]
source=root/'assets/catalog-models/models-pack'
meta=json.loads((source/'pack.mcmeta').read_text(encoding='utf-8'))
meta['pack']['description']='VoidRift | Fantasy chests and wooden cargo crates'
(source/'pack.mcmeta').write_text(json.dumps(meta,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
out=root/'src/main/resources/models-resourcepack.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
    for path in sorted(source.rglob('*')):
        if path.is_file():z.write(path,path.relative_to(source).as_posix())
with zipfile.ZipFile(out) as z:
    for part in ['body','lid']:
        definition=json.loads(z.read('assets/sopcustomblocks/items/chests/fantasy/'+part+'.json'))
        model=definition['model']['model'].replace(':','/models/')+'.json'
        assert 'assets/'+model in z.namelist(),model
    # Chest block geometry remains owned by SCB; VoidRift owns only its journal/HUD UI.
    assert all(not name.startswith('assets/voidrift/models/') for name in z.namelist())
print('PASS: VoidRift model pack:',out)
