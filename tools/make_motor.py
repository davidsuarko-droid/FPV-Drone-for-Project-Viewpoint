# -*- coding: utf-8 -*-
"""The motors, one loop for each size of drone. Synthesised, nothing recorded: GPL like the rest.

    python tools/make_motor.py

The modeller's (fpv_drone_model/sound_game/make.py), as it was when the maintainer accepted the sound; the same
numbers give the same file. His also has one for a heavy drone, when there is one to fly.
"""
import os, wave, numpy as np
H = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'mod', '42', 'media', 'sound')
SR = 44100
def spec(x,fn):
    X=np.fft.rfft(x); f=np.fft.rfftfreq(len(x),1/SR); return np.fft.irfft(X*fn(f),len(x))
lp=lambda hi,o=2:(lambda f:1/np.sqrt(1+(f/hi)**(2*o))); bp=lambda lo,hi:(lambda f:(1/np.sqrt(1+(lo/np.maximum(f,1))**4))*(1/np.sqrt(1+(f/hi)**4)))
def motor(f0=317.,secs=4.,spread=.030,bright=3000,body=.17,air=.62,whine=.030,slope=1.15,blades=3,seed=1,wob=.011):
    """four motors, each with its own tone and slow drift; the shaft's low tone gives body, blade noise gives air"""
    n=int(SR*secs); t=np.arange(n)/SR; r=np.random.default_rng(seed); out=np.zeros(n); rd=lambda f:np.round(f*secs)/secs      # a whole number of periods = a loop without a click
    for m,(d,g) in enumerate(zip((0,spread,-spread*.8,spread*.55),(1,.72,.72,.6))):
        f=rd(f0*(1+d)); ph=2*np.pi*f*t
        for k in(1,2,3,5): ph+=2*np.pi*f*wob/k*np.sin(2*np.pi*k/secs*t+r.uniform(0,6.28))*secs/(2*np.pi*k)*r.uniform(.5,1)
        h=np.arange(1,int(9000/f0)+1); tone=sum((1/k**slope)*(1.15 if k==2 else 1)*np.sin(k*ph+r.uniform(0,6.28)) for k in h); tone=spec(tone,lp(bright))
        sh=ph/blades; low=np.sin(sh+r.uniform(0,6.28))+.55*np.sin(2*sh+r.uniform(0,6.28))
        nz=spec(r.standard_normal(n),bp(260,2300)); nz/=nz.std(); amn=1+.75*np.sin(ph+r.uniform(0,6.28))+.25*np.sin(sh)
        el=np.sin(ph*14/blades+r.uniform(0,6.28))
        out+=g*(tone*.5+low*body+nz*amn*air*.5+el*whine)
    out=spec(out,bp(55,max(bright*.72,f0*4.2))); out=np.tanh(out/np.abs(out).max()*1.5); return out/np.abs(out).max()*.80
SET=dict(fpv_motor=dict(),fpv_motor_whoop=dict(f0=666.,spread=.038,bright=2600,body=.10,air=.50,whine=.020,slope=1.40,seed=4,wob=.014))
def save(p,x):
    w=wave.open(p,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(x,-1,1)*32767).astype('<i2').tobytes()); w.close()
if __name__ == '__main__':
    for n, k in SET.items():
        save(os.path.join(H, n + '.wav'), motor(**k))
