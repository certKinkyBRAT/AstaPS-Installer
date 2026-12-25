# AstaPS Installer for Windows x64

This repository contains the Windows installer, desktop launcher, update checker and tests for AstaPS Server 7.3. The server and resources live in [Starforge](https://github.com/certKinkyBRAT/AstaPS-Starforge) and [AstaPS-Resource](https://github.com/certKinkyBRAT/AstaPS-Resource).

## Install

1. Check [Releases](https://github.com/certKinkyBRAT/AstaPS-Installer/releases) for a packaged build, or follow [Rebuild](#rebuild) to generate `dist\AstaPS-7.3-Setup-x64.exe` locally.
2. Close the game and any running AstaPS server. Run the installer as your regular Windows user.
3. Open **AstaPS Server 7.3** and wait for **Online**. See [Getting started](Getting%20started.txt) for connection, login and backup instructions.

The installer includes Java 21, MongoDB, the server and its runtime resources. It works offline without installing Windows services or changing the system PATH or firewall. The database listens on loopback without authentication. Use a trusted single-user PC. The installer is unsigned.

Playing requires a compatible 7.3 client. The game, main Astrolabe patch, remote access service and external server plugins are excluded.

## Update prompts

The desktop launcher checks public GitHub metadata once the game server completes its first tick, then every 30 minutes. **Check for updates** repeats the check manually. **Later** suppresses the same automatic prompt until the next session. The console test mode makes no automatic requests. No GitHub credentials are packaged or required.

- Starforge's existing Release workflow publishes a numbered JAR for successful builds of main. This package starts tracking after 7.3-build.75. The bundled JAR retains local patches and differs from the GitHub build. A later GitHub JAR can omit unmerged local fixes. The launcher ignores drafts, prereleases, other game versions and older build numbers. It checks the downloaded size, SHA-256, entry point and embedded Git revision against the release metadata.
- Resource updates compare main with the last applied commit, starting at 793625910. Only JSON and Lua in the six runtime directories are eligible. Changed files are fetched at the specific commit and checked against Git blob IDs. A rewritten history, a comparison with 300 or more paths, or a resource rename can require a fresh resource pack. Very large downloads and unfamiliar paths fail closed.
- A download only prepares the next start. Wait for **Update ready** before closing. Updates are stored under the installation's updates folder. Modified and removed resources are backed up before replacement. Files in the same paths as local customizations can change. Keep a complete backup before updating. The launcher never downloads a replacement for config.json, data, rewards, saves, Java, MongoDB, the launcher or the optional Quick Lock file.
- The original server JAR stays installed. A staged build is selected for the next start. A failed trial restores the last working selection and changed resource files on shutdown or at the following launch. This does not undo database writes. Older JARs and resource backups remain under updates. Uninstall retains these along with saves and settings.
- GitHub access is only required for the updater. The server can start offline. The source repositories are public and their write permissions determine who can publish an update. Treat access to their main branches and releases as permission to run code on installations that approve the update.

## Optional Quick Lock

The setup wizard reads the HoYoPlay game path for the current user, with a fallback to the local Games folder. Players can browse to a different folder or clear the checkbox. Silent and portable setups leave clients alone unless a folder is explicitly supplied with the QUICKLOCKDIR parameter. The launcher also offers a Quick Lock button to add or remove the companion later.

The registration helper verifies the exact 7.3 executable hash and requires a valid existing top-level chainload array in config.toml. It writes only the Quick Lock DLL, its own plugin entry and a settings backup in the chosen game folder. The server installation keeps an ownership receipt. Uninstall removes the managed entry and unchanged managed file, preserving existing plugins, replacement DLLs and later edits. Only one game folder can be managed per installation. The game, loader and main Astrolabe patch remain separate.

The registration helper tests run during packaging. Test-QuickLock.ps1 with the -Full option uses an isolated copy of the supported executable, creates sample settings and checks installation, uninstall and the launcher dialog. It never starts the game. For a quicker check, run Test-QuickLock.ps1 without arguments to build the small test installer. Then run Test-OptionalClient.ps1 to check an unsupported build and an absent folder. The optional-client test uses that small installer by default.

The supported executable is OSRELWin7.3.0_49735282. Its SHA-256 is c4710d789c15879e99c9239d96ed2b8f78fe4d500bfac5e626e50dc63de8b7dc. Registration alone does not verify that the client actually loaded the companion. Check for a fresh QuickLock73.log after the player next starts the game.

## Rebuild

Run `.\Build.ps1` from PowerShell. The parameters at the top of the script identify the server, source license files, Visual Studio x64 CRT redistributable directory, MongoDB Community 9.0.8 and build JDK 21. Rust with Cargo builds the optional Quick Lock DLL using its lockfile. The script downloads pinned Temurin 21 JRE and Inno Setup compiler archives on the first build. It checks SHA-256 before extracting them. A cached build can run offline. Keep server files stable during packaging. Review the BASE and BASE_RES constants in Updates.java and resource-revision.txt whenever refreshing the snapshot.

The server JAR comes from the installed 7.3 folder, with its local changes. Its embedded revision alone does not identify the installed patches. The server and resource Git baselines at packaging were Starforge 718baa680 (PR 73) and Resource 793625910 (PR 12). The setup script selects JSON and Lua under resources, two static gameplay tables under data, and six named rewards files. Always review those inputs before rebuilding. It never reads the running database. The separate config template uses the local gameplay settings with new database, network and account defaults.

## Maintenance and tests

- Run `.\Smoke.ps1` with ports 18088, 32101 and 27373 available. It performs an isolated silent installation under build, starts the packaged launcher twice, tests a disposable account, verifies port bindings and shutdown, and checks that uninstall retains saves. The portable test option skips shortcuts and the uninstall registry entry. Test saves and diagnostic logs remain in the test folder.
- Reinstall over a stopped installation to refresh binaries and resources. Setup preserves config.json, saves, data and rewards. Compare these with any updated defaults manually.
- Back up the whole installation folder after stopping the server. Avoid changing database versions against an existing save directory without a tested migration.
- The launcher starts the bundled database and checks its process ID before starting Java or requesting database shutdown. Normal exit sends the server stop command and waits for it to finish before shutting down MongoDB. The launcher expects local addresses and a console-enabled server.
- Keep build caches, test installations, local database files and backups out of Git. Only the setup executable is needed to install. Compare its SHA-256 with the companion checksum before running it.
