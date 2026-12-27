# JavaDistro client 1.4.1 — apps to /Applications, local LLMs to the models directory

Detroit Automation Academy. The Java client for the restored catalogue
at https://www.detroitautomationacademy.com/store/catalog.json
(every artifact pinned by size + SHA-256).

## Run

No Java installation required. 1.4.1 bundles a trimmed Java runtime
(Eclipse Temurin 17.0.8.1+1, jlink; GPL-2.0 with Classpath Exception,
notices in `JavaDistro.app/Contents/runtime/legal/`).

- macOS 10.14 or newer: open `JavaDistro.app`. It is unsigned, so the
  first open is right-click -> Open.
- CLI via the bundle: `JavaDistro.app/Contents/MacOS/JavaDistro --list`
- With your own Java 11+: `java -jar JavaDistro.jar`

Appearance: Auto follows macOS Dark Mode (including changes while
running); Light and Dark override it. The choice persists.

1.4.0 adds downloadable local LLMs: catalogue entries with
`"type": "model"` in the Local LLMs category (`modelFile`,
`ollamaTag`, `cluster`). A model installs its single file to
`~/Library/Application Support/JavaDistro/models/<modelFile>` —
never `/Applications` — verified by size and SHA-256 before it
presents installed; a partial or failed download never presents
installed. Launch runs the downloaded file through Ollama when
present (`/usr/local/bin/ollama`, `/opt/homebrew/bin/ollama`, or
`/Applications/Ollama.app`): Terminal opens on a generated script
that creates the model from the downloaded file
(`ollama create <id>` from a Modelfile whose `FROM` is the file)
and then `ollama run <id>`. Embedding models are stated as
embedding and shown with `ollama show`, never chat-run. Without
Ollama, Launch reveals the downloaded file in Finder and states
Ollama is required to run it. Launch state is truthful as for
apps: absent is Install, a file matching the catalogue pin is
Launch, a present file matching neither the catalogue pin nor
the recorded install manifest is "version unknown" with
Reinstall, and a catalogue pin/version change over a recorded
install is Update. Open Installed Location reveals that entry's
own model file selected in Finder. Entries without a `type`
(or `"type": "app"`) behave exactly as before.

1.4.1 is the legacy-model remedy: a pre-1.4.0 client treated
models as apps and downloaded e.g. TinyLlama to
`~/Downloads/JavaDistro/llm-tinyllama-tinyllama_latest.bin`,
where Open handed the weights to Archive Utility. On
detect/refresh, a model absent from the models directory whose
legacy download (the exact old filename derivation) matches the
catalogue size + SHA-256 pin is copy-verified into
`~/Library/Application Support/JavaDistro/models/<modelFile>`,
verified at the final path, recorded in the manifest, and only
then presents installed (the legacy file is removed, completing
the move). An unverified legacy file is never installed and
never opened; the detail pane states that. A model entry never
reaches `Desktop.open` or any OS file handler in any path and
never presents "Open": Launch is Ollama when present, otherwise
reveal-selected in Finder with Ollama stated required. Header,
sidebar footer, and CLI counts state entries with the
apps/models split (e.g. `65 entries · 25 apps · 40 models`).

1.3.3 fixes install integrity: archive symlink entries (Electron framework links) are recreated as symlinks instead of regular text files, and every extracted file is verified by size and CRC-32 against the archive before the installed bundle is touched and again after copy; a mismatch stops the install with the prior bundle intact. Free space is checked before extraction. 1.3.2 added the allowDowngrade catalogue flag. A previous-version
entry kept in parallel with a newer release of the same bundle
(Minion (previous version) 0.4.4 beside Minion 0.4.5, one shared
Minion.app) now presents Install when the newer version is
installed: the detail pane states the installed version is newer
than the catalogue and that Install replaces it with the
catalogue version, and Launch is not offered for that entry in
that state, so the newer version is never launched from the
previous-version entry. Entries without the flag are unchanged.

1.3.1 fixed the About panel identity: About JavaDistro shows the
JavaDistro icon, name, and version (1.3.0 showed the bundled
runtime's identity, "java / Version 17.0.8.1"). It also removes a
partial bundle left in /Applications by a fresh install that fails
mid-copy, instead of leaving it to shadow the working fallback.

Launch state is stated truthfully: Launch/Open is the primary
action only when the installed version is evidenced equal to the
catalogue (or newer, stated as newer, except an allowDowngrade
entry, which presents Install to replace the newer installed
version with its own); a newer catalogue version
presents Update; an absent app presents Install; an installed app
whose version evidence is missing or incomparable is stated as
"version unknown" in the detail pane and in the update counts
("0 updates available · 1 version unknown"), with Reinstall as the
primary action and Launch still available — never presented as
current on no evidence. Open Installed Location reveals that
app's own bundle selected in Finder, never a neighbouring app.

## Available Updates

The sidebar opens with an Available Updates category listing installed
apps whose catalogue version is newer than the installed version
("No updates available" when there are none; the header and sidebar
footer carry the count). Installed version is evidenced, never
guessed: the installed bundle's Info.plist
(CFBundleShortVersionString / CFBundleVersion, exact catalogue
shape first; a bare CFBundleVersion build number is never read
as a release version), JavaDistro's install manifest
(`~/Downloads/JavaDistro/.javadistro-installed.properties`, a
recorded .app re-verified against its own Info.plist), a
pin-verified artifact, or a legacy versioned artifact already in
`~/Downloads/JavaDistro/`. Installed bundle evidence always wins
over the manifest and over a downloaded artifact — a downloaded
newer artifact is not an installed update taken. The detail pane
shows installed ->
catalogue version with an Update action; Launch stays available.

## Installs and launch links

Downloads land in `~/Downloads/JavaDistro/`, moved into place only
after size and SHA-256 match the catalogue pin; a pin mismatch
deletes the partial. App bundles (zip or dmg containing an .app)
then install to `/Applications`; a replaced bundle is first copied
aside as a dated backup in `~/Downloads/JavaDistro/`, never silently
deleted. A .pkg is handed to the macOS Installer. Plain files (jar,
tar.gz, toolchains) and archives without an app bundle stay under
`~/Downloads/JavaDistro/` — never loose in `/Applications`. If
`/Applications` is not writable, the app installs in
`~/Downloads/JavaDistro/` instead and the client says so plainly.

Launch/Open resolve to the actual installed location (/Applications
bundle first), re-checked on Refresh and after every install or
update. A moved or deleted target reports plainly, naming the last
known path. "Open Installed Location" opens where the app actually
is; otherwise the button opens the downloads folder. Existing
`~/Downloads/JavaDistro/` installs are recognized in place.

## CLI

    JavaDistro.app/Contents/MacOS/JavaDistro --list
    JavaDistro.app/Contents/MacOS/JavaDistro --updates
    JavaDistro.app/Contents/MacOS/JavaDistro --show gradle
    JavaDistro.app/Contents/MacOS/JavaDistro --get gradle [dir]
    JavaDistro.app/Contents/MacOS/JavaDistro --get <model-id>   # models install to the models directory
    JavaDistro.app/Contents/MacOS/JavaDistro --verify gradle <file>

Catalogue: Available Updates first, then categories A–Z in the
sidebar, apps alphabetical inside each category; search keeps
alphabetical order.
