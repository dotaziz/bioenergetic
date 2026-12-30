# Exercise guide · Round 3

[Compare the two hairstyles](previews/heads.png) with the [round-two Filament reference](real_heads_2.png).

Only the afro and short hair changed. Each uses eight fitted shells in a single mesh, with **12,656 triangles per style** on either body. Every layer carries the original style's named morphs in order and the same interpolated scalp weights. Only the replacement geometry has new fibre UVs.

| Model | GLB bytes | Bytes saved | Fitted triangles with either style | Sport triangles with either style |
|---|---:|---:|---:|---:|
| Woman | 12,686,848 | 44,204 | 76,274 | 64,000 |
| Man | 11,806,080 | 64,732 | 79,084 | — |

## What changed

- **Afro** · Removed all square cards. A close inner layer covers the scalp. The rounded outer volume clears the ears, with fine curl strokes and decreasing coverage toward the tips. A depth-writing mask keeps the layers independent of draw order.
- **Short** · Tapered the cut from about 10 mm of growth at the crown into the forehead, sides and nape. Masking left a speckled line on light skin, so the crop uses matte, blended shells stored from inside to outside. Drawing both sides closed a pale strip visible when looking up.

## Review

| Body | Afro portraits | Short portraits | Full body |
|---|---|---|---|
| Woman | [12 views](previews/woman-afro.png) | [12 views](previews/woman-short.png) | [24 views at 540 px](previews/woman-540.png) |
| Man | [12 views](previews/man-afro.png) | [12 views](previews/man-short.png) | [24 views at 540 px](previews/man-540.png) |

The sheets show front, 38°, profile and back views on dark, warm and light skins paired with the base, B and C face shapes. I saw no scalp gaps in the [20 pose checks](previews/poses.png), including 75° down, 65° back and 80° turns. The [540 px motion samples](previews/motion.png) show eight successive half-degree steps per row. I saw no obvious shimmer or moiré.

The software previews used mipmapped hair textures and the exported triangle order. Across 12 short-hair portraits, changing to a separate far-side then near-side pass altered at most 0.061% of the image pixels by more than 10 levels in any 8-bit channel. No per-triangle sorting was needed for the crop.

Both [serial builds](specs/001-guide/plan.md) peaked below 625 MiB each. `uv run --no-sync python verify.py out` passed for all 15 visibility combinations. It checks the tighter round-two file limits, shell topology, layer order, opacity, skinning and morphs. Checksums match the accepted geometry, UVs, materials, textures, skin JPEGs, joint data and skeleton files.

## Suggestions

Check the crop's fade and the afro's outer curls in the Android app under Filament, 4× MSAA and AgX. Device frame time, temporal stability on the phone and the full 105-animation library remain unverified. The earlier styles, comparison, outfits and blink sheets in the workspace are from round two.
