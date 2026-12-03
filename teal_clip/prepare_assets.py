#!/usr/bin/env python3
from pathlib import Path
import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent
W, H = 1200, 2133


def cover(im):
    h, w = im.shape[:2]
    s = max(W/w, H/h)
    nw, nh = int(np.ceil(w*s)), int(np.ceil(h*s))
    r = cv2.resize(im, (nw, nh), interpolation=cv2.INTER_LANCZOS4)
    x, y = (nw-W)//2, (nh-H)//2
    return r[y:y+H, x:x+W].copy()


def clean_components(a, min_area=500):
    n, lab, stats, cents = cv2.connectedComponentsWithStats((a > 0).astype('uint8'), 8)
    keep = np.zeros_like(a)
    for j in range(1, n):
        x, y, w, h, area = stats[j]
        cx, cy = cents[j]
        if area > min_area and W*.08 < cx < W*.92:
            keep[lab == j] = 255
    return keep


def extract_reference():
    src = np.array(Image.open(ROOT/"assets/teal_reference.png").convert("RGB"))
    h, w = src.shape[:2]
    for i, name in enumerate(["teal_day", "teal_night"]):
        cell = src[:, i*w//2:(i+1)*w//2].copy()
        ch, cw = cell.shape[:2]
        mask = np.zeros((ch, cw), np.uint8)
        bg, fg = np.zeros((1, 65)), np.zeros((1, 65))
        cv2.grabCut(cell, mask, (12, 10, cw-24, ch-20), bg, fg, 8, cv2.GC_INIT_WITH_RECT)
        a = np.where((mask == 1) | (mask == 3), 255, 0).astype('uint8')
        a = cv2.morphologyEx(a, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
        n, lab, stats, cents = cv2.connectedComponentsWithStats((a > 0).astype('uint8'), 8)
        keep = np.zeros_like(a)
        for j in range(1, n):
            x, y, ww, hh, area = stats[j]
            if area > 300:
                keep[lab == j] = 255
        a = cv2.GaussianBlur(keep, (3, 3), 0)
        ys, xs = np.where(a > 10)
        rgba = np.dstack([cell, a])
        Image.fromarray(rgba[ys.min():ys.max()+1, xs.min():xs.max()+1]).save(ROOT/f"assets/{name}.png")


def segment_keyframes():
    meta = {
        "01_gown.png": (168, 2047, "teal_day", 50),
        "02_spin.png": (260, 2005, "teal_night", 85),
        "03_lockpick.png": (190, 2047, "teal_night", 55),
        "04_hood.png": (210, 2065, "teal_night", 60),
    }
    for p in sorted((ROOT/"keyframes").glob("*.png")):
        src = cover(np.array(Image.open(p).convert("RGB")))
        top, bottom, prior_name, pad = meta[p.name]
        prior_src = np.array(Image.open(ROOT/f"assets/{prior_name}.png").getchannel("A"))
        ph = bottom-top
        pw = int(prior_src.shape[1]*ph/prior_src.shape[0])
        prior = cv2.resize(prior_src, (pw, ph), interpolation=cv2.INTER_LANCZOS4)
        canvas = np.zeros((H, W), np.uint8)
        x0, y0 = 600-pw//2, top
        xa, xb = max(0, x0), min(W, x0+pw)
        ya, yb = max(0, y0), min(H, y0+ph)
        canvas[ya:yb, xa:xb] = prior[ya-y0:yb-y0, xa-x0:xb-x0]
        allowed = cv2.dilate(canvas, np.ones((pad*2+1, pad*2+1), np.uint8))
        if "02_" in p.name:
            cv2.ellipse(allowed, (600, 1000), (500, 650), 0, 0, 360, 255, -1)
            allowed[1600:] = cv2.dilate(canvas, np.ones((51, 51), np.uint8))[1600:]
        sure_fg = cv2.erode(canvas, np.ones((19, 19), np.uint8))
        mask = np.full((H, W), cv2.GC_BGD, np.uint8)
        mask[allowed > 0] = cv2.GC_PR_FGD
        mask[sure_fg > 180] = cv2.GC_FGD
        bg, fg = np.zeros((1, 65)), np.zeros((1, 65))
        cv2.grabCut(src, mask, None, bg, fg, 6, cv2.GC_INIT_WITH_MASK)
        a = np.where((mask == 1) | (mask == 3), 255, 0).astype('uint8')
        a[allowed == 0] = 0
        a = cv2.morphologyEx(a, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
        a = cv2.morphologyEx(a, cv2.MORPH_CLOSE, np.ones((5, 5), np.uint8))
        a = clean_components(a)
        a = cv2.GaussianBlur(a, (3, 3), 0)
        Image.fromarray(np.dstack([src, a])).save(ROOT/f"cutouts/{p.name}")
        print(p.name, round((a > 20).sum()/(W*H)*100, 1))


(ROOT/"cutouts").mkdir(exist_ok=True)
(ROOT/"preview").mkdir(exist_ok=True)
extract_reference()
segment_keyframes()
bg = cover(np.array(Image.open(ROOT/"background.png").convert("RGB")))
Image.fromarray(bg).save(ROOT/"background_normalized.png")