"""Fabrique les petits sons du jeu (res/raw/*.wav), sans aucun échantillon extérieur."""
import pathlib, wave
import numpy as np

RAW = pathlib.Path(__file__).parent.parent / "app/src/main/res/raw"
SR = 22050
rng = np.random.default_rng(2)


def t(d): return np.arange(int(SR*d))/SR
def band(x, lo, hi):
    f = np.fft.rfft(x); k = np.fft.rfftfreq(len(x), 1/SR); f[(k < lo) | (k > hi)] = 0
    return np.fft.irfft(f, len(x))
def tone(freq, d, decay): return np.sin(2*np.pi*freq*t(d))*np.exp(-t(d)*decay)
def mix(d, *parts):
    out = np.zeros(int(SR*d))
    for at, x in parts:
        i = int(at*SR); n = min(len(x), len(out)-i); out[i:i+n] += x[:n]
    return out
def save(name, x, peak):
    x = x/np.abs(x).max()*peak; n = 60; x[-n:] *= np.linspace(1, 0, n)
    RAW.mkdir(parents=True, exist_ok=True)
    with wave.open(str(RAW/f"{name}.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x*32767).astype("<i2").tobytes())


noise = lambda d: rng.standard_normal(int(SR*d))
slide = band(noise(.16), 1800, 7000)*np.sin(np.pi*t(.16)/.16)**2
clack = band(noise(.05), 900, 5000)*np.exp(-t(.05)*110)
save("carte", mix(.19, (0, slide), (.13, clack*1.6)), .45)
save("tic", tone(1900, .05, 90)+.4*tone(3100, .05, 120), .30)
toc = tone(190, .16, 30)+.6*tone(420, .16, 45)+.35*band(noise(.16), 300, 2500)*np.exp(-t(.16)*90)
save("frappe", mix(.42, (0, toc), (.17, toc)), .85)
save("tour", mix(.45, (0, tone(784, .4, 11)), (.10, tone(1175, .35, 11))), .30)
chord = [(i*.09, tone(f, .8, 5)+.3*tone(2*f, .8, 8)) for i, f in enumerate((523, 659, 784, 1047))]
save("gagne", mix(1.2, *chord), .5)
save("perdu", mix(.8, (0, tone(392, .5, 7)), (.18, tone(311, .6, 6))), .4)
