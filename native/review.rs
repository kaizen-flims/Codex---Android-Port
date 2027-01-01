//! The Android provider resolves one display name at a time after this policy check.
use std::{slice, str};
fn safe(path: &str) -> bool {
    path.len() <= 1024
        && path.split('/').count() <= 32
        && path.split('/').all(|n| {
            let lower = n.to_ascii_lowercase();
            !n.is_empty()
                && n.trim() == n
                && n.len() <= 255
                && !n.chars().any(|c| {
                    c.is_control()
                        || matches!(c,'\\'|':'|'\u{202a}'..='\u{202e}'|'\u{2066}'..='\u{2069}')
                })
                && !matches!(
                    lower.as_str(),
                    "." | ".."
                        | ".git"
                        | ".ssh"
                        | ".codex"
                        | ".aws"
                        | ".gnupg"
                        | ".env"
                        | "local.properties"
                        | "id_rsa"
                        | "id_ed25519"
                        | "auth.json"
                        | ".npmrc"
                        | ".netrc"
                )
                && !lower.starts_with(".env.")
                && ![".jks", ".keystore", ".p12", ".pem", ".key"]
                    .iter()
                    .any(|ext| lower.ends_with(ext))
        })
}

// Use a bounded longest common subsequence. For very large replacements show
// the entire changed block instead of spending quadratic time or hiding edits.
fn review(old: &str, new: &str) -> String {
    if old == new {
        return String::new();
    }
    let a: Vec<_> = old.split_inclusive('\n').collect();
    let b: Vec<_> = new.split_inclusive('\n').collect();
    let prefix = a.iter().zip(&b).take_while(|(x, y)| x == y).count();
    let suffix = a[prefix..]
        .iter()
        .rev()
        .zip(b[prefix..].iter().rev())
        .take_while(|(x, y)| x == y)
        .count();
    let (m, n) = (a.len() - suffix, b.len() - suffix);
    let start = prefix.saturating_sub(2);
    let width = n - prefix + 1;
    let size = (m - prefix + 1).saturating_mul(width);
    let mut lcs = vec![];
    if size <= 1_500_000 {
        lcs.resize(size, 0u32);
        for i in (prefix..m).rev() {
            for j in (prefix..n).rev() {
                let k = (i - prefix) * width + j - prefix;
                lcs[k] = if a[i] == b[j] {
                    1 + lcs[k + width + 1]
                } else {
                    lcs[k + 1].max(lcs[k + width])
                }
            }
        }
    }
    let mut out = format!(
        "@@ -{},{} +{},{} @@\n",
        start + 1,
        m - start + suffix.min(2),
        start + 1,
        n - start + suffix.min(2)
    );
    let mut line = |mark: char, s: &str| {
        out.push(mark);
        for c in s.chars() {
            match c {
                '\n' | '\t' => out.push(c),
                '\r' => out.push('␍'),
                '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}' => {
                    out.push_str(&format!("⟨U+{:04X}⟩", c as u32))
                }
                _ => out.push(c),
            }
        }
        if !s.ends_with('\n') {
            out.push_str("\n\\ No newline at end of file\n")
        }
    };
    for s in &a[start..prefix] {
        line(' ', s)
    }
    let (mut i, mut j) = (prefix, prefix);
    while i < m || j < n {
        let k = (i - prefix) * width + j - prefix;
        if i < m && j < n && a[i] == b[j] {
            line(' ', a[i]);
            i += 1;
            j += 1
        } else if i < m && (j == n || lcs.is_empty() || lcs[k + width] >= lcs[k + 1]) {
            line('-', a[i]);
            i += 1
        } else {
            line('+', b[j]);
            j += 1
        }
    }
    for s in &a[m..m + suffix.min(2)] {
        line(' ', s)
    }
    out
}
// JNI passes borrowed, non-null buffers for the duration of the call only.
#[no_mangle]
pub unsafe extern "C" fn valid(p: *const u8, n: usize) -> bool {
    str::from_utf8(slice::from_raw_parts(p, n)).is_ok_and(safe)
}
#[no_mangle]
pub unsafe extern "C" fn diff(
    a: *const u8,
    m: usize,
    b: *const u8,
    n: usize,
    ctx: *mut std::ffi::c_void,
    emit: extern "C" fn(*mut std::ffi::c_void, *const u8, usize),
) {
    if let (Ok(x), Ok(y)) = (
        str::from_utf8(slice::from_raw_parts(a, m)),
        str::from_utf8(slice::from_raw_parts(b, n)),
    ) {
        let s = review(x, y);
        emit(ctx, s.as_ptr(), s.len())
    }
}
#[test]
fn paths() {
    for s in [
        "",
        "/a",
        "a/../b",
        "x//y",
        ".env.prod",
        ".git/config",
        "F.KEY",
        "a\\b",
        "/",
        "a/./b",
        "a/.. ",
        ".codex/auth.json",
        "\u{202e}txt",
    ] {
        assert!(!safe(s), "{s}")
    }
    assert!(safe("src/फाइल.rs"));
}
#[test]
fn edits() {
    assert_eq!(review("a", "a"), "");
    assert!(review("a\nb\nc\n", "a\nd\nc\n").contains(" a\n-b\n+d\n c\n"));
    assert!(review("", "abc").contains("+abc\n\\ No newline"));
    assert!(review("x\r\n", "x\n").contains("-x␍"));
    assert!(review(&"a\n".repeat(2000), &"b\n".repeat(2000)).ends_with("+b\n"));
}
