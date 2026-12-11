import numpy as np, sys
sys.path.insert(0,'/tmp/ws/py')
exec(open('/tmp/ws/py/noisestats.py').read().split("rng=np.random")[0])
def sm(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
seed=np.array([26.67,24.21,22.75])
rng=np.random.default_rng(2)
d=rng.normal(size=(6000,3)); d/=np.linalg.norm(d,axis=1,keepdims=True)
m1=fbm(d*1.6+seed*0.3,6); m2=fbm(d*3.1-seed*0.2,6)
m=m1+0.3*m2
print("m mean %.3f std %.3f  >0.03: %.2f  >0.18: %.3f"%(m.mean(),m.std(),(m>0.03).mean(),(m>0.18).mean()))
neb=sm(0.03,0.32,m)*1.15
print("neb mean %.3f max %.3f"%(neb.mean(),neb.max()))
