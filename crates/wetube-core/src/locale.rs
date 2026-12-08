//! Languages and regions offered in Settings (codes YouTube accepts as hl / gl).

pub const LANGUAGES: &[(&str, &str)] = &[
    ("af", "Afrikaans"),
    ("am", "Amharic"),
    ("ar", "Arabic"),
    ("as", "Assamese"),
    ("az", "Azerbaijani"),
    ("be", "Belarusian"),
    ("bg", "Bulgarian"),
    ("bn", "Bengali"),
    ("bs", "Bosnian"),
    ("ca", "Catalan"),
    ("cs", "Czech"),
    ("da", "Danish"),
    ("de", "German"),
    ("el", "Greek"),
    ("en", "English (US)"),
    ("en-GB", "English (UK)"),
    ("en-IN", "English (India)"),
    ("es", "Spanish (Spain)"),
    ("es-419", "Spanish (Latin America)"),
    ("et", "Estonian"),
    ("eu", "Basque"),
    ("fa", "Persian"),
    ("fi", "Finnish"),
    ("fil", "Filipino"),
    ("fr", "French"),
    ("fr-CA", "French (Canada)"),
    ("gl", "Galician"),
    ("gu", "Gujarati"),
    ("hi", "Hindi"),
    ("hr", "Croatian"),
    ("hu", "Hungarian"),
    ("hy", "Armenian"),
    ("id", "Indonesian"),
    ("is", "Icelandic"),
    ("it", "Italian"),
    ("iw", "Hebrew"),
    ("ja", "Japanese"),
    ("ka", "Georgian"),
    ("kk", "Kazakh"),
    ("km", "Khmer"),
    ("kn", "Kannada"),
    ("ko", "Korean"),
    ("ky", "Kyrgyz"),
    ("lo", "Lao"),
    ("lt", "Lithuanian"),
    ("lv", "Latvian"),
    ("mk", "Macedonian"),
    ("ml", "Malayalam"),
    ("mn", "Mongolian"),
    ("mr", "Marathi"),
    ("ms", "Malay"),
    ("my", "Burmese"),
    ("ne", "Nepali"),
    ("nl", "Dutch"),
    ("no", "Norwegian"),
    ("or", "Odia"),
    ("pa", "Punjabi"),
    ("pl", "Polish"),
    ("pt", "Portuguese (Brazil)"),
    ("pt-PT", "Portuguese (Portugal)"),
    ("ro", "Romanian"),
    ("ru", "Russian"),
    ("si", "Sinhala"),
    ("sk", "Slovak"),
    ("sl", "Slovenian"),
    ("sq", "Albanian"),
    ("sr", "Serbian"),
    ("sv", "Swedish"),
    ("sw", "Swahili"),
    ("ta", "Tamil"),
    ("te", "Telugu"),
    ("th", "Thai"),
    ("tr", "Turkish"),
    ("uk", "Ukrainian"),
    ("ur", "Urdu"),
    ("uz", "Uzbek"),
    ("vi", "Vietnamese"),
    ("zh-CN", "Chinese (Simplified)"),
    ("zh-TW", "Chinese (Traditional)"),
    ("zh-HK", "Chinese (Hong Kong)"),
    ("zu", "Zulu"),
];

pub const REGIONS: &[(&str, &str)] = &[
    ("AE", "United Arab Emirates"),
    ("AR", "Argentina"),
    ("AT", "Austria"),
    ("AU", "Australia"),
    ("BD", "Bangladesh"),
    ("BE", "Belgium"),
    ("BR", "Brazil"),
    ("CA", "Canada"),
    ("CH", "Switzerland"),
    ("CL", "Chile"),
    ("CN", "China"),
    ("CO", "Colombia"),
    ("CZ", "Czechia"),
    ("DE", "Germany"),
    ("DK", "Denmark"),
    ("EG", "Egypt"),
    ("ES", "Spain"),
    ("FI", "Finland"),
    ("FR", "France"),
    ("GB", "United Kingdom"),
    ("GR", "Greece"),
    ("HK", "Hong Kong"),
    ("HU", "Hungary"),
    ("ID", "Indonesia"),
    ("IE", "Ireland"),
    ("IL", "Israel"),
    ("IN", "India"),
    ("IT", "Italy"),
    ("JP", "Japan"),
    ("KE", "Kenya"),
    ("KR", "South Korea"),
    ("LK", "Sri Lanka"),
    ("MX", "Mexico"),
    ("MY", "Malaysia"),
    ("NG", "Nigeria"),
    ("NL", "Netherlands"),
    ("NO", "Norway"),
    ("NP", "Nepal"),
    ("NZ", "New Zealand"),
    ("PE", "Peru"),
    ("PH", "Philippines"),
    ("PK", "Pakistan"),
    ("PL", "Poland"),
    ("PT", "Portugal"),
    ("RO", "Romania"),
    ("RU", "Russia"),
    ("SA", "Saudi Arabia"),
    ("SE", "Sweden"),
    ("SG", "Singapore"),
    ("TH", "Thailand"),
    ("TR", "Türkiye"),
    ("TW", "Taiwan"),
    ("UA", "Ukraine"),
    ("US", "United States"),
    ("VN", "Vietnam"),
    ("ZA", "South Africa"),
];

/// Display name for a code from `list`, or the code itself.
pub fn name<'a>(list: &[(&str, &'a str)], code: &'a str) -> &'a str {
    list.iter()
        .find(|(c, _)| c.eq_ignore_ascii_case(code))
        .map(|(_, n)| *n)
        .unwrap_or(code)
}

/// Resolves a system BCP-47 / POSIX locale tag (such as `id-ID`, `in_ID.UTF-8`,
/// or `ja_JP`) into `(ui_language, region, content_language)`.
pub fn resolve_locale_defaults(raw_tag: &str) -> (String, String, String) {
    let base = raw_tag.trim().split(['.', '@']).next().unwrap_or("").trim();
    if base.is_empty() || base.eq_ignore_ascii_case("c") || base.eq_ignore_ascii_case("posix") {
        return ("en".into(), "US".into(), "en".into());
    }
    let normalized = base.replace('_', "-");
    let parts: Vec<&str> = normalized.split('-').filter(|p| !p.is_empty()).collect();
    let raw_lang = parts.first().copied().unwrap_or("en").to_ascii_lowercase();
    let lang = match raw_lang.as_str() {
        "in" => "id".to_string(),
        "he" => "iw".to_string(),
        "ji" => "yi".to_string(),
        other => other.to_string(),
    };

    let region_part = parts
        .iter()
        .skip(1)
        .find(|p| {
            (p.len() == 2 && p.bytes().all(|b| b.is_ascii_alphabetic()))
                || (p.len() == 3 && p.bytes().all(|b| b.is_ascii_digit()))
        })
        .map(|p| p.to_ascii_uppercase());

    let ui_language = if lang == "zh" {
        "zh".to_string()
    } else if crate::i18n::is_supported(&lang) {
        lang.clone()
    } else {
        "en".to_string()
    };

    let region = if let Some(ref reg) = region_part
        && let Some((canonical, _)) = REGIONS.iter().find(|(c, _)| c.eq_ignore_ascii_case(reg))
    {
        (*canonical).to_string()
    } else {
        match lang.as_str() {
            "id" => "ID".into(),
            "ja" => "JP".into(),
            "ko" => "KR".into(),
            _ => "US".into(),
        }
    };

    let combined = region_part.as_ref().map(|r| format!("{lang}-{r}"));
    let content_language = combined
        .as_deref()
        .and_then(|c| {
            LANGUAGES
                .iter()
                .find(|(code, _)| code.eq_ignore_ascii_case(c))
                .map(|(code, _)| (*code).to_string())
        })
        .or_else(|| {
            LANGUAGES
                .iter()
                .find(|(code, _)| code.eq_ignore_ascii_case(&lang))
                .map(|(code, _)| (*code).to_string())
        })
        .unwrap_or_else(|| {
            if lang == "zh" {
                "zh-CN".into()
            } else {
                "en".into()
            }
        });

    (ui_language, region, content_language)
}

#[cfg(windows)]
pub fn detect_system_locale() -> Option<String> {
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GetUserDefaultLocaleName(lp_locale_name: *mut u16, cch_locale_name: i32) -> i32;
    }
    let mut buf = [0u16; 85];
    // SAFETY: `buf` is a valid writable stack buffer of length 85 u16 code units.
    let len = unsafe { GetUserDefaultLocaleName(buf.as_mut_ptr(), buf.len() as i32) };
    if len > 1 {
        let s = String::from_utf16_lossy(&buf[..(len as usize).saturating_sub(1)]);
        let trimmed = s.trim();
        if !trimmed.is_empty() {
            return Some(trimmed.to_string());
        }
    }
    None
}

#[cfg(not(windows))]
pub fn detect_system_locale() -> Option<String> {
    for key in ["LC_ALL", "LC_MESSAGES", "LANG"] {
        if let Ok(val) = std::env::var(key) {
            let trimmed = val.trim();
            if !trimmed.is_empty()
                && !trimmed.eq_ignore_ascii_case("c")
                && !trimmed.eq_ignore_ascii_case("posix")
            {
                return Some(trimmed.to_string());
            }
        }
    }
    None
}

pub fn detect_device_locale_defaults() -> (String, String, String) {
    detect_system_locale()
        .map(|tag| resolve_locale_defaults(&tag))
        .unwrap_or_else(|| ("en".into(), "US".into(), "en".into()))
}

#[cfg(test)]
mod tests {
    use super::resolve_locale_defaults;

    #[test]
    fn resolves_device_locale_tags_to_ui_region_and_content() {
        assert_eq!(
            resolve_locale_defaults("id-ID"),
            ("id".into(), "ID".into(), "id".into())
        );
        assert_eq!(
            resolve_locale_defaults("in_ID.UTF-8"),
            ("id".into(), "ID".into(), "id".into())
        );
        assert_eq!(
            resolve_locale_defaults("ja_JP.UTF-8"),
            ("ja".into(), "JP".into(), "ja".into())
        );
        assert_eq!(
            resolve_locale_defaults("zh-TW"),
            ("zh".into(), "TW".into(), "zh-TW".into())
        );
        assert_eq!(
            resolve_locale_defaults("en-GB"),
            ("en".into(), "GB".into(), "en-GB".into())
        );
        assert_eq!(
            resolve_locale_defaults("C"),
            ("en".into(), "US".into(), "en".into())
        );
        assert_eq!(
            resolve_locale_defaults(""),
            ("en".into(), "US".into(), "en".into())
        );
    }
}
