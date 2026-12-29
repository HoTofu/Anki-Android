# AnkiDroid on Even Realities G2

Review due cards on G2 glasses. AnkiDroid stays in charge of the collection and scheduling; this
Even Hub plugin is the screen and the buttons.

```
G2 glasses <-- Bluetooth --> Even Realities app (this plugin) <-- 127.0.0.1:47823 --> AnkiDroid
```

## Set up

1. Install a build of AnkiDroid from this branch (the `Even G2` GitHub workflow produces an APK).
2. In AnkiDroid: **Settings → Advanced → Even G2 glasses → Start**. Note the pairing code.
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
- Android may suspend the Even app's WebView in the background. Test with the phone locked.

## Security

The API listens on the loopback address only, and every request needs the pairing code.
