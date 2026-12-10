# HBX Music 2.0 (Premium)

Dark + violet + gold premium UI, music player, **Calculator-lock hidden Vault**, **Private Browser**.
Kono extra library nai (pure Android), tai APK chhoto thake.

## GitHub e build
1. Notun repo banao, zip er **shob file/folder** upload koro.
2. `.github/workflows/build.yml` na gele `WORKFLOW_COPY_build.yml` er content diye banao.
3. Actions -> "Build HBX Music APK" -> Run workflow -> Artifacts theke `HBX-Music.apk`.


## HBX Launcher (notun)
Phone er home screen hishebe use kora jay: wallpaper + search bar + **All Apps / Hidden Apps** + niche pill ar nav bar.

**Kibhabe chalu korbe**
- Music screen er upore ডান dike gold **home icon** chapo, ba home button chepe "HBX Launcher" select koro.
- Default korte: Launcher e `⋮` -> **Make default launcher** (ba Settings > Apps > Default apps > Home app).
- Problem hole: Settings > Default apps > Home app theke onno launcher select koro.

**All Apps**: sob installed app, search kora jay. App long-press -> **Hide app / App info / Uninstall**.
`⋮` ba top-right icon diye Grid <-> List.

**Hidden Apps** (PIN lagbe, prothombar PIN set korte bolbe, Calculator/Vault er PIN ekoi):
Gallery, Files, Videos, Music, Calculator, Settings, HBX Browser, Trash + tumi je app hide korba.
- Gallery/Videos/Files = encrypted vault er photo/video/file.
- Trash = delete kora file 30 din thake, restore kora jay.
- Home press, screen off, ba onno app khulle Hidden Apps auto lock.

**Wallpaper**: `⋮` -> Wallpaper -> 9 ta built-in, ba **+ Gallery** diye nijer photo. Dim slider ache.

## Vault kibhabe khulbe (Calculator lock)
1. Music app er upore **HBX logo te druto 3 bar tap** -> ekta asol **Calculator** khulbe.
2. **Prothombar**: Calculator e 4-8 digit PIN likho, `=` chap, abar ekoi PIN likhe `=` chap -> PIN set + vault khulbe.
3. Porer bar theke: Calculator e **PIN likhe `=`** chaple vault khulbe. Onno kono kisu likhle normal calculator.
4. Ba search box e `#hbxvault` likhe search key chap.

### App icon Calculator banano
Vault -> `⋮` -> **Hide app icon as Calculator**. Tarpor launcher e icon + naam "Calculator" hobe,
ota khulle sorasori Calculator. (Phone Settings > Apps e asol naam dekha jabe.)
Music khulte: Calculator e PIN -> Vault -> `⋮` -> **Open HBX Music player**.
Abar fire jete: Vault -> `⋮` -> **Show as HBX Music**.

## Vault
- Photo/video/gaan/file encrypt hoye private storage e jay (AES-256, Android Keystore). Photo er thumbnail dekha jay.
- Open / Restore / Delete. Background e gele ba screen off hole auto lock. Screenshot blocked.
- 5 bar vul PIN e temporary lock.

## Private Browser (Vault -> Browser)
- Multi-tab, popup/new-window support, desktop site mode, file upload, fullscreen video.
- Chrome er moto user-agent (WebView detect kore block korte parbe na).
- HTTPS first; HTTPS na khulle auto HTTP try kore. Certificate error hole "Proceed" option.
- Simple ad/popup-network block (menu theke ON/OFF).
- **Download sorasori Vault e encrypt hoye save hoy.** Link/image long-press -> new tab / copy / save to vault.
- Search engine: DuckDuckGo / Google / Bing / Brave.
- Exit korle cookies, cache, history, tab sob muche jay.
- Note: ISP/DNS level block app theke bypass hoy na. Phone Settings -> Private DNS e `dns.google` ba `1dot1dot1dot1.cloudflare-dns.com` dile onek shomoy kaaj kore.

## Optional: same signing key (update install er jonno)
Repo Secrets: `HBX_KEYSTORE_B64` (.jks er base64), `HBX_KS_PASS` (alias `hbx`).
