//! Pure Rust TypeR-inspired text script engine:
//! page header detection, longest-match prefix detection, conditional `{{TAG: text}}` + Markdown
//! formatting stripping, find & replace, and script statistics.

fn strip_ascii_prefix_ci<'a>(s: &'a str, prefix: &str) -> Option<&'a str> {
    let bytes = s.as_bytes();
    let pbytes = prefix.as_bytes();
    if bytes.len() < pbytes.len() {
        return None;
    }
    if bytes[..pbytes.len()].eq_ignore_ascii_case(pbytes) && s.is_char_boundary(pbytes.len()) {
        Some(&s[pbytes.len()..])
    } else {
        None
    }
}

/// Detects page headers like `Page 1`, `Page 2:`, `Page 3 - Title`, `[Page 4]`, `## Page 5`, `Hal 6`.
pub fn detect_page_header(line: &str) -> Option<(i32, String)> {
    let mut s = line.trim();
    if s.is_empty() {
        return None;
    }
    // Strip markdown heading hashes `## `
    if s.starts_with('#') {
        s = s.trim_start_matches('#').trim_start();
    }
    // Strip surrounding `[...]`
    if s.starts_with('[') && s.ends_with(']') && s.len() >= 2 {
        s = s[1..s.len() - 1].trim();
    }
    let rest = if let Some(r) = strip_ascii_prefix_ci(s, "halaman") {
        r
    } else if let Some(r) = strip_ascii_prefix_ci(s, "page") {
        r
    } else if let Some(r) = strip_ascii_prefix_ci(s, "hal.") {
        r
    } else if let Some(r) = strip_ascii_prefix_ci(s, "hal") {
        r
    } else if let Some(r) = strip_ascii_prefix_ci(s, "pg.") {
        r
    } else if let Some(r) = strip_ascii_prefix_ci(s, "pg") {
        r
    } else {
        return None;
    };

    let rest = rest.trim_start();
    let digit_len = rest.bytes().take_while(|b| b.is_ascii_digit()).count();
    if digit_len == 0 {
        return None;
    }
    let parsed = rest[..digit_len].parse::<i32>().ok()?;
    let num = parsed.max(1);
    let after = rest[digit_len..].trim_start();
    let subtitle = if after.is_empty() {
        ""
    } else if let Some(stripped) = after
        .strip_prefix(':')
        .or_else(|| after.strip_prefix('-'))
        .or_else(|| after.strip_prefix('–'))
        .or_else(|| after.strip_prefix('—'))
    {
        stripped.trim()
    } else {
        return None;
    };
    let label = if subtitle.is_empty() {
        format!("Page {num}")
    } else {
        format!("Page {num} - {subtitle}")
    };
    Some((num, label))
}

/// Counts lines and UTF-16-like char units (matching Kotlin `String.length` semantics for BMP).
pub fn script_stats(text: &str) -> (usize, usize) {
    if text.is_empty() {
        return (0, 0);
    }
    let normalized = text.replace("\r\n", "\n").replace('\r', "\n");
    let lines = normalized.bytes().filter(|&b| b == b'\n').count() + 1;
    let chars = text.chars().map(|c| c.len_utf16()).sum();
    (lines, chars)
}

/// Case-sensitive or case-insensitive find & replace returning `(new_text, replace_count)`.
pub fn find_and_replace(
    full_script: &str,
    query: &str,
    replacement: &str,
    case_sensitive: bool,
) -> (String, usize) {
    if query.is_empty() {
        return (full_script.to_string(), 0);
    }
    if case_sensitive {
        let count = full_script.matches(query).count();
        return (full_script.replace(query, replacement), count);
    }
    let hay_lower = full_script.to_lowercase();
    let q_lower = query.to_lowercase();
    let mut out = String::with_capacity(full_script.len());
    let mut count = 0usize;
    let mut pos = 0usize;
    while pos < hay_lower.len() && hay_lower.is_char_boundary(pos) {
        let Some(rel) = hay_lower[pos..].find(&q_lower) else {
            break;
        };
        let hit = pos + rel;
        // Guard against byte-boundary drift for rare Unicode case-folding.
        if !full_script.is_char_boundary(hit) || !full_script.is_char_boundary(hit + q_lower.len()) {
            break;
        }
        out.push_str(&full_script[pos..hit]);
        out.push_str(replacement);
        pos = hit + q_lower.len();
        count += 1;
    }
    out.push_str(&full_script[pos..]);
    (out, count)
}

fn is_valid_prefix_boundary(token: &str, after: &str) -> bool {
    let Some(last) = token.trim_end().chars().last() else {
        return true;
    };
    if !last.is_alphanumeric() {
        return true;
    }
    let Some(next) = after.chars().next() else {
        return true;
    };
    next.is_whitespace()
        || matches!(
            next,
            ':' | ';' | '-' | '–' | '—' | '.' | ',' | '!' | '?' | '(' | '[' | '{' | '"' | '“' | '\'' | '’'
        )
}

/// Matches the longest enabled prefix at start of `line`.
/// Returns `(prefix_index, stripped_body)` when matched.
pub fn match_longest_prefix<'a>(line: &'a str, prefixes: &[&str]) -> Option<(usize, &'a str)> {
    let trimmed = line.trim_start();
    if trimmed.is_empty() {
        return None;
    }
    let lower_trimmed = trimmed.to_lowercase();
    let mut best: Option<(usize, usize, &'a str)> = None; // (idx, match_len, rest)
    for (idx, p) in prefixes.iter().enumerate() {
        if p.trim().is_empty() {
            continue;
        }
        let pl = p.to_lowercase();
        let candidate = if lower_trimmed.starts_with(&pl) && trimmed.is_char_boundary(pl.len()) {
            let raw_rest = &trimmed[pl.len()..];
            if is_valid_prefix_boundary(p, raw_rest) {
                Some((pl.len(), raw_rest.trim_start()))
            } else {
                None
            }
        } else {
            let p_trim = pl.trim_end();
            if !p_trim.is_empty()
                && p_trim.len() != pl.len()
                && lower_trimmed.starts_with(p_trim)
                && trimmed.is_char_boundary(p_trim.len())
            {
                let raw_rest = &trimmed[p_trim.len()..];
                if is_valid_prefix_boundary(p.trim_end(), raw_rest) {
                    Some((p_trim.len(), raw_rest.trim_start()))
                } else {
                    None
                }
            } else {
                None
            }
        };
        if let Some((mlen, rest)) = candidate {
            if best.map_or(true, |(_, blen, _)| mlen > blen) {
                best = Some((idx, mlen, rest));
            }
        }
    }
    best.map(|(i, _, rest)| (i, rest))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn page_headers_match_all_formats() {
        assert_eq!(detect_page_header("Page 1"), Some((1, "Page 1".into())));
        assert_eq!(detect_page_header("Page 2:"), Some((2, "Page 2".into())));
        assert_eq!(
            detect_page_header("Page 3 - Chapter Title"),
            Some((3, "Page 3 - Chapter Title".into()))
        );
        assert_eq!(detect_page_header("[Page 4]"), Some((4, "Page 4".into())));
        assert_eq!(detect_page_header("## Page 5"), Some((5, "Page 5".into())));
        assert_eq!(detect_page_header("Hal 6"), Some((6, "Page 6".into())));
        assert_eq!(detect_page_header("REG: dialog"), None);
    }

    #[test]
    fn longest_prefix_and_replace_work() {
        let prefixes = ["REG:", "DIALOG:", "DIALOG UTAMA:"];
        let m = match_longest_prefix("DIALOG UTAMA: Halo!", &prefixes);
        assert_eq!(m, Some((2, "Halo!")));

        let (res, cnt) = find_and_replace("Halo budi, BUDI!", "budi", "Andi", false);
        assert_eq!(cnt, 2);
        assert_eq!(res, "Halo Andi, Andi!");
    }
}
