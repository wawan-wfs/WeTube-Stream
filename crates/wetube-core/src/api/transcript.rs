//! WebVTT transcript fetcher and parser for interactive Watch transcripts.
use anyhow::Result;

#[derive(Clone, Debug, PartialEq)]
pub struct TranscriptCue {
    pub start: f64,
    pub end: f64,
    pub text: String,
}

pub fn fetch_vtt(url: &str) -> Result<Vec<TranscriptCue>> {
    let raw = crate::api::http::get_text(url)?;
    Ok(parse_vtt(&raw))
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
    let decoded = no_tags
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ");
    decoded.split_whitespace().collect::<Vec<_>>().join(" ")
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
        if clean.is_empty() {
            continue;
        }
        // Auto-generated captions often repeat the previous cue in cue N before appending new words.
        if !last_raw.is_empty() {
            if clean == last_raw {
                if let Some(prev) = cues.last_mut() {
                    prev.end = prev.end.max(end);
                }
                continue;
            }
            if let Some(rest) = clean.strip_prefix(&last_raw) {
                let rest = rest.trim();
                last_raw = clean.clone();
                if rest.is_empty() {
                    if let Some(prev) = cues.last_mut() {
                        prev.end = prev.end.max(end);
                    }
                    continue;
                }
                cues.push(TranscriptCue { start, end, text: rest.to_string() });
                continue;
            }
        }
        last_raw = clean.clone();
        cues.push(TranscriptCue { start, end, text: clean });
    }
    cues
}

pub fn format_transcript_text(cues: &[TranscriptCue]) -> String {
    cues.iter()
        .map(|c| format!("[{}] {}", crate::api::json::format_duration(c.start.max(0.0) as u64), c.text))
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
                out.push_str(&format!("{}\n{} --> {}\n{}\n\n", i + 1, srt_ts(c.start), srt_ts(end), c.text));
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
    use super::{format_transcript_text, parse_vtt};

    #[test]
    fn parses_timestamps_strips_tags_and_deduplicates_rolling_cues() {
        let sample = "\u{feff}WEBVTT
Kind: captions
Language: en

00:00:01.000 --> 00:00:03.500 align:start position:0%
<c>Hello</c> &amp; welcome

00:03.500 --> 00:05.000
Hello &amp; welcome to WeTube Stream

00:05.000 --> 00:07.250
Hello & welcome to WeTube Stream

01:02:03.400 --> 01:02:06.000
Final &quot;chapter&quot; cue
";
        let cues = parse_vtt(sample);
        assert_eq!(cues.len(), 3);
        assert_eq!(cues[0].text, "Hello & welcome");
        assert!((cues[0].start - 1.0).abs() < 0.01);
        assert_eq!(cues[1].text, "to WeTube Stream");
        assert!((cues[2].start - 3723.4).abs() < 0.01);
        assert_eq!(cues[2].text, "Final \"chapter\" cue");

        let plain = format_transcript_text(&cues);
        assert!(plain.contains("[0:01] Hello & welcome"));
        assert!(plain.contains("[1:02:03] Final \"chapter\" cue"));
    }
}
