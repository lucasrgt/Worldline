//! Matching runtime of the generated contracts parsers. tools/contracts copies this file next to the
//! generated format modules; edit it here, never the copy.

/// How one field value is checked. `Pattern` keeps the schema's Java regex; without a regex engine the
/// skeleton only requires a non-empty token there.
#[derive(Clone, Copy, Debug)]
pub enum Value {
    Int,
    Uint,
    Hex,
    HexN(usize),
    BitsN(usize),
    Bool01,
    Bool,
    Token,
    Text,
    Dash,
    OneOf(&'static [&'static str]),
    Pattern(&'static str),
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Repeat {
    One,
    Optional,
    Star,
    Plus,
}

/// One field of a line block, in token order. Empty `versions` means every version.
#[derive(Debug)]
pub struct FieldSpec {
    pub name: &'static str,
    pub keyed: bool,
    pub literal: Option<&'static str>,
    pub value: Value,
    pub repeat: Repeat,
    pub rest: bool,
    pub versions: &'static [u32],
}

/// One line block: its tag (`-` for none), label, indent, versions and fields.
#[derive(Debug)]
pub struct BlockSpec {
    pub tag: &'static str,
    pub label: &'static str,
    pub indent: usize,
    pub versions: &'static [u32],
    pub fields: &'static [FieldSpec],
}

/// One key of a properties format; `{param}` segments match one or more characters.
#[derive(Debug)]
pub struct KeySpec {
    pub pattern: &'static str,
    pub value: Value,
    pub required: bool,
    pub versions: &'static [u32],
}

pub fn in_versions(versions: &[u32], version: u32) -> bool {
    versions.is_empty() || versions.contains(&version)
}

/// Splits on single spaces; a `"..."` run (with `\"` escapes) or a `[...]` list stays inside one token.
pub fn tokens(text: &str) -> Vec<&str> {
    let bytes = text.as_bytes();
    let (mut out, mut start, mut quoted, mut depth, mut i) = (Vec::new(), 0, false, 0usize, 0);
    while i < bytes.len() {
        match bytes[i] {
            b'\\' if quoted => i += 1,
            b'"' => quoted = !quoted,
            b'[' if !quoted => depth += 1,
            b']' if !quoted => depth = depth.saturating_sub(1),
            b' ' if !quoted && depth == 0 => {
                out.push(&text[start..i]);
                start = i + 1;
            }
            _ => {}
        }
        i += 1;
    }
    out.push(&text[start..]);
    out
}

fn hex(token: &str) -> bool {
    !token.is_empty() && token.bytes().all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

fn digits(token: &str) -> bool {
    !token.is_empty() && token.bytes().all(|b| b.is_ascii_digit())
}

pub fn value_ok(value: Value, token: &str) -> bool {
    match value {
        Value::Int => digits(token.strip_prefix('-').unwrap_or(token)),
        Value::Uint => digits(token),
        Value::Hex => hex(token),
        Value::HexN(n) => token.len() == n && hex(token),
        Value::BitsN(n) => token.len() <= n && hex(token),
        Value::Bool01 => token == "0" || token == "1",
        Value::Bool => token == "true" || token == "false",
        Value::Token | Value::Pattern(_) => !token.is_empty(),
        Value::Text => true,
        Value::Dash => token == "-",
        Value::OneOf(list) => list.contains(&token),
    }
}

fn strip<'a>(field: &FieldSpec, token: &'a str) -> &'a str {
    if field.keyed {
        token.get(field.name.len() + 1..).unwrap_or("")
    } else {
        token
    }
}

fn token_ok(field: &FieldSpec, token: &str) -> bool {
    if let Some(literal) = field.literal {
        return token == literal;
    }
    if field.keyed {
        let prefixed = token.starts_with(field.name) && token[field.name.len()..].starts_with('=');
        return prefixed && value_ok(field.value, strip(field, token));
    }
    value_ok(field.value, token)
}

/// Matches one block against a line and returns each field's values (empty when absent).
pub fn match_block(block: &BlockSpec, line: &str, version: u32) -> Option<Vec<Vec<String>>> {
    if !in_versions(block.versions, version) {
        return None;
    }
    let body = line.get(block.indent..)?;
    if !line[..block.indent].bytes().all(|b| b == b' ') || body.starts_with(' ') {
        return None;
    }
    let mut toks = tokens(body);
    if block.tag != "-" {
        if toks.first() != Some(&block.tag) {
            return None;
        }
        toks.remove(0);
    }
    let fields: Vec<(usize, &FieldSpec)> =
        block.fields.iter().enumerate().filter(|(_, f)| in_versions(f.versions, version)).collect();
    let mut out = vec![Vec::new(); block.fields.len()];
    if step(&fields, 0, &toks, 0, &mut out) {
        Some(out)
    } else {
        None
    }
}

fn step(fields: &[(usize, &FieldSpec)], at: usize, toks: &[&str], next: usize, out: &mut [Vec<String>]) -> bool {
    if at == fields.len() {
        return next == toks.len();
    }
    let (index, field) = fields[at];
    if field.rest {
        for end in next..=toks.len() {
            out[index] = if end > next { vec![toks[next..end].join(" ")] } else { Vec::new() };
            if step(fields, at + 1, toks, end, out) {
                return true;
            }
        }
        out[index].clear();
        return false;
    }
    let (min, max) = match field.repeat {
        Repeat::One => (1, 1),
        Repeat::Optional => (0, 1),
        Repeat::Star => (0, usize::MAX),
        Repeat::Plus => (1, usize::MAX),
    };
    let mut fit = 0;
    while fit < max && next + fit < toks.len() && token_ok(field, toks[next + fit]) {
        fit += 1;
    }
    let mut take = fit;
    while take >= min {
        out[index] = toks[next..next + take].iter().map(|t| strip(field, t).to_string()).collect();
        if step(fields, at + 1, toks, next + take, out) {
            return true;
        }
        if take == 0 {
            break;
        }
        take -= 1;
    }
    out[index].clear();
    false
}

/// Whether a properties key matches a key pattern.
pub fn key_matches(pattern: &str, key: &str) -> bool {
    match pattern.find('{') {
        None => pattern == key,
        Some(open) => {
            let close = match pattern[open..].find('}') {
                Some(offset) => open + offset,
                None => return false,
            };
            if !key.starts_with(&pattern[..open]) {
                return false;
            }
            let tail = &pattern[close + 1..];
            let rest = &key[open..];
            (1..=rest.len()).any(|cut| rest.is_char_boundary(cut) && key_matches(tail, &rest[cut..]))
        }
    }
}

pub fn first(values: &[String]) -> String {
    values.first().cloned().unwrap_or_default()
}

pub fn optional(values: &[String]) -> Option<String> {
    values.first().cloned()
}
