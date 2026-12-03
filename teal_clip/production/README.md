# Teal transformation — AI animation production package

This folder contains the reproducible, non-media parts of the 10-second
princess-to-thief shot:

- `CHARACTER_LOCK.md` — canonical model-sheet rules and palette;
- `PRODUCTION_GUIDE.md` — story timing, prompt rules, take selection and QC;
- `key_poses.json` — 18 key poses and the exact prompts/keyframe positions for
  two 5-second clips;
- `anisora_keyframes.ipynb` — runnable CUDA notebook for three seeded takes,
  joining, conforming and optional sound muxing;
- `asset_manifest.json` — dimensions and SHA-256 hashes for the local key art.

The generated PNG/JPG/MP4/WAV assets live beside these files but are excluded
from Git. Keep `images/` with the notebook when moving to a GPU machine.

A Drive-ready ZIP of the exact model sheet, 18 key poses, prompts, guide and
notebook is available here:
https://drive.google.com/file/d/1YiB5euaStDnFY08fzWZa1cSn_gP4N6tg/view?usp=drivesdk

## Quick start

1. Read `CHARACTER_LOCK.md` and `PRODUCTION_GUIDE.md`.
2. On a suitable CUDA machine, install/open Jupyter and open
   `anisora_keyframes.ipynb`.
3. Set `ANISORA_REPO` and `ANISORA_CKPT_DIR` if the defaults are not correct.
   The notebook can clone AniSora and download the V3.1 weights when its setup
   flags are enabled.
4. Generate three takes. Do not finish the first result automatically.
5. Review face/hand stability, real walking and spinning, fabric motion and the
   5-second join. Select a take, clean it up, add the music-box/lockpick sound
   mix, and only then export the final 1080×1920 H.264 master.

The current sandbox has no CUDA GPU and cannot run this model. The presence of
this package does not mean that footage has been generated.