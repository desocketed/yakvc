# Yak VC — User guide

Yak VC is proximity voice chat for Minecraft. You hear players near you, from the direction they are standing, and quieter the further away they are. It is a client-only Fabric mod: servers need no plugin, but everyone who wants to talk needs the mod.

The screenshots below are taken by the mod's automated test and refreshed whenever the mod's screens change.

## Installing

The easiest way is a launcher that installs everything for you. Get the [Modrinth App](https://modrinth.com/app) or [Prism Launcher](https://prismlauncher.org/), then download one file from the [latest release](https://github.com/desocketed/yakvc/releases):

- **Modrinth App:** download `yakvc-<version>.mrpack` and open it (or drag it onto the app). It makes a new profile with Minecraft, Fabric and Yak VC; press Play.
- **Prism Launcher:** download `yakvc-<version>-prism.zip`, then **Add Instance → Import** and pick the file. The instance already has the Java setting below.

To update, import the newer file the same way; your voice settings live in the instance's `config/yakvc` folder, so copy it across if you want to keep them.

### By hand, or with the official launcher

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3, and put [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Put the Yak VC jar in the same `mods` folder.
3. Add this to your launcher's JVM arguments (in the official launcher: Installations → Edit → More Options → JVM Arguments):

   ```
   --enable-native-access=ALL-UNNAMED
   ```

   Yak VC's voice engine is a native library, loaded through Java's Foreign Function & Memory API. Without the flag Java 25 prints a warning at startup, and a future Java release will refuse to load the library.

Yak VC runs on Windows (x86_64), macOS (Intel and Apple silicon) and Linux (x86_64 and ARM64).

When the game starts, Yak VC signs in to the Yak VC voice server with your Minecraft account, the same way the game does when you join a server. Your password and access token go only to Mojang, never to Yak VC.

You don't need a Minecraft account to talk on offline-mode servers (servers that don't check accounts). Without one, Yak VC signs you in *unverified*: you talk as usual there, but on servers that check accounts you get no voice, and players who turned on **Only Verified Players** don't hear you. Players with a verified account show a badge (a cyan check mark), and when a verified and an unverified player claim the same identity, the verified one wins.

## Keys

The keys are in Options → Controls → Key Binds, under **Yak VC**.

![The Yak VC key binds](guide/key-binds.png)

| Key | Default | What it does |
| --- | --- | --- |
| Push to Talk | V | Hold to talk. |
| Group | G | Look at a player and press it to invite them to a [group](#groups), or to accept their invite. |
| Toggle Mute | not bound | Turns your microphone off and on. |
| Toggle Deafen | not bound | Stops you hearing anyone. Your microphone still works unless you mute it too. |
| Open Voice Menu | none | Opens the [voice menu](#the-voice-menu), and from there the settings. Unbound by default; the pause menu has a button for it too, and `/yakvc menu` in chat opens it. |
| Toggle Debug Overlay | not bound | Shows or hides the [debug overlay](#the-debug-overlay). |
| Open Sound Tuning | not bound | Opens [Sound Tuning](#sound-tuning) straight from the game, handy while someone talks. |

The voice menu, mute, deafen, the debug overlay and sound tuning are unbound so they don't clash with other mods; bind them in Controls if you want keys. The voice menu is always reachable from the pause menu's microphone button or `/yakvc menu`, and the settings from **Voice Chat…** in the game's Music & Sounds options or `/yakvc` (see [Settings](#settings)).

## The HUD

While you are in a world, a few icons in the top-left corner show how voice is doing.

| | |
| --- | --- |
| ![White microphone](guide/hud-ready.png) | Ready. The microphone is white while you are silent. |
| ![Green microphone](guide/hud-talking.png) | Talking: your voice is going out. |
| ![Red microphone with a slash](guide/hud-muted.png) | Muted. |
| ![Red headphones](guide/hud-deafened.png) | Deafened. |

Signal bars appear next to the microphone only while Yak VC isn't connected to its server: yellow while it is connecting (or trying again), and red when it can't reach it. A grey microphone with a short message means voice is off in this world:

- **Waiting for the server**: just after joining a server, until the server sends its details (at most 5 seconds).
- **Voice off: chat is disabled for this account**: see [chat restrictions](#privacy).
- **Voice off: the server opted out with [no-yakvc]**: the server owner turned Yak VC off.
- **Voice off: the engine stopped**: voice crashed; restart the game.

A grey microphone with **No microphone** means Yak VC gets no sound from your microphone: it is missing, used by another program, or blocked by your system's privacy settings. You can still hear others. A message in the top-right corner says what went wrong (see [below](#when-something-goes-wrong)), and Yak VC tries the microphone again every few seconds.

Under the icons, a speaker and a name show each player who is talking, so you know who it is even when they are behind you.

## Who is talking

A green speaker floats over the head of every player who is talking, above their name tag, with the verified badge next to it when their account is verified. It shows through walls, like name tags do. In third person you see it over your own head too.

![A speaker over a talking player](guide/talking-indicator.png)

While someone talks, their head moves with their voice: it nods on stressed syllables, sways a little more the louder they are, and tilts up slightly when their voice rises. Only standing players move this way; **Speaking Heads** in the [settings](#settings) turns it off, **Head Style** picks another way of moving and **Head Strength** scales it from still (0) to exaggerated (4, default 2). Both only change how your game shows other players; nobody else sees your choice. `/yakvc heads <style> [strength]` in chat switches both at once, for example `/yakvc heads bobble 2`. **Head Distortion** adds a deformation of the head on top of any style (`squash`: squash and stretch on syllables, `puff`: the head swells with loudness, `jelly`: a wobbly, springy scale; `none` by default) with its own **Distortion Strength** from 0 to 2 (default 1); `/yakvc distort <name> [strength]` switches them. Like the style, they only change how your game draws others.

## The voice menu

Press **Esc** and the microphone button next to **Back to Game**, or your **Open Voice Menu** key. The top line says whether voice is connected. Below it is every other player on the server, players with voice first.

![The microphone button in the pause menu](guide/pause-menu.png)

The first time you open it, a card at the top asks two things: who may invite you to a [group](#groups) (**Everyone**, **Friends** or **Nobody**) and how you talk (**Push to Talk** or **Voice**). Each choice applies and is saved as soon as you pick it, and **Got it** hides the card for good; both are in the [settings](#settings) too.

![The voice menu with the first-run card](guide/voice-menu-setup.png)

![The voice menu](guide/voice-menu.png)

Each row shows the player's face and name, the verified badge if their Minecraft account is verified, a speaker while they talk, and their voice connection:

| Status | Meaning |
| --- | --- |
| No voice | They don't have Yak VC running, or haven't connected yet. |
| Connecting… | Yak VC is connecting to them. |
| Direct | Connected straight to them. |
| Relayed | Connected through the Yak VC relay, because a direct connection wasn't possible or one of you uses Relay Only. |
| Relay full | Your relay allowance is used up by nearer players, so they don't get your voice until a slot frees up. |
| Connection failed | Yak VC couldn't reach them, or refused them (for example an unverified player while **Only Verified Players** is on). It tries again later. |
| Different version | They run another version of Yak VC, so you can't hear each other. Hover over it to see who needs to update; you also get a notice the first time it happens. |
| Blocked: muted both ways | You blocked them in Social Interactions. |

**Volume** goes from 0 to 200 % and **Mute** silences just that player; they also stop sending you their voice. **Friend** marks the player as a friend, which only matters with **Friends Only** or **Group Invites** from friends in the [settings](#settings). All three are remembered for that player, on every server.

At the bottom: **Mute Mic**, **Deafen**, **Groups…**, **Settings…** and **Done**.

## Groups

Players in a group hear each other wherever they are on the server, as if standing next to each other, without direction, and only each other: while you are in a group, players near you who aren't in it don't hear you, and you don't hear them. Push to Talk (or *Voice* activation) works the same as outside a group.

**Making a group.** Look at a player and press **Group** (G). They see in chat that you invited them, for example *Steve invited you to a group. Look at them and press G.* When they look at you and press their Group key within two minutes, you are both in the group. The voice menu has an **Invite** button on each player's row that does the same without looking at them. Anyone in a group can invite more players the same way, and accepting an invite leaves the group you were in. A group is made face to face, so the player has to be in view; who may invite you is the **Group Invites** setting.

![An invite in chat](guide/group-invite.png)

When someone joins or leaves your group, or changes it, a message shows in the top-right corner: *Alex joined the group*, *Alex left the group*, *Steve made the group public*, or *Steve changed the group label*.

**The groups screen.** Open **Groups…** in the voice menu. Each group is a box of its members' faces (point at a face to see the name), with its label above if it has one.

![The groups screen](guide/voice-groups.png)

- **Your group** comes first. **Leave** leaves it. **Private** or **Public** switches who can see it: a private group is seen only by its members; a public one is listed for everyone on the server, and anyone may **Join** it. Type a label of up to 32 characters above the faces and press Enter to set it; leave it empty for none.
- **Public groups** of other players follow, each with **Join**.
- Groups have no leader: every member can invite players and change the label or the public setting. You can be in one group at a time, and you leave it when you leave the server.
- Mute, volume, deafen and blocking work in groups as everywhere else. What you say in a group is encrypted like all voice.

**Someone you don't want in your group?** Nobody can be kicked out of a group. Leave it instead, and start a new private group with the players you want by inviting them, or mute that player in the voice menu.

The game's own Voice/Speech slider (Options → Music & Sounds) sets the volume of all voices, together with Master.

## Settings

Open the settings from **Options → Music & Sounds → Voice Chat…**, at the end of the sound options, which works on the title screen as well as in game. **Settings…** in the voice menu and `/yakvc` (or `/yakvc settings`) in chat open them too, and so does [Mod Menu](https://modrinth.com/mod/modmenu) if you have it installed: in its **Mods** list, select Yak VC and press the small settings button at the right of its name. **Done** goes back to where you came from. Like the game's own options, a change applies and is saved as soon as you make it, so you can hear it right away; if Yak VC can't use a value, a toast says why and the setting goes back to what was in effect.

![Voice Chat… in the Music & Sounds options](guide/sound-options.png)

![Yak VC selected in Mod Menu, with the settings button top right](guide/mod-menu.png)

![The voice settings](guide/voice-settings.png)

The settings come in sections that follow your voice: **Microphone**, **Hearing**, **Speaking Heads**, **Groups & Friends**, **Privacy & Safety** and **About**. **Show Advanced** under About adds **Advanced** (it opens by itself when a Voice Server is set).

- **Activation**: *Push to Talk* sends your voice only while you hold the key. *Voice* sends it whenever the microphone hears you speak.
- **Voice Activation Threshold** (shown with *Voice* activation): how loud you must be before your voice is sent, from -100 dB (everything) to 0 dB (very loud only), -45 dB by default. The white mark on the level meter below moves with it: set it so talking crosses the mark but breathing and room noise don't. Right-click the slider to reset it.
- **Range**: how far away players can hear you and you can hear them, from 1 block up to your render distance (16 blocks per chunk, so 512 at most), 256 by default. Players past your render distance aren't shown, so a range set further is limited while it lasts and comes back when you raise the render distance. Between two players, the shorter of their ranges applies.
- **Bitrate**: the sound quality of your voice, from 16 to 64 kbit/s. Higher sounds better and uses more data; 24 kbit/s is plenty for speech.
- **Noise Filter**: filters fans, hum and room noise out of your microphone. On by default; turn it off if it makes your voice sound choppy or robotic, or if your microphone is already clean.
- **Microphone**: which microphone to use. Click it for a list of your microphones and pick one; scroll the list if it is long. *System Default* follows your system's setting.
- **Mic Volume**: how loud your microphone is, from 0 to 400% (100% by default). The level meter below shows the result, so set it by eye: talk normally and aim for the bar to cross the white mark comfortably. It also changes when *Voice* activation starts sending.
- **Microphone Level**: shows live how loud your microphone hears you, so you can check it works without joining a world or holding the talk key. The bar turns green above the white mark, the Voice Activation Threshold. It shows the microphone in use, so after picking another one, leave and reopen the settings to see it.
- **Speakers**: where voices play. Click it to pick from a list, like the microphone. *Same as Game* uses the game's sound device (Options → Music & Sounds → Device).
- **Spatial Audio**: how voices sound in the world. *Off*: they only get quieter with distance and come from the left or right. *Simple* (the default): walls and closed doors also muffle them, and a voice behind a wall comes round through the nearest opening. *Full*: caves, halls and canyons also ring with reverb and echo, and far cliffs echo voices back. Lower levels also spare your computer the work of tracing the sound.
- **Reverb** and **Echo** (shown with *Full* only): how much rooms ring with voices and how loud far cliffs echo them back, from 0 to 200% (35% and 100% by default). They apply as you drag, so have someone talk while you set them; right-click a slider to put it back to its default. The finer controls are under [Sound Tuning](#sound-tuning).

![The microphone list](guide/voice-settings-microphone.png)

![The speaking heads settings](guide/voice-settings-heads.png)

![The privacy settings](guide/voice-settings-privacy.png)

- **Relay Only**: sends all voice through the Yak VC relay, so other players don't learn your IP address (see [privacy](#privacy)). Off by default. It takes effect after you restart the game, and until then the button says **On after restart** or **Off after restart**.
- **Obey Chat Limits**: turns voice off while your Microsoft account or launcher disables chat. On by default.
- **Mute Blocked**: players you block in Social Interactions can't hear you, and you don't hear them. On by default.
- **Group Invites**: who may invite you to a [group](#groups): *Everyone* (the default), *Friends* (the players you marked in the [voice menu](#the-voice-menu)) or *Nobody*. Invites from anyone else are ignored.
- **Friends Only**: hear and talk to only the players you marked as friends in the voice menu. Off by default.
- **Check for Updates**: once at startup, asks GitHub whether a newer Yak VC is out, and if so names it in the title screen's top left corner; click it to open the release page. On by default; it takes effect after you restart the game.
- **Releases**: opens Yak VC's [releases page](https://github.com/desocketed/yakvc/releases), and shows which version you run. When the update check found a newer one, it says **Update to** that version and opens its release.

Under **Privacy & Safety** the settings say whether your Minecraft account is verified (see [Installing](#installing)).

- **Only Verified Players**: talk only with players whose Minecraft account is verified, the ones with the badge. Players without an account, as on offline-mode servers, can't hear you and you don't hear them. Off by default.
- **Voice Server**: which Yak VC server signs you in and matches you with other players. Empty (the default) means Yak VC's own server. Someone who [runs their own](#using-another-voice-server) gives you a code that starts with `yakvc1:`; paste it here and press **Done**. **Reset to Default** empties it. Only paste a code from someone you trust, because their server sees which game servers you play on and with whom (see [privacy](#privacy)). It takes effect after you restart the game.

### Using another voice server

Yak VC's own server matches players who use it, but a group of friends can run their own `yakvc-server` instead, for example to keep their play entirely among themselves. The [deployment guide](../deploy/README.md) says how. Once it runs, `yakvc-server code --config /etc/yakvc/config.toml` prints the server's code (and the server prints it at each start), one line like

```
yakvc1:5c9578695b7b…2cde60:7e2624000ff2…bd20f:https://relay.example.com/
```

which names the server, its ticket signing key and its relay. Everyone who should meet on that server pastes the code into **Voice Server** and restarts the game; a code belongs to one server, so players on different codes don't hear each other. The same code can go in a modpack's [preset](#modpack-presets) as the `server` key.

![The developer settings](guide/voice-settings-developer.png)

Under **Advanced**, settings most players never change, and tools for testing Yak VC:

- **Debug Overlay**: shows the [debug overlay](#the-debug-overlay). It switches on and off at once and isn't saved, so it is off again after a restart.
- **Sound Tuning…**: opens [Sound Tuning](#sound-tuning).
- **Test Sound**: plays a built-in test sound instead of your microphone, so you can hear how voices carry without talking. *Off* goes back to the microphone you picked.

  | Test sound | What it is | Good for hearing |
  | --- | --- | --- |
  | Clicks | a sharp clap-like click a second | echo and reverb, in the quiet after each click |
  | Noise Bursts | a short burst of hiss a second | which way a voice comes from, and how muffled it is |
  | Sweep | a tone gliding from low to high | how much a wall muffles: the high end drops away |
  | Beeps | short beeps rising in pitch | a bit of everything, easy on the ears |
  | Tone | a steady tone | volume over distance |

  They are sent like your voice, so set **Activation** to *Voice* or hold push to talk.

### Sound Tuning

![The Sound Tuning screen](guide/sound-tuning.png)

Voices follow the world: walls and closed doors muffle them, a voice behind a wall comes round through the nearest opening, and caves, halls and canyons ring with reverb and echo, the bigger the longer. The Rooms sliders only matter with **Spatial Audio** set to *Full*, and the Walls sliders not with it *Off*. Sound Tuning lets you adjust all of that by ear; the settings' own **Reverb** and **Echo** sliders are its **Reverb Volume** and **Echo Volume**. Every slider applies as you drag it, so have someone talk while you tune, and is saved when you close the screen. **Reset to Defaults** puts every slider back; right-click a slider to reset just that one.

- **Distance**: how close a voice must be to play at full volume, and how far away it is half as loud (**Half Volume At**, in blocks; the fade still ends at the voice range, so it moves with the range).
- **Walls**: how much quieter and more muffled a voice behind walls is, and how muffled a voice coming round a corner or through a doorway is, plus a little more for each block of the way round.
- **Rooms**: how loud and how dark the reverb is, how much sound the furnishing you can't see soaks up (more makes rooms ring shorter), the longest any space may ring, how far around you to look for walls, how many times the echo off nearby walls repeats, how far away to look for cliffs and walls that echo (**Echo Reach**) and how loud those echoes are (**Echo Volume**). How long a room rings, and how much of a voice rings in it, come from its size and its blocks: a talker right next to you stays clear, one across a hall sounds far away. Far cliffs and walls each send back their own echo from their own direction, so in a valley or a canyon a friend's call comes back from each side.

## Privacy

- **Other players learn your IP address.** Voice goes straight from player to player, and Yak VC connects to every Yak VC player on the server as soon as you both join, so all of them can see your IP address, not just the ones near you. On a server network with one shared player list, that is every Yak VC player on the network. Turn on **Relay Only** to hide it: everything then goes through the Yak VC relay. A relay has limited room, so with Relay Only about 11 nearby players can hear you at once; the nearest get it first.
- **You talk only to players you can see nearby, or to your group.** Yak VC sends your voice only to players your game shows within range, and plays only theirs; in a [group](#groups), only to and from its members, wherever they are. Outside a group, spectators neither hear nor are heard. Voice is encrypted from player to player; the relay only passes on encrypted data.
- **The Yak VC server** learns which Yak VC players are on a server together and their IP addresses, but never hears what you say, and it keeps no record of who played with whom. Your game sends it the rest of the player list only as scrambled codes, but player IDs are public, so it could work out who is on your list.  The same goes for anyone else's server you paste under **Voice Server**, so only use codes from people you trust.
- **Chat restrictions.** If your Microsoft account (for example a child account) or your launcher turns chat off, Yak VC turns voice off too. **Obey Chat Limits** controls this.
- **Blocked players.** Anyone you block in Social Interactions is muted both ways. **Mute Blocked** controls this.
- **Update check.** Once at startup Yak VC asks GitHub for its list of releases, so GitHub sees your IP address and that you run Yak VC; nothing else is sent. **Check for Updates** turns it off.
- **Server owners** can ask Yak VC to stay off: put `[no-yakvc]` anywhere in the server's MOTD, and Yak VC turns itself off for everyone on that server. Nothing enforces this; the mod simply honours it.

## When something goes wrong

Yak VC shows a message in the top-right corner when voice, or a part of it, stops working:

![A Yak VC failure message](guide/toast.png)

| Message | What to do |
| --- | --- |
| Voice chat doesn't support this system yet. | Your system isn't one of those listed under [Installing](#installing). |
| Voice chat couldn't load its engine. See the game log. | Download the Yak VC jar again and replace the old one. Antivirus software can also block the library Yak VC unpacks into `config/yakvc/natives/`. |
| Voice chat couldn't start: … | Usually a mistake in `config/yakvc/settings.json`; the message says which. Fix it, or delete the file to get the defaults back. |
| Voice chat crashed and is off until you restart the game. | Restart the game. If it keeps happening, report it with your game log. |
| Settings not applied: … | A setting was refused; the message says why. Nothing was changed. |
| Settings applied but not saved. See the game log. | The settings work until you quit, but Yak VC couldn't write its settings file, for example because it is read-only. |
| Cannot open the microphone: … or The microphone stopped working: … | Check that the microphone is plugged in, not used by another program, and allowed for Java in your system's privacy settings, or pick another one under **Microphone** in the settings. Yak VC keeps trying, and the HUD's microphone turns white again once it works. |
| Cannot open the speakers: … or The speakers stopped working: … | The same for your speakers or headphones, under **Speakers**. You can still talk. |
| Voice chat sign-in failed: … | The Yak VC server didn't accept your Minecraft account; the message says why. Yak VC tries again by itself. |

A message that keeps coming back, such as a sign-in that fails at every try, shows at most once every five minutes.

The game log is `logs/latest.log` in your game folder; Yak VC's lines contain `(yakvc)`.

### The debug overlay

For testing, or to attach to a bug report, the debug overlay shows what Yak VC is doing in the top-right corner, a bit like F3. Turn it on with **Debug Overlay** in the settings, or bind **Toggle Debug Overlay** in the key binds. It updates four times a second.

![The debug overlay](guide/debug-overlay.png)

| Line | Meaning |
| --- | --- |
| Rendezvous | The connection to the Yak VC server: `connecting`, `authenticating`, `registered` (with how long your sign-in ticket has left), `retrying in` some seconds, or `disconnected`. |
| Account | Whether the server verified your Minecraft account. |
| Endpoint | The start of your Yak VC address, which other players' logs show too; `relay only` when **Relay Only** is on; and the version of the voice protocol your Yak VC speaks (`voice v4`). |
| Microphone, Speakers | The device from the settings, and whether it is open. `not open` means Yak VC can't use it; the game log says why. |
| Level | Your microphone's loudness, and how you talk: push to talk, or voice above the activation threshold. |
| Sending | Whether your voice is going out right now; also `muted` or `deafened`. |
| Bitrate | The quality your voice is sent at now, and the setting. It drops below the setting when the relay is busy. |
| Overruns, underruns | Glitches since the device opened: microphone audio Yak VC was too slow to pick up, and moments the speakers ran dry. A count that keeps rising means crackling. |
| Peers | One line per Yak VC player you are connected to: `direct` or `relayed` (or `connecting`, `failed`, `relay full`), `verified` if their account is, `voice v3` (for example) if their Yak VC speaks another voice version than yours, in which case talking with them may not work until you both run the same version, the round trip time (`rtt`), the share of their voice lost on the way (`loss`), packets that came too late to play (`late`), and how much audio is held back to smooth out uneven arrival (`buffer`). Loss and late appear once they have talked. |

## The settings file

Settings live in `config/yakvc/settings.json` in your game folder. Yak VC writes it with every key the first time it starts, and writes the whole file again whenever a setting changes. The game reads the file when it starts and again within a second of any change, so an edit by hand applies while you play (Relay Only, Check for Updates and Voice Server still wait for a restart). A key you leave out takes its default, and a key Yak VC doesn't know is dropped on the next save.

The keys that the settings screen shows:

| Key | Default | Setting |
| --- | --- | --- |
| `voice_range` | `256.0` | Range |
| `spatial_audio` | `"simple"` | Spatial Audio (`"off"`, `"simple"` or `"full"`) |
| `relay_only` | `false` | Relay Only |
| `respect_chat_restrictions` | `true` | Obey Chat Limits |
| `mute_blocked_players` | `true` | Mute Blocked |
| `verified_only` | `false` | Only Verified Players |
| `check_for_updates` | `true` | Check for Updates |
| `invites` | `"everyone"` | Group Invites (`"everyone"`, `"friends"` or `"nobody"`) |
| `friends_only` | `false` | Friends Only |
| `speaking_heads_style` | `"nod"` | Head Style (`"nod"`, `"bobble"`, `"prosody"`, `"jaw"` or `"wobble"`) |
| `speaking_heads_strength` | `2.0` | Head Strength, from 0 (still) to 4 (exaggerated) |
| `speaking_heads_distort` | `"none"` | Head Distortion (`"none"`, `"squash"`, `"puff"` or `"jelly"`) |
| `speaking_heads_distort_strength` | `1.0` | Distortion Strength, from 0 to 2 |
| `audio.activation` | `"push_to_talk"` | Activation (`"push_to_talk"` or `"voice"`) |
| `audio.vad_threshold_db` | `-45.0` | Voice Activation Threshold, from -100 (everything) to 0 (very loud only) |
| `audio.bitrate` | `24000` | Bitrate, in bits per second |
| `audio.noise_suppression` | `true` | Noise Filter |
| `audio.input_gain` | `1.0` | Mic Volume, from 0 to 10 (the slider goes up to 4.0, 400%) |
| `audio.input_device` | `null` | Microphone, by device id |
| `audio.output_device` | `null` | Speakers, by device id |
| `acoustics.reverb_level` | `0.35` | Reverb, from 0 to 4 (the slider goes up to 2.0, 200%) |
| `acoustics.echo_level` | `1.0` | Echo, from 0 to 4 (the slider goes up to 2.0, 200%) |
| `acoustics` | | The rest of the Sound Tuning values, under the settings' Advanced section |

A few more are only in the file:

| Key | Default | What it does |
| --- | --- | --- |
| `setup_done` | `false` | Set once the voice menu's first-run card is dismissed, so it shows only once. |
| `server` | `null` | Voice Server: a code from `yakvc-server code`, for [another voice server](#using-another-voice-server). |

| `voice_range` | `256.0` | How far away players can hear you and you can hear them, in blocks, up to your render distance (16 blocks per chunk) |
| `spatial_audio` | `"full"` | How much of the world's acoustics to hear: `"off"` (volume and left or right only), `"simple"` (walls muffle voices and voices come round them) or `"full"` (rooms also reverberate and echo) |
| `relay_only` | `false` | Never connect to peers directly, so they don't learn your IP address |
| `respect_chat_restrictions` | `true` | Voice off while your account or launcher disables chat |
| `mute_blocked_players` | `true` | Players blocked in Social Interactions are muted both ways |
| `verified_only` | `false` | Only talk with players whose account is verified |
| `invites` | `"everyone"` | Who may invite you to a group: `"everyone"` or `"nobody"` |
| `speaking_heads` | `true` | Other players' heads nod and sway with their voices while they talk, standing |
| `speaking_heads_style` | `"nod"` | How: `"nod"` (nods on stressed syllables), `"bobble"` (a cartoon bounce), `"prosody"` (follows the voice's melody), `"jaw"` (dips on every syllable) or `"wobble"` (wobbles sideways on emphasis) |
| `speaking_heads_strength` | `2.0` | How far, from 0 (still) to 4 (exaggerated) |
| `speaking_heads_distort` | `"none"` | A deformation on top of the style: `"squash"`, `"puff"` or `"jelly"` |
| `speaking_heads_distort_strength` | `1.0` | How far, from 0 to 2 |
| `audio.activation` | `"push_to_talk"` | `"push_to_talk"` or `"voice"` |
| `audio.vad_threshold_db` | `-45.0` | Voice activation threshold, from -100 (everything) to 0 (very loud only) |
| `audio.bitrate` | `24000` | Sound quality, in bits per second |
| `audio.noise_suppression` | `true` | Filters fans, hum and room noise out of your microphone |
| `audio.input_gain` | `1.0` | Microphone volume, from 0 to 10 |
| `audio.input_device` | `null` | Microphone, by device id; `null` follows the system |
| `audio.output_device` | `null` | Speakers, by device id; `null` follows the game's sound device |
| `acoustics` | | How voices carry through the world; see below |
| `server` | `null` | A code from `yakvc-server code`, for [another voice server](#using-another-voice-server) |
| `rendezvous`, `trusted_issuers` | the Yak VC server | Another voice server, spelled out for those who [run their own](../deploy/README.md) without a relay. A `server` code beats them. |

`audio.activation` means the `activation` key inside the `audio` object:

```json
{
  "voice_range": 64.0,
  "audio": {"activation": "voice"}
}
```

### Modpack presets

A modpack can ship a `config/yakvc/settings.json` with only the keys it wants to preset, and players get the defaults for everything else. The file above is a complete preset. A pack that wants to skip the first-run card and the update check ships `{"setup_done": true, "check_for_updates": false}`. A pack for a group with [its own voice server](#using-another-voice-server) ships `{"server": "yakvc1:…"}`.

The same folder holds `players.json`, the volume, mute and friend mark you set for each player, and `node.key`, the private key that identifies your game to other players. Keep it to yourself; if you delete it, Yak VC makes a new one.
