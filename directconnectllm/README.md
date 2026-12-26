# DirectConnectLLM 0.1.0 — all models selectable in one app

Detroit Automation Academy. Status: testing. macOS 10.15 or newer,
x86_64. No Java installation required: the bundle carries a trimmed
Eclipse Temurin 17.0.8.1+1 runtime (GPL-2.0 with Classpath
Exception, notices in `DirectConnectLLM.app/Contents/runtime/legal/`),
the same runtime JavaDistro ships. Unsigned: first open is
right-click → Open.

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
- **Direct connect** to a local runtime. Ollama is detected at
  `http://localhost:11434` (`/api/tags`), its models listed, chat
  streams via `/api/chat`, and Pull via Ollama (`/api/pull`, with
  progress) is an alternative install route. A custom local
  OpenAI-compatible base URL (LM Studio, llama.cpp server;
  localhost/LAN, user-entered) chats via `/v1/chat/completions`
  streaming; an API key, if entered, is memory-only — never
  persisted or logged. Embedding models (nomic-embed-text,
  EmbeddingGemma, mxbai-embed-large) route to the embed endpoint
  (`/api/embed` or `/v1/embeddings`), never chat.
- **Catalogue refresh** from
  `https://detroitautomationacademy.com/software/catalog.json`
  replaces the pinned set only when the served catalogue parses
  and every model entry carries a valid pin; any failure is
  stated in the UI and the embedded list remains.
- **Local only.** No telemetry. Network goes only to vendor
  download URLs, the Academy catalogue, and the endpoint you
  enter. Conversations go only to that endpoint (this device or
  your LAN), nowhere else, and are not saved by the app.

## Honest limits

- Current Ollama does not run on macOS Catalina. On a Catalina
  rig the runtime check will state that plainly; download,
  reveal, verify, and delete still work, and a custom endpoint
  on the LAN can serve chat. No chat is ever simulated.
- A downloaded GGUF is a file, not a running model: running it
  needs Ollama (pull route, or JavaDistro's Launch) or another
  GGUF runtime. Some multimodal pins need a separate projector
  file for image input; the detail text says so where it applies.
- Cluster-class pins (36–67 GB) will swap or refuse on a single
  workstation. The warning is in the detail pane before download.

## CLI

    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --list
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --show llm-codestral
    DirectConnectLLM.app/Contents/MacOS/DirectConnectLLM --version

With your own Java 11+: `java -jar DirectConnectLLM.jar`.
