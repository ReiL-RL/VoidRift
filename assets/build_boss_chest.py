"""Original Minecraft cuboid model, pixel textures and a preview from the same geometry."""
from pathlib import Path
import json, math, random, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageFont

ROOT=Path(__file__).resolve().parents[1]
PACK=ROOT/'assets/boss-chest-pack'
OUT=ROOT/'assets/previews'
OUT.mkdir(parents=True,exist_ok=True)
def write(path,data):
    p=PACK/path;p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')

palette={'wood':(116,64,31),'iron':(28,29,36),'gold':(189,137,56),'inner':(25,15,12),'rune':(90,45,142),'gem':(156,73,239)}
for name,base in palette.items():
    rng=random.Random('voidrift:'+name);im=Image.new('RGB',(32,32));d=ImageDraw.Draw(im)
    for y in range(32):
        for x in range(32):
            noise=rng.randrange(-7,8)
            edge=16 if x<2 or y<2 else -18 if x>29 or y>29 else 0
            grain=(x//8%2)*7 if name=='wood' else 0
            im.putpixel((x,y),tuple(max(0,min(255,c+noise+edge+grain)) for c in base))
    if name=='wood':
        for x in [0,8,16,24]:
            d.line((x,0,x,31),fill=(59,31,15));d.line((x+2,7,x+2,21),fill=(153,88,43))
        d.arc((10,8,21,24),20,305,fill=(76,39,19),width=1)
    if name=='gold':
        d.line((2,2,29,2),fill=(255,220,141));d.line((2,3,2,29),fill=(235,188,100))
        for x,y in [(5,5),(26,5),(5,26),(26,26)]:d.rectangle((x,y,x+1,y+1),fill=(255,226,150))
    if name=='rune':
        d.line([(6,25),(11,6),(16,22),(22,7),(26,25)],fill=(215,149,255),width=2)
        d.line((5,16,27,16),fill=(244,202,255),width=1)
    if name=='gem':
        d.polygon([(16,0),(31,16),(16,31),(0,16)],fill=(173,76,249))
        d.polygon([(16,2),(5,16),(16,25),(11,15)],fill=(236,173,255))
        d.polygon([(16,2),(28,16),(16,29),(21,15)],fill=(105,39,177))
        d.line([(16,4),(9,14),(12,17)],fill=(255,229,255),width=2)
    p=PACK/'assets/voidrift/textures/block/boss_chest'/f'{name}.png';p.parent.mkdir(parents=True,exist_ok=True);im.save(p)
    old=PACK/'assets/voidrift/textures/boss_chest'/f'{name}.png'
    if old.exists():old.unlink()

def box(a,b,t,axis=None,angle=0):
    e={'from':a,'to':b,'faces':{f:{'texture':'#'+t,'uv':[0,0,16,16]} for f in ['north','south','east','west','up','down']}}
    if axis:e['rotation']={'origin':[(x+y)/2 for x,y in zip(a,b)],'axis':axis,'angle':angle,'rescale':False}
    return e
def endcap_uv(element,y0,y1,z0,z1):
    a,b=element['from'],element['to'];v0=16*(y1-b[1])/(y1-y0);v1=16*(y1-a[1])/(y1-y0)
    for face in ['west','east']:
        u0=16*(a[2]-z0)/(z1-z0);u1=16*(b[2]-z0)/(z1-z0)
        if face=='east':u0,u1=16-u1,16-u0
        element['faces'][face]['uv']=[round(max(0,min(16,v)),6) for v in [u0,v0,u1,v1]]
body=[]
def b(a,z,t,axis=None,angle=0):body.append(box(a,z,t,axis,angle))
b([1,1,1],[15,2.4,15],'iron');b([2,2.4,2],[14,3,14],'inner')
for a,z in [([1,2,1],[2,10,15]),([14,2,1],[15,10,15]),([2,2,1],[14,10,2]),([2,2,14],[14,10,15])]:b(a,z,'wood')
for x in [1,13.7]:
    for z in [1,13.7]:
        b([x-.4,0,z-.4],[x+1.7,2,z+1.7],'gold')
        b([x,2,z],[x+1.3,10,z+1.3],'iron')
        for y in [2,8.5]:b([x-.15,y,z-.15],[x+1.45,y+.6,z+1.45],'gold')
for x in [3.1,11.9]:
    b([x,1.8,.7],[x+1,9.7,2.1],'gold');b([x,1.8,13.9],[x+1,9.7,15.3],'gold')
for a,z in [([.8,9.3,.8],[15.2,10.05,2]),([.8,9.3,14],[15.2,10.05,15.2]),([.8,9.3,2],[2,10.05,14]),([14,9.3,2],[15.2,10.05,14])]:b(a,z,'gold')
# A dark recess preserves a readable opening without a solid cube filling the chest.
b([2.1,3,2.1],[13.9,3.2,13.9],'inner')
for x in [.2,15.2]:
    # Pixel-rounded hanging handles: a single extruded ring, not overlapping bars.
    b([x-.05,7.2,7.15],[x+.65,8.35,8.85],'iron')
    b([x-.1,7.6,7.55],[x+.7,8.0,8.45],'gold')
    step=.275
    for row in range(16):
        y=3.35+row*step;inside=[]
        for col in range(16):
            z=5.8+col*step;r=math.hypot(y+step/2-5.55,z+step/2-8)
            inside.append(1.48<r<2.2)
        start=None
        for col in range(17):
            filled=col<16 and inside[col]
            if filled and start is None:start=col
            if not filled and start is not None:
                b([x,y,5.8+start*step],[x+.55,y+step,5.8+col*step],'gold');endcap_uv(body[-1],3.35,7.75,5.8,10.2);start=None
b([5.7,4.5,.4],[10.3,8.8,1.2],'iron')
b([6,5,.15],[10,8.8,.75],'gold','z',45)
b([6.7,5.7,-.05],[9.3,8.3,.6],'gem','z',45)
for x in [4.1,10.9]:b([x,6.8,.6],[x+1,7.4,1.1],'gold','z',45 if x<8 else -45)

lid=[]
def l(a,z,t,axis=None,angle=0):lid.append(box(a,z,t,axis,angle))
# A hollow perimeter instead of a solid plate: the rounded underside remains visible.
for a,z in [([.8,10.15,.8],[15.2,10.9,1.8]),([.8,10.15,14.2],[15.2,10.9,15.2]),([.8,10.15,1.8],[1.9,10.9,14.2]),([14.1,10.15,1.8],[15.2,10.9,14.2])]:l(a,z,'gold')
def arch_strip(x0,x1,texture,thickness,radius=6):
    points=[(10.6+radius*math.sin(i*math.pi/4),8-radius*math.cos(i*math.pi/4)) for i in range(5)]
    for i,((y0,z0),(y1,z1)) in enumerate(zip(points,points[1:])):
        cy,cz=(y0+y1)/2,(z0+z1)/2;length=math.hypot(y1-y0,z1-z0)
        slope=round(math.degrees(math.atan2(y1-y0,z1-z0))/22.5)*22.5
        offset=(i-1.5)*.035 if texture!='wood' else 0
        if abs(slope)<=45:a=[x0+offset,cy-thickness/2,cz-length/2];b=[x1+offset,cy+thickness/2,cz+length/2];angle=-slope
        else:a=[x0+offset,cy-length/2,cz-thickness/2];b=[x1+offset,cy+length/2,cz+thickness/2];angle=math.copysign(90-abs(slope),slope)
        element=box(a,b,texture,'x',angle)
        if texture=='wood':
            # Separate side caps sit slightly inset; no coplanar panel end faces.
            element['faces'].pop('east');element['faces'].pop('west')
        lid.append(element)
arch_strip(1.2,14.8,'wood',.5)
for x in [1.0,7.35,13.7]:
    arch_strip(x,x+1.3,'gold',.9)
    for theta in [math.pi/4,math.pi/2,3*math.pi/4]:
        y,z=10.6+6.45*math.sin(theta),8-6.45*math.cos(theta)
        l([x-.15,y-.225,z-.6],[x+1.45,y+.225,z+.6],'gold','x',round(math.degrees(theta)-90))
        y,z=10.6+6.8*math.sin(theta),8-6.8*math.cos(theta)
        l([x+.43,y-.12,z-.2],[x+.87,y+.12,z+.2],'iron','x',round(math.degrees(theta)-90))
arch_strip(7.78,8.22,'rune',1.0)
# Recessed curved wooden lining, separated from the exterior shell by real depth.
arch_strip(1.95,14.05,'inner',.24,5.35)
for x in [2.05,7.77,13.55]:arch_strip(x,x+.4,'gold',.28,5.02)
for z in [1.85,13.45]:l([1.95,10.4,z],[14.05,10.85,z+.7],'wood')
# Brown wooden end caps follow the curve, inset from the metal and curved panels.
for x in [1.24,14.16]:
    for row in range(48):
        y0=10.6+row*.125;y1=y0+.125;extent=math.sqrt(max(0,36-(y1-10.6)**2))
        if extent>.01:
            l([x,y0,8-extent],[x+.6,y1,8+extent],'wood');endcap_uv(lid[-1],10.6,16.6,2,14)
l([5.6,16.6,6.3],[10.4,17.1,9.7],'gold')
l([6.4,17.1,6.9],[9.6,18.0,9.1],'gem','y',45)
for x in [1.5,12.9]:l([x,10.1,14.6],[x+1.6,11.6,15.5],'iron')
l([7,9.1,.45],[9,11.1,1.2],'gold')

def visible_surfaces(elements):
    """Union axis-aligned boxes, retaining only visible, non-overlapping face rectangles.

    Exact coplanar intersections shimmer in the depth buffer. Material priority
    resolves coincident exterior faces; touching/intersecting interior faces go away.
    """
    result=[];priority={'inner':0,'wood':1,'iron':2,'rune':3,'gold':4,'gem':5}
    directions={'north':(2,-1,0,1),'south':(2,1,0,1),'west':(0,-1,2,1),'east':(0,1,2,1),'up':(1,1,0,2),'down':(1,-1,0,2)}
    for index,e in enumerate(elements):
        if 'rotation' in e:result.append(e);continue
        a,b=e['from'],e['to']
        for face,(axis,sign,u,v) in directions.items():
            plane=a[axis] if sign<0 else b[axis];covers=[];xs={a[u],b[u]};ys={a[v],b[v]}
            rank=(priority[e['faces'][face]['texture'][1:]],index)
            for other_index,other in enumerate(elements):
                if other_index==index or 'rotation' in other:continue
                lo,hi=other['from'],other['to'];sample=plane+sign*1e-5
                inside=lo[axis]+1e-7<sample<hi[axis]-1e-7
                coincident=abs((lo[axis] if sign<0 else hi[axis])-plane)<1e-7
                other_rank=(priority[other['faces'][face]['texture'][1:]],other_index)
                if not inside and not(coincident and other_rank>rank):continue
                x0,x1=max(a[u],lo[u]),min(b[u],hi[u]);y0,y1=max(a[v],lo[v]),min(b[v],hi[v])
                if x1-x0<=1e-7 or y1-y0<=1e-7:continue
                covers.append((x0,x1,y0,y1));xs.update([x0,x1]);ys.update([y0,y1])
            xs,ys=sorted(xs),sorted(ys);runs={};rectangles=[]
            for j in range(len(ys)-1):
                row=[];start=None
                for i in range(len(xs)-1):
                    x=(xs[i]+xs[i+1])/2;y=(ys[j]+ys[j+1])/2
                    visible=not any(x0-1e-7<x<x1+1e-7 and y0-1e-7<y<y1+1e-7 for x0,x1,y0,y1 in covers)
                    if visible and start is None:start=i
                    if start is not None and (not visible or i==len(xs)-2):
                        end=i if not visible else i+1;row.append((start,end));start=None
                next_runs={}
                for run in row:
                    rectangle=runs.pop(run,None)
                    if rectangle is None:rectangle=[xs[run[0]],xs[run[1]],ys[j],ys[j+1]]
                    else:rectangle[3]=ys[j+1]
                    next_runs[run]=rectangle
                rectangles.extend(runs.values());runs=next_runs
            rectangles.extend(runs.values())
            for x0,x1,y0,y1 in rectangles:
                start=list(a);end=list(b);start[axis]=end[axis]=plane;start[u]=x0;end[u]=x1;start[v]=y0;end[v]=y1
                fu0,fu1=(x0-a[u])/(b[u]-a[u]),(x1-a[u])/(b[u]-a[u]);fv0,fv1=(y0-a[v])/(b[v]-a[v]),(y1-a[v])/(b[v]-a[v])
                if face in ['north','east']:fu0,fu1=1-fu1,1-fu0
                if face not in ['up']:fv0,fv1=1-fv1,1-fv0
                old=e['faces'][face]['uv'];du,dv=old[2]-old[0],old[3]-old[1]
                uv=[round(old[0]+du*fu0,6),round(old[1]+dv*fv0,6),round(old[0]+du*fu1,6),round(old[1]+dv*fv1,6)]
                result.append({'from':start,'to':end,'faces':{face:{'texture':e['faces'][face]['texture'],'uv':uv}}})
    return result

body=visible_surfaces(body);lid=visible_surfaces(lid)
textures={k:'voidrift:block/boss_chest/'+k for k in palette}
# ItemDisplay's renderer adds Y=180 degrees before the item transform. Cancel it
# here so body and lid share the same world axes and the lid rotates at its hinge.
def model(elements):return {'credit':'VoidRift / original fantasy boss chest','ambientocclusion':True,'textures':{'particle':textures['wood'],**textures},'display':{'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[1.45,1,1]}},'elements':elements}
write(Path('assets/voidrift/models/boss_chest/body.json'),model(body))
# ItemDisplay rotates this part at its hinge: Minecraft model origin is (8,8,8).
lid_model=json.loads(json.dumps(lid))
for e in lid_model:
    for key in ['from','to']:
        e[key][1]-=2;e[key][2]-=7
    if 'rotation' in e:e['rotation']['origin'][1]-=2;e['rotation']['origin'][2]-=7
write(Path('assets/voidrift/models/boss_chest/lid.json'),model(lid_model))
for part in ['body','lid']:
    write(Path(f'assets/voidrift/items/boss_chest/{part}.json'),{'model':{'type':'minecraft:model','model':'voidrift:boss_chest/'+part}})
write(Path('pack.mcmeta'),{'pack':{'pack_format':75,'min_format':[75,0],'max_format':[75,0],'description':'VoidRift | Fantasy boss chest'}})

# Preview the exact cuboids and textures, including the actual 100-degree hinge rotation.
def render(opened,offset,canvas,scale=20):
    yaw=.58;pitch=.47
    right=np.array([math.cos(yaw),0,math.sin(yaw)])
    up=np.array([-math.sin(yaw)*math.sin(pitch),math.cos(pitch),math.cos(yaw)*math.sin(pitch)])
    camera=np.cross(right,up)
    camera=-camera if camera[2]>0 else camera
    faces={'north':[0,1,2,3],'south':[4,7,6,5],'west':[0,3,7,4],'east':[1,5,6,2],'up':[3,2,6,7],'down':[0,4,5,1]}
    polygons=[]
    for is_lid,elements in [(False,body),(True,lid)]:
        for e in elements:
            x,y,z=e['from'];X,Y,Z=e['to'];verts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]],dtype=float)
            if 'rotation' in e:
                r=e['rotation'];a=math.radians(r['angle']);i={'x':0,'y':1,'z':2}[r['axis']];j,k=(i+1)%3,(i+2)%3;rot=np.eye(3);rot[j,j]=rot[k,k]=math.cos(a);rot[j,k]=-math.sin(a);rot[k,j]=math.sin(a);o=np.array(r['origin']);verts=(verts-o)@rot.T+o
            verts[:,0]=8+(verts[:,0]-8)*1.45
            if is_lid and opened:
                a=math.radians(100*opened);rot=np.array([[1,0,0],[0,math.cos(a),-math.sin(a)],[0,math.sin(a),math.cos(a)]]);o=np.array([8,10,15]);verts=(verts-o)@rot.T+o
            for name,ids in faces.items():
                if name not in e['faces']:continue
                p=verts[ids];normal=-np.cross(p[1]-p[0],p[2]-p[0]);normal/=np.linalg.norm(normal)
                if normal@camera<0:continue
                q=np.array([[v@right*scale+offset[0],-v@up*scale+offset[1]] for v in p]);depth=float(p.mean(axis=0)@camera)
                u0,v0,u1,v1=[n*2 for n in e['faces'][name]['uv']]
                if name in ['north','east']:uv=[(u1,v1),(u0,v1),(u0,v0),(u1,v0)]
                elif name in ['south','west','down']:uv=[(u0,v1),(u0,v0),(u1,v0),(u1,v1)]
                else:uv=[(u0,v0),(u1,v0),(u1,v1),(u0,v1)]
                polygons.append((depth,q,e['faces'][name]['texture'][1:],.65+.35*max(0,normal@np.array([-.3,.8,-.5])),uv))
    for _,q,tex,light,uv in sorted(polygons,key=lambda f:f[0]):
        x0,y0=np.floor(q.min(axis=0)).astype(int);x1,y1=np.ceil(q.max(axis=0)).astype(int)
        x0=max(0,x0);y0=max(0,y0);x1=min(canvas.width,x1);y1=min(canvas.height,y1)
        if x1<=x0 or y1<=y0:continue
        local=q-[x0,y0];src=np.array(uv);A=[];B=[]
        for (x,y),(u,v) in zip(local,src):A.extend([[x,y,1,0,0,0,-u*x,-u*y],[0,0,0,x,y,1,-v*x,-v*y]]);B.extend([u,v])
        try:coef=np.linalg.solve(A,B)
        except np.linalg.LinAlgError:continue
        image=ImageEnhance.Brightness(Image.open(PACK/f'assets/voidrift/textures/block/boss_chest/{tex}.png')).enhance(light).transform((x1-x0,y1-y0),Image.Transform.PERSPECTIVE,coef,Image.Resampling.NEAREST)
        mask=Image.new('L',image.size);ImageDraw.Draw(mask).polygon([tuple(x) for x in local],fill=255);canvas.paste(image,(x0,y0),mask)

canvas=Image.new('RGB',(1280,720),(15,17,27));draw=ImageDraw.Draw(canvas)
font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',27);small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',18)
draw.text((55,35),'VOIDRIFT / BOSS RELIQUARY',font=font,fill=(229,194,118))
draw.text((55,80),'Original model • hinged lid • purple crystal • dark wood and gold',font=small,fill=(156,162,183))
render(False,(130,475),canvas,17);render(True,(765,520),canvas,15)
draw.text((170,610),'CLOSED',font=small,fill=(193,166,110));draw.text((820,610),'OPEN / 100°',font=small,fill=(193,166,110))
canvas.save(OUT/'boss-chest.png');canvas.resize((128,72)).save(PACK/'pack.png')
frames=[]
for p in [0]*5+[i/7 for i in range(1,8)]+[1]*6+[i/7 for i in range(6,-1,-1)]:
    frame=Image.new('RGB',(640,520),(15,17,27))
    render(1-(1-p)**3,(155,440),frame,14)
    frames.append(frame)
frames[0].save(OUT/'boss-chest-opening.gif',save_all=True,append_images=frames[1:],duration=90,loop=0)
zip_path=ROOT/'src/main/resources/boss-chest-pack.zip'
with zipfile.ZipFile(zip_path,'w',zipfile.ZIP_DEFLATED) as z:
    for p in sorted(PACK.rglob('*')):
        if p.is_file():z.write(p,p.relative_to(PACK).as_posix())
print(zip_path)
print(OUT/'boss-chest.png')
