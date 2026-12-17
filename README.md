<img src="docs/images/pikabot-logo.png" alt="PikaBot logo" width="140">

# PikaBot

[![Platform](https://img.shields.io/badge/platform-android-yellow.svg)](https://developer.android.com)
[![API](https://img.shields.io/badge/API-30%2B-yellow.svg?style=flat)](https://developer.android.com/about/versions/11)
[![License: MIT](https://img.shields.io/badge/license-MIT-yellow.svg)](LICENSE)

PikaBot is an Android helper for Pokémon GO that takes care of the repetitive chores around the game: gifts, gym berries, bag cleanup, GO Plus+ reconnecting, Max Battles, raids, Team GO Rocket battles and catching reward Pokémon.

It works with Android's Accessibility service: it reads the screen (on-device text recognition and image models, nothing is sent over the network) and taps for you.

> PikaBot is a fan project. It is not affiliated with or endorsed by Niantic, Nintendo, The Pokémon Company or Game Freak. Automating the game may break its terms of service; use it at your own risk.

---

## The floating bar

When you press **START** in PikaBot, this bar appears over the game:

<img src="docs/images/floating-bar.png" alt="PikaBot floating bar" width="340">

| Icon | Name | What it does |
|---|---|---|
| ⠿ (purple dots) | **Move** | Drag it to move the bar out of the way. |
| ▶ / ⏸ (grey) | **Start / pause** | Starts or pauses PikaBot. **Volume Up** pauses too, even while the bar is hidden. |
| ⚔ (red) | **Battle** | Opens the list of tasks you start yourself: raid, Max Battle, Team GO Rocket, reward catching, gifts, research, buddy hearts, trade, feed berries in this gym, and stop. |
| ⚑ (green) | **Route** | Starts your saved route (set under **Parameters › Routes**). |
| ◎ (purple) | **Mark a spot** | Pauses PikaBot and lets you tap where a button is on your screen (GO Plus icon, buddy, gift spots and so on), if a default spot misses on your phone. |
| ✕ | **Close** | Removes the bar and stops PikaBot. |

The bar hides itself while a task needs the whole screen (gifts, gym berries, bag cleanup, trades) and comes back when it's done. Change its size under **Parameters › Floating bar › Bar size (%)**.

## Features

### Runs on its own, from the map
Turn each one on under **Parameters**.

- **Gifts.** It searches your friend list and goes through those friends one by one.
  - **Opening:** first it opens waiting gifts, using the search `interactable&!pai&friendlevel0-2,friendlevel4`, up to a daily limit.
  - **Sending:** then it searches `giftable` and sends the first gift in your list to each friend whose Send Gift icon is still coloured.
- **Gym berries.** It goes to Research › Today › *Pokémon in Gyms* and opens each of your defenders' gyms remotely.
  - It feeds each defender **10 berries**, using **Razz, then Pinap, then Nanab**. When one runs out it moves to the next.
  - It never feeds **Golden Razz** or **Silver Pinap**.
  - Before each tap, it checks that the selected berry's count matches the berry list. It keeps to the game's limit of 10 Pokémon per 30 minutes.
- **Bag cleanup.** A tick-box list: tick an item and set how many to keep, and it discards the extras.
  - Unticked items are never touched.
  - It only confirms a discard if the number in the window equals *count − keep*.
- **GO Plus+ reconnect.** It watches the Plus+ icon at the top right of the map and taps it when it fades.
- **Popups.** It answers "You're going too fast!" with **I'M A PASSENGER**, skips the sleep summary, and cancels "Do you want to exit Pokémon GO?".

### On demand, from the red battle button
- **Catch reward Pokémon.** For GO Pass and other reward lists.
  - It taps **CLAIM ALL**, then **START ENCOUNTER** on each "A Pokémon has appeared!" card. It never taps **LATER**.
  - Before each throw it feeds a **Pinap Berry**, falling back to Razz, then Nanab.
  - It taps through the XP screen, and stops after the last Pokémon.
- **Max Battle.**
  - Slots 1–2 are your defenders and slot 3 your attacker.
  - It taps to charge the Max Meter. On *Meter charged!* it switches to the attacker and uses the middle Max Move, then switches back.
  - It dodges when **ATTACK INCOMING** shows.
- **Raid.**
  - Taps fast and charged attacks.
  - In the lobby and on the team and Mega Evolve screens it waits for you.
  - After a win it closes the XP screen with the **X** (never **USE A LUCKY EGG**), then goes to the summary and the bonus catch.
- **Team GO Rocket battle.** Battle, party, attacks, charged-move bubbles, shields, then the Shadow Pokémon catch.
- **Open gifts now** and **Send gifts now.** Two separate tasks: each runs once (only opening, or only sending), even when that part is switched off for automatic gifts.
  - Turn off **Send and open gifts automatically** under Parameters to use gifts only this way.
- **Claim and catch Today's research.**
  - It opens Research › **Today**. If the screen opens on GO Pass, it switches to the Research tab first.
  - It taps each **CLAIM REWARD** from the top and catches every Pokémon that appears (Pinap first).
  - It leaves your saved rewards at the top alone: by default the first CLAIM REWARD is kept, and claiming starts below it. Set how many under **Parameters › Today's research**.
  - It stops when Today has nothing left to claim.

- **Feed berries in this gym.** Open a gym (its overview or a defender), then start it: up to 10 berries to each defender and a swipe to the next, up to 6. The berry (Razz, Pinap, Nanab) is confirmed by its count before the first tap and again whenever the number jumps, so Golden Razz and Silver Pinap are never fed. Gyms with a raid are skipped.
- **Trade with this friend (local).** Run it on **both phones**, each on the other's friend profile, with your search already set.
  - Each PikaBot only reacts to its own screen; the game keeps the two phones in step ("Waiting for…"). They don't talk to each other.
  - LOCAL TRADE › the **first** Pokémon in your search › NEXT › CONFIRM › close the received Pokémon › again.
  - "Are you sure you want to trade this Pokémon?" (special background or special trade) gets **NO** and the next Pokémon is used, so special trades stay for your legendaries. It never taps CANCEL.
  - Stops after **Parameters › Trading › Trades per run** (up to 100), or as soon as either phone has nothing left: the empty one backs out of the trade, and the other stops when the trainer leaves or doesn't reply for a minute.

### Route button
- The **green flag** on the bar starts your route: Nearby › Routes › See nearby routes › Known (then All) › your route › **FOLLOW**.
- Set the route's name under **Parameters › Routes** (default HappyNortonWorkout). You end the route yourself.

### Excellent throws
- **Parameters › Throws › Aim for Excellent throws** (on by default). The coloured circle shrinks from full to about 14% in about 2 seconds, then jumps back; it freezes when the ball is flicked.
- PikaBot takes two screenshots of the circle, works out when it will be at about 20% (Excellent is 30% or smaller) and flicks at its centre then. If it can't follow the circle within 5 seconds (hidden while the Pokémon attacks or moves), it throws normally. Fast catch is skipped while this is on.

### Team GO Rocket
- With **Spin Rocket stop** on in Priority order, PikaBot taps a Rocket-invaded PokéStop on the map and fights the grunt by itself: it moves the speech on, taps BATTLE and USE THIS PARTY, attacks, uses shields and catches the Shadow Pokémon.
- You can also start a fight you've opened yourself from the red battle button › **Team GO Rocket battle on screen**.

### Buddy hearts
- **Buddy hearts** (Priority order, or the red battle button › **Buddy hearts now**) opens your buddy from the map and reads Today's activities.
- For each heart not earned yet it gives a treat (QUICK TREAT, your chosen berry, Nanab by default, up to 3; never Golden Razz or Silver Pinap), plays (rubs the buddy) and takes a snapshot.
- Settings are under **Parameters › Buddy hearts**. If your buddy icon sits elsewhere, mark the **Buddy** spot.

### Workout tab
- From Activity Logger: log a walk, run or treadmill session you actually did into **Health Connect** (distance, time, average speed, calories, treadmill intervals), save presets, and see or delete what you logged in the last 30 days.
- **Live session:** for a real walk or run you start now. Set a target (for example 50 km) and how often to write (3 km by default); each finished piece is written to Health Connect with its real times once that much time has passed at your speed. A notification shows progress and has a Stop button; stopping writes nothing more.
- Every record is marked as a manual entry, and finish times in the future are refused. It never logs anything on its own.

### Main screen
- **Priority order and automatic tasks** lists everything PikaBot does on its own: the map actions (Spin Pokestop, Spin Rocket stop, Catch Pokémon) and the background tasks (Reconnect GO Plus, Send and open gifts, Bag cleanup, Feed berries in gyms). Each has a switch and up/down arrows.
- Background tasks run first on the map, in the order shown, then the map actions. Their switches are the same as under Parameters.
- A note at the top reminds you that **Volume Up** stops everything.

### Pausing
- **Volume Up** pauses PikaBot at any time, including while gifts, bag cleanup or gym berries hide the bar. It also stops a battle or reward catching. When PikaBot isn't running, Volume Up works as normal.
- The ⏸ button on the bar does the same while the bar is showing.

If your game isn't in English, change the words PikaBot looks for under **Parameters › Words on screen**. The default screen spots were measured on a 1280×2772 phone; on other phones, mark them with the target button on the floating menu.

---

## Requirements

- Android 11 or newer (API 30), arm64-v8a or x86. Emulators using x86_64 aren't supported.
- Permissions: **Accessibility** and **Display over other apps**.

## Installing

### With Obtainium (recommended, gets updates automatically)

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from GitHub Releases and tells you when a new version is out.

1. Install Obtainium from its [GitHub releases](https://github.com/ImranR98/Obtainium/releases) (or F-Droid) if you don't have it yet.
2. In Obtainium, tap **Add App**.
3. In **App Source URL**, enter `https://github.com/weising26/PikaBot` and tap **Add**.
4. Tap **Install**. Android asks once to allow installs from Obtainium: allow it, then install.
5. Later versions show up in Obtainium's list with an update button. Pull down on the list to check now.

### From the APK

Download `PikaBot-vX.Y.Z.apk` from [Releases](https://github.com/weising26/PikaBot/releases), open it on the phone and allow installing from that app (Chrome, Files and so on).

### After installing

1. **If an older test build or the original RegiBot is installed, uninstall it.** Releases are signed with PikaBot's own key and use the app id `com.weising26.pikabot`; two bots tapping at once get in each other's way.
2. Turn on PikaBot under Settings › Accessibility. If the switch is greyed out, first go to Settings › Apps › PikaBot › ⋮ › **Allow restricted settings**.
3. Allow **Display over other apps** when asked.
4. Open PikaBot, check **Priority order** and **Parameters** (bag cleanup list, saved research rewards), tap **START**, and wait for the floating menu. Start it from the **map screen**.

You can turn off spinning PokéStops and catching map Pokémon under **Priority order**. The features above keep running.

Updates install over the top and keep your settings, as long as they come from these releases (same signing key). A build you make yourself is signed differently and can't update a release install without uninstalling first.

## Building

```
cd app
./gradlew assembleDebug
```

The APK is written to `app/app/build/outputs/apk/debug/`.

---

## Credits

PikaBot started from **[RegiBot](https://github.com/Juancavr6/RegiBot) by Juancavr6**, released under the MIT License. RegiBot provides:
- the Accessibility service and floating menu;
- the screen classifier and detection models;
- the map, PokéStop and catch actions.

PikaBot reuses these with thanks. RegiBot's copyright and licence notice are kept in [LICENSE](LICENSE); see [CREDITS.md](CREDITS.md).

## License

MIT, see [LICENSE](LICENSE).
