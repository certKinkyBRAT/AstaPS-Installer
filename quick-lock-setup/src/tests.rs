use super::*;
use tempfile::TempDir;

fn fake() -> (TempDir, PathBuf, PathBuf) {
    let root = tempfile::tempdir().unwrap();
    let game = root.path().join("My game");
    fs::create_dir(&game).unwrap();
    let state = root.path().join("receipt.toml");
    fs::write(game.join("GenshinImpact.exe"), b"fixture").unwrap();
    fs::write(game.join("config.toml"), "chainload = []\n").unwrap();
    (root, game, state)
}
fn setup(game: &Path, state: &Path) -> i32 {
    install(game, state, &sha(b"fixture")).unwrap()
}

#[test]
fn arrays_round_trip() {
    for original in [
        "chainload = []\n",
        "\u{feff}chainload = [ ]\r\n# tail\r\n",
        "chainload = [ 'test.dll', \"more.dll\", ] # keep\n",
        "chainload = [\n # hello\n 'other.dll', # keep\n]\n[extra]\nsomething=true\n",
        "chainload = [\n # comment\n]\n",
    ] {
        let with = edit(original, true).unwrap().unwrap();
        assert_eq!(with.matches(NAME).count(), 1);
        assert!(edit(&with, true).unwrap().is_none());
        assert_eq!(edit(&with, false).unwrap().unwrap(), original);
    }
}

#[test]
fn valid_and_already_installed() {
    let (_root, game, state) = fake();
    let cfg = game.join("config.toml");
    let before = fs::read_to_string(&cfg).unwrap();
    assert_eq!(setup(&game, &state), 0);
    assert_eq!(setup(&game, &state), 1);
    assert_eq!(fs::read(game.join(NAME)).unwrap(), PLUGIN);
    assert!(fs::read_dir(&game).unwrap().flatten().any(|entry| entry
        .file_name()
        .to_string_lossy()
        .starts_with("config.before-")));
    remove(&state).unwrap();
    assert_eq!(fs::read_to_string(&cfg).unwrap(), before);
    assert!(!state.exists() && !game.join(NAME).exists());
}
#[test]
fn preserve_other_mods_and_edits() {
    let (_root, game, state) = fake();
    let cfg = game.join("config.toml");
    assert_eq!(setup(&game, &state), 0);
    fs::write(
        &cfg,
        "chainload = ['First.dll', \"AstaQuickLock73.dll\", 'Second.dll']\nextra=100\n",
    )
    .unwrap();
    remove(&state).unwrap();
    assert_eq!(
        fs::read_to_string(cfg).unwrap(),
        "chainload = ['First.dll', 'Second.dll']\nextra=100\n"
    );
}
#[test]
fn skip_unsupported_or_unconfigured() {
    let (_root, game, state) = fake();
    assert_eq!(install(&game, &state, SUPPORTED).unwrap(), 3);
    for wrong in [
        "",
        "[other]\nchainload=[]",
        "chainload = 5",
        "chainload=[",
        "chainload=[12]",
    ] {
        fs::write(game.join("config.toml"), wrong).unwrap();
        assert_eq!(setup(&game, &state), 2);
        assert_eq!(fs::read_to_string(game.join("config.toml")).unwrap(), wrong);
        assert!(!state.exists() && !game.join(NAME).exists());
    }
}
#[test]
fn preserve_manual_copy() {
    let (_root, game, state) = fake();
    fs::write(game.join(NAME), b"other build").unwrap();
    assert_eq!(setup(&game, &state), 4);
    fs::write(
        game.join("config.toml"),
        "chainload=['astaquicklock73.DLL']",
    )
    .unwrap();
    assert_eq!(setup(&game, &state), 1);
    assert!(!state.exists());
    remove(&state).unwrap();
    assert_eq!(fs::read(game.join(NAME)).unwrap(), b"other build");
}
#[test]
fn preserve_user_replacement() {
    let (_root, game, state) = fake();
    assert_eq!(setup(&game, &state), 0);
    fs::write(game.join(NAME), b"replacement").unwrap();
    assert_eq!(remove(&state).unwrap(), 4);
    assert!(fs::read_to_string(game.join("config.toml"))
        .unwrap()
        .contains(NAME));
    assert_eq!(fs::read(game.join(NAME)).unwrap(), b"replacement");
}
#[test]
fn reuse_existing_file_or_entry() {
    let (_root, game, state) = fake();
    fs::write(game.join(NAME), PLUGIN).unwrap();
    assert_eq!(setup(&game, &state), 0);
    remove(&state).unwrap();
    assert!(game.join(NAME).exists());
    fs::remove_file(game.join(NAME)).unwrap();
    let cfg = "chainload=['AstaQuickLock73.dll']";
    fs::write(game.join("config.toml"), cfg).unwrap();
    assert_eq!(setup(&game, &state), 0);
    remove(&state).unwrap();
    assert!(!game.join(NAME).exists());
    assert_eq!(fs::read_to_string(game.join("config.toml")).unwrap(), cfg);
}
