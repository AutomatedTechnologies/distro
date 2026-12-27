# DirectConnectLLM 0.2.0 — all models selectable in one app, runs them itself

Detroit Automation Academy. Status: testing. macOS 10.15 or newer,
x86_64. No Java installation required: the bundle carries a trimmed
Eclipse Temurin 17.0.8.1+1 runtime (GPL-2.0 with Classpath
Exception, notices in `DirectConnectLLM.app/Contents/runtime/legal/`),
the same runtime JavaDistro ships. Unsigned: first open is
right-click → Open.

**0.2.0 remedy:** 0.1.0 could download models but not run them on
Catalina ("No local runtime connected. Ollama did not answer at
http://localhost:11434") because current Ollama does not run there.
0.2.0 bundles **llama.cpp llama-server b13728** (MIT; built from
pinned source for macOS 10.15 x86_64 — the official b13728 release
has no macOS x64 asset and its arm64 binary requires macOS 13.3)
and runs the downloaded GGUF weights itself. No Ollama required.
Ollama and a custom endpoint remain options.

## What it is

One selectable list of **46 models**: the 40 pinned Local LLMs
entries from census 0185 (each pinned by exact size + SHA-256 +
vendor download URL) plus 6 gated frontier families (DeepSeek V4,
GLM-5.3/5.4, Kimi K3, Hy4, Muse Spark Open, MiniMax M4) shown
selectable with the gate reason stated and download disabled —
multi-shard or unreleased weights are never presented as
installable.

- **Search / filter / sort** by role (chat, code, vision,
  embedding, medical, gated), licence, size band, and state
  (downloaded, downloadable, cluster-class, gated); sort by name
  or size. The detail pane states variant, exact size, licence
  with restriction flags surfaced (Codestral MNPL non-production,
  Command R CC-BY-NC non-commercial, LFM $10M revenue cap,
  MedGemma Health terms, custom licences), context/modality from
  the catalogue text, cluster warnings, and the full SHA-256 pin.
- **Direct download** from the entry's vendor URL with resume
  (`.part` + HTTP Range), free-space preflight, and cancel.
  Size + SHA-256 are verified before the file is moved into
  `~/Library/Application Support/JavaDistro/models/<modelFile>` —
  the same directory and filename convention JavaDistro uses, so
  both apps agree on installed state. A partial, cancelled, or
  pin-mismatched download never presents as installed.
  Reveal in Finder, Verify SHA-256, and Delete downloaded file
  (confirmation; only that file) are in the detail pane.
- **Bundled runtime (default).** Send starts the included
  llama-server on 127.0.0.1 with the downloaded GGUF, streams
  tokens into the chat pane, and keeps the model resident across
  messages. Stop halts generation. Settings are stated in the
  UI and sized for a 4 GB Catalina Air: mmap load, context cap
  2048 tokens (1024 for embedding), threads by core count
  (dual-core HT → 2, capped at 4), single slot, reply cap 768
  tokens. Two CPU variants ship — `avx2` (Haswell/Broadwell and
  later) and `baseline` (SSE4.2+AVX+F16C for Ivy Bridge-era
  Catalina Macs) — chosen by sysctl CPU features, with automatic
  baseline fallback if the chosen binary dies on a signal.
  Embedding models (nomic-embed-text, EmbeddingGemma,
  mxbai-embed-large) start the server with `--embedding` and
  return a vector; they are never chatted with. Runtime-absent
  is stated only if the bundled binary is missing or broken,
  with the exact error and searched paths.
- **Direct connect (options).** Ollama is detected at
  `http://localhost:11434` (`/api/tags`), its models listed, chat
  streams via `/api/chat`, and Pull via Ollama (`/api/pull`, with
  progress) is an alternative install route. A custom local
  OpenAI-compatible base URL (LM Studio, llama.cpp server;
  localhost/LAN, user-entered) chats via `/v1/chat/completions`
  streaming; an API key, if entered, is memory-only — never
  persisted or logged. Embedding models route to the embed
  endpoint (`/api/embed` or `/v1/embeddings`), never chat.
- **Catalogue refresh** from
  `https://detroitautomationacademy.com/software/catalog.json`
  replaces the pinned set only when the served catalogue parses
  and every model entry carries a valid pin; any failure is
  stated in the UI and the embedded list remains.
- **Local only.** No telemetry. Network goes only to vendor
  download URLs, the Academy catalogue, and the endpoint you
  enter. The bundled server binds 127.0.0.1 only. Conversations
  go only to that endpoint (this device or your LAN), nowhere
  else, and are not saved by the app.

## Honest limits

- A 4 GB Catalina Air can run the small pins (TinyLlama, SmolLM2,
  embedding models, other sub-2 GB entries). The 5–6 GB library
  defaults will swap hard or fail to load there; the server log
  tail is shown verbatim when a load fails. Cluster-class pins
  (36–67 GB) will swap or refuse on a single workstation. The
  warning is in the detail pane before download.
- Bundled context is capped at 2048 tokens regardless of the
  model's native context; long conversations are trimmed to the
  most recent messages that fit, and replies cap at 768 tokens.
  Ollama/custom routes keep their server defaults.
- CPU only: no Metal (Catalina-era Intel GPUs and the 10.15
  floor make Metal a liability, not a feature). Expect slow
  generation on large models; Stop always works.
- Some multimodal pins need a separate projector file for image
  input; the detail text says so where it applies. The bundled
  route runs the pinned GGUF text-only.
- Current Ollama does not run on macOS Catalina; that route is
  for newer Macs and LAN endpoints. No chat is ever simulated.

## CLI

    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --list
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --show llm-codestral
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --version
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --runtime-info
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --bundled-chat <model.gguf> "Say hello"
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --bundled-embed <model.gguf> "some text"

With your own Java 11+: `java -jar DirectConnectLLM.jar` (bundled
binaries are found in `./runtime-bin` or `./llama` next to the jar,
or via `DIRECTCONNECTLLM_LLAMA_DIR` / `DIRECTCONNECTLLM_LLAMA_SERVER`).

## Building the bundled runtime

`tools/build-llama-server.sh` fetches the pinned llama.cpp b13728
source tarball (SHA-256 gated), builds both CPU variants with a
macOS 10.15 deployment target (zig cross-compile from Linux, or
native clang on macOS CI), strips them, and gates the Mach-O
headers (`tools/check-macho.py`: x86_64, minos ≤ 10.15, Catalina
system libraries only). Provenance lands in
`runtime-bin/PROVENANCE.txt`. `build-0.2.0.sh` reuses
`runtime-bin/` when its provenance hashes match, else rebuilds.
