import numpy as np
from PIL import Image, ImageFilter, ImageDraw
N=1024
rng=np.random.default_rng(7)
yy,xx=np.mgrid[0:N,0:N].astype(np.float32)
# --- background: deep space, a soft nebula, stars, a planet's lit limb below
cx,cy=N*0.5,N*0.42
r=np.sqrt((xx-cx)**2+(yy-cy)**2)/N
bg=np.zeros((N,N,3),np.float32)
top=np.array([0.055,0.085,0.20]); edge=np.array([0.010,0.014,0.040])
k=np.clip(r/0.75,0,1)[...,None]
bg[:]=top*(1-k)+edge*k
def blob(x,y,s,col,amt):
    g=np.exp(-(((xx-x)**2+(yy-y)**2)/(2*(s*N)**2)))[...,None]
    return g*np.array(col)*amt
bg+=blob(N*0.25,N*0.28,0.16,[0.35,0.15,0.55],0.35)
bg+=blob(N*0.78,N*0.22,0.13,[0.10,0.35,0.55],0.30)
bg+=blob(N*0.60,N*0.45,0.20,[0.20,0.12,0.45],0.18)
# stars
st=np.zeros((N,N),np.float32)
for _ in range(260):
    x,y=rng.integers(0,N,2); b=rng.random()**3
    st[y,x]=0.4+1.6*b
img_st=Image.fromarray((np.clip(st,0,1)*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.1))
s2=np.asarray(img_st).astype(np.float32)/255*2.2
bg+=s2[...,None]*np.array([0.9,0.95,1.0])
# planet: big disc below, dark ocean blue, lit rim and atmosphere glow along its top edge
pcx,pcy,pr=N*0.62,N*1.62,N*0.86
d=np.sqrt((xx-pcx)**2+(yy-pcy)**2)
inside=(d<pr)
shade=np.clip((pr-d)/(N*0.30),0,1)
planet=np.dstack([0.02+0.05*(1-shade),0.06+0.14*(1-shade),0.14+0.30*(1-shade)])
# light from upper left: brighter on that side
lit=np.clip(((pcx-xx)/pr*0.7+0.55),0,1)[...,None]
planet=planet*(0.55+0.9*lit)
bg=np.where(inside[...,None],planet,bg)
rim=np.exp(-((d-pr)/(N*0.010))**2)[...,None]*np.array([0.45,0.85,1.0])*(0.4+1.2*lit)
atmo=np.exp(-np.clip(d-pr,0,None)/(N*0.035))[...,None]*(~inside)[...,None]*np.array([0.15,0.45,0.95])*0.55*(0.3+lit)
bg+=rim+atmo
bgi=Image.fromarray((np.clip(bg,0,1)**(1/1.0)*255).astype(np.uint8))
# --- foreground: the ship, centred, with soft engine glows
ship=Image.open('/tmp/ws41/icon/cut2.png')
a=np.asarray(ship)[...,3]
ys,xs=np.nonzero(a>40); x0,x1,y0,y1=xs.min(),xs.max(),ys.min(),ys.max()
pad=10
ship=ship.crop((x0-pad,y0-pad,x1+pad,y1+pad))
want=int(N*0.64)
sc=want/ship.width
ship=ship.resize((want,int(ship.height*sc)),Image.LANCZOS)
_s=np.asarray(ship).astype(np.float32); _s[...,:3]=np.clip(_s[...,:3]*1.22,0,255); ship=Image.fromarray(_s.astype(np.uint8),'RGBA')
fg=Image.new('RGBA',(N,N),(0,0,0,0))
ox=(N-ship.width)//2; oy=int(N*0.47-ship.height/2)
nozzles=[(687,550,1.0),(683,656,1.0),(176,438,0.8),(186,525,0.8)]
glow=np.zeros((N,N,3),np.float32)
for (nx,ny,w) in nozzles:
    gx=(nx-(x0-pad))*sc+ox; gy=(ny-(y0-pad))*sc+oy
    rr=((xx-gx)**2+(yy-gy)**2)
    glow+=np.exp(-rr/(2*(N*0.045*w)**2))[...,None]*np.array([0.25,0.6,1.0])*0.75
    glow+=np.exp(-rr/(2*(N*0.016*w)**2))[...,None]*np.array([0.8,0.95,1.0])*0.9
# glow behind the ship (added onto the background so it reads on any mask)
gl_a=np.clip(glow.max(axis=2),0,1)
glow_img=Image.fromarray((np.dstack([np.clip(glow/np.maximum(gl_a[...,None],1e-4),0,1),gl_a])*255).astype(np.uint8),'RGBA')
fg.alpha_composite(glow_img)
fg.alpha_composite(ship,(ox,oy))
# small bright cores on top so the nozzles shine through
cores=np.zeros((N,N),np.float32)
for (nx,ny,w) in nozzles:
    gx=(nx-(x0-pad))*sc+ox; gy=(ny-(y0-pad))*sc+oy
    cores+=np.exp(-((xx-gx)**2+(yy-gy)**2)/(2*(N*0.010*w)**2))
cores=np.clip(cores,0,1)
fg.alpha_composite(Image.fromarray((np.dstack([np.full((N,N,3),[0.85,0.95,1.0])*1.0,cores*0.85])*255).astype(np.uint8),'RGBA'))
bgi.save('bg.png'); fg.save('fg.png')
# monochrome (themed icons): the ship's shape only
mono=Image.new('RGBA',(N,N),(0,0,0,0))
m=Image.fromarray(np.where(np.asarray(ship)[...,3]>110,255,0).astype(np.uint8))
mono.paste(Image.new('RGBA',ship.size,(255,255,255,255)),(ox,oy),m)
mono.save('mono.png')
# previews: circle and rounded square, big and small
full=bgi.convert('RGBA'); full.alpha_composite(fg)
prev=Image.new('RGB',(840,300),(235,235,240))
for i,(size,shape) in enumerate([(256,'circle'),(256,'squircle'),(96,'circle'),(48,'squircle')]):
    # adaptive icons show the middle 72/108 of the layers
    crop=int(N*18/108)
    im=full.crop((crop,crop,N-crop,N-crop)).resize((size,size),Image.LANCZOS)
    mask=Image.new('L',(size,size),0); dr=ImageDraw.Draw(mask)
    if shape=='circle': dr.ellipse((0,0,size-1,size-1),fill=255)
    else: dr.rounded_rectangle((0,0,size-1,size-1),radius=int(size*0.23),fill=255)
    x=[20,300,580,700][i]; y=[20,20,20,160][i]
    prev.paste(im.convert('RGB'),(x,y),mask)
prev.save('preview.png')
