#!/usr/bin/env bash
# Fetch the open-source ToonCrafter research code without vendoring it.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="$ROOT/tools/ToonCrafter"
REPO="https://github.com/Doubiiu/ToonCrafter.git"

if [[ ! -d "$TARGET/.git" ]]; then
  git clone --depth 1 "$REPO" "$TARGET"
else
  git -C "$TARGET" pull --ff-only
fi

cat <<'MSG'

ToonCrafter source is ready. To run it you need a CUDA GPU (typically
12–24 GB VRAM) and the pretrained weights:

  1. Create the Python 3.8 environment described by the upstream README.
  2. Install tools/ToonCrafter/requirements.txt.
  3. Download model.ckpt from:
     https://huggingface.co/Doubiiu/ToonCrafter
  4. Place it at:
     tools/ToonCrafter/checkpoints/tooncrafter_512_interp_v1/model.ckpt
  5. Run the upstream Gradio app or inference script from the repository root.

This sandbox has no CUDA GPU and cannot fetch the Hugging Face weights, so
the setup script intentionally downloads source code only.
MSG
