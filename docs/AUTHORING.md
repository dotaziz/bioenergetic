# Writing an exercise

One JSON file per exercise in `content/exercises/<id>.json`. It holds the words and the movement. The app plays it live on a 3D person, so there is no video.

## What good looks like

Someone who has never seen the book can follow the guide without stopping, feels safe, and understands why they are doing it. The movement is slow, human and true to the book: weight shifts before a step, a breath before an effort, no teleporting, no robot symmetry in free movements such as shaking.

Study these first: `e004` (standing), `e005` (lying), `e062` (face), `e083` (stool), `e095` (two people).

## Words

- Your own words, never the book's. The checker rejects any 8 words in a row that match the book.
- Plain English, short sentences, "you". No dashes or semicolons. No health claims ("may help", never "cures"). No achievement talk: trembling, tears or nothing at all are equally fine.
- Hips, pelvis and backside are neutral anatomy. Describe and show those exercises as plain mobility work, never suggestively.
- `title`, `number`, `page`, `section` are copied from `content/catalogue.json`.
- `purpose`: one sentence, up to 22 words. `why`: 25 to 65 words on what it does and the idea behind it, faithful to the book. Say "Lowen saw..." for his theories and never state them as medical fact.
- `feels`: 2 to 4 sensations people may have. `steps`: 3 to 7. `notice`: 2 to 4 questions. `cautions`: 1 to 4, specific to this exercise.
- `cues`: 5 to 14 lines spoken while the guide moves, each up to 15 words and starting just before the movement it describes. The first is at 0. Leave quiet stretches of 6 to 12 seconds.
- `position`: standing, crouching, sitting, kneeling, on all fours, lying on your back, lying face down, over the stool, with a partner.
- `equipment` (only when needed), using these names: Mat, Chair, Sturdy chair, Mattress, Bed, Rolled blanket, Folded blanket, Towel, Tennis racket, Jump rope, Wooden dowel, "Bioenergetic stool or a firm stool with a rolled blanket".
- Leave `partner` out unless it is the partner section or the tantrum (`e076`), where it is `true`.

## Safety, stricter than the 1977 book

- After a backward arch, set `"followUp": "e001"`. Always for the stool (e083 to e087).
- Stool: under a minute the first time, two at most, someone nearby, not with back or neck injury, osteoporosis, a heart condition or pregnancy unless a doctor agrees. A second chair or stool must not slide.
- Head rolls and neck work: small, slow, no forced circles, stop if dizzy. Deep crouch, thigh and foot stretches: knee warning. Jumping: knees, ankles, pelvic floor, soft floor.
- Hitting and kicking: mattress or bed only, clear space, loose joints, stop if it hurts, stop when you want to. The tantrum: never alone.
- Lower back massage and back walk: not with back trouble, osteoporosis or pregnancy. Back walk: partner clearly lighter, a chair or wall to hold, off the spine, stop at a word.
- Trembling exercises: come out slowly, stop when you want to.
- If the book tells people to push through pain, do not. Say where to stop instead.

## Movement

- `seconds` 45 to 150, usually 60 to 80, and `clip.end` equals `seconds`. `loopFrom` 0, so end close to how you began (one eased frame back to the start pose).
- `still`: the second that shows the exercise best, for its card.
- World: metres and degrees, +Y up. A standing guide faces +Z and their left is +X. Rotations are [pitch, yaw, roll]: + bends forward, turns left, leans right.
- The fields are documented in `core/src/commonMain/kotlin/app/bioenergetic/core/motion/Pose.kt` and `Clip.kt`. Read both. A frame inherits everything it leaves out. `base` starts from a pose in `content/poses.json` (stand, lie, sit, kneel).
- An inherited `hand` or `ball` stays fixed in the world while the body moves, which keeps feet planted. Move the target when the body moves away. When you switch an arm or leg between placed (`hand`, `ball`) and swung (`swing`), write the whole limb.
- `root.settle` rests the torso on a surface: 0.015 on the mat, 0.13 on the mattress, 0.44 on the bed, about 0.45 on the chair seat (check it). Use it whenever the body lies down.
- Lying face down is root pitch +90 (head towards +Z), on the back is -90 (head towards -Z).
- Ease: `soft` for most, `quick` for a kick, blow or snap, `steady` for turning or swinging evenly. Give a blow a slower wind-up and a small rebound.
- `tremor` 0 to 1 only where the book expects trembling. `breath` 0 to 1 only to show a held or guided breath.
- Free, repeated movement needs small differences each time. Write a small Python generator in your work folder rather than typing dozens of frames, and round numbers to 3 places. Files stay under 60 KB.
- Props: `mat` 0.75 x 2.0 top 0.015; `mattress` 1.0 x 2.0 top 0.13; `bed` 1.4 x 2.05 top 0.44; `chair` seat 0.42 wide, top 0.45, back at local +z 0.20, 0.90 high; `stool` roll centre at y 0.70, radius 0.09; `roll` radius 0.075; `blanket` 0.55 x 0.06 x 0.45; `dowel` 0.5 long, radius 0.0127. Fields: kind, pos, turn, size (a scale). Shapes: `tools/character/props.py`.
- A racket can be held: add {"kind":"racket","hold":"guide.R"} to `clip.props`. Rope cannot be shown; move and grip as if it were there, with `fingersL`/`fingersR` curl about 0.9.
- Face weights: blinkL, blinkR, eyesWide, browsUp, browsDown, noseWrinkle, lipsReach, lipsPurse, lipsRetract, showTeeth, smile.
- Two people: `actors` with `who` "guide" and "partner". The guide is a woman of 1.68 m, the partner a man. Hands must visibly touch where they work. Use `where` to find joints.
- Camera: `target`, `turn` (from the front towards their left), `lift`, `distance`. The whole movement stays in view with a little room. Show the working side.

## Check, look, fix

1. `studio.sh check` must say OK: no missed targets, nothing through the floor, no broken joints.
2. `check.py` must say OK.
3. `studio.sh sheet <json> <png> t,t,t,t,t` and LOOK at the picture. Top row is the app's camera, bottom row is the side. Compare with the book's drawing. Look for limbs through the body or props, floating or sinking, hands that miss, twisted wrists, a body balanced where it would fall. Sample the moments between frames as well.
4. Fix and look again until it is right. Expect several rounds.

Only edit the exercise files you were given. Never edit shared files, code or another exercise. Report engine limits instead of working around them badly.
