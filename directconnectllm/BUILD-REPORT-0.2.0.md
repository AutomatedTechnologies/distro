# DirectConnectLLM 0.2.0 — bundled-runtime remedy build report

Date: 2026-12-27. Status: testing, NOT published. No census,
no GitHub writes, no publish (per task). Rig read-back on
Justin's Catalina Air outstanding — that is the acceptance
test; nothing here claims it.

## Defect remedied

0.1.0 on Catalina: "No local runtime connected. Ollama did not
answer at http://localhost:11434", chat dead. Download worked;
running the GGUF required Ollama, which does not run on
Catalina. 0.2.0 bundles llama.cpp llama-server and runs the
downloaded GGUF itself. Ollama and a custom endpoint remain
options, no longer requirements.

## Runtime route: measured, not assumed

Option (1), official release asset, is impossible at the
10.15 x86_64 floor:

- llama.cpp b13728 (2026-12-26, commit
  `3aac6b7107c80316abaf2920ec48f579485fca27`) publishes **no
  macOS x86_64 asset** — macOS arm64 only
  (`llama-b13728-bin-macos-arm64.tar.gz`, 17,924,230 bytes,
  sha256 `df626b08…a96c`).
- That arm64 `llama-server` Mach-O: `LC_BUILD_VERSION`
  **minos 13.3.0**, sdk 26.5.0, links `@rpath` dylibs and
  `/usr/lib/librdma.dylib`. Parsed with
  `tools/check-macho.py`; FAIL on arch, minos, and linkage.

Option (2), source build at the floor, shipped:

- Pinned source tarball
  `https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b13728`,
  41,899,254 bytes, sha256
  `542d73dbb3bf243fc040eb16563eb83f68384dc8818bc1e5d73e46c93804e07e`
  (gated in `tools/build-llama-server.sh`).
- Shipped binaries: zig 0.17.1 cross-compile from Linux,
  `-target x86_64-macos.10.15`, static llama/ggml, CPU only
  (Metal/BLAS/Accelerate/OpenMP/OpenSSL off), symbols stripped
  at link (`-Wl,-S`; zig objcopy cannot strip Mach-O).
  Two build defects found and fixed in the script: GNU ar
  archives are unreadable by zig's Mach-O linker (script now
  exports `AR`/`RANLIB` = zig ar/ranlib before first CMake
  configure), and CMake needs `install_name_tool`/`otool`
  shims when cross-compiling.
- macOS CI (`verify-0.2.0.sh`) rebuilds the same pinned source
  natively with `MACOSX_DEPLOYMENT_TARGET=10.15` and executes
  the shipped zig-built bytes; the two builds are not claimed
  byte-identical.
- Two CPU variants, chosen at runtime from sysctl features,
  with automatic baseline fallback if the chosen binary dies
  on a signal before healthy (SIGILL class):
  - `llama-server-avx2` — SSE4.2+AVX+AVX2+BMI2+FMA+F16C
    (Haswell/Broadwell and later), 17,791,940 bytes,
    sha256 `c0abbb2d7d7755a422166cd0ceefba5ec9e5788c4632827b4af47a4e8c20bf76`
  - `llama-server-baseline` — SSE4.2+AVX+F16C (Ivy Bridge-era
    Catalina Macs), 17,751,110 bytes,
    sha256 `aacc7c810aa66aa5d8b96c11bc509a1199f39766484b3cb720841efffb963c0e`
- Both Mach-O gated (suite + `tools/check-macho.py`): x86_64,
  minos 10.15.0, linked libraries = `/usr/lib/libSystem.B.dylib`
  only. Provenance + MIT licence in `runtime-bin/PROVENANCE.txt`
  and `LICENSE-llama.cpp`, copied into the bundle at
  `Contents/Resources/llama/`.

llama-server over llama-cli, deliberately: the model loads
once and stays resident across messages (per-turn reload of
multi-GB weights on a 4 GB Air would repeat the defect), the
model's own chat template applies server-side, streaming and
Stop are HTTP-native, and embedding models get a real
`--embedding` mode.

## Chat path (BundledRuntime.java)

- Default route in the UI ("Bundled llama.cpp", selected).
  Send refuses exactly when the model is not downloaded
  (state + path named, input kept, nothing simulated).
- Spawns `llama-server -m ~/Library/Application
  Support/JavaDistro/models/<modelFile> --host 127.0.0.1
  --port <ephemeral> --alias directconnectllm -c 2048
  -t <cores/2, cap 4> -b 512 -ub 128 --parallel 1
  --load-mode mmap --flash-attn off --no-warmup --no-webui`.
  Context cap 2048 and mmap are stated in the UI; history is
  trimmed to the cap, replies cap at 768 tokens.
- Health-polls `/health` (timeout scales with file size, cap
  5 min); early exit surfaces exit code + exact server log
  tail. Resident reuse per model; model/mode switch respawns;
  shutdown hook stops the server.
- Stop button disconnects the stream (all three routes);
  partial reply is kept and marked stopped.
- Embedding models: `--embedding --pooling cls`
  (EmbeddingGemma) / `mean` (nomic, mxbai), ctx 1024, vector
  summary, never chat. Explicit pooling because a GGUF
  without pooling metadata otherwise fails `/v1/embeddings`
  with HTTP 400 — measured against b13728, then fixed.
- Runtime-absent only when the binary is missing/broken,
  with searched paths / exact error. `--runtime-info`,
  `--bundled-chat <gguf> <prompt>`, `--bundled-embed` CLI
  modes for CI and rig diagnosis.

## Verification (this build, Linux)

- Gate suite: **802 pass, 0 fail** (integrity 563,
  search/filter/sort 17, download 26, runtime 19,
  bundled runtime 57, catalogue refresh 13,
  ui remedy 31, identity 56, renders 20). Bundled section:
  variant choice table, threads, exact command construction
  (chat + embedding + pooling), history trim, resolution +
  exact missing-binary error, fake llama-server end-to-end
  (spawn argv, streamed chat, alias + max_tokens, resident
  reuse, embedding respawn, cancel mid-stream with partial
  kept and server healthy after, stop/respawn, early-exit
  exact log tail, SIGILL avx2→baseline fallback). Identity
  section parses both shipped Mach-O binaries in-suite.
- Real inference, shipped jar + real llama-server b13728
  (Linux build of the same pinned source and flags,
  `MODE=linux`, not shipped): `--bundled-chat` on
  stories260K.gguf (1,185,376 bytes, sha256
  `047bf464…2c04b`, ggml-org/tiny-llamas) streamed a reply
  in 0.68 s; `--bundled-embed` returned a 64-dimension
  vector after the pooling fix. `--version`/`--help` flag
  surface verified against the real binary.
- Renders read visually: desktop 1180×760 light+dark
  (list/detail, gated, chat bundled-ready, chat
  runtime-absent) and phone-width 480×800 light
  (list/detail, chat). Defects found by reading and fixed:
  clipped chat note, truncated runtime-model label,
  narrow-window list/header/button truncation. Phone width
  still truncates some labels — it is a layout stress read;
  the app's minimum window is 760×560.
- Deterministic zip: two zips of one staging tree
  byte-identical (in-build gate), and a full rebuild
  reproduced the zip byte-for-byte (`cmp` clean).

## Artifacts

- `DirectConnectLLM-0.2.0.zip` — 43,528,278 bytes,
  sha256 `24f48978cb8893d1cc50002f7a879b6d45cca9db55e07fb0466dff05da764dd9`
  (app bundle with both llama-server variants, jar, source,
  tests, tools, renders, README, build/verify scripts,
  workflow; binaries ship once, inside the bundle).
- `DirectConnectLLM.jar` — 103,135 bytes,
  sha256 `f1f846f0840b8b7b1d432c762a67422fe474d3cf316df4ff1b255cc2d76496bf`
  (pinned in `verify-0.2.0.sh`).
- 46 selectable kept: 40 pinned (pins byte-equal to census
  0185 sources, suite-asserted) + 6 gated. Version 0.2.0 in
  plist (both strings), manifest, About, notice, README,
  catalogue draft. Identity gates unchanged and passing.

## macOS CI run 52062250545 failure — diagnosed and remedied

First CI run (source commit `6eb97c9`) failed in 3 s at the
identity gate: `publish_020.py`'s source-commit file list
omitted `bundle/*` and `renders/*`, so CI assembled the stale
0.1.0 `bundle/Info.plist` (0× `<string>0.2.0</string>`, 2×
`0.1.0`) and 0.1.0 `RUNTIME-NOTICE.txt` (408 bytes) left in the
repo, and `test "$(grep -c '<string>0.2.0</string>' …)" = 2`
exited 1 silently. The shipped zip's bundle was correct 0.2.0
throughout; the defect was the commit list, not the artifact.
Remedy: `publish_020.py` now commits `bundle/*`, all 10
`renders/*.png`, and all icons (46 files, was 29), asserts
before committing that every `$SRC` input `verify-0.2.0.sh`
reads is in the commit and that bundle identity is 0.2.0, and
uses fresh state keys (`census0188-source2`/`-ci2`) so the bad
commit is never reused. `verify-0.2.0.sh` identity failures now
print a named `FAIL identity: …` line. Rebuilt
deterministically: suite **802 pass, 0 fail**, jar unchanged,
zip 43,528,278 bytes sha256 `24f48978…` (above). Not
re-published here; next source commit + CI run is the proof.

## macOS CI (prepared, not run here)

`directconnectllm-verify.yml` (macos-15-intel, 60 min) runs
`verify-0.2.0.sh`: assembles the bundle from committed files
(`bundle/`, `runtime-bin/`, jar sha-pinned), identity +
Mach-O gates, launcher `--version/--list/--show/
--runtime-info`, both shipped binaries `--version/--help`,
tiny-GGUF chat + embedding inference smokes through the
shipped jar + shipped binary, 802-assertion suite, native
10.15 source rebuild, GUI launch smoke.
What CI proves: shipped bytes run and infer on macOS; pinned
source builds at the 10.15 floor. What it does not prove:
execution on Catalina itself — no Catalina runner exists.
That rests on the minos gate, libSystem-only linkage, and
the rig read-back.

## Honest limits

- 4 GB Catalina Air: small pins run; 5–6 GB defaults swap or
  fail to load (server log tail shown verbatim); cluster
  pins refuse/swap as before. CPU only, no Metal.
- Bundled context cap 2048 regardless of native context.
- Multimodal pins run text-only from the pinned GGUF
  (projector is a separate file; detail text says so).
- Unsigned, not notarized: right-click → Open.
