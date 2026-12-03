#!/usr/bin/env python3
"""Articulated 2D character animation for the teal transformation.

Unlike a motion comic, this renders a hierarchical puppet: shoulders, elbows,
wrists and fingers are posed independently; the head, eyelids, brows, pupils
and mouth have separate controls; the exit uses a real two-foot walk cycle.
"""
from __future__ import annotations

import math
import subprocess
from pathlib import Path

import aggdraw
import cv2
import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy.io import wavfile
from scipy.signal import butter, sosfilt

ROOT = Path(__file__).resolve().parent
W, H = 1080, 1920
FPS = 30
DUR = 10.0
SR = 48000
SCALE = 226.0
GROUND = 1815.0

TEAL = (17, 112, 119, 255)
TEAL_DARK = (8, 57, 76, 255)
TEAL_LIGHT = (52, 174, 165, 255)
TEAL_SILK = (30, 143, 143, 255)
SKIN = (244, 196, 166, 255)
SKIN_SHADE = (214, 148, 132, 255)
HAIR = (132, 42, 39, 255)
HAIR_DARK = (82, 27, 38, 255)
HAIR_LIGHT = (203, 82, 52, 255)
GOLD = (220, 181, 91, 255)
GEM = (97, 244, 220, 255)
INK = (22, 25, 38, 255)


def clamp(x, a=0.0, b=1.0):
    return max(a, min(b, float(x)))


def smooth(x):
    x = clamp(x)
    return x*x*(3-2*x)


def ease(x):
    x = clamp(x)
    return .5-.5*math.cos(math.pi*x)


def mix(a, b, p):
    return a+(b-a)*p


def mixpt(a, b, p):
    return (mix(a[0], b[0], p), mix(a[1], b[1], p))


def bezier(p0, p1, p2, n=20):
    out = []
    for i in range(n+1):
        u = i/n
        out.append(((1-u)**2*p0[0]+2*(1-u)*u*p1[0]+u*u*p2[0],
                    (1-u)**2*p0[1]+2*(1-u)*u*p1[1]+u*u*p2[1]))
    return out


def ellipse(cx, cy, rx, ry, rot=0, n=36):
    c, s = math.cos(rot), math.sin(rot)
    pts = []
    for i in range(n):
        a = 2*math.pi*i/n
        x, y = rx*math.cos(a), ry*math.sin(a)
        pts.append((cx+x*c-y*s, cy+x*s+y*c))
    return pts


def path_from(points, close=True):
    p = aggdraw.Path()
    p.moveto(*points[0])
    for pt in points[1:]:
        p.lineto(*pt)
    if close:
        p.close()
    return p


def brush(c):
    return aggdraw.Brush(tuple(c))


def pen(c, width):
    return aggdraw.Pen(tuple(c), max(.1, width))


def solve_ik(base, target, l1, l2, bend=1):
    dx, dy = target[0]-base[0], target[1]-base[1]
    d = max(.05, min(math.hypot(dx, dy), l1+l2-.001))
    root = math.atan2(dy, dx)
    ca = clamp((l1*l1+d*d-l2*l2)/(2*l1*d), -1, 1)
    a1 = root-bend*math.acos(ca)
    elbow = (base[0]+l1*math.cos(a1), base[1]+l1*math.sin(a1))
    a2 = math.atan2(target[1]-elbow[1], target[0]-elbow[0])
    wrist = (elbow[0]+l2*math.cos(a2), elbow[1]+l2*math.sin(a2))
    return elbow, wrist, a2


class Rig:
    def __init__(self, t):
        self.t = t
        self.spin_p = clamp((t-3)/3)
        self.spin = 2*math.pi*self.spin_p if 3 <= t < 6 else 0
        c = math.cos(self.spin) if 3 <= t < 6 else 1
        self.front = c >= 0
        self.sx = (1 if c >= 0 else -1)*(.22+.78*abs(c)) if 3 <= t < 6 else 1.0
        self.exit_p = clamp((t-8)/2)
        self.root_x = 600+1250*ease(clamp((self.exit_p-.05)/.95))
        self.bob = .035*math.sin(t*2.2)
        self.walk_phase = (t-8)*2*math.pi*1.45
        if t >= 8:
            self.bob += .065*abs(math.sin(self.walk_phase))
        self.hood_p = smooth((t-7.95)/.55)
        self.night_p = smooth((t-2.0)/.85)
        self.sway = .06*math.sin(t*.85)
        self.hip = (0, 3.48+self.bob)
        self.shoulder = (self.sway, 5.48+self.bob)
        self.neck = (self.sway+.02, 5.92+self.bob)
        self.head = (self.sway+.03, 6.52+self.bob)
        self.head_tilt = math.radians(4*math.sin(t*.72))
        if t >= 8:
            self.head_tilt += math.radians(-10*smooth((t-8)/.5))
        self.gaze = .04*smooth((t-8.35)/.35)
        self.smile = .40+.20*math.sin(t*.6)
        if .4 < t < 2.8:
            self.smile = .72
        if 6.5 < t < 8:
            self.smile = .68
        if t >= 8.4:
            self.smile = .86
        self._pose_limbs()

    def P(self, x, y):
        return (self.root_x+x*self.sx*SCALE, GROUND-(y+self.bob)*SCALE)

    def path(self, pts):
        return [self.P(x, y) for x, y in pts]

    def head_point(self, x, y):
        # Face group can turn slightly even while the body remains readable.
        turn = 1-.18*smooth((self.t-8.25)/.45)
        x *= turn
        c, s = math.cos(self.head_tilt), math.sin(self.head_tilt)
        return (self.head[0]+x*c-y*s, self.head[1]+x*s+y*c)

    def H(self, pts):
        return self.path([self.head_point(x, y) for x, y in pts])

    def _pose_limbs(self):
        t = self.t
        ls = (self.shoulder[0]-.70, self.shoulder[1])
        rs = (self.shoulder[0]+.70, self.shoulder[1])
        lt, rt = (-1.02, 3.95), (1.02, 3.95)
        lk = lp = rk = rp = 0.0
        self.right_grip = self.left_grip = .18
        self.right_pinch = self.left_pinch = 0.0
        if .45 < t < 3.0:
            if t < 1.2:
                p = smooth((t-.45)/.75)
                rt = mixpt((1.02, 3.95), (.82, 5.78), p)
                rp = p*.3
            elif t < 1.5:
                rt = (.82, 5.78)
                rp = 1.0
            elif t < 2.4:
                p = smooth((t-1.5)/.9)
                rt = mixpt((.82, 5.78), (1.16, 4.38), p)
                rp = 1.0-p*.35
                self.right_pinch = 1.0
            else:
                p = smooth((t-2.4)/.6)
                rt = mixpt((1.16, 4.38), (1.02, 3.95), p)
                rp = .65*(1-p)
        if 3 <= t < 6:
            p = self.spin_p
            spread = smooth(p/.18)*(1-smooth((p-.82)/.18))
            lt = mixpt((-1.02, 3.95), (-1.95, 4.75+.12*math.sin(t*3)), spread)
            rt = mixpt((1.02, 3.95), (1.95, 4.85-.12*math.sin(t*3)), spread)
            lk = lp = rk = rp = .35*spread
        if 6 <= t < 8:
            p = smooth((t-6)/.35)
            lt = mixpt((-1.02, 3.95), (.30, 4.82), p)
            rt = mixpt((1.02, 3.95), (.83, 4.90), p)
            self.left_pinch = self.right_pinch = p
            lk = rk = .55
        if t >= 8:
            p = smooth((t-8)/.4)
            lt = mixpt((-1.02, 3.95), (-.62, 6.45), p)
            rt = mixpt((1.02, 3.95), (1.03, 3.85), p)
            self.left_pinch = 1-p
            if t > 8.55:
                q = smooth((t-8.55)/.35)
                swing = math.sin(self.walk_phase)
                lt = mixpt((-.62, 6.45), (-.55-.45*swing, 3.95), q)
                rt = (1.00+.45*swing, 3.90)
                lk = rk = .25
        self.l_elbow, self.l_wrist, self.l_hand_ang = solve_ik(ls, lt, 1.08, 1.00, -1)
        self.r_elbow, self.r_wrist, self.r_hand_ang = solve_ik(rs, rt, 1.08, 1.00, 1)
        self.l_target, self.r_target = lt, rt
        self.l_kick, self.r_kick = lk, rk
        self.l_pinch, self.r_pinch = lp, rp
        if t >= 6:
            self.r_pinch = self.right_pinch
            self.l_pinch = self.left_pinch
        # Legs: articulated walking begins on the exit; before that, gentle weight shifts.
        phase = self.walk_phase
        self.l_foot = (-.34+.10*math.sin(t*.8), .07)
        self.r_foot = (.34-.10*math.sin(t*.8), .07)
        if 3 <= t < 6:
            self.l_foot = (-.40-.18*math.sin(self.spin), .07+.10*max(0, math.cos(self.spin)))
            self.r_foot = (.40+.18*math.sin(self.spin), .07+.10*max(0, -math.cos(self.spin)))
        if t >= 8:
            self.l_foot = (-.34+.62*math.cos(phase), .07+.42*max(0, math.sin(phase)))
            self.r_foot = (.34+.62*math.cos(phase+math.pi), .07+.42*max(0, math.sin(phase+math.pi)))
        self.l_knee, self.l_ankle, _ = solve_ik((-.31, 3.45+self.bob), self.l_foot, 1.55, 1.52, 1)
        self.r_knee, self.r_ankle, _ = solve_ik((.31, 3.45+self.bob), self.r_foot, 1.55, 1.52, 1)


def poly(cv, pts, fill, stroke=None, width=1):
    if len(pts) < 2:
        return
    cv.path(path_from(pts), brush(fill), pen(stroke, width) if stroke else None)


def line(cv, pts, color, width):
    cv.path(path_from(pts, False), None, pen(color, width))


def dot(cv, p, r, fill, stroke=None, width=1):
    cv.ellipse((p[0]-r, p[1]-r, p[0]+r, p[1]+r), brush(fill),
               pen(stroke, width) if stroke else None)


def capsule(cv, a, b, wa, wb, fill, stroke=None, width=1):
    dx, dy = b[0]-a[0], b[1]-a[1]
    d = max(.001, math.hypot(dx, dy))
    nx, ny = -dy/d, dx/d
    pts = [(a[0]+nx*wa/2, a[1]+ny*wa/2), (b[0]+nx*wb/2, b[1]+ny*wb/2),
           (b[0]-nx*wb/2, b[1]-ny*wb/2), (a[0]-nx*wa/2, a[1]-ny*wa/2)]
    poly(cv, pts, fill, stroke, width)
    dot(cv, a, wa/2, fill)
    dot(cv, b, wb/2, fill)


def glow(frame, center, radius, color, strength):
    x, y = center
    x0, x1 = max(0, int(x-radius)), min(W, int(x+radius+1))
    y0, y1 = max(0, int(y-radius)), min(H, int(y+radius+1))
    if x0 >= x1 or y0 >= y1:
        return
    yy, xx = np.mgrid[y0:y1, x0:x1]
    d = np.sqrt(((xx-x)/radius)**2+((yy-y)/radius)**2)
    a = np.clip(1-d, 0, 1)**2*strength
    patch = frame[y0:y1, x0:x1].astype(np.float32)
    col = np.array(color, np.float32)
    frame[y0:y1, x0:x1] = np.clip(patch*(1-a[..., None])+col*a[..., None], 0, 255).astype(np.uint8)


class CharacterRenderer:
    def __init__(self, rig: Rig):
        self.r = rig
        self.layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        self.cv = aggdraw.Draw(self.layer)
        self.cv.setantialias(True)

    def P(self, p):
        return self.r.P(*p)

    def H(self, pts):
        return self.r.H(pts)

    def poly_local(self, pts, fill, stroke=None, width=1):
        poly(self.cv, self.r.path(pts), fill, stroke, width*SCALE*max(.35, abs(self.r.sx)))

    def line_local(self, pts, color, width):
        line(self.cv, self.r.path(pts), color, width*SCALE*max(.35, abs(self.r.sx)))

    def capsule_local(self, a, b, wa, wb, fill, stroke=None, width=1):
        capsule(self.cv, self.P(a), self.P(b), wa*SCALE*max(.45, abs(self.r.sx)),
                wb*SCALE*max(.45, abs(self.r.sx)), fill, stroke,
                width*SCALE*max(.35, abs(self.r.sx)))

    def dot_local(self, p, r, fill, stroke=None, width=1):
        dot(self.cv, self.P(p), r*SCALE*max(.4, abs(self.r.sx)), fill, stroke,
            width*SCALE*max(.35, abs(self.r.sx)))

    def hair_back(self):
        r = self.r
        sway = .20*math.sin(r.t*1.7)+.30*r.spin_p*math.sin(r.spin)
        for j in range(8):
            x = -.48+j*.135
            length = 2.45+.28*math.sin(j*1.7)
            p0 = (r.head[0]+x, r.head[1]+.30)
            p1 = (r.head[0]+x*1.3+sway*.3, 5.15)
            p2 = (r.head[0]+x*1.6+sway, 3.45+length*.20)
            pts = bezier(p0, p1, p2, 18)
            col = HAIR_DARK if j % 3 == 0 else HAIR
            self.line_local(pts, col, .20 if j % 2 == 0 else .15)
            if j in (1, 4, 6):
                line(self.cv, self.r.path([(p[0]+.035, p[1]) for p in pts]),
                     HAIR_LIGHT, .035*SCALE*max(.4, abs(r.sx)))

    def cape(self):
        r = self.r
        if r.night_p <= 0:
            return
        flare = math.sin(math.pi*r.spin_p) if 3 <= r.t < 6 else 0
        walk = math.sin(r.walk_phase) if r.t >= 8 else 0
        left, right = -1.0-.45*flare, 1.0+.55*flare
        bottom = 1.75+.18*flare
        top = 5.55
        left_edge, right_edge = [], []
        for j in range(14):
            u = j/13
            wave = math.sin(u*5.5+r.t*3.1)*(.08+.16*flare)*u
            left_edge.append((left*(.65+.35*u)+wave-.18*walk*u, top-(top-bottom)*u))
            right_edge.append((right*(.65+.35*u)-wave-.25*walk*u, top-(top-bottom)*u))
        pts = [(r.shoulder[0]-.63, top+.08), (r.shoulder[0]+.63, top+.08)] + right_edge + list(reversed(left_edge))
        col = (10, 74, 91, int(235*r.night_p))
        self.poly_local(pts, col)
        self.line_local(left_edge, (72, 195, 181, int(220*r.night_p)), .035)
        self.line_local(right_edge, (44, 153, 155, int(220*r.night_p)), .035)
        for u in (.25, .48, .70):
            p = (left*(.65+.35*u), top-(top-bottom)*u)
            q = (right*(.65+.35*u), top-(top-bottom)*u)
            self.dot_local(p, .045, (100, 230, 209, int(255*r.night_p)))
            self.dot_local(q, .045, (100, 230, 209, int(255*r.night_p)))

    def legs(self):
        r = self.r
        night = r.night_p
        for side, hip, knee, ankle, foot in [
            (-1, (-.31, 3.45+r.bob), r.l_knee, r.l_ankle, r.l_foot),
            (1, (.31, 3.45+r.bob), r.r_knee, r.r_ankle, r.r_foot),
        ]:
            if night > .02:
                col = (14, 86+side*5, 100, int(255*night))
                self.capsule_local(hip, knee, .31, .24, col)
                self.capsule_local(knee, ankle, .22, .15, (11, 65, 84, int(255*night)))
                self.capsule_local(ankle, (foot[0]+.18, foot[1]), .15, .11,
                                   (8, 42, 59, int(255*night)))
                self.dot_local(knee, .08, (83, 194, 177, int(255*night)))
            else:
                self.capsule_local(hip, knee, .25, .20, SKIN_SHADE)
                self.capsule_local(knee, ankle, .18, .12, SKIN_SHADE)

    def skirt(self):
        r = self.r
        if r.t > 3.25:
            return
        p = clamp((r.t-2.0)/1.15)
        if p > 0:
            # Detached skirt: translate, rotate and flutter as one cloth piece.
            dx, dy, ang = 2.5*ease(p), .7*math.sin(p*math.pi)-.5*p, -38*ease(p)
            opacity = int(255*(1-smooth(p)))
        else:
            dx = dy = ang = 0
            opacity = 255
        if opacity <= 0:
            return
        waist_y, hem_y = 3.50, .28
        left, right = [], []
        flutter = .035+.24*p
        for j in range(25):
            u = j/24
            x = -.72-.92*u
            y = waist_y-(waist_y-hem_y)*u
            left.append((x, y+flutter*math.sin(u*12+r.t*5)))
            right.append((-x, y+flutter*math.cos(u*10+r.t*4.3)))
        pts = [(0, waist_y+.12)] + right + list(reversed(left))
        c, s = math.cos(math.radians(ang)), math.sin(math.radians(ang))
        moved = []
        for x, y in pts:
            x, y = x+dx, y+dy
            moved.append((r.sway+x*c-(y-3.5)*s, 3.5+x*s+(y-3.5)*c))
        self.poly_local(moved, (23, 128, 132, opacity), (112, 208, 185, opacity), .018)
        # Jewel-toned panels and embroidered hem follow the same cloth transform.
        for k in range(-2, 3):
            u0 = (k+2)/5
            panel = []
            for j in range(10):
                u = u0+j/9*.19
                x = -.68-.90*u
                y = waist_y-(waist_y-hem_y)*u
                panel.append((x, y))
            for j in reversed(range(10)):
                u = u0+j/9*.19
                x = .68+.90*u
                y = waist_y-(waist_y-hem_y)*u
                panel.append((x, y))
            pp = []
            for x, y in panel:
                x, y = x+dx, y+dy
                pp.append((r.sway+x*c-(y-3.5)*s, 3.5+x*s+(y-3.5)*c))
            col = (42, 163+12*(k % 2), 157, int(opacity*.55))
            self.poly_local(pp, col)
        hem = moved[1:26]
        self.line_local(hem, (211, 190, 111, opacity), .035)
        for q in hem[2::4]:
            self.dot_local(q, .045, (105, 234, 210, opacity))
        if p == 0:
            self.poly_local([(-.74, 3.52), (.74, 3.52), (.70, 3.35), (-.70, 3.35)],
                            GOLD)

    def torso(self):
        r = self.r
        day = [
            (-.78, 5.53), (-.66, 4.85), (-.52, 3.62), (-.34, 3.42),
            (.34, 3.42), (.52, 3.62), (.66, 4.85), (.78, 5.53),
            (.42, 5.84), (-.42, 5.84),
        ]
        self.poly_local(day, (25, 134, 137, int(255*(1-r.night_p))),
                        (188, 177, 108, int(255*(1-r.night_p))), .018)
        if r.night_p > 0:
            night = [
                (-.70, 5.56), (-.53, 4.92), (-.48, 3.66), (-.32, 3.43),
                (.32, 3.43), (.48, 3.66), (.53, 4.92), (.70, 5.56),
                (.36, 5.82), (-.36, 5.82),
            ]
            self.poly_local(night, (12, 82, 99, int(255*r.night_p)),
                            (74, 178, 165, int(255*r.night_p)), .018)
            self.poly_local([(-.50, 3.78), (.50, 3.78), (.47, 3.56), (-.47, 3.56)],
                            (8, 44, 62, int(255*r.night_p)))
            for x in (-.34, 0, .34):
                self.dot_local((r.sway+x, 3.68), .055, (103, 232, 207, int(255*r.night_p)))
        # Necklace and bodice gems remain registered to the torso.
        self.line_local([(-.37, 5.62), (0, 5.35), (.37, 5.62)],
                        (218, 190, 111, 255), .025)
        self.dot_local((r.sway, 5.34), .085, GEM, GOLD, .018)

    def arm(self, side):
        r = self.r
        if side == "L":
            shoulder = (r.shoulder[0]-.70, r.shoulder[1])
            elbow, wrist, ang = r.l_elbow, r.l_wrist, r.l_hand_ang
            pinch, grip = r.l_pinch, r.l_kick
        else:
            shoulder = (r.shoulder[0]+.70, r.shoulder[1])
            elbow, wrist, ang = r.r_elbow, r.r_wrist, r.r_hand_ang
            pinch, grip = r.r_pinch, r.r_kick
        night = r.night_p
        sleeve = (25, 132, 135, 255) if night < .5 else (13, 90, 108, 255)
        self.capsule_local(shoulder, elbow, .34-.10*night, .25-.07*night, sleeve,
                           (152, 190, 157, 255), .012)
        self.capsule_local(elbow, wrist, .23-.06*night, .15-.04*night,
                           (27, 139-night*40, 137-night*30, 255),
                           (175, 190, 151, 255), .010)
        self.dot_local(elbow, .075, GEM)
        self.hand(wrist, ang, pinch, grip, side)

    def hand(self, wrist, angle, pinch, grip, side):
        direction = np.array([math.cos(angle), math.sin(angle)])
        normal = np.array([-direction[1], direction[0]])
        palm_end = np.array(wrist)+direction*.28
        self.capsule_local(wrist, tuple(palm_end), .16, .14, SKIN, SKIN_SHADE, .008)
        # Four articulated fingers, each with two phalanges.
        for j in range(4):
            spread = (j-1.5)*.13
            base = palm_end+normal*spread*.45
            curl = grip*.85+(pinch*.55 if j == 0 else pinch*.20)
            a1 = angle+spread-curl*(1 if side == "R" else -1)
            l1 = .15 if j in (0, 3) else .19
            l2 = .12 if j in (0, 3) else .15
            mid = base+np.array([math.cos(a1), math.sin(a1)])*l1
            a2 = a1-curl*.8*(1 if side == "R" else -1)
            tip = mid+np.array([math.cos(a2), math.sin(a2)])*l2
            capsule(self.cv, self.P(tuple(base)), self.P(tuple(mid)),
                    .060*SCALE*max(.4, abs(self.r.sx)), .050*SCALE*max(.4, abs(self.r.sx)), SKIN)
            capsule(self.cv, self.P(tuple(mid)), self.P(tuple(tip)),
                    .050*SCALE*max(.4, abs(self.r.sx)), .040*SCALE*max(.4, abs(self.r.sx)), SKIN)
        # Opposed thumb; pinch visibly closes against the index finger.
        thumb_base = np.array(wrist)+direction*.10-normal*.10
        ta = angle+(-1.0 if side == "R" else 1.0)+pinch*.65*(1 if side == "R" else -1)
        thumb_mid = thumb_base+np.array([math.cos(ta), math.sin(ta)])*.17
        thumb_tip = thumb_mid+np.array([math.cos(ta+.45*(1 if side == "R" else -1)),
                                        math.sin(ta+.45*(1 if side == "R" else -1))])*.13
        capsule(self.cv, self.P(tuple(thumb_base)), self.P(tuple(thumb_mid)),
                .070*SCALE*max(.4, abs(self.r.sx)), .055*SCALE*max(.4, abs(self.r.sx)), SKIN)
        capsule(self.cv, self.P(tuple(thumb_mid)), self.P(tuple(thumb_tip)),
                .055*SCALE*max(.4, abs(self.r.sx)), .042*SCALE*max(.4, abs(self.r.sx)), SKIN)

    def head(self):
        r = self.r
        if not r.front:
            # Back of the head during the spin: hair covers the face completely.
            self.poly_local([], INK) if False else None
            poly(self.cv, self.H(ellipse(0, 0, .49, .59, n=44)), HAIR_DARK,
                 HAIR, .025*SCALE)
            return
        # Neck and ears behind the face.
        self.poly_local([(-.18, 5.83), (.18, 5.83), (.16, 6.24), (-.16, 6.24)], SKIN_SHADE)
        poly(self.cv, self.H(ellipse(-.44, -.02, .11, .17)), SKIN_SHADE)
        poly(self.cv, self.H(ellipse(.44, -.02, .11, .17)), SKIN_SHADE)
        poly(self.cv, self.H(ellipse(0, 0, .46, .57, n=48)), SKIN, SKIN_SHADE, .012*SCALE)
        # Hair cap with a side part and two face-framing locks.
        cap = [(0, .57), (-.20, .52), (-.39, .34), (-.44, .06), (-.35, .25),
               (-.25, .40), (-.06, .45), (.13, .37), (.33, .24), (.45, .02),
               (.40, .35), (.20, .54)]
        poly(self.cv, self.H(cap), HAIR, HAIR_DARK, .018*SCALE)
        self.line_local([], HAIR) if False else None
        line(self.cv, self.H(bezier((-.35, .30), (-.52, -.35), (-.34, -1.00), 20)),
             HAIR, .13*SCALE)
        line(self.cv, self.H(bezier((.36, .28), (.53, -.30), (.35, -.92), 20)),
             HAIR_DARK, .12*SCALE)
        line(self.cv, self.H(bezier((-.28, .46), (-.10, .56), (.11, .48), 16)),
             HAIR_LIGHT, .045*SCALE)
        self.face()
        if r.hood_p > 0:
            self.hood_front()

    def face(self):
        r = self.r
        blink = 1.0
        for bt in (1.05, 3.55, 6.35, 8.75):
            blink = min(blink, 1-math.exp(-((r.t-bt)/.065)**2))
        eye_open = max(.04, blink)
        for x in (-.17, .17):
            eye = ellipse(x, .02, .115, .075*eye_open, n=24)
            poly(self.cv, self.H(eye), (248, 244, 228, 255))
            if eye_open > .2:
                iris = (x+r.gaze, .015)
                dot(self.cv, self.H([iris])[0], .043*SCALE*max(.4, abs(r.sx)), (35, 137, 139, 255))
                dot(self.cv, self.H([iris])[0], .021*SCALE*max(.4, abs(r.sx)), INK)
                dot(self.cv, self.H([(iris[0]-.012, iris[1]+.014)])[0],
                    .009*SCALE*max(.4, abs(r.sx)), (255, 255, 255, 255))
            line(self.cv, self.H([(x-.11, .075), (x, .095*eye_open+.02), (x+.11, .075)]),
                 INK, .020*SCALE)
            brow_lift = .025*math.sin(r.t*.7)+(.035 if 6 < r.t < 8 else 0)
            line(self.cv, self.H(bezier((x-.10, .20+brow_lift), (x, .24+brow_lift),
                                        (x+.10, .19+brow_lift), 10)),
                 HAIR_DARK, .025*SCALE)
        line(self.cv, self.H([(0, .00), (-.025, -.10), (.02, -.11)]), SKIN_SHADE,
             .014*SCALE)
        smile = r.smile
        mouth = bezier((-.13, -.26), (0, -.34-.08*smile), (.13, -.26), 16)
        if smile > .72:
            lower = bezier((-.11, -.27), (0, -.20), (.11, -.27), 12)
            poly(self.cv, self.H(mouth+list(reversed(lower))), (118, 47, 54, 255))
        line(self.cv, self.H(mouth), (137, 54, 59, 255), .022*SCALE)
        if r.t >= 8.4:
            line(self.cv, self.H([( .06, -.28), (.13, -.30)]), (255, 220, 205, 255),
                 .012*SCALE)

    def hood_front(self):
        r = self.r
        p = r.hood_p
        # The hood rises from the shoulders and settles around the face, not a crossfade.
        line(self.cv, self.H(ellipse(0, .10, .58*p+.03, .68*p+.03, n=48)),
             (10, 74, 91, int(245*p)), .20*SCALE)
        line(self.cv, self.H(ellipse(0, .06, .51*p, .62*p, n=48)),
             (62, 163, 157, int(255*p)), .055*SCALE)
        for a in np.linspace(200, 340, 7):
            x = math.cos(math.radians(a))*.54*p
            y = math.sin(math.radians(a))*.64*p+.06
            self.dot_local(self.r.head_point(x, y), .035, (104, 226, 204, int(255*p)))

    def tiara_and_lockpick(self):
        r = self.r
        if r.t < 5.5:
            if r.front:
                base = self.H([(0, .56)])[0]
                s = SCALE*max(.4, abs(r.sx))
                poly(self.cv, [(base[0]-.18*s, base[1]), (base[0]+.18*s, base[1]),
                               (base[0]+.13*s, base[1]-.10*s), (base[0]-.13*s, base[1]-.10*s)], GOLD)
                for dx in (-.12, 0, .12):
                    dot(self.cv, (base[0]+dx*s, base[1]-.10*s), .035*s, GEM)
            return
        wrist = np.array(r.r_wrist)
        direction = np.array([math.cos(r.r_hand_ang), math.sin(r.r_hand_ang)])
        pos = wrist+direction*.43
        if r.t < 6.8:
            p = smooth((r.t-5.5)/1.3)
            size = .24*(1-p)+.04*p
            pts = [(pos[0]-size, pos[1]-.10), (pos[0]+size, pos[1]-.10)]
            self.line_local(pts, GOLD, .035)
            for dx in (-size, 0, size):
                self.line_local([(pos[0]+dx, pos[1]-.10),
                                 (pos[0]+dx*.35, pos[1]+size)], GOLD, .025)
                self.dot_local((pos[0]+dx*.35, pos[1]+size), .035, GEM)
        else:
            q = smooth((r.t-6.8)/.25)
            a = np.array([math.cos(r.r_hand_ang+math.pi/2), math.sin(r.r_hand_ang+math.pi/2)])
            p1, p2 = pos-a*.42*q, pos+a*.42*q
            self.line_local([tuple(p1), tuple(p2)], (176, 246, 229), .035)
            self.line_local([tuple(p2), tuple(p2+direction*.10)], (176, 246, 229), .025)
            self.dot_local(tuple(p1), .055, GEM)

    def ribbon(self):
        r = self.r
        if not (.95 <= r.t < 3.2):
            return
        shoulder = (r.shoulder[0]+.58, r.shoulder[1]+.10)
        if r.t < 2.4:
            hand = r.r_wrist
            p = clamp((r.t-.95)/1.45)
            ctrl = ((shoulder[0]+hand[0])/2+.35, (shoulder[1]+hand[1])/2-.25)
            pts = bezier(shoulder, ctrl, hand, 24)
            self.line_local(pts, (90, 208, 189), .035)
            self.line_local(pts, (189, 233, 189), .009)
        else:
            p = smooth((r.t-2.4)/.8)
            start = (shoulder[0]+p*1.8, shoulder[1]-p*1.1)
            pts = bezier(start, (start[0]+.6, start[1]+.4), (start[0]+1.2, start[1]-.5), 18)
            col = (90, 208, 189, int(255*(1-p)))
            line(self.cv, self.r.path(pts), col, .03*SCALE)

    def render(self):
        r = self.r
        self.hair_back()
        self.cape()
        self.legs()
        self.skirt()
        self.torso()
        self.arm("L")
        self.head()
        self.arm("R")
        self.ribbon()
        self.tiara_and_lockpick()
        self.cv.flush()
        return self.layer


def background():
    im = Image.open(ROOT/"background.png").convert("RGB")
    s = max(W/im.width, H/im.height)
    im = im.resize((int(im.width*s)+1, int(im.height*s)+1), Image.Resampling.LANCZOS)
    x, y = (im.width-W)//2, (im.height-H)//2
    return im.crop((x, y, x+W, y+H)).convert("RGBA")


BG = background()


def render_frame(t):
    rig = Rig(t)
    frame = BG.copy()
    # Contact shadow is separate from the feet, anchoring the walk cycle.
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sx = rig.root_x
    sd.ellipse((sx-190, GROUND-30, sx+190, GROUND+36), fill=(3, 10, 20, 125))
    shadow = shadow.filter(ImageFilter.GaussianBlur(16))
    frame = Image.alpha_composite(frame, shadow)
    char = CharacterRenderer(rig).render()
    frame = Image.alpha_composite(frame, char)
    # Painterly global grade and subtle film texture.
    arr = np.array(frame.convert("RGB"))
    yy, xx = np.mgrid[0:H, 0:W]
    shade = .96+.05*(1-xx/W)+.03*np.sin(yy/H*math.pi)
    arr = np.clip(arr.astype(np.float32)*shade[..., None], 0, 255).astype(np.uint8)
    if 6.8 <= t < 8:
        q = smooth((t-6.8)/.25)
        p = rig.P(rig.r_wrist[0]+.35*math.cos(rig.r_hand_ang),
                  rig.r_wrist[1]+.35*math.sin(rig.r_hand_ang))
        glow(arr, p, 120*q, (75, 231, 205), .28*q)
    # Slow, single-shot push-in. Character motion remains the primary action.
    z = 1+.045*t/DUR
    cw, ch = int(W/z), int(H/z)
    x0, y0 = (W-cw)//2, (H-ch)//2
    arr = cv2.resize(arr[y0:y0+ch, x0:x0+cw], (W, H), interpolation=cv2.INTER_LANCZOS4)
    return arr


def music_box(freq, dur=1.8):
    n = int(dur*SR); t = np.arange(n)/SR
    sig = (np.sin(2*np.pi*freq*t)*np.exp(-t*2.5)
           + .35*np.sin(2*np.pi*freq*2.006*t)*np.exp(-t*3.7)
           + .16*np.sin(2*np.pi*freq*3.98*t)*np.exp(-t*5.2))
    sig *= np.clip(t/.003, 0, 1)*np.clip((dur-t)/.15, 0, 1)
    return (sig*.6).astype(np.float32)


def bell(freq, dur=2.5):
    n = int(dur*SR); t = np.arange(n)/SR
    sig = np.zeros(n)
    for ratio, amp, decay in [(1, 1, 1.8), (2.01, .4, 2.6), (2.76, .2, 3.5), (4.07, .1, 4.6)]:
        sig += amp*np.sin(2*np.pi*freq*ratio*t)*np.exp(-t*decay)
    sig *= np.clip(t/.002, 0, 1)*np.clip((dur-t)/.25, 0, 1)
    return (sig*.38).astype(np.float32)


def whoosh(dur=.8, seed=1):
    rng = np.random.default_rng(seed)
    n = int(dur*SR); t = np.arange(n)/SR; p = t/dur
    noise = rng.normal(0, 1, n)
    sig = sosfilt(butter(2, [350, 3600], btype="bandpass", fs=SR, output="sos"), noise)
    return (sig*np.sin(np.pi*p)**1.5*.24).astype(np.float32)


def place(mix, sig, start, pan=0, gain=1):
    i = int(start*SR); n = min(len(sig), len(mix)-i)
    if n <= 0:
        return
    a = (pan+1)*math.pi/4
    mix[i:i+n, 0] += sig[:n]*gain*math.cos(a)
    mix[i:i+n, 1] += sig[:n]*gain*math.sin(a)


def make_audio(path):
    mix = np.zeros((int(DUR*SR), 2), np.float32)
    t = np.arange(int(DUR*SR))/SR
    pad = np.sin(2*np.pi*146.83*t)+.45*np.sin(2*np.pi*220*t)+.25*np.sin(2*np.pi*293.66*t)
    pad *= .018*(1+.15*np.sin(2*np.pi*.18*t))
    mix[:, 0] += pad; mix[:, 1] += pad
    place(mix, music_box(880, 1.9), .80, -.15, .60)
    place(mix, whoosh(1.15, 2), 2.05, -.35, .46)
    place(mix, whoosh(.95, 3), 3.10, .25, .42)
    place(mix, whoosh(.65, 4), 5.45, -.15, .25)
    place(mix, bell(1318.51, 2.7), 6.80, .12, .64)
    place(mix, music_box(1975.53, 1.8), 6.84, -.20, .23)
    place(mix, whoosh(.72, 5), 8.02, .40, .35)
    place(mix, music_box(1174.66, 1.5), 9.25, .25, .18)
    n = int(.02*SR); mix[:n] *= np.linspace(0, 1, n)[:, None]
    n = int(.25*SR); mix[-n:] *= np.linspace(1, 0, n)[:, None]
    mix *= .78/(np.max(np.abs(mix))+1e-9)
    wavfile.write(path, SR, (mix*32767).astype(np.int16))


def main():
    (ROOT/"preview_rigged").mkdir(exist_ok=True)
    silent = ROOT/"teal_rigged_silent.mp4"
    audio = ROOT/"teal_rigged_audio.wav"
    final = ROOT/"Teal_Transformation_Rigged_10s.mp4"
    make_audio(audio)
    ff = imageio_ffmpeg.get_ffmpeg_exe()
    cmd = [ff, "-y", "-loglevel", "error", "-nostats", "-f", "rawvideo",
           "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
           "-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "18",
           "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(silent)]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for n in range(int(DUR*FPS)):
        t = n/FPS
        frame = render_frame(t)
        proc.stdin.write(frame.tobytes())
        if n % FPS == 0:
            Image.fromarray(frame).save(ROOT/f"preview_rigged/frame_{int(t):02d}.jpg", quality=92)
            print(f"  {t:.0f}s / 10s", flush=True)
    proc.stdin.close()
    if proc.wait():
        raise RuntimeError("video encoder failed")
    subprocess.run([ff, "-y", "-loglevel", "error", "-i", str(silent), "-i", str(audio),
                    "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac",
                    "-b:a", "192k", "-ar", str(SR), "-shortest", "-movflags", "+faststart",
                    str(final)], check=True)
    print(final)


if __name__ == "__main__":
    main()