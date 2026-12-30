"""Bakes the moon map used by eclipse.agsl. Longitude x latitude; red = brightness of the ground,
green / blue = slope to the east / south. Everything is generated, no outside picture is used."""
import sys, numpy as np
from PIL import Image
W, H = 1024, 512
rng = np.random.default_rng(11)
lon = (np.arange(W) + .5) / W * 2 * np.pi
lat = np.pi / 2 - (np.arange(H) + .5) / H * np.pi
LON, LAT = np.meshgrid(lon, lat)
P = np.stack([np.cos(LAT) * np.sin(LON), -np.sin(LAT), np.cos(LAT) * np.cos(LON)], -1).astype(np.float32)

def noise(p, seed):
    t = np.random.default_rng(seed).random((32, 32, 32), dtype=np.float32)
    i = np.floor(p).astype(int); f = p - i; f = f * f * (3 - 2 * f); out = 0
    for a in (0, 1):
        for b in (0, 1):
            for c in (0, 1):
                w = np.abs(1 - a - f[..., 0]) * np.abs(1 - b - f[..., 1]) * np.abs(1 - c - f[..., 2])
                out = out + w * t[(i[..., 0] + a) % 32, (i[..., 1] + b) % 32, (i[..., 2] + c) % 32]
    return out
def fbm(p, seed, n):
    return sum(noise(p * 2 ** k + 7.3 * k, seed + k) * .5 ** (k + 1) for k in range(n))

warp = np.stack([fbm(P * 2 + 5, s, 3) for s in (50, 60, 70)], -1) - .44
sea = np.clip((fbm(P * 1.25 + 3 + warp * 1.6, 1, 4) - .47) / .07, 0, 1); sea = sea * sea * (3 - 2 * sea)
height = .035 * fbm(P * 5 + 9, 20, 6) * (1 - .75 * sea)
bright = .72 - .27 * sea + .30 * (fbm(P * 9 + 2, 30, 5) - .48)

n = 1300
for r in sorted((min(.15, .012 * (1 - rng.random()) ** -.62) for _ in range(n)), reverse=True):   # big ones first
    c = rng.normal(size=3); c /= np.linalg.norm(c)
    d = np.arccos(np.clip(P @ c.astype(np.float32), -1, 1)) / r
    m = d < 2.2
    if m.sum() < 12: continue
    if r < .05 and rng.random() < sea[m].mean() * .8: continue
    x = d[m]
    bowl = np.where(x < 1, (x ** 2 - 1) * .9 + .32, .32 * np.exp(-(x - 1) * 3.6))
    bowl = np.maximum(bowl, -.42)
    old = height[m]; flat = np.clip((1.15 - x) / .3, 0, 1) * .85   # a new crater wipes out older ones
    height[m] = old + (old.mean() - old) * flat + r * .22 * bowl
    bright[m] += (.05 if r > .03 else .03) * np.exp(-((x - 1) / .22) ** 2)
# a few young craters with bright rays
for c, r in (((.45, -.62, .64), .045), ((-.7, .35, .6), .032), ((.2, .5, -.84), .04), ((-.5, -.4, -.77), .03)):
    c = np.array(c) / np.linalg.norm(c); d = np.arccos(np.clip(P @ c, -1, 1)) / r
    e = np.cross(c, [0, 1, 0]); e /= np.linalg.norm(e); a = np.arctan2(P @ np.cross(c, e), P @ e)
    rays = np.interp(a, np.linspace(-np.pi, np.pi, 41), np.r_[(v := rng.random(40) ** 2), v[0]])
    bright += np.where(d < 1, .22, (.10 + .30 * rays) * np.exp(-(d - 1) / 5))

east = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) / (4 * np.pi / W * np.maximum(np.cos(LAT), .12))
south = np.gradient(height, np.pi / H, axis=0)
enc = lambda s: np.clip(.5 + s * .9, 0, 1)
img = np.stack([np.clip(bright, 0, 1), enc(east), enc(south)], -1)
Image.fromarray((img * 255 + .5).astype(np.uint8)).save(sys.argv[1], quality=88, method=6)
