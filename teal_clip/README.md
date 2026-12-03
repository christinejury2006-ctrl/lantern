# Teal transformation — animation production notes

This directory contains experiments and production tooling for a 10-second
portrait shot. **The coded puppet is only a motion prototype.** It is not a
substitute for drawn or generatively rendered character animation.

## Why the prototype looks limited

`rigged_clip.py` draws a vector puppet and animates its joints. It can block
out timing, silhouettes, hand paths, facial poses, and a walk cycle, but it
cannot produce the painterly line work, facial detail, cloth deformation, or
nuanced acting of a finished 2D shot. The generated MP4s and images are
intentionally excluded from Git.

## Current production package

`production/` contains the locked character rules, 18 key poses, the exact
half-second timing map, three-take prompt set and an AniSora arbitrary-keyframe
notebook. Start with `production/README.md` and
`production/PRODUCTION_GUIDE.md`. The generated model sheet, key images and
video outputs are deliberately excluded from Git; `asset_manifest.json` records
their hashes for transfer to a GPU machine.

The extra in-between keys guide the ribbon pull, full spin and walk at
half-second intervals. They are constraints for a temporal model, not a
slideshow. No AI-generated footage has been accepted yet.

## Production route

For final-quality motion, use a temporal animation model rather than a chain
of independent stills:

1. **Character lock.** Create front/side/three-quarter model sheets and a
   colour palette for the teal princess. Reuse the same references in every
   shot.
2. **Key poses.** Draw or generate the story's important poses: ribbon reach,
   ribbon pull, skirt release, thief-outfit reveal, spin, tiara fold,
   lockpick glow, hood up, and the first two walk steps.
3. **Generative in-betweens.** Run a model that conditions on adjacent poses
   and time. [ToonCrafter](https://github.com/Doubiiu/ToonCrafter) is the
   closest open research implementation of cartoon inbetweening; it generates
   up to 16 frames per pass from two cartoon keyframes. For portrait anime
   shots, [AniSora](https://github.com/bilibili/index-anisora) also supports
   image-to-video, first/last-frame guidance, arbitrary keyframes, and motion
   masks.
4. **Generate short takes.** Split the 10 seconds into 2–4 shots. Generate
   2–3 takes per shot, then select for acting and facial stability. At 12 fps
   the shot needs 120 drawings; at 24 fps it needs 240. Anime is often timed
   on twos (12 drawings per second) and conformed to 24/30 fps.
5. **Cleanup and finish.** Repair faces/hands, stabilise colour and line
   shimmer, upscale, composite the painterly background, and add sound. Do
   not expect raw model output to be final animation.

ToonCrafter's public implementation is 512×320 and needs roughly 12–24 GB of
GPU VRAM. Portrait delivery therefore needs a portrait-capable model or a
carefully planned crop/outpaint; simply stretching its output to 1080×1920
will not produce good results.

## Local tool setup

```bash
./tools/setup_tooncrafter.sh
```

The script fetches third-party source only. It deliberately does not vendor
the repository or download model weights. A CUDA GPU and the upstream
pretrained checkpoint are required for actual inference.

For the prototype renderer only:

```bash
python3 -m venv .venv
.venv/bin/pip install -r teal_clip/requirements.txt
.venv/bin/python teal_clip/rigged_clip.py
```

Generated media stays local and is ignored by Git. Finished videos can be
uploaded to Drive from the workspace.
