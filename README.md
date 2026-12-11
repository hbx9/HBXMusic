# HBX Musix 2.0 (Premium)

Dark + violet + gold premium UI, music player, **Calculator-lock hidden Vault**, **Private Browser**.
Kono extra library nai (pure Android), tai APK chhoto thake.

## GitHub e build
1. Notun repo banao, zip er **shob file/folder** upload koro.
2. `.github/workflows/build.yml` na gele `WORKFLOW_COPY_build.yml` er content diye banao.
3. Actions -> "Build HBX Musix APK" -> Run workflow -> Artifacts theke `HBX-Musix.apk`.


## Hidden Space (PIN dile jeta ashe)
Calculator e PIN likhe `=` chaple **launcher-style screen** khule: wallpaper, search, tile gulo:
**Gallery, Files, Videos, Music, Calculator, Settings, HBX Browser, Trash, HBX Player**.
- `All Apps` tab e phone er installed app, `Hidden Apps` tab e ei tile gulo (+ je app hide korba).
- App long-press -> Hide app / App info / Uninstall. Hide kora app All Apps theke gayeb, shudhu Hidden Apps e thake.
- `⋮` -> Wallpaper (9 built-in ba **+ Gallery** theke nijer photo, dim slider), Grid/List, Make default launcher, Lock & exit.
- Back chaple / app theke berole / screen off hole auto lock, abar PIN lagbe.

## File Hide / Unhide
- Gallery / Videos / Files / Music tile e dhuke **Hide from phone** chapo.
  - Photos / Videos / Music: phone er sob jaygar file ek jaygay dekhay (notun age), tap kore select.
  - Files: folder browse kore (DCIM, Download, Documents...) je kono file select.
  - Prothombar **All files access** allow korte hobe (Settings page khulbe).
- **Hide** chaple file encrypt hoye vault e jay ar **phone theke muche jay** (Gallery / file manager e ar dekha jabe na).
- File e tap -> **Unhide** dile file **ager folder e fire ashe** ar Gallery te abar dekha jay.
- File e tap -> Move to Trash: Trash e 30 din thake, restore kora jay.
- `⋮` -> Hide as Calculator: app icon + naam Calculator hoye jay.

## Optional: phone er home screen hishebe
Hidden Space `⋮` -> **Make default launcher** (ba Settings > Default apps > Home app). Tokhon Home chaple same screen, Hidden Apps e dhukte PIN lagbe.

## Vault kibhabe khulbe (Calculator lock)
1. Music app er upore **HBX logo te druto 3 bar tap** -> ekta asol **Calculator** khulbe.
2. **Prothombar**: Calculator e 4-8 digit PIN likho, `=` chap, abar ekoi PIN likhe `=` chap -> PIN set + vault khulbe.
3. Porer bar theke: Calculator e **PIN likhe `=`** chaple vault khulbe. Onno kono kisu likhle normal calculator.
4. Ba search box e `#hbxvault` likhe search key chap.

### App icon Calculator banano
Vault -> `⋮` -> **Hide app icon as Calculator**. Tarpor launcher e icon + naam "Calculator" hobe,
ota khulle sorasori Calculator. (Phone Settings > Apps e asol naam dekha jabe.)
Music khulte: Calculator e PIN -> Vault -> `⋮` -> **Open HBX Musix player**.
Abar fire jete: Vault -> `⋮` -> **Show as HBX Musix**.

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
- **Anti-block / Network** (⋮ menu): 
  - **Secure DNS (DoH)**: DNS Cloudflare/Google diye (Auto/Cloudflare/Google/System), SIM/ISP er DNS block bypass.
  - **DPI bypass (SNI split)**: HTTPS er prothom packet site er naam er majhkhane bhege pathay, tai simple ISP/SIM filter site er naam porte pare na.
  - **Own proxy / VPN server**: nijer SOCKS5 ba HTTP proxy (`socks5://user:pass@host:port`) dile shob traffic oi server diye jay (shudhu ei browser). Je site tomar desh theke IP diye block, oigulo ei option chara khulbe na.
  - **Test connection**: kon DNS/proxy kaj korche dekhay.
- **Find in page** menu te.
- `X-Requested-With` header pathay na (WebView detect korte parbe na).
- Note: ISP/DNS level block app theke bypass hoy na. Phone Settings -> Private DNS e `dns.google` ba `1dot1dot1dot1.cloudflare-dns.com` dile onek shomoy kaaj kore.

## Optional: same signing key (update install er jonno)
Repo Secrets: `HBX_KEYSTORE_B64` (.jks er base64), `HBX_KS_PASS` (alias `hbx`).
