# Dos4All licensing and content policy

Dos4All is a library/player, not a blanket license for the games it lists.
Cataloguing, downloading, caching, playing, and redistributing are separate
actions. Record the applicable rights and source per release; do not infer
permission from “freeware,” “abandonware,” a free player, a download button, or
an archive collection.

## Game and artwork content

- Do not commit commercial game binaries, BIOS files, game saves, or unlicensed
  sample assets.
- A source must explicitly permit the action Dos4All offers. If an item is
  merely playable on a provider's website, offer a provider link-out rather
  than copying its bundle into the app or cache.
- Store provider attribution and any rights fields the provider actually
  supplies. Unknown permission does not disable in-app acquisition of a
  publicly accessible item; the user audits rights and identifies unlicensed
  items. Do not mark an item licensed because it is public or downloadable.
- Screenshots, covers, manuals, and logos have their own rights; visible on a
  public page does not mean reusable in the app.
- A js-dos bundle or Game Studio output is a container/configuration format;
  that does not change the license of the game files inside it.

## Specific evidence

The [Classic DOS Games Alien Carnage page](https://www.classicdosgames.com/game/Alien_Carnage.html)
labels one release freeware. Its linked
[Freeware Release Notes](https://www.classicdosgames.com/files/licenses/Alien_Carnage_Freeware_License.txt)
state that users may play the game as released but may not use its materials in
other projects. Therefore that release is not a Dos4All redistributable fixture
without separate rightsholder permission.

The Classic DOS Games homepage describes its archive as shareware, freeware, or
public-domain software; rights must still be checked for each title and version.
Internet Archive search results, item metadata, and public download availability
are not themselves permission. The app does not gate Archive acquisition on a
curated rights allowlist; the user audits items and will identify unlicensed
ones. Restricted Archive items stay unavailable. Do not treat a successful
download as a license.

## Emulator/runtime code

The bundled TimGM6mb General MIDI SoundFont is copyright Tim Brechbill and
David Bolton and is distributed under GPL-2.0. Its source archive, SHA-256
hashes and attribution are recorded in
`android-app/app/src/main/assets/soundfonts/TimGM6mb-NOTICE.txt`. The APK
includes the GPL-2.0 license text with the emulator notices.

The inspected js-dos 8.5.4 package declares GPL-2.0. Its `emulators` dependency
is version 8.5.3 and the upstream emulator repository declares GPL-2.0. The
WhereQ-DOSBox baseline is also GPL-2.0; DOSBox Pure is GPL-2.0-or-later. These
software licenses are separate from game-content rights.

Before distributing a build that contains js-dos, its emulator WebAssembly,
or WhereQ code, pin the complete source versions, preserve copyright/license
notices, include the applicable license texts, and satisfy corresponding-source
obligations for the distributed binaries. Do not ship opaque runtime blobs
without provenance. See the upstream repositories and
[provider compatibility research](documentation/PROVIDER_COMPATIBILITY.md).
