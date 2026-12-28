<img src="src/main/resources/assets/sideeye/icon.png" width="128" alt="An observer block that looks to the side">

# Side Eye

See what a server finds out about you.

Side Eye is a client mod for Minecraft 26.3 (Fabric). It shows a small message when a server tries to learn something about your game, and keeps a list for every server.

**Type `/sideeye` to open the list**, or use the button in the pause menu and in the server list.

![The list for a server, with a green card for what other mods hid and one card for each thing the server tried](images/list.png)

## What it shows

- **Hidden mod checks:** signs and anvils with hidden texts that make your game answer whether a mod is installed. You see which mods were checked and which were found.
- **Your keys and language:** when a server reads them the same way.
- **Resource pack fingerprints:** packs that stay on your computer, so a server can recognise you later.
- **Looking around on your computer:** packs that point to your own computer or home network, to find a program or device there.
- **Hidden messages:** when a server's pack makes Minecraft's own messages invisible, for example about failed downloads.
- **What your game tells on its own:** like the mods that announce themselves to every server.

Click a card to see the details:

![Details of a resource pack fingerprint: the server tested 32 packs and 6 were already there](images/fingerprint.png)

## What it does not do

- It does not block or change anything. For that there are mods like [ExploitPreventer](https://modrinth.com/mod/exploitpreventer). If you use it, Side Eye also shows what it hid from the server.
- It never connects to the internet. Everything stays in `config/side-eye` on your computer.
- It cannot see everything, and a check is not always meant badly. Many servers use these tricks against cheaters.

## Install

You need [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api). Put the jar into your `mods` folder.

## Build it yourself

You need Java 25.

```
./gradlew build
```

The jar is then in `build/libs`.

## License

[MIT](LICENSE), except for the icon. It is based on Minecraft's observer texture, which belongs to Mojang.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
