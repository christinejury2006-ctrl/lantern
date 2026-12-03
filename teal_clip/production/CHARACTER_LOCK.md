# Character lock — princess / teal thief

## Canonical reference

`images/00_character_model_sheet.png` is the canonical model sheet. It is a
production asset and is intentionally **not committed to Git**. Keep it beside
the key poses when running the notebook or handing the shot to another artist.

The model sheet shows the character in the lavender princess gown and the teal
thief outfit. Every generated take must use the same reference. Do not replace
it with a frame sampled from an earlier generation; that causes design drift.

## Non-negotiable design features

- Young adult woman; consistent facial structure, violet eyes and fair skin.
- Long, wavy auburn hair with the same hairline and volume in every shot.
- Small gold tiara in princess form; it becomes the teal lockpick at 6–8 s.
- Princess outfit: lavender off-shoulder ballgown, ivory corset ribbon and
  matching slippers.
- Thief outfit: fitted teal high-collared top, teal trousers/skirt silhouette
  as shown on the model sheet, short hooded cape and dark boots.
- Slim, believable adult proportions. No age changes, body-shape changes,
  outfit additions, extra fingers, extra limbs or changing hair colour.
- Moonlit tower room, arched window and painterly blue-hour lighting remain
  spatially stable during the slow push-in.

## Working palette

These values are a cleanup and compositing guide sampled/derived from the
current model sheet. They are not a licence to flatten the painterly shading.

| Role | Hex | Use |
|---|---|---|
| Ivory highlight | `#F6E9D7` | Corset ribbon, moonlit fabric highlights |
| Skin light | `#DEC2A9` | Warm skin midtone |
| Auburn hair | `#993228` | Main hair mass |
| Hair shadow | `#502E28` | Deep hair and line accents |
| Hair warm light | `#A1614E` | Hair planes turned toward moonlight |
| Teal cloth | `#2C5D5A` | Thief outfit base |
| Teal light | `#2C7A85` | Cape and outfit highlights |
| Muted teal shadow | `#596D61` | Cool cloth shadows |
| Moonlit neutral | `#9CA794` | Desaturated reflected light |
| Antique gold | `#A48E73` | Tiara and lockpick metal accents |

For final glow effects, use a saturated teal in the `#4FFFE1` family as an
emissive accent, while preserving the darker cloth colours above.

## Reference discipline

1. Use `00_character_model_sheet.png` as the identity reference for every new
   key pose and every repair.
2. Use the adjacent key poses as motion references, not as a licence to redraw
   the face or change costume details.
3. Reuse `04d_spin_complete.png` unchanged as clip A's final keyframe and clip
   B's first keyframe. This is the 5-second join.
4. Reject any take with identity drift, outfit flicker, face warping,
   melting hands, foot sliding, or a background that appears to move
   independently of the camera.
5. Never use the rejected vector-puppet footage as visual training/reference
   material for this shot.

`asset_manifest.json` records the current file hashes. If a reference changes,
regenerate the manifest and treat it as a new design version rather than
silently mixing versions.