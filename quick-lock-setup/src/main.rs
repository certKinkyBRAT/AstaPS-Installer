#![windows_subsystem = "windows"]
use anyhow::{bail, ensure, Context, Result};
use sha2::{Digest, Sha256};
use std::{
    env, fs,
    io::{self, Write},
    path::{Path, PathBuf},
};
use tempfile::NamedTempFile;
use toml_edit::{value, DocumentMut, ImDocument};

const NAME: &str = "AstaQuickLock73.dll";
const SUPPORTED: &str = "c4710d789c15879e99c9239d96ed2b8f78fe4d500bfac5e626e50dc63de8b7dc";
const PLUGIN: &[u8] = include_bytes!(env!("ASTA_QUICK_LOCK_DLL"));

fn sha(data: &[u8]) -> String {
    format!("{:x}", Sha256::digest(data))
}
fn hash_file(path: &Path) -> Result<String> {
    let mut hash = Sha256::new();
    io::copy(&mut fs::File::open(path)?, &mut hash)?;
    Ok(format!("{:x}", hash.finalize()))
}

fn write_file(path: &Path, data: &[u8], replace: bool) -> Result<()> {
    let mut staged = NamedTempFile::new_in(path.parent().context("Missing parent")?)?;
    staged.write_all(data)?;
    staged.as_file().sync_all()?;
    if replace {
        staged.persist(path)?;
    } else {
        staged.persist_noclobber(path)?;
    }
    Ok(())
}

fn plugin_name(s: &str) -> bool {
    s.trim_start_matches("./")
        .trim_start_matches(".\\")
        .eq_ignore_ascii_case(NAME)
}

// Edit only the array elements. Re-serializing a player's entire TOML document can
// change comments, whitespace, line endings and unrelated settings.
fn edit(text: &str, add: bool) -> Result<Option<String>> {
    let body = text.strip_prefix('\u{feff}').unwrap_or(text);
    let doc = ImDocument::parse(body)?;
    let array = doc
        .get("chainload")
        .and_then(|i| i.as_array())
        .context("Missing plugin list")?;
    ensure!(array.iter().all(|v| v.is_str()), "Invalid plugin list");
    let index = array.iter().position(|v| plugin_name(v.as_str().unwrap()));
    if add == index.is_some() {
        return Ok(None);
    }
    let mut out = body.to_owned();
    if add {
        if let Some(v) = array.iter().last() {
            let at = v.span().context("Missing item")?.end;
            out.insert_str(at, &format!(", \"{NAME}\""));
        } else {
            let at = array.span().context("Missing list")?.start + 1;
            out.insert_str(at, &format!("\"{NAME}\""));
        }
    } else {
        let pos = index.unwrap();
        let span = array.get(pos).unwrap().span().context("Missing item")?;
        if pos > 0 {
            let left = array.get(pos - 1).unwrap().span().unwrap().end;
            let between = &body[left..span.start];
            if between == ", " {
                out.replace_range(left..span.end, "");
            } else {
                let comma = between.find(',').context("Missing separator")? + left;
                out.replace_range(span, "");
                out.remove(comma);
            }
        } else {
            let end = array
                .get(1)
                .and_then(|v| v.span())
                .map_or(array.span().unwrap().end, |s| s.start);
            let rest = &body[span.end..end];
            if let Some(at) = rest.find(|c: char| !c.is_whitespace()) {
                if rest.as_bytes()[at] == b',' {
                    out.remove(span.end + at);
                }
            }
            out.replace_range(span, "");
        }
    }
    let parsed = ImDocument::parse(out.as_str())?;
    let updated = parsed
        .get("chainload")
        .and_then(|i| i.as_array())
        .context("Validation failed")?;
    ensure!(
        updated.len()
            == if add {
                array.len() + 1
            } else {
                array.len() - 1
            },
        "Unexpected plugin count"
    );
    if body.len() != text.len() {
        out.insert(0, '\u{feff}');
    }
    Ok(Some(out))
}

fn update_config(path: &Path, old: &str, new: &str) -> Result<()> {
    ensure!(
        fs::read_to_string(path)? == old,
        "Settings changed during installation"
    );
    write_file(path, new.as_bytes(), true)
}

fn check_files(folder: &Path) -> Result<()> {
    ensure!(
        folder.is_absolute() && folder.is_dir(),
        "Missing game folder"
    );
    for file in ["config.toml", NAME] {
        let p = folder.join(file);
        if p.try_exists()? {
            ensure!(fs::symlink_metadata(p)?.is_file(), "Not a regular file");
        }
    }
    Ok(())
}

fn install(folder: &Path, state: &Path, expected: &str) -> Result<i32> {
    if !folder.join("GenshinImpact.exe").is_file() || !folder.join("config.toml").is_file() {
        return Ok(2);
    }
    check_files(folder)?;
    if hash_file(&folder.join("GenshinImpact.exe"))? != expected {
        return Ok(3);
    }
    let cfg = folder.join("config.toml");
    let dll = folder.join(NAME);
    let original = fs::read_to_string(&cfg)?;
    let updated = match edit(&original, true) {
        Ok(s) => s,
        Err(_) => return Ok(2),
    };
    let create = !dll.try_exists()?;
    if !create && updated.is_none() {
        return Ok(1);
    }
    let digest = sha(PLUGIN);
    if !create && hash_file(&dll)? != digest {
        return Ok(4);
    }
    if state.try_exists()? {
        return Ok(5);
    }
    if updated.is_some() {
        let backup = folder.join(format!(
            "config.before-quick-lock-{}.toml",
            &sha(original.as_bytes())[..16]
        ));
        if !backup.try_exists()? {
            write_file(&backup, original.as_bytes(), false)?;
        }
        ensure!(fs::read(&backup)? == original.as_bytes(), "Backup mismatch");
    }
    let mut receipt = DocumentMut::new();
    receipt["folder"] = value(folder.to_str().context("Invalid path")?);
    receipt["created"] = value(create);
    receipt["registered"] = value(updated.is_some());
    receipt["sha256"] = value(digest.clone());
    write_file(state, receipt.to_string().as_bytes(), false)?;
    if create {
        if let Err(e) = write_file(&dll, PLUGIN, false) {
            fs::remove_file(state)?;
            return Err(e);
        }
    }
    if let Some(text) = updated {
        if let Err(e) = update_config(&cfg, &original, &text) {
            if create && hash_file(&dll)? == digest {
                fs::remove_file(&dll)?;
            }
            fs::remove_file(state)?;
            return Err(e);
        }
    }
    Ok(0)
}

fn remove(state: &Path) -> Result<i32> {
    if !state.try_exists()? {
        return Ok(0);
    }
    let info = fs::read_to_string(state)?.parse::<DocumentMut>()?;
    let folder = PathBuf::from(info["folder"].as_str().context("Missing folder")?);
    check_files(&folder)?;
    let dll = folder.join(NAME);
    let cfg = folder.join("config.toml");
    let owned = info["created"].as_bool().context("Missing ownership")?;
    let registered = info["registered"]
        .as_bool()
        .context("Missing registration")?;
    let digest = info["sha256"].as_str().context("Missing hash")?;
    if owned && dll.try_exists()? && hash_file(&dll)? != digest {
        // The user has since replaced the DLL. Leave the new installation alone.
        fs::remove_file(state)?;
        return Ok(4);
    }
    if registered && cfg.try_exists()? {
        let old = fs::read_to_string(&cfg)?;
        if let Some(new) = edit(&old, false)? {
            update_config(&cfg, &old, &new)?;
        }
    }
    if owned && dll.try_exists()? && hash_file(&dll)? == digest {
        fs::remove_file(&dll)?;
    }
    fs::remove_file(state)?;
    Ok(0)
}

fn run() -> Result<i32> {
    let base = env::current_exe()?.parent().unwrap().to_owned();
    let state = base.join("quick-lock-state.toml");
    let args: Vec<_> = env::args_os().skip(1).collect();
    match args.as_slice() {
        [mode, path] if mode == "install" => install(Path::new(path), &state, SUPPORTED),
        [mode] if mode == "remove" => remove(&state),
        _ => bail!("Expected install <folder> or remove"),
    }
}
fn main() {
    std::process::exit(run().unwrap_or(6))
}
#[cfg(test)]
mod tests;
