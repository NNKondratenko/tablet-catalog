"""Studio renders of the catalogue's furniture: a small numpy ray caster.

The starter catalogue ships with pictures we own outright: every model below is built
from boxes and vertical cylinders, lit by one soft area light and rendered onto a
studio floor. Output: JPEGs in app/src/main/assets/catalog/images/.

    python tools/render/render.py            # everything
    python tools/render/render.py table-ladoga   # one model (all its views)
"""
import math
import os
import sys

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "catalog", "images")
W, H = 1200, 900          # final size
SS = 1.5                  # supersampling factor per axis
EPS = 1e-4


def lin(c):
    return np.array([(v / 255.0) ** 2.2 for v in c])


# --- materials -------------------------------------------------------------------------
WOODS = {
    "oak": (lin((200, 156, 104)), lin((160, 114, 70))),
    "walnut": (lin((112, 74, 48)), lin((76, 48, 30))),
    "ash": (lin((226, 212, 188)), lin((196, 178, 150))),
    "smoked": (lin((132, 104, 80)), lin((96, 72, 54))),
}
FLAT = {
    "black": lin((28, 28, 30)),
    "linen": lin((196, 186, 170)),
    "graphite": lin((86, 88, 94)),
    "sage": lin((150, 162, 140)),
    "white": lin((222, 220, 214)),
    "stone": lin((206, 204, 198)),
    "brass": lin((190, 150, 80)),
}


class Box:
    def __init__(self, x0, y0, z0, x1, y1, z1, mat):
        self.lo = np.array([min(x0, x1), min(y0, y1), min(z0, z1)], float)
        self.hi = np.array([max(x0, x1), max(y0, y1), max(z0, z1)], float)
        self.mat = mat
        self.long = int(np.argmax(self.hi - self.lo))


class Cyl:
    """Vertical cylinder: centre (cx, cz), radius r, from y0 to y1."""

    def __init__(self, cx, cz, r, y0, y1, mat):
        self.cx, self.cz, self.r, self.y0, self.y1, self.mat = cx, cz, r, y0, y1, mat
        self.lo = np.array([cx - r, y0, cz - r])
        self.hi = np.array([cx + r, y1, cz + r])
        self.long = 1 if (y1 - y0) > 2 * r else 0


def hit_box(b, o, d, inv):
    t1 = (b.lo - o) * inv
    t2 = (b.hi - o) * inv
    tn = np.minimum(t1, t2)
    tf = np.maximum(t1, t2)
    tmin = tn.max(axis=1)
    tmax = tf.min(axis=1)
    ok = (tmax >= np.maximum(tmin, EPS)) & (tmin > EPS)
    t = np.where(ok, tmin, np.inf)
    axis = tn.argmax(axis=1)
    return t, axis


def hit_box_any(lo, hi, o, d, inv, tlimit):
    t1 = (lo - o) * inv
    t2 = (hi - o) * inv
    tmin = np.minimum(t1, t2).max(axis=1)
    tmax = np.maximum(t1, t2).min(axis=1)
    return (tmax >= np.maximum(tmin, EPS)) & (tmin < tlimit)


def hit_cyl(c, o, d):
    ox = o[:, 0] - c.cx
    oz = o[:, 2] - c.cz
    a = d[:, 0] ** 2 + d[:, 2] ** 2
    b = 2 * (ox * d[:, 0] + oz * d[:, 2])
    cc = ox ** 2 + oz ** 2 - c.r ** 2
    disc = b * b - 4 * a * cc
    with np.errstate(invalid="ignore", divide="ignore"):
        ts = (-b - np.sqrt(np.maximum(disc, 0))) / (2 * a)
        ys = o[:, 1] + ts * d[:, 1]
        side = (disc > 0) & (ts > EPS) & (ys >= c.y0) & (ys <= c.y1) & (a > 1e-12)
        t_side = np.where(side, ts, np.inf)
        best = t_side
        kind = np.zeros(len(o), int)
        for k, yc in ((1, c.y1), (2, c.y0)):
            tc = (yc - o[:, 1]) / d[:, 1]
            px = ox + tc * d[:, 0]
            pz = oz + tc * d[:, 2]
            capok = (tc > EPS) & (px * px + pz * pz <= c.r * c.r)
            tcap = np.where(capok, tc, np.inf)
            better = tcap < best
            best = np.where(better, tcap, best)
            kind = np.where(better, k, kind)
    return best, kind


def scene_bounds(objs):
    lo = np.min([o.lo for o in objs], axis=0)
    hi = np.max([o.hi for o in objs], axis=0)
    return lo, hi


def occluded(objs, lo, hi, o, d, tlimit):
    """True where a ray hits anything before tlimit (scalar or array)."""
    with np.errstate(divide="ignore"):
        inv = 1.0 / d
    res = np.zeros(len(o), bool)
    cand = hit_box_any(lo - 1e-3, hi + 1e-3, o, d, inv, np.inf)
    idx = np.nonzero(cand)[0]
    if len(idx) == 0:
        return res
    oo, dd, ii = o[idx], d[idx], inv[idx]
    tl = tlimit[idx] if np.ndim(tlimit) else np.full(len(idx), tlimit)
    blocked = np.zeros(len(idx), bool)
    for ob in objs:
        if isinstance(ob, Box):
            t, _ = hit_box(ob, oo, dd, ii)
        else:
            t, _ = hit_cyl(ob, oo, dd)
        blocked |= t < tl
    res[idx] = blocked
    return res


def noise1(x, seed):
    rng = np.random.default_rng(seed)
    v = np.zeros_like(x)
    for f in (1.7, 3.1, 7.3, 13.0):
        v += np.sin(x * f + rng.uniform(0, 6.28)) / f
    return v


def wood_color(mat, p, n, long_axis, seed):
    light, dark = WOODS[mat]
    a, b = [i for i in range(3) if i != long_axis]
    pl = p[:, long_axis]
    pa = p[:, a] + 0.01 * seed
    pb = p[:, b] - 0.013 * seed
    warp = 0.004 * noise1(pl * 6.0, seed) + 0.002 * noise1(pl * 23.0, seed + 1)
    r = np.sqrt((pa + 0.37) ** 2 + (pb + 0.21) ** 2) + warp
    rings = np.abs(np.sin(r * 95.0)) ** 3
    streak = 0.5 + 0.5 * np.sin(pa * 900 + 3 * noise1(pl * 4.0, seed + 2)) * np.sin(pb * 700)
    m = np.clip(0.55 * rings + 0.25 * streak + 0.1 * noise1(pl * 1.3 + pa * 3, seed + 3), 0, 1)
    return light[None, :] * (1 - m[:, None]) + dark[None, :] * m[:, None]


def shade_color(ob, p, n, seed):
    if ob.mat in WOODS:
        return wood_color(ob.mat, p, n, ob.long, seed), 0.18, 40.0
    base = FLAT[ob.mat]
    grain = 1.0 + 0.03 * np.sin(p[:, 0] * 600) * np.sin(p[:, 2] * 640 + p[:, 1] * 500)
    col = base[None, :] * grain[:, None]
    if ob.mat in ("black",):
        return col, 0.35, 60.0
    if ob.mat == "brass":
        return col, 0.6, 80.0
    if ob.mat == "stone":
        return col, 0.25, 50.0
    return col, 0.03, 10.0


def render(objs, name, azimuth=-35.0, elev=17.0, fov=32.0, zoom=1.0, target_shift=(0, 0, 0)):
    w, h = int(W * SS), int(H * SS)
    lo, hi = scene_bounds(objs)
    centre = (lo + hi) / 2 + np.array(target_shift)
    centre[1] = (lo[1] + hi[1]) * 0.45
    radius = np.linalg.norm(hi - lo) / 2
    dist = radius / math.tan(math.radians(fov / 2)) * 1.08 / zoom
    az, el = math.radians(azimuth), math.radians(elev)
    eye = centre + dist * np.array([math.sin(az) * math.cos(el), math.sin(el), math.cos(az) * math.cos(el)])
    fwd = centre - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    aspect = w / h
    th = math.tan(math.radians(fov / 2))
    ys, xs = np.mgrid[0:h, 0:w]
    u = ((xs + 0.5) / w * 2 - 1) * th * aspect
    v = (1 - (ys + 0.5) / h * 2) * th
    d = fwd[None, :] + u.reshape(-1, 1) * right[None, :] + v.reshape(-1, 1) * up[None, :]
    d /= np.linalg.norm(d, axis=1, keepdims=True)
    n_px = len(d)
    o = np.broadcast_to(eye, d.shape).copy()

    with np.errstate(divide="ignore"):
        inv = 1.0 / d
    best = np.full(n_px, np.inf)
    who = np.full(n_px, -1)
    normal = np.zeros((n_px, 3))
    cand = np.nonzero(hit_box_any(lo - 1e-3, hi + 1e-3, o, d, inv, np.inf))[0]
    oc, dc, ic = o[cand], d[cand], inv[cand]
    for k, ob in enumerate(objs):
        if isinstance(ob, Box):
            t, axis = hit_box(ob, oc, dc, ic)
            closer = t < best[cand]
            sel = cand[closer]
            best[sel] = t[closer]
            who[sel] = k
            nn = np.zeros((closer.sum(), 3))
            ax = axis[closer]
            nn[np.arange(len(ax)), ax] = -np.sign(dc[closer][np.arange(len(ax)), ax])
            normal[sel] = nn
        else:
            t, kind = hit_cyl(ob, oc, dc)
            closer = t < best[cand]
            sel = cand[closer]
            best[sel] = t[closer]
            who[sel] = k
            pp = oc[closer] + t[closer, None] * dc[closer]
            nn = np.zeros((closer.sum(), 3))
            kk = kind[closer]
            side = kk == 0
            nn[side, 0] = (pp[side, 0] - ob.cx) / ob.r
            nn[side, 2] = (pp[side, 2] - ob.cz) / ob.r
            nn[kk == 1, 1] = 1
            nn[kk == 2, 1] = -1
            normal[sel] = nn

    # floor
    with np.errstate(divide="ignore", invalid="ignore"):
        tf = -o[:, 1] / d[:, 1]
    floor = (d[:, 1] < 0) & (tf < best)
    best = np.where(floor, tf, best)
    normal[floor] = [0, 1, 0]

    hitmask = np.isfinite(best)
    p = o + np.where(hitmask, best, 0)[:, None] * d

    bg_top, bg_bot = lin((236, 233, 228)), lin((214, 210, 203))
    vv = np.clip((v.reshape(-1) / th + 1) / 2, 0, 1)
    bg = bg_bot[None, :] * (1 - vv[:, None]) + bg_top[None, :] * vv[:, None]
    col = bg.copy()

    # albedo
    albedo = np.zeros((n_px, 3))
    spec_k = np.zeros(n_px)
    shin = np.ones(n_px)
    albedo[floor] = lin((222, 218, 211))
    for k, ob in enumerate(objs):
        m = who == k
        m &= ~floor
        if not m.any():
            continue
        c, s, sh = shade_color(ob, p[m], normal[m], k)
        albedo[m] = c
        spec_k[m] = s
        shin[m] = sh

    lit = hitmask
    li = np.nonzero(lit)[0]
    pl, nl = p[li], normal[li]
    light_c = np.array([-2.6, 5.5, 3.6])
    lu, lv = np.array([1.0, 0, 0.0]), np.array([0, 0.45, -0.9])
    rng = np.random.default_rng(7)
    samples = 10
    vis = np.zeros(len(li))
    for s in range(samples):
        jx = (s + rng.uniform(0, 1, len(li))) / samples - 0.5
        jy = rng.uniform(-0.5, 0.5, len(li))
        target = light_c[None, :] + 2.4 * (jx[:, None] * lu + jy[:, None] * lv)
        ld = target - pl
        dist_l = np.linalg.norm(ld, axis=1)
        ld /= dist_l[:, None]
        orig = pl + nl * 2e-3
        blocked = occluded(objs, lo, hi, orig, ld, dist_l)
        vis += (~blocked).astype(float)
    vis /= samples
    L = light_c[None, :] - pl
    L /= np.linalg.norm(L, axis=1, keepdims=True)
    ndl = np.clip((nl * L).sum(axis=1), 0, 1)

    # ambient occlusion, short rays
    ao = np.zeros(len(li))
    ao_n = 6
    for s in range(ao_n):
        rv = rng.normal(size=(len(li), 3))
        rv /= np.linalg.norm(rv, axis=1, keepdims=True)
        rv = np.where(((rv * nl).sum(axis=1) < 0)[:, None], -rv, rv)
        rv = rv + nl
        rv /= np.linalg.norm(rv, axis=1, keepdims=True)
        ao += (~occluded(objs, lo, hi, pl + nl * 2e-3, rv, 0.35)).astype(float)
    ao /= ao_n

    sky = 0.40 * (0.65 + 0.35 * nl[:, 1]) * (0.25 + 0.75 * ao)
    diffuse = 1.3 * ndl * vis + sky
    view = -d[li]
    hv = L + view
    hv /= np.linalg.norm(hv, axis=1, keepdims=True)
    spec = spec_k[li] * np.clip((nl * hv).sum(axis=1), 0, 1) ** shin[li] * vis
    shaded = albedo[li] * diffuse[:, None] + spec[:, None] * 0.9

    # fade floor into the backdrop with distance from the model
    fl = floor[li]
    dxz = np.linalg.norm((pl[:, [0, 2]] - centre[[0, 2]]), axis=1)
    fade = np.clip((dxz - radius * 1.2) / (radius * 3.0), 0, 1) ** 1.3
    bgl = bg[li]
    shaded[fl] = shaded[fl] * (1 - fade[fl, None]) + bgl[fl] * fade[fl, None]
    col[li] = shaded

    # vignette + tone
    img = col.reshape(h, w, 3)
    yy, xx = np.mgrid[0:h, 0:w]
    r2 = ((xx / w - 0.5) ** 2 + (yy / h - 0.5) ** 2)
    img *= (1 - 0.18 * r2 / 0.5)[:, :, None]
    img = img / (1 + 0.08 * img)
    img = np.clip(img, 0, 1) ** (1 / 2.2)
    im = Image.fromarray((img * 255 + 0.5).astype(np.uint8))
    im = im.resize((W, H), Image.LANCZOS)
    path = os.path.join(OUT, name + ".jpg")
    im.save(path, quality=86, optimize=True, progressive=True)
    print("rendered", path)


# --- models ------------------------------------------------------------------------------

def legs4(x0, z0, x1, z1, h, s, mat, inset=0.03):
    out = []
    for x in (x0 + inset, x1 - inset - s):
        for z in (z0 + inset, z1 - inset - s):
            out.append(Box(x, 0, z, x + s, h, z + s, mat))
    return out


def dining_table(wood, length=1.8, depth=0.9):
    top = 0.04
    h = 0.75
    x0, x1, z0, z1 = -length / 2, length / 2, -depth / 2, depth / 2
    objs = [Box(x0, h - top, z0, x1, h, z1, wood)]
    objs += legs4(x0, z0, x1, z1, h - top, 0.07, wood, 0.06)
    objs += [Box(x0 + 0.1, h - top - 0.09, z0 + 0.08, x1 - 0.1, h - top, z0 + 0.1, wood),
             Box(x0 + 0.1, h - top - 0.09, z1 - 0.1, x1 - 0.1, h - top, z1 - 0.08, wood)]
    return objs


def round_table(wood, d=1.1):
    h = 0.75
    return [Cyl(0, 0, d / 2, h - 0.04, h, wood), Cyl(0, 0, 0.09, 0.05, h - 0.04, wood),
            Box(-0.35, 0, -0.05, 0.35, 0.06, 0.05, wood), Box(-0.05, 0, -0.35, 0.05, 0.06, 0.35, wood)]


def extending_table(wood):
    objs = dining_table(wood, 1.6, 0.9)
    # metal frame version: replace legs with black trestles
    objs = [o for o in objs if not (isinstance(o, Box) and o.hi[1] - o.lo[1] > 0.5)]
    for x in (-0.68, 0.62):
        objs += [Box(x, 0, -0.38, x + 0.06, 0.02, 0.38, "black"),
                 Box(x, 0.02, -0.03, x + 0.06, 0.71, 0.03, "black"),
                 Box(x, 0.68, -0.38, x + 0.06, 0.71, 0.38, "black")]
    objs.append(Box(-0.799, 0.708, -0.451, 0.799, 0.712, 0.451, wood))  # visible split line
    return objs


def chair(wood, seat="linen", x=0.0, z=0.0, turn=False):
    s = 0.45
    objs = []
    objs += legs4(x - s / 2, z - s / 2, x + s / 2, z + s / 2, 0.45, 0.04, wood, 0.0)
    objs.append(Box(x - s / 2, 0.42, z - s / 2, x + s / 2, 0.47, z + s / 2, seat))
    back_z = z - s / 2
    objs += [Box(x - s / 2, 0.45, back_z, x - s / 2 + 0.04, 0.88, back_z + 0.04, wood),
             Box(x + s / 2 - 0.04, 0.45, back_z, x + s / 2, 0.88, back_z + 0.04, wood),
             Box(x - s / 2, 0.74, back_z, x + s / 2, 0.86, back_z + 0.035, wood)]
    return objs


def bench(wood, length=1.4):
    x0, x1 = -length / 2, length / 2
    objs = [Box(x0, 0.42, -0.18, x1, 0.46, 0.18, wood)]
    for x in (x0 + 0.08, x1 - 0.12):
        objs += [Box(x, 0, -0.15, x + 0.04, 0.42, 0.15, wood)]
    objs.append(Box(x0 + 0.08, 0.12, -0.02, x1 - 0.08, 0.16, 0.02, wood))
    return objs


def shelving(wood, cols=3, rows=5, colw=0.4, h=1.9, depth=0.35, frame="black"):
    width = cols * colw
    x0 = -width / 2
    objs = []
    for c in range(cols + 1):
        x = x0 + c * colw
        objs.append(Box(x - 0.01, 0, -depth / 2, x + 0.01, h, depth / 2, frame))
    for r in range(rows):
        y = 0.08 + r * (h - 0.12) / (rows - 1)
        objs.append(Box(x0, y, -depth / 2, x0 + width, y + 0.025, depth / 2, wood))
    # a few books and a vase for scale; the vase stands on the shelf second from the top
    by = 0.08 + (h - 0.12) / (rows - 1) + 0.025  # top of the second shelf
    vase_y = 0.08 + (rows - 2) * (h - 0.12) / (rows - 1) + 0.025
    objs += [Box(x0 + 0.05, by, -0.12, x0 + 0.08, by + 0.25, 0.12, "graphite"),
             Box(x0 + 0.085, by, -0.12, x0 + 0.115, by + 0.23, 0.12, "linen"),
             Box(x0 + 0.12, by, -0.12, x0 + 0.145, by + 0.27, 0.12, "sage"),
             Cyl(x0 + colw * 1.5, 0, 0.06, vase_y, vase_y + 0.23, "stone")]
    return objs


def tv_stand(wood, width=1.8, legs="black"):
    h0, h1, dz = 0.16, 0.56, 0.42
    x0, x1 = -width / 2, width / 2
    objs = [Box(x0, h0, -dz / 2, x1, h1, dz / 2, wood)]
    n = 3
    for i in range(1, n):
        x = x0 + i * width / n
        objs.append(Box(x - 0.003, h0 + 0.02, dz / 2, x + 0.003, h1 - 0.02, dz / 2 + 0.002, "black"))
    objs.append(Box(x0 + 0.02, (h0 + h1) / 2, dz / 2, x1 - 0.02, (h0 + h1) / 2 + 0.004, dz / 2 + 0.002, "black"))
    objs += legs4(x0 + 0.05, -dz / 2 + 0.03, x1 - 0.05, dz / 2 - 0.03, h0, 0.03, legs, 0.0)
    return objs


def coffee_table(wood, round_=False):
    if round_:
        return [Cyl(0, 0, 0.45, 0.38, 0.42, wood), Cyl(0, 0, 0.4, 0.06, 0.08, wood),
                Cyl(-0.25, -0.15, 0.025, 0.0, 0.38, "black"), Cyl(0.25, -0.15, 0.025, 0.0, 0.38, "black"),
                Cyl(0, 0.3, 0.025, 0.0, 0.38, "black")]
    objs = [Box(-0.6, 0.36, -0.3, 0.6, 0.4, 0.3, wood), Box(-0.55, 0.1, -0.27, 0.55, 0.12, 0.27, wood)]
    objs += legs4(-0.6, -0.3, 0.6, 0.3, 0.36, 0.05, wood, 0.02)
    objs += [Box(-0.2, 0.4, -0.1, 0.05, 0.42, 0.08, "linen"), Cyl(0.3, 0.05, 0.05, 0.4, 0.52, "stone")]
    return objs


def bed(wood, width=1.6, length=2.05, fabric="linen"):
    x0, x1 = -width / 2 - 0.04, width / 2 + 0.04
    z0, z1 = -length / 2, length / 2
    objs = [Box(x0, 0.12, z0, x1, 0.32, z1, wood),  # frame
            Box(x0, 0.12, z0 - 0.06, x1, 1.05, z0, wood),  # headboard
            Box(x0 + 0.05, 0.32, z0 + 0.02, x1 - 0.05, 0.52, z1 - 0.03, "white"),  # mattress
            Box(x0 + 0.05, 0.52, z0 + 0.55, x1 - 0.05, 0.56, z1 - 0.02, fabric),  # blanket
            Box(x0 + 0.12, 0.52, z0 + 0.06, -0.04, 0.66, z0 + 0.42, "white"),
            Box(0.04, 0.52, z0 + 0.06, x1 - 0.12, 0.66, z0 + 0.42, "white")]
    objs += legs4(x0, z0, x1, z1, 0.12, 0.06, wood, 0.03)
    return objs


def bed_panel(wood):
    objs = bed(wood, 1.8, 2.05, "graphite")
    # tall upholstered headboard with wooden frame
    objs = [o for o in objs if not (o.hi[1] > 1.0)]
    z0 = -2.05 / 2
    objs += [Box(-0.98, 0.12, z0 - 0.08, 0.98, 1.2, z0, wood),
             Box(-0.9, 0.55, z0, 0.9, 1.12, z0 + 0.05, "graphite")]
    return objs


def dresser(wood, width=1.2, drawers=3, h=0.85, legs=True, handles="brass"):
    d = 0.45
    y0 = 0.12 if legs else 0.0
    x0, x1 = -width / 2, width / 2
    objs = [Box(x0, y0, -d / 2, x1, h, d / 2, wood)]
    step = (h - y0 - 0.04) / drawers
    for i in range(drawers):
        y = y0 + 0.02 + i * step
        objs.append(Box(x0 + 0.02, y + step - 0.004, d / 2, x1 - 0.02, y + step, d / 2 + 0.002, "black"))
        objs.append(Box(-0.08, y + step / 2 - 0.01, d / 2, 0.08, y + step / 2 + 0.01, d / 2 + 0.02, handles))
    if legs:
        objs += legs4(x0, -d / 2, x1, d / 2, y0, 0.035, wood, 0.04)
    return objs


def nightstand(wood):
    objs = dresser(wood, 0.5, 2, 0.55, True)
    objs.append(Cyl(0.1, -0.02, 0.07, 0.55, 0.58, "stone"))
    return objs


def desk(wood, width=1.4, legs="black", drawer=True):
    d = 0.7
    h = 0.75
    x0, x1 = -width / 2, width / 2
    objs = [Box(x0, h - 0.035, -d / 2, x1, h, d / 2, wood)]
    if legs == "black":
        for x in (x0 + 0.05, x1 - 0.08):
            objs += [Box(x, 0, -d / 2 + 0.05, x + 0.03, 0.03, d / 2 - 0.05, "black"),
                     Box(x, 0.03, -0.015, x + 0.03, h - 0.035, 0.015, "black"),
                     Box(x, h - 0.065, -d / 2 + 0.05, x + 0.03, h - 0.035, d / 2 - 0.05, "black")]
    else:
        objs += legs4(x0, -d / 2, x1, d / 2, h - 0.035, 0.05, wood, 0.03)
    if drawer:
        objs += [Box(x1 - 0.5, h - 0.2, -d / 2 + 0.05, x1 - 0.12, h - 0.035, d / 2 - 0.04, wood),
                 Box(x1 - 0.36, h - 0.125, d / 2 - 0.04, x1 - 0.26, h - 0.11, d / 2 - 0.02, "brass")]
    # lamp and a notebook
    objs += [Cyl(x0 + 0.2, -0.2, 0.07, h, h + 0.02, "black"), Cyl(x0 + 0.2, -0.2, 0.01, h, h + 0.38, "black"),
             Cyl(x0 + 0.2, -0.2, 0.09, h + 0.36, h + 0.46, "white"),
             Box(0.0, h, -0.05, 0.22, h + 0.015, 0.25, "graphite")]
    return objs


def bookcase(wood, width=0.9, h=2.0, doors=True):
    d = 0.38
    x0, x1 = -width / 2, width / 2
    objs = [Box(x0, 0, -d / 2, x0 + 0.025, h, d / 2, wood), Box(x1 - 0.025, 0, -d / 2, x1, h, d / 2, wood),
            Box(x0, h - 0.025, -d / 2, x1, h, d / 2, wood), Box(x0, 0.0, -d / 2, x1, 0.08, d / 2, wood),
            Box(x0, 0, -d / 2, x1, h, -d / 2 + 0.01, wood)]
    shelves = [0.45, 0.85, 1.25, 1.62] if not doors else [1.0, 1.32, 1.65]
    for y in shelves:
        objs.append(Box(x0 + 0.025, y, -d / 2, x1 - 0.025, y + 0.02, d / 2 - 0.01, wood))
    if doors:
        objs += [Box(x0 + 0.025, 0.08, d / 2 - 0.02, -0.002, 0.95, d / 2, wood),
                 Box(0.002, 0.08, d / 2 - 0.02, x1 - 0.025, 0.95, d / 2, wood),
                 Box(-0.05, 0.6, d / 2, -0.035, 0.75, d / 2 + 0.02, "brass"),
                 Box(0.035, 0.6, d / 2, 0.05, 0.75, d / 2 + 0.02, "brass")]
        top = 1.0
    else:
        top = 0.45
    for i, c in enumerate(["graphite", "linen", "sage", "linen", "graphite"]):
        x = x0 + 0.06 + i * 0.035
        objs.append(Box(x, top + 0.02, -0.14, x + 0.03, top + 0.26 - (i % 2) * 0.03, 0.12, c))
    return objs


MODELS = {
    # living room
    "shelf-ritm": lambda w: shelving(w, 3, 5),
    "shelf-ritm-low": lambda w: shelving(w, 4, 3, 0.42, 1.1),
    "tv-gorizont": lambda w: tv_stand(w, 1.8),
    "tv-gorizont-long": lambda w: tv_stand(w, 2.2),
    "coffee-kvadrat": lambda w: coffee_table(w, False),
    "coffee-luna": lambda w: coffee_table(w, True),
    # dining
    "table-ladoga": lambda w: dining_table(w),
    "table-krug": lambda w: round_table(w),
    "table-trapeza": lambda w: extending_table(w),
    "chair-sever": lambda w: chair(w, "linen"),
    "bench-sever": lambda w: bench(w),
    # bedroom
    "bed-tishina": lambda w: bed(w),
    "bed-pano": lambda w: bed_panel(w),
    "dresser-tri": lambda w: dresser(w, 1.2, 3),
    "nightstand-tri": lambda w: nightstand(w),
    # study
    "desk-pero": lambda w: desk(w, 1.4, "black", True),
    "desk-pero-wood": lambda w: desk(w, 1.2, "wood", False),
    "bookcase-arhiv": lambda w: bookcase(w, 0.9, 2.0, True),
    "bookcase-arhiv-open": lambda w: bookcase(w, 0.9, 2.0, False),
}

# name -> (model, wood, list of (suffix, azimuth, elevation, zoom))
VIEWS_STD = [("1", -35, 17, 1.0), ("2", 40, 22, 1.0)]

SHOTS = [
    ("shelf-ritm", "oak", VIEWS_STD + [("walnut", -35, 17, 1.0)]),
    ("shelf-ritm-low", "ash", VIEWS_STD),
    ("tv-gorizont", "walnut", VIEWS_STD + [("oak", -30, 15, 1.0)]),
    ("tv-gorizont-long", "oak", VIEWS_STD),
    ("coffee-kvadrat", "oak", VIEWS_STD + [("walnut", -35, 30, 1.0)]),
    ("coffee-luna", "walnut", VIEWS_STD),
    ("table-ladoga", "oak", VIEWS_STD + [("walnut", -35, 22, 1.0), ("ash", 0, 40, 1.0)]),
    ("table-krug", "ash", VIEWS_STD + [("oak", -35, 20, 1.0)]),
    ("table-trapeza", "smoked", VIEWS_STD),
    ("chair-sever", "oak", VIEWS_STD + [("walnut", -35, 17, 1.0)]),
    ("bench-sever", "oak", VIEWS_STD),
    ("bed-tishina", "oak", VIEWS_STD + [("ash", -35, 25, 1.0)]),
    ("bed-pano", "walnut", VIEWS_STD),
    ("dresser-tri", "walnut", VIEWS_STD + [("oak", -30, 15, 1.0)]),
    ("nightstand-tri", "walnut", VIEWS_STD),
    ("desk-pero", "oak", VIEWS_STD + [("walnut", -35, 17, 1.0)]),
    ("desk-pero-wood", "ash", VIEWS_STD),
    ("bookcase-arhiv", "oak", VIEWS_STD + [("smoked", -35, 17, 1.0)]),
    ("bookcase-arhiv-open", "walnut", VIEWS_STD),
]

# Section and subsection covers: one wider shot of a representative model.
COVERS = [
    ("cover-living", "shelf-ritm", "oak", -28, 14),
    ("cover-dining", "table-ladoga", "oak", -30, 24),
    ("cover-bedroom", "bed-tishina", "oak", -40, 24),
    ("cover-study", "desk-pero", "oak", -30, 18),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    only = sys.argv[1:]
    for model, wood, views in SHOTS:
        if only and model not in only:
            continue
        for suffix, az, el, zoom in views:
            w = suffix if suffix in WOODS else wood
            render(MODELS[model](w), f"{model}-{suffix}", az, el, zoom=zoom)
    for name, model, wood, az, el in COVERS:
        if only and name not in only:
            continue
        render(MODELS[model](wood), name, az, el, zoom=0.92)


if __name__ == "__main__":
    main()
