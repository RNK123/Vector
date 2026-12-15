<p align="center">
  <img src="assets/logo.svg" alt="Vector Framework logo" width="112" height="112">
</p>

<h1 align="center">Vector Framework</h1>

ART hooking framework for modern Android (Zygisk module) built on [LSPlant](https://github.com/JingMatrix/LSPlant). Modifies system and app behavior in memory without touching APKs, supporting both legacy Xposed and modern `libxposed` APIs.

## Compatibility

- **Android 8.1 – 17 Beta**
- **Magisk** or **KernelSU** with Zygisk enabled (e.g., [NeoZygisk](https://github.com/JingMatrix/NeoZygisk))

## Installation

1. Download the latest module archive from [Releases](https://github.com/JingMatrix/Vector/releases) (or [CI builds](https://github.com/JingMatrix/Vector/actions/workflows/core.yml?query=branch%3Amaster)).
2. Flash it in your root manager (Magisk / KernelSU).
3. Reboot the device.
4. Open the manager from the system notification.

## Developer Resources

- [Legacy Xposed API](https://api.xposed.info/)
- [Modern libxposed API](https://github.com/JingMatrix/libxposed-api) (`./xposed/` and `./services/` submodules)
- [Xposed Module Repository](https://github.com/Xposed-Modules-Repo)

## Credits

Built with [Magisk](https://github.com/topjohnwu/Magisk/), [LSPlant](https://github.com/JingMatrix/LSPlant), [XposedBridge](https://github.com/rovo89/XposedBridge), [Dobby](https://github.com/JingMatrix/Dobby), [LSPosed](https://github.com/LSPosed/LSPosed), [EdXposed](https://github.com/ElderDrivers/EdXposed), and [xz-embedded](https://github.com/tukaani-project/xz-embedded).

## License

[GNU General Public License v3](http://www.gnu.org/copyleft/gpl.html)
