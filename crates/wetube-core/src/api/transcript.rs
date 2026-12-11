//! WebVTT / JSON3 / XML transcript fetcher and parser for interactive Watch transcripts.
use anyhow::Result;
use serde_json::Value;

#[derive(Clone, Debug, PartialEq)]
pub struct TranscriptCue {
    pub start: f64,
    pub end: f64,
    pub text: String,
}

fn strip_fmt_param(url: &str) -> String {
    let Some((base, query)) = url.split_once('?') else {
        return url.to_string();
    };
    let kept: Vec<&str> = query
        .split('&')
        .filter(|part| !part.is_empty() && !part.starts_with("fmt="))
        .collect();
    if kept.is_empty() {
        base.to_string()
    } else {
        format!("{base}?{}", kept.join("&"))
    }
}

fn with_fmt_param(url: &str, fmt: &str) -> String {
    let stripped = strip_fmt_param(url);
    if stripped.contains('?') {
        format!("{stripped}&fmt={fmt}")
    } else {
        format!("{stripped}?fmt={fmt}")
    }
}

pub fn is_safe_caption_url(url: &str) -> bool {
    crate::proxy::is_allowed_https_domain(url, &["youtube.com", "googlevideo.com"])
}

fn resolve_redirect_url(base: &str, location: &str) -> String {
    let loc = location.trim();
    if loc.starts_with("https://") || loc.starts_with("http://") {
        return loc.to_string();
    }
    if loc.starts_with("//") {
        return format!("https:{loc}");
    }
    let Some(rest) = base.strip_prefix("https://") else {
        return loc.to_string();
    };
    let (auth, path_and_q) = match rest.find(['/', '?', '#']) {
        Some(idx) => (&rest[..idx], &rest[idx..]),
        None => (rest, "/"),
    };
    if loc.starts_with('/') {
        return format!("https://{auth}{loc}");
    }
    let path_only = path_and_q.split(['?', '#']).next().unwrap_or("/");
    let dir = match path_only.rfind('/') {
        Some(idx) => &path_only[..=idx],
        None => "/",
    };
    format!("https://{auth}{dir}{loc}")
}

fn caption_agent() -> ureq::Agent {
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let ip_family = if ipv4 {
        ureq::config::IpFamily::Ipv4Only
    } else {
        ureq::config::IpFamily::Any
    };
    let mut b = ureq::Agent::config_builder()
        .timeout_global(Some(std::time::Duration::from_secs(15)))
        .timeout_connect(Some(std::time::Duration::from_secs(10)))
        .https_only(true)
        .max_redirects(0)
        .http_status_as_error(false)
        .ip_family(ip_family)
        .user_agent(crate::api::http::BROWSER_UA);
    if !proxy.is_empty()
        && let Ok(parsed) = ureq::Proxy::new(&proxy)
    {
        b = b.proxy(Some(parsed));
    }
    b.build().new_agent()
}

fn fetch_text_safe(url: &str) -> Result<String> {
    let mut cur = url.trim().to_string();
    let client = caption_agent();
    for hop in 0..=5 {
        anyhow::ensure!(is_safe_caption_url(&cur), "disallowed caption redirect");
        let mut resp = client.get(&cur).call()?;
        let st = resp.status().as_u16();
        if matches!(st, 301 | 302 | 303 | 307 | 308) {
            anyhow::ensure!(hop < 5, "too many caption redirects");
            let loc = resp
                .headers()
                .get("location")
                .and_then(|v| v.to_str().ok())
                .ok_or_else(|| anyhow::anyhow!("missing redirect location"))?;
            cur = resolve_redirect_url(&cur, loc);
            continue;
        }
        anyhow::ensure!(st < 400, "HTTP {st} for {cur}");
        return Ok(resp
            .body_mut()
            .with_config()
            .limit(16 * 1024 * 1024)
            .read_to_string()?);
    }
    anyhow::bail!("too many caption redirects")
}

pub fn fetch_vtt(url: &str) -> Result<Vec<TranscriptCue>> {
    anyhow::ensure!(is_safe_caption_url(url), "disallowed caption URL");
    let base_plain = strip_fmt_param(url);
    let candidates = [
        with_fmt_param(url, "vtt"),
        with_fmt_param(url, "json3"),
        with_fmt_param(url, "srv3"),
        base_plain,
    ];
    let mut last_err: Option<anyhow::Error> = None;
    let mut got_ok = false;
    for candidate in candidates {
        match fetch_text_safe(&candidate) {
            Ok(raw) => {
                got_ok = true;
                let cues = parse_transcript(&raw);
                if !cues.is_empty() {
                    return Ok(cues);
                }
            }
            Err(e) => {
                last_err = Some(e);
            }
        }
    }
    if got_ok {
        Ok(Vec::new())
    } else if let Some(err) = last_err {
        Err(err)
    } else {
        Ok(Vec::new())
    }
}

fn parse_vtt_ts(raw: &str) -> Option<f64> {
    let ts = raw.trim().replace(',', ".");
    let mut parts = ts.split(':').collect::<Vec<_>>();
    if parts.len() == 2 {
        let m: f64 = parts[0].parse().ok()?;
        let s: f64 = parts[1].parse().ok()?;
        return Some(m * 60.0 + s);
    }
    if parts.len() == 3 {
        let h: f64 = parts.remove(0).parse().ok()?;
        let m: f64 = parts[0].parse().ok()?;
        let s: f64 = parts[1].parse().ok()?;
        return Some(h * 3600.0 + m * 60.0 + s);
    }
    None
}

fn decode_numeric_entities(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut rest = s;
    while let Some(idx) = rest.find("&#") {
        out.push_str(&rest[..idx]);
        let after = &rest[idx + 2..];
        if let Some(semi) = after.find(';').filter(|&i| i > 0 && i <= 10) {
            let code_str = &after[..semi];
            let cp = if let Some(hex) = code_str
                .strip_prefix('x')
                .or_else(|| code_str.strip_prefix('X'))
            {
                u32::from_str_radix(hex, 16).ok()
            } else {
                code_str.parse::<u32>().ok()
            };
            if let Some(ch) = cp.and_then(char::from_u32) {
                out.push(ch);
                rest = &after[semi + 1..];
                continue;
            }
        }
        out.push_str("&#");
        rest = after;
    }
    out.push_str(rest);
    out
}

fn strip_vtt_tags_and_entities(s: &str) -> String {
    let mut no_tags = String::with_capacity(s.len());
    let mut in_tag = false;
    for ch in s.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => no_tags.push(ch),
            _ => {}
        }
    }
    let named = no_tags
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ");
    let decoded = decode_numeric_entities(&named);
    decoded.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn push_dedup_cue(
    cues: &mut Vec<TranscriptCue>,
    last_raw: &mut String,
    start: f64,
    end: f64,
    clean: String,
) {
    if clean.is_empty() {
        return;
    }
    let matches_prev_cue = cues.last().is_some_and(|prev| prev.text == clean);
    let is_rolling_suffix = !last_raw.is_empty()
        && clean.len() >= 2
        && last_raw
            .strip_suffix(clean.as_str())
            .is_some_and(|prefix| prefix.is_empty() || prefix.ends_with(char::is_whitespace));
    if matches_prev_cue || clean == *last_raw || is_rolling_suffix {
        if let Some(prev) = cues.last_mut() {
            prev.end = prev.end.max(end);
        }
        *last_raw = clean;
        return;
    }
    let matched_rest = if !last_raw.is_empty() {
        clean.strip_prefix(last_raw.as_str()).map(str::trim)
    } else {
        None
    }
    .or_else(|| {
        cues.last()
            .and_then(|prev| clean.strip_prefix(prev.text.as_str()))
            .map(str::trim)
    });
    if let Some(rest) = matched_rest {
        *last_raw = clean.clone();
        if rest.is_empty() || cues.last().is_some_and(|prev| prev.text == rest) {
            if let Some(prev) = cues.last_mut() {
                prev.end = prev.end.max(end);
            }
            return;
        }
        cues.push(TranscriptCue {
            start,
            end,
            text: rest.to_string(),
        });
        return;
    }
    *last_raw = clean.clone();
    cues.push(TranscriptCue {
        start,
        end,
        text: clean,
    });
}

/// Auto-detects YouTube JSON3, SRV3 XML, legacy XML, or WebVTT transcript formats.
pub fn parse_transcript(raw: &str) -> Vec<TranscriptCue> {
    let text = raw.trim_start_matches('\u{feff}').trim_start();
    if text.starts_with('{') {
        let cues = parse_json3(text);
        if !cues.is_empty() {
            return cues;
        }
    }
    if text.contains("<timedtext") || text.contains("<p ") {
        let cues = parse_srv3_xml(text);
        if !cues.is_empty() {
            return cues;
        }
    }
    if text.contains("<transcript") || text.contains("<text ") {
        let cues = parse_legacy_xml(text);
        if !cues.is_empty() {
            return cues;
        }
    }
    parse_vtt(text)
}

pub fn parse_json3(raw: &str) -> Vec<TranscriptCue> {
    let Ok(v) = serde_json::from_str::<Value>(raw) else {
        return Vec::new();
    };
    let Some(events) = v.get("events").and_then(Value::as_array) else {
        return Vec::new();
    };
    let mut cues = Vec::new();
    let mut last_raw = String::new();
    for ev in events {
        let Some(start_ms) = ev.get("tStartMs").and_then(Value::as_f64) else {
            continue;
        };
        let dur_ms = ev
            .get("dDurationMs")
            .and_then(Value::as_f64)
            .unwrap_or(2000.0);
        let Some(segs) = ev.get("segs").and_then(Value::as_array) else {
            continue;
        };
        let mut joined = String::new();
        for seg in segs {
            if let Some(u) = seg.get("utf8").and_then(Value::as_str) {
                joined.push_str(u);
            }
        }
        let clean = strip_vtt_tags_and_entities(&joined);
        let start = (start_ms / 1000.0).max(0.0);
        let end = ((start_ms + dur_ms.max(200.0)) / 1000.0).max(start);
        push_dedup_cue(&mut cues, &mut last_raw, start, end, clean);
    }
    cues
}

fn xml_attr<'a>(attrs: &'a str, key: &str) -> Option<&'a str> {
    for quote in ['"', '\''] {
        let needle = format!("{key}={quote}");
        let mut offset = 0usize;
        while let Some(rel) = attrs[offset..].find(&needle) {
            let pos = offset + rel;
            let at_boundary = pos == 0 || attrs.as_bytes()[pos - 1].is_ascii_whitespace();
            let val_start = pos + needle.len();
            if at_boundary && let Some(end) = attrs[val_start..].find(quote) {
                return Some(&attrs[val_start..val_start + end]);
            }
            offset = val_start;
        }
    }
    None
}

pub fn parse_srv3_xml(raw: &str) -> Vec<TranscriptCue> {
    let mut cues = Vec::new();
    let mut last_raw = String::new();
    let mut rest = raw;
    while let Some(pos) = rest.find("<p ") {
        let after_open = &rest[pos + 3..];
        let Some(gt) = after_open.find('>') else {
            break;
        };
        let attrs = &after_open[..gt];
        let body_and_tail = &after_open[gt + 1..];
        if attrs.trim_end().ends_with('/') {
            rest = body_and_tail;
            continue;
        }
        let Some(close) = body_and_tail.find("</p>") else {
            break;
        };
        let body = &body_and_tail[..close];
        rest = &body_and_tail[close + 4..];

        let Some(t_ms) = xml_attr(attrs, "t").and_then(|v| v.parse::<f64>().ok()) else {
            continue;
        };
        let d_ms = xml_attr(attrs, "d")
            .and_then(|v| v.parse::<f64>().ok())
            .unwrap_or(2000.0);
        let clean = strip_vtt_tags_and_entities(body);
        let start = (t_ms / 1000.0).max(0.0);
        let end = ((t_ms + d_ms.max(200.0)) / 1000.0).max(start);
        push_dedup_cue(&mut cues, &mut last_raw, start, end, clean);
    }
    cues
}

pub fn parse_legacy_xml(raw: &str) -> Vec<TranscriptCue> {
    let mut cues = Vec::new();
    let mut last_raw = String::new();
    let mut rest = raw;
    while let Some(pos) = rest.find("<text ") {
        let after_open = &rest[pos + 6..];
        let Some(gt) = after_open.find('>') else {
            break;
        };
        let attrs = &after_open[..gt];
        let body_and_tail = &after_open[gt + 1..];
        if attrs.trim_end().ends_with('/') {
            rest = body_and_tail;
            continue;
        }
        let Some(close) = body_and_tail.find("</text>") else {
            break;
        };
        let body = &body_and_tail[..close];
        rest = &body_and_tail[close + 7..];

        let Some(start) = xml_attr(attrs, "start").and_then(|v| v.parse::<f64>().ok()) else {
            continue;
        };
        let dur = xml_attr(attrs, "dur")
            .and_then(|v| v.parse::<f64>().ok())
            .unwrap_or(2.0);
        // Legacy YouTube timedtext XML occasionally double-escapes entities inside <text>.
        let clean = strip_vtt_tags_and_entities(&strip_vtt_tags_and_entities(body));
        let start = start.max(0.0);
        let end = (start + dur.max(0.2)).max(start);
        push_dedup_cue(&mut cues, &mut last_raw, start, end, clean);
    }
    cues
}

/// Parses WebVTT subtitles into clean cues, stripping styling tags and deduplicating
/// rolling lines common in YouTube auto-generated captions.
pub fn parse_vtt(raw: &str) -> Vec<TranscriptCue> {
    let text = raw.trim_start_matches('\u{feff}');
    let mut cues: Vec<TranscriptCue> = Vec::new();
    let mut last_raw = String::new();
    let mut lines = text.lines().peekable();

    while let Some(line) = lines.next() {
        let trimmed = line.trim();
        let Some((lhs, rhs)) = trimmed.split_once("-->") else {
            continue;
        };
        let Some(start) = parse_vtt_ts(lhs) else {
            continue;
        };
        let end_tok = rhs.split_whitespace().next().unwrap_or("");
        let end = parse_vtt_ts(end_tok).unwrap_or(start + 2.0).max(start);

        let mut body = Vec::new();
        while let Some(&next) = lines.peek() {
            if next.trim().is_empty() {
                lines.next();
                break;
            }
            if next.contains("-->") {
                break;
            }
            body.push(lines.next().unwrap_or(""));
        }

        let clean = strip_vtt_tags_and_entities(&body.join(" "));
        push_dedup_cue(&mut cues, &mut last_raw, start, end, clean);
    }
    cues
}

pub fn format_transcript_text(cues: &[TranscriptCue]) -> String {
    cues.iter()
        .map(|c| {
            format!(
                "[{}] {}",
                crate::api::json::format_duration(c.start.max(0.0) as u64),
                c.text
            )
        })
        .collect::<Vec<_>>()
        .join("\n")
}

pub fn format_transcript_export(cues: &[TranscriptCue], title: &str, fmt: &str) -> String {
    let srt_ts = |s: f64| -> String {
        let ms_total = (s.max(0.0) * 1000.0).round() as u64;
        let ms = ms_total % 1000;
        let secs_total = ms_total / 1000;
        let h = secs_total / 3600;
        let m = (secs_total % 3600) / 60;
        let sec = secs_total % 60;
        format!("{h:02}:{m:02}:{sec:02},{ms:03}")
    };
    let mut out = String::new();
    match fmt {
        "srt" => {
            for (i, c) in cues.iter().enumerate() {
                let end = c.end.max(c.start + 0.5);
                out.push_str(&format!(
                    "{}\n{} --> {}\n{}\n\n",
                    i + 1,
                    srt_ts(c.start),
                    srt_ts(end),
                    c.text
                ));
            }
        }
        "md" => {
            if !title.trim().is_empty() {
                out.push_str(&format!("# {}\n\n", title.trim()));
            }
            for c in cues {
                let ts = crate::api::json::format_duration(c.start.max(0.0) as u64);
                out.push_str(&format!("- **{ts}** {}\n", c.text));
            }
        }
        _ => {
            out = format_transcript_text(cues);
            if !out.is_empty() {
                out.push('\n');
            }
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::{
        format_transcript_text, is_safe_caption_url, parse_legacy_xml, parse_srv3_xml,
        parse_transcript, parse_vtt,
    };

    #[test]
    fn parses_timestamps_strips_tags_and_deduplicates_rolling_cues() {
        let sample = "\u{feff}WEBVTT
Kind: captions
Language: en

00:00:01.000 --> 00:00:03.500 align:start position:0%
<c>Hello</c> &amp; welcome&#39;s

00:03.500 --> 00:05.000
Hello &amp; welcome&#39;s to WeTube Stream

00:05.000 --> 00:07.250
Hello & welcome&#x27;s to WeTube Stream

01:02:03.400 --> 01:02:06.000
Final &quot;chapter&quot; cue
";
        let cues = parse_vtt(sample);
        assert_eq!(cues.len(), 3);
        assert_eq!(cues[0].text, "Hello & welcome's");
        assert!((cues[0].start - 1.0).abs() < 0.01);
        assert_eq!(cues[1].text, "to WeTube Stream");
        assert!((cues[2].start - 3723.4).abs() < 0.01);
        assert_eq!(cues[2].text, "Final \"chapter\" cue");

        let plain = format_transcript_text(&cues);
        assert!(plain.contains("[0:01] Hello & welcome's"));
        assert!(plain.contains("[1:02:03] Final \"chapter\" cue"));
    }

    #[test]
    fn parses_json3_srv3_and_legacy_xml_formats() {
        let json3 = r#"{"events":[{"tStartMs":1500,"dDurationMs":2000,"segs":[{"utf8":"First line"}]},{"tStartMs":4000,"dDurationMs":1500,"segs":[{"utf8":"Second "},{"utf8":"line"}]}]}"#;
        let jcues = parse_transcript(json3);
        assert_eq!(jcues.len(), 2);
        assert_eq!(jcues[0].text, "First line");
        assert!((jcues[1].start - 4.0).abs() < 0.01);
        assert_eq!(jcues[1].text, "Second line");

        let srv3 = r#"<?xml version="1.0" encoding="utf-8" ?><timedtext format="3"><body><p t="2000" d="1200"><s>Alpha</s> &amp; Beta</p><p t="5000" d="1000">Gamma</p></body></timedtext>"#;
        let scues = parse_transcript(srv3);
        assert_eq!(scues.len(), 2);
        assert_eq!(scues[0].text, "Alpha & Beta");
        assert!((scues[1].start - 5.0).abs() < 0.01);

        let xml = r#"<?xml version="1.0" encoding="utf-8" ?><transcript><text start="10.25" dur="2.0">Hey &amp;amp; hi</text></transcript>"#;
        let xcues = parse_transcript(xml);
        assert_eq!(xcues.len(), 1);
        assert!((xcues[0].start - 10.25).abs() < 0.01);
        assert_eq!(xcues[0].text, "Hey & hi");
    }

    #[test]
    fn deduplicates_rolling_youtube_vtt_suffix_lines() {
        let rolling = "WEBVTT

00:36.000 --> 00:38.000
line A
line B

00:38.000 --> 00:40.000
line B

00:40.000 --> 00:42.000
line B
line C
";
        let cues = parse_vtt(rolling);
        let texts: Vec<&str> = cues.iter().map(|c| c.text.as_str()).collect();
        assert_eq!(texts, vec!["line A line B", "line C"]);
    }

    #[test]
    fn caption_url_validation_rejects_ssrf_schemes_and_hosts() {
        assert!(is_safe_caption_url(
            "https://www.youtube.com/api/timedtext?v=dQw4w9WgXcQ"
        ));
        assert!(is_safe_caption_url(
            "https://rr1---sn-a5mekn7k.googlevideo.com/timedtext"
        ));
        assert!(!is_safe_caption_url("http://127.0.0.1:8080/secret"));
        assert!(!is_safe_caption_url("file:///etc/passwd"));
        assert!(!is_safe_caption_url("https://evil.example.com/youtube.com"));
        assert!(!is_safe_caption_url(
            "https://user@youtube.com/api/timedtext"
        ));
        assert!(!is_safe_caption_url(
            "https://youtube.com:notaport/api/timedtext"
        ));
    }

    #[test]
    fn xml_attr_respects_whitespace_boundary_before_attribute_name() {
        let srv3 = r#"<timedtext format="3"><body><p id="1" t="2000" d="1200">Text</p></body></timedtext>"#;
        let cues = parse_srv3_xml(srv3);
        assert_eq!(cues.len(), 1);
        assert!((cues[0].end - 3.2).abs() < 0.01);
    }

    #[test]
    fn xml_parsers_skip_self_closing_elements_cleanly() {
        let srv3 = r#"<timedtext format="3"><body><p t="1000" d="500"/><p t="2000" d="1000">Spoken line</p></body></timedtext>"#;
        let scues = parse_srv3_xml(srv3);
        assert_eq!(scues.len(), 1);
        assert!((scues[0].start - 2.0).abs() < 0.01);
        assert_eq!(scues[0].text, "Spoken line");

        let legacy = r#"<transcript><text start="1.0" dur="0.5"/><text start="3.5" dur="1.5">Legacy line</text></transcript>"#;
        let xcues = parse_legacy_xml(legacy);
        assert_eq!(xcues.len(), 1);
        assert!((xcues[0].start - 3.5).abs() < 0.01);
        assert_eq!(xcues[0].text, "Legacy line");
    }
}
