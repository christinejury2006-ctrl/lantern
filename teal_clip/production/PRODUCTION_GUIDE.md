# Teal transformation — timing and prompt guide

## Current status

The locked model sheet, 18 key poses, timing map, prompts and GPU notebook are
prepared. **No AI-generated footage has been accepted yet.** The earlier
motion-comic and vector-puppet videos are prototypes only and must not be
uploaded as the finished shot.

The extra in-between drawings are important: the fast ribbon action and spin
are guided at half-second intervals, and the walk has a dedicated passing
pose. They are constraints for a temporal video model, not drawings to
crossfade. AniSora generates 81 frames per 5-second clip; the notebook then
conforms the selected takes to the 10-second, 30 fps delivery.

## Story and camera timing

One unbroken slow push-in in the moonlit tower room:

| Time | Story beat | Motion requirement |
|---|---|---|
| 0–3 s | Ribbon pull and skirt release | Reach, grasp, pull, release; real preparatory steps, hand/finger articulation, facial focus, skirt and hair follow-through |
| 3–6 s | Full-body spin and thief reveal | Planted/pushing foot, crossing step, torso twist, arms at different heights, cape reveal, controlled landing |
| 6–8 s | Tiara becomes glowing teal lockpick | Two-hand manipulation, finger motion, magical fold/glow, eye line and delighted sly reaction |
| 8–10 s | Hood, glance and exit | Hood raise, eye/head acting, first step, walk passing pose, cape/hair drag, exit through frame right |

There is no dialogue or on-screen text. The final sound pass needs the
music-box note and the lockpick bell chime; no other dialogue is required.

## Keyframe map

The model works at 16 fps with 81 frames per clip. Its arbitrary-frame control
rounds guide positions to latent frame slots, so every guide below sits on a
0.5-second boundary (frames 0, 8, 16 … 80).

### Clip A — 0.0 to 5.0 seconds

| Local time | Position | Key | Purpose |
|---|---:|---|---|
| 0.0 s | 0.0 | `01_ribbon_reach` | Opening silhouette |
| 0.5 s | 0.1 | `01b_ribbon_reach_mid` | Hand closes around ribbon |
| 1.0 s | 0.2 | `02_ribbon_pull` | Main pull |
| 1.5 s | 0.3 | `02b_ribbon_pull_through` | Ribbon travels; body prepares to turn |
| 2.0 s | 0.4 | `03_skirt_release` | Skirt release |
| 2.5 s | 0.5 | `03b_spin_entry` | Push-off and first turning step |
| 3.0 s | 0.6 | `04a_spin_quarter` | Profile/quarter turn |
| 3.5 s | 0.7 | `04_spin_cape` | Main cape reveal |
| 4.0 s | 0.8 | `04b_spin_back` | Rear view and crossing feet |
| 4.5 s | 0.9 | `04c_spin_three_quarter` | Face returns; landing foot reaches |
| 5.0 s | 1.0 | `04d_spin_complete` | Stable join pose |

### Clip B — 5.0 to 10.0 seconds

| Local time | Position | Key | Purpose |
|---|---:|---|---|
| 0.0 s (5.0 s overall) | 0.0 | `04d_spin_complete` | Same file as clip A's final guide |
| 0.5 s (5.5 s overall) | 0.1 | `05_tiara_fold` | Tiara lift and fold begins |
| 1.5 s (6.5 s overall) | 0.3 | `06_lockpick_glow` | Glowing lockpick reveal |
| 2.5 s (7.5 s overall) | 0.5 | `07_hood_up` | Hood and sly expression |
| 3.5 s (8.5 s overall) | 0.7 | `07b_hood_glance_step` | Glance and first exit step |
| 4.0 s (9.0 s overall) | 0.8 | `08_walk_exit` | Traveling walk |
| 4.5 s (9.5 s overall) | 0.9 | `08b_walk_passing` | Walk-cycle passing pose |
| 5.0 s (10.0 s overall) | 1.0 | `09_exit_edge` | End buffer outside frame right |

The full machine-readable map is in `key_poses.json`.

## Prompt rules

Every clip prompt must contain the exact phrase:

> consistent character design, same outfits across shots

Use **medium motion strength**. In AniSora V3.1 the notebook uses motion score
`3.0`; do not raise it to the high end because faces and hands are more likely
to warp. The notebook also sets aesthetic score `5.5`, 81 frames per clip,
40 sampling steps and the 480p shift setting.

If fabric looks stiff, enable `STIFF_FABRIC_FIX` in the notebook. This appends
the exact phrase:

> fabric flowing in an unseen breeze

Do not add camera cuts, extra characters, costume changes beyond the scripted
transformation, dialogue, captions or logos. Keep the prompts in
`key_poses.json` as the source of truth so all takes use identical wording.

## Generate three takes

1. Put the model sheet and all key poses in `images/`.
2. Open `anisora_keyframes.ipynb` on a CUDA machine with the AniSora V3.1
   checkpoint. Follow the setup cells, then run all generation cells.
3. The notebook creates `outputs/anisora/take_01`, `take_02` and `take_03`.
   Each contains `clip_A.mp4`, `clip_B.mp4` and the exact prompt file.
4. Review all three takes before joining. Different seeds are intentional;
   select the best acting and facial stability, not merely the sharpest frame.
5. Set `TAKE_TO_FINISH` and run the finishing cells. The join removes the
   duplicate join frame, conforms to 30 fps and scales to 1080×1920.

The public ToonCrafter checkpoint is 512×320 and is not the preferred route
for this portrait shot. The notebook therefore uses AniSora's portrait-capable
arbitrary-keyframe path. Do not stretch landscape output to make it fit.

## Selection and cleanup checklist

Reject a take if any of these are visible:

- face identity changes, waxy/warped features, asymmetrical eyes or bad blinks;
- fingers fuse, hands melt, arms bend through the torso, or the tiara/lockpick
  changes structure without a readable transformation;
- feet skate instead of planting, the spin reads as a flat rotation, or the
  walk lacks a passing pose and weight transfer;
- lavender/teal costume elements flicker after the reveal;
- the cape behaves like a rigid board, or hair/fabric has no follow-through;
- the tower window, furniture or architecture swims independently;
- the camera cuts, reverses, or changes speed abruptly at the 5-second join;
- text, subtitles, logos or watermark-like marks appear.

Raw model output is not final animation. Clean face/hand defects, stabilise
line and colour shimmer, repair the join, composite the approved painterly
background where necessary, and upscale conservatively. Avoid over-smoothing
skin or using sharpening to hide weak source art.

## Finish and sound

The finishing cells create a silent master first. Supply the approved sound
mix at `audio/final_mix.wav` to mux it without re-encoding the picture. The
mix should retain:

- the music-box note at the opening/transformation;
- the lockpick bell chime on the glow reveal;
- no dialogue and no on-screen text.

Upload only selected, cleaned takes and the final encode to Drive. Do not
upload the rejected motion-comic version.