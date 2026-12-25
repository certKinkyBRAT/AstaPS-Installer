use std::{fs, io, mem::size_of, ptr, thread};
use windows_sys::Win32::{
    Foundation::HINSTANCE,
    System::{
        Diagnostics::Debug::FlushInstructionCache,
        LibraryLoader::GetModuleHandleW,
        Memory::{VirtualProtect, PAGE_EXECUTE_READWRITE},
        ProcessStatus::{K32GetModuleInformation, MODULEINFO},
        Threading::GetCurrentProcess,
    },
};

// OSRELWin7.3.0_49735282. Verify the complete loop, including both getters,
// the substat membership test, the increment and both paths to MoveNext.
const IMAGE_SIZE: u32 = 0x164cb000;
const TIMESTAMP: u32 = 0x6b0fefc5;
const LOOP_RVA: usize = 0xbd46b47;
const LOOP: [u8; 170] = [
    0xc7, 0x85, 0x84, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x8b, 0x85, 0xd0, 0x01, 0x00, 0x00,
    0x48, 0x8b, 0x15, 0xea, 0x33, 0xab, 0xf9, 0x89, 0x85, 0xc8, 0x01, 0x00, 0x00, 0x48, 0x8d, 0x8d,
    0xb0, 0x00, 0x00, 0x00, 0xe8, 0x60, 0x32, 0x10, 0x07, 0x84, 0xc0, 0x0f, 0x84, 0xcb, 0x07, 0x00,
    0x00, 0x8b, 0xb5, 0xc0, 0x00, 0x00, 0x00, 0x8b, 0x85, 0xd0, 0x01, 0x00, 0x00, 0x89, 0x85, 0xc8,
    0x01, 0x00, 0x00, 0x48, 0x8b, 0x8d, 0xc0, 0x01, 0x00, 0x00, 0xe8, 0xfa, 0x6b, 0xf5, 0xfc, 0x39,
    0xf0, 0x8b, 0x85, 0xd0, 0x01, 0x00, 0x00, 0x74, 0x46, 0x89, 0x85, 0xc8, 0x01, 0x00, 0x00, 0x48,
    0x8b, 0x8d, 0xc0, 0x01, 0x00, 0x00, 0xe8, 0x2e, 0x79, 0xf5, 0xfc, 0x48, 0x85, 0xc0, 0x0f, 0x84,
    0x24, 0x0f, 0x00, 0x00, 0x4c, 0x8b, 0x05, 0x7e, 0xba, 0xac, 0xf9, 0x8b, 0x8d, 0xd0, 0x01, 0x00,
    0x00, 0x89, 0x8d, 0xc8, 0x01, 0x00, 0x00, 0x48, 0x89, 0xc1, 0x89, 0xf2, 0xe8, 0x78, 0xd6, 0x04,
    0x07, 0x84, 0xc0, 0x8b, 0x85, 0xd0, 0x01, 0x00, 0x00, 0x0f, 0x84, 0x71, 0xff, 0xff, 0xff, 0xff,
    0x85, 0x84, 0x01, 0x00, 0x00, 0xe9, 0x66, 0xff, 0xff, 0xff,
];
const BRANCH_OPERAND: usize = 0x58;
const NEXT: usize = 0x10;
const SKIP: u8 = (NEXT as isize - (BRANCH_OPERAND + 1) as isize) as i8 as u8;

// The caller supplies the start of a mapped 7.3 loop, at least LOOP.len() bytes.
// Only the one-byte displacement changes. A main stat must never count as a substat.
unsafe fn apply(start: *mut u8) -> io::Result<()> {
    let actual = unsafe { start.cast::<[u8; LOOP.len()]>().read_unaligned() };
    if actual != LOOP {
        return Err(io::Error::other(
            "Quick Lock instructions did not match. No change made.",
        ));
    }
    let operand = unsafe { start.add(BRANCH_OPERAND) };
    let mut old = 0;
    if unsafe { VirtualProtect(operand.cast(), 1, PAGE_EXECUTE_READWRITE, &mut old) } == 0 {
        return Err(io::Error::last_os_error());
    }
    unsafe { operand.write_volatile(SKIP) };
    let mut unused = 0;
    let restored = unsafe { VirtualProtect(operand.cast(), 1, old, &mut unused) };
    let restore_error = (restored == 0).then(io::Error::last_os_error);
    if unsafe { FlushInstructionCache(GetCurrentProcess(), operand.cast(), 1) } == 0 {
        return Err(io::Error::last_os_error());
    }
    if let Some(error) = restore_error {
        return Err(error);
    }
    if unsafe { operand.read_volatile() } != SKIP {
        return Err(io::Error::other("Quick Lock readback failed"));
    }
    Ok(())
}

fn install() -> io::Result<()> {
    // The loader maps the executable headers before it initializes this DLL.
    unsafe {
        let base = GetModuleHandleW(ptr::null());
        let mut info = MODULEINFO::default();
        if base.is_null()
            || K32GetModuleInformation(
                GetCurrentProcess(),
                base,
                &mut info,
                size_of::<MODULEINFO>() as u32,
            ) == 0
        {
            return Err(io::Error::last_os_error());
        }
        let image = base.cast::<u8>();
        let pe = image.add(0x3c).cast::<u32>().read_unaligned() as usize;
        if info.SizeOfImage != IMAGE_SIZE
            || pe > 0xff0
            || image.add(pe + 8).cast::<u32>().read_unaligned() != TIMESTAMP
        {
            return Err(io::Error::other(
                "Unsupported client build. No change made.",
            ));
        }
        apply(image.add(LOOP_RVA))
    }
}

fn start() {
    let Ok(exe) = std::env::current_exe() else {
        return;
    };
    if exe.file_name().and_then(|name| name.to_str()) != Some("GenshinImpact.exe") {
        return;
    }
    let result = match install() {
        Ok(()) => "Quick Lock 7.3 enabled. Main stats excluded from dual CRIT.".to_owned(),
        Err(error) => format!("Quick Lock 7.3 error: {error}"),
    };
    let _ = fs::write(exe.with_file_name("QuickLock73.log"), result);
}

#[no_mangle]
extern "system" fn DllMain(_: HINSTANCE, reason: u32, _: *mut std::ffi::c_void) -> i32 {
    if reason == 1 {
        // Defer work until Windows releases the loader lock.
        let _ = thread::Builder::new().spawn(start);
    }
    1
}

#[cfg(test)]
mod tests {
    use super::*;
    use windows_sys::Win32::System::Memory::{
        VirtualAlloc, VirtualFree, VirtualQuery, MEMORY_BASIC_INFORMATION, MEM_COMMIT, MEM_RELEASE,
        MEM_RESERVE, PAGE_READONLY, PAGE_READWRITE,
    };
    fn target(code: &[u8]) -> usize {
        assert_eq!(code[BRANCH_OPERAND - 1], 0x74);
        (BRANCH_OPERAND + 1)
            .checked_add_signed(code[BRANCH_OPERAND] as i8 as isize)
            .unwrap()
    }

    #[test]
    fn main_match_uses_same_continuation_as_missing_substat() {
        assert_eq!(&LOOP[target(&LOOP)..][..6], &[0xff, 0x85, 0x84, 1, 0, 0]);
        let mut changed = LOOP;
        changed[BRANCH_OPERAND] = SKIP;
        assert_eq!(target(&changed), NEXT);
        for end in [159usize, 170] {
            let rel = i32::from_le_bytes(LOOP[end - 4..end].try_into().unwrap());
            assert_eq!(end as i32 + rel, NEXT as i32);
        }
    }

    #[test]
    fn refuses_any_changed_instruction() {
        for i in 0..LOOP.len() {
            let mut bytes = LOOP;
            bytes[i] ^= 1;
            let before = bytes;
            assert!(unsafe { apply(bytes.as_mut_ptr()) }.is_err());
            assert_eq!(bytes, before);
        }
    }

    #[test]
    fn one_byte_only_and_restores_permissions() {
        unsafe {
            let page = VirtualAlloc(ptr::null(), 4096, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE)
                .cast::<u8>();
            assert!(!page.is_null());
            ptr::copy_nonoverlapping(LOOP.as_ptr(), page, LOOP.len());
            let mut old = 0;
            assert_ne!(
                VirtualProtect(page.cast(), 4096, PAGE_READONLY, &mut old),
                0
            );
            apply(page).unwrap();
            let mut expected = LOOP;
            expected[BRANCH_OPERAND] = 0xb7;
            assert_eq!(std::slice::from_raw_parts(page, LOOP.len()), expected);
            let mut info = MEMORY_BASIC_INFORMATION::default();
            assert_ne!(
                VirtualQuery(
                    page.cast(),
                    &mut info,
                    size_of::<MEMORY_BASIC_INFORMATION>()
                ),
                0
            );
            assert_eq!(info.Protect, PAGE_READONLY);
            assert!(apply(page).is_err());
            assert_ne!(VirtualFree(page.cast(), 0, MEM_RELEASE), 0);
        }
    }

    #[test]
    fn verify_installed_build_if_supplied() {
        let Some(path) = std::env::var_os("ASTA_EXE") else {
            return;
        };
        let file = fs::read(path).unwrap();
        let u32_at = |i: usize| u32::from_le_bytes(file[i..i + 4].try_into().unwrap());
        let pe = u32_at(0x3c) as usize;
        assert_eq!(u32_at(pe + 8), TIMESTAMP);
        assert_eq!(u32_at(pe + 80), IMAGE_SIZE);
        let raw = LOOP_RVA - 0x6b9d000 + 0x632f400;
        assert_eq!(file[raw..raw + LOOP.len()], LOOP);
    }
}
