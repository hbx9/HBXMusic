# HBX Music

Chhoto size er music player (UI: dark + neon) + hidden Vault + Secure Browser.

## GitHub e build korar niyom
1. GitHub e notun repo banao (Public/Private duitoi cholbe).
2. Ei zip unzip kore **shob file/folder** repo te upload koro (Add file -> Upload files).
   - Jodi `.github/workflows/build.yml` upload na hoy (hidden folder), tahole
     Add file -> Create new file -> naam dao `.github/workflows/build.yml`
     -> `WORKFLOW_COPY_build.yml` er content paste koro -> Commit.
3. Actions tab e jao -> "Build HBX Music APK" -> Run workflow (ba main branch e push korlei auto cholbe).
4. 3-5 minute por run er page e niche **Artifacts -> HBX-Music-APK** download koro -> unzip -> `HBX-Music.apk` install koro.

## Vault kibhabe khulbe (hidden)
Kono visible button nai. Duti upay:
1. Home screen er upore **HBX logo (top-left) te druto 3 bar tap** koro. Halka vibration hobe.
2. Ba search box e `#hbxvault` likhe keyboard er search key chap.
- Prothombar: notun PIN set koro (keypad e 4-8 digit, tarpor check mark).

## Music features
Album art, Favorites, Shuffle/Repeat, Now Playing screen, animated bars, Equalizer + Bass boost, Sleep timer, notification controls.

## Vault e ki ache
- **+ File add**: photo, video, gaan, kono file select koro. File gulo encrypt hoye app er private storage e jabe.
- Original file auto delete hoy jodi phone/provider allow kore; na hole nijei delete koro.
- Tap kore **Open** (photo/video/audio), **Restore** (abar gallery/Music/Download e ferot), **Delete**.
- **Browser**: private mode (history, cookie, cache exit korle muche jay; HTTPS-only; download blocked; screenshot blocked).
- App background e gele ba screen off hole vault auto-lock hoy.

## Optional: same signing key rakha (update install er jonno)
Repo Settings -> Secrets -> Actions e duto secret dao:
- `HBX_KEYSTORE_B64` : tomar .jks file er base64
- `HBX_KS_PASS` : keystore password (alias `hbx`, key password same)
Na dile prottek build e notun key hoy, tai purono version uninstall kore notun install korte hobe.
