# distro
Distro — Detroit Automation Academy application store for macOS High Sierra.

JavaDistro, the Java client (macOS 10.14+), lives under `javadistro/`:
source in `javadistro/src/client`, suites in `javadistro/tests`,
macOS verification in `javadistro/verify-1.3.2.sh` (run by
`.github/workflows/javadistro-verify.yml` on an Intel macOS runner:
suites fail-closed, jar and bundle launcher `--version`, GUI launch
smoke). Releases are tagged `javadistro-<version>`; every artifact
is pinned by size and SHA-256 in the Academy catalogue at
https://www.detroitautomationacademy.com/store/catalog.json

JavaDistro 1.3.2 adds the `allowDowngrade` catalogue flag: a
previous-version entry kept in parallel with a newer release of
the same bundle (Minion (previous version) 0.4.4 beside Minion
0.4.5) presents Install when the newer version is installed,
replacing it with the catalogue version; Launch is not offered
for that entry in that state.
