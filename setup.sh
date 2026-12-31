#!/bin/sh
# Developer-machine setup (needs internet): fetch tinyasr, build the Rust library, unpack the models.
set -eu
cd "$(dirname "$0")"
PIN=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
[ -d /opt/homebrew/opt/rustup/bin ] && PATH="/opt/homebrew/opt/rustup/bin:$PATH"
[ -d third_party/tinyasr ] || git clone https://github.com/dkaraush/tinyasr third_party/tinyasr
git -C third_party/tinyasr checkout -q "$PIN"
rustup target add aarch64-linux-android x86_64-linux-android
for t in aarch64-linux-android x86_64-linux-android; do
    (cd third_party/tinyasr && cargo build --release --features c-api --target "$t")
done
mkdir -p app/src/main/assets
gunzip -c third_party/tinyasr/models/bn.tzf.gz > app/src/main/assets/bn.tzf
gunzip -c third_party/tinyasr/models/silero_vad.onnx.gz > app/src/main/assets/silero_vad.onnx
