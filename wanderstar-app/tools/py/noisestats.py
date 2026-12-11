import numpy as np
def fract(x): return x - np.floor(x)
def hash13(p):
    p = fract(p * 0.1031)
    d = (p * (p[..., [2, 1, 0]] + 31.32)).sum(-1, keepdims=True)
    p = p + d
    return fract((p[..., 0] + p[..., 1]) * p[..., 2])
def grad3(i):
    h = hash13(i) * 6.2831853
    z = hash13(i + 17.31) * 2.0 - 1.0
    r = np.sqrt(1 - z * z)
    return np.stack([r * np.cos(h), r * np.sin(h), z], -1)
def gnoise(p):
    i = np.floor(p); f = p - i
    u = f * f * f * (f * (f * 6 - 15) + 10)
    def c(o):
        o = np.array(o, float)
        return (grad3(i + o) * (f - o)).sum(-1)
    n000=c([0,0,0]);n100=c([1,0,0]);n010=c([0,1,0]);n110=c([1,1,0]);n001=c([0,0,1]);n101=c([1,0,1]);n011=c([0,1,1]);n111=c([1,1,1])
    ux,uy,uz=u[...,0],u[...,1],u[...,2]
    mix=lambda a,b,t:a+(b-a)*t
    return mix(mix(mix(n000,n100,ux),mix(n010,n110,ux),uy),mix(mix(n001,n101,ux),mix(n011,n111,ux),uy),uz)
def fbm(p,o):
    s=0;a=0.5;n=0
    for k in range(o):
        s=s+a*gnoise(p);n+=a;a*=0.5;p=p*2.03+np.array([1.7,9.2,3.1])
    return s/n
def billow(p,o):
    s=0;a=0.5;n=0
    for k in range(o):
        s=s+a*(1-np.abs(gnoise(p))*2);n+=a;a*=0.5;p=p*2.07+np.array([5.3,1.9,7.7])
    return s/n
rng=np.random.default_rng(1)
d=rng.normal(size=(20000,3)); d/=np.linalg.norm(d,axis=1,keepdims=True)
r=fbm(d*2.2,6); g=billow(d*4.5+3,6); b=fbm(d*11+7,5); a=billow(d*23+11,4)
for nm,v in (("fbm",r),("billow",g),("fbm11",b),("billow23",a)):
    print(nm, "mean %.3f std %.3f min %.3f max %.3f"%(v.mean(),v.std(),v.min(),v.max()))
