# AnkiDroid on Even Realities G2

Review due cards on G2 glasses. AnkiDroid stays in charge of the collection and scheduling.
There are two ways to connect; both are under **Settings → Advanced → Even G2 glasses**.

## Install

Download the APK from the
[preview release](https://github.com/HoTofu/Anki-Android/releases/tag/even-g2-v0.1.0) and open it on your
phone, allowing installs from that source if Android asks. It installs next to regular AnkiDroid;
sync with AnkiWeb to bring your cards over. This has not yet been tried on real glasses.

## Bluetooth (no plugin, no Even app)

AnkiDroid drives the glasses with Even's [Enterprise SDK](https://hub.evenrealities.com/docs/enterprise).

1. Update the glasses to firmware 2.5.0 or later with the Even Realities app.
2. In the developer portal, open **Enterprise** and accept the license terms. Add your glasses'
   serial number with the app ID `com.ichi2.anki.debug` (the ID of the debug build), then download
   the license file. **A license can't be moved to another app ID or returned**, so check both.
   The three free licenses are for development and testing; production use needs Even's agreement.
3. Copy the file to the phone. In AnkiDroid, choose **Import Enterprise SDK license file**.
4. Disconnect or force-stop the Even Realities app, then choose **Connect over Bluetooth**.

Never commit the license file. Controls are the same as below.

## Even app plugin (no license file)

This folder is an Even Hub plugin which reaches AnkiDroid over the loopback address.

```
G2 glasses <-- Bluetooth --> Even Realities app (this plugin) <-- 127.0.0.1:47823 --> AnkiDroid
```

### Set up

1. Install the APK (see [Install](#install)).
2. In AnkiDroid choose **Start Even app plugin mode**. Note the pairing code.
3. On a computer with Node 22.6 or later, on the same Wi-Fi as the phone:
   ```sh
   cd even-g2
   npm install
   npm run dev
   npx evenhub qr --url "http://<computer-ip>:5173"   # in a second terminal
   ```
4. Sign in at hub.evenrealities.com with your Even account, restart the Even Realities app,
   scan the QR code from its Even Hub tab, and enter the pairing code.

For an installable package, run `npm run pack` and upload `ankidroid-g2.ehpk` as a private build
in the Even Hub portal. Change `package_id` in `app.json` if it is taken.

## Controls

| Screen   | Tap                      | Swipe up / down     | Double tap |
|----------|--------------------------|---------------------|------------|
| Decks    | Review the deck          | Move                | Exit       |
| Question | Next page or show answer | Previous / next page | Exit      |
| Answer   | Pick the `[choice]`      | Move between choices | Exit      |
| Finished | Back to decks            | Up: undo            | Exit       |

`Good` is preselected, so reviewing a card is normally two taps.

## Limitations

- Text only. Images show as `[image]` and audio as `[audio]`; nothing is played.
- Deck options with custom scheduling JavaScript are not applied.
- Choosing a deck on the glasses also selects it in AnkiDroid.
- Reviews are not synced automatically; sync from AnkiDroid afterwards.
- Plugin mode: Android may suspend the Even app's WebView in the background. Test with the phone locked.

## Security

The API listens on the loopback address only, and every request needs the pairing code.
