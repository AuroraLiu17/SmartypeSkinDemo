#!/usr/bin/env python3
"""Bake the six synthetic banks. Verify the native Swan recordings without processing them."""
import hashlib
import json
from array import array
from math import exp, sin, pi, tanh, sqrt
from pathlib import Path
from random import Random
import sys
import wave

RATE = 48000
MS = RATE // 1000
VOICES = ('linear', 'chime', 'crystal', 'spark', 'bubble', 'wood')
TAKES = ('tap', 'alt', 'space', 'enter', 'up', 'return')


class Transient:
    """Envelope times in ms. Each resonator has its own partials and decay times."""
    def __init__(self, name, duration):
        self.data = [0.] * (duration * MS)
        self.rand = Random(name)

    def tone(self, start, freq, amp, decay, attack=.34, bend=0., glide=6., phase=0.):
        i = round(start * MS)
        omega = 2 * pi * freq / 1000
        for j in range(min(len(self.data)-i, round(decay*8*MS))):
            t = j / MS
            a = (1 - exp(-t/attack)) * exp(-t/decay)
            time = t + bend * glide * (1-exp(-t/glide)) if bend else t
            self.data[i+j] += amp * a * sin(omega * time + phase)

    def noise(self, start, amp, decay, low=500, high=7800, attack=.15):
        i = round(start * MS)
        # Difference of two one-pole filters, with a short low-pass after the upper one.
        a, b = (1 - exp(-2*pi*f/RATE) for f in (low, high))
        lo = hi = soft = 0.
        for j in range(min(len(self.data)-i, round(decay*8*MS))):
            t = j / MS
            n = self.rand.uniform(-1, 1)
            lo += a*(n-lo)
            hi += b*(n-hi)
            soft += b*(hi-soft)
            self.data[i+j] += amp * (soft-lo) * exp(-t/decay)*(1-exp(-t/attack))

    def knock(self, start, f, level, tail, brightness):
        # Inharmonic, independently damped shell modes keep the attack percussive.
        for ratio,g,d in ((.75,.42,.74),(1.,.62,1.),(1.51,.38,.68),(2.24,.37,.58),
                          (2.69,.25,.53),(3.48,.21,.4),(3.82,.18,.41),(5.77,.14,.32)):
            self.tone(start+self.rand.random()*.72, f*ratio*self.rand.uniform(.96,1.04),
                      g*level, tail*d, .22, .125, .46, self.rand.random()*5)
        self.noise(start, 3.9*level, .44*tail, 190, brightness)
        self.noise(start+.18, 1.2*level, 2.4, 1300, min(12500,brightness*1.47))

    def write(self, output, energy):
        y = self.data
        mean = sum(y)/len(y)
        gain = energy/sqrt(sum(x*x for x in y)/(RATE*.1))
        # A soft peak ceiling keeps simultaneous presses comfortable.
        pcm = array('h')
        for j,v in enumerate(y):
            edge = min(1, j/6, (len(y)-1-j)/(10*MS))
            pcm.append(round(32767*edge*.84*tanh((v-mean)*gain/.84)))
        if sys.byteorder != 'little':
            pcm.byteswap()
        with wave.open(str(output), 'wb') as wav:
            wav.setparams((1, 2, RATE, len(y), 'NONE', 'not compressed'))
            wav.writeframes(pcm.tobytes())


def bake(voice, take, path):
    alt = take == 'alt'
    space = take == 'space'
    enter = take == 'enter'
    release = take in ('up','return')
    wide = space or enter or take == 'return'
    pitch = {'tap':1., 'alt':1.055, 'space':.71, 'enter':.90, 'up':1.24, 'return':.93}[take]
    duration = {'linear':100,'chime':320,'crystal':320,
                'spark':156,'bubble':157,'wood':168}[voice]
    duration = 112 if release else 450 if enter and voice in ('chime','crystal') else duration
    s = Transient(voice+take,duration)
    if voice == 'linear':
        # Damped switch on a soft gasket. Separate top-out and bottom-out sounds.
        if release:
            s.knock(0,370*pitch,.54,6.5,2600)
            s.tone(2,1110*pitch,.06,4.4)
        else:
            s.noise(0,.61,3.1,330,3500)
            s.knock(1.15,217*pitch,.98,13.8,2250)
            s.tone(1.1,148*pitch,.40,17,.9,.4,4.8)
            s.tone(2.6,710*pitch,.19,8)
            s.noise(4.5,.37,8,180,1490)
            s.knock(9 if space else 6.8,325*pitch,.12,6.4,2200)
    elif voice == 'chime':
        # Felt mallet and small brass bells. The accent key adds two jingles.
        s.knock(0,259*pitch,.7,9.7,3200)
        if release:
            s.noise(3,.62,9.1,2450,7550)
            s.tone(2,2416,.045,19)
        else:
            f = 659.255 if enter else 329.63 if space else 493.88
            for r,g,tail in [(1,.25,71),(2.01,.121,53),(2.68,.105,43),(4.13,.065,32),(6.10,.039,25)]:
                s.tone(3.2,r*f,g,tail,1.3)
            s.tone(4.1,f+6,.095,57,2.8)
            for j in range(4 if enter else 2):
                t = 14+j*41
                s.noise(t,.53,12.,2850,9300)
                s.tone(t,3748-253*j,.056,27)
                s.tone(t+4.2,5130+113*j,.024,20)
    elif voice == 'crystal':
        # A clear glass strike and a quieter answering harmonic rather than a long chord.
        s.knock(0,470*pitch,.42,6.5,4480)
        if release:
            s.tone(1,1725*pitch,.070,10,.6,.17,3.2)
        else:
            f = 1318.51 if enter else 659.255 if space else 987.77
            s.tone(0,435*pitch,.24,12,.65,-.3,3.8)
            for r,g,tail in [(1,.205,60),(1.5,.046,33),(2.72,.087,33),(5.26,.028,23)]:
                s.tone(.48,r*f,g,tail,.9)
            s.tone(37,f*2.001,.066,46,7)
            s.tone(59,f*3,.046,42,8)
            if enter:
                s.tone(121,f*1.498,.11,65,6)
                s.tone(164,f*2,.07,58,10)
    elif voice == 'spark':
        s.knock(0,367*pitch,.72,8.9,6800)
        s.noise(1.1,.57,6.4,2550,11500)
        if release:
            s.tone(2,812*pitch,.18,10,.24,.74,4.2)
        else:
            s.tone(2,1140*pitch,.20,16,.45,-.62,4.9)
            s.tone(4,2280*pitch,.08,10,.32,-.49,7)
            s.noise(14,.46,2.9,2410,10600)
            if enter:
                s.tone(33,1770,.11,23,1.6,-.6,5.4)
    elif voice == 'bubble':
        s.knock(0,309*pitch,.42,7,3050)
        s.tone(1,(724 if release else 478)*pitch,.42,14,1.,-.66,7)
        s.tone(2,975*pitch,.078,13,1.,-.6,6)
        if not release:
            s.tone(16,635*pitch,.113,17,2.5,-.4,9)
            if enter:
                s.tone(55,924,.16,18,3,-.49,7)
    elif voice == 'wood':
        s.noise(0,1.35,4.1,290,3700)
        f = 482*pitch
        for r,g,tail in [(1.,.78,14),(2.76,.46,7),(5.23,.19,5.1)]:
            s.tone(0,r*f,g,tail,.18,.16,1.1)
        if not release:
            s.tone(.5,237*pitch,.33,19)
            s.knock(18 if wide else 12,432*pitch,.19,8,3510)
    if wide:
        # Stabiliser and hollow cap, mechanical on every instrument.
        s.knock(4.8 if release else 8.1,306*pitch,.42,8.5,3450)
        s.tone(1,193*pitch,.24,17)
        s.noise(16,.27,5.6,1100,4600)
    energy = .033 if release else .108 if wide else .089
    if voice=='chime': energy *= .89
    if voice=='crystal': energy *= .74
    if voice=='linear':energy *= 1.14
    s.write(path,energy)


if __name__ == '__main__':
    root = Path(__file__).resolve().parents[1]
    originals = json.loads((root/'tools/typewriter-source.json').read_text())['files']
    raw = root/'app/src/main/res/raw'
    for name, expected in originals.items():
        if hashlib.sha256((raw/name).read_bytes()).hexdigest() != expected:
            raise ValueError('Swan sample changed: '+name)
    dest = Path(sys.argv[1])/'raw'
    dest.mkdir(exist_ok=True,parents=True)
    # Retire only the old six generated imitations in this Gradle task's own output.
    if dest.resolve() == root/'app/build/generated/smartype/sounds/raw':
        for take in TAKES:
            (dest/('voice_typewriter_'+take+'.wav')).unlink(missing_ok=True)
    for voice in VOICES:
        for take in TAKES:
            bake(voice,take,dest/('voice_'+voice+'_'+take+'.wav'))
    print('SoundPool • 6 synthetic banks + Swan 1.10.18 originals verified')
