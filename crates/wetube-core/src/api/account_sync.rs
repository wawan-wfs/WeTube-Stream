//! Account sync: rate a video, (un)subscribe and post comments/replies as the connected
//! YouTube account. Two sign-in modes can be present (TV device login = bearer token,
//! browser session = cookies); each action tries the modes that fit and reports a typed error.
use super::{auth, innertube, json, types::Comment, web};
use base64::Engine;
use serde_json::{Value, json as j};
use std::fmt;

pub const MAX_COMMENT_CHARS: usize = 10_000;

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum AccountError {
    /// Neither the TV login nor a browser session is connected.
    NotSignedIn,
    /// Only the TV login is connected and YouTube refused the write; the browser session can.
    NeedsBrowserSession,
    Empty,
    TooLong,
    /// The page did not offer the parameters needed to post (e.g. comments are off).
    Unavailable,
    Failed(String),
}

impl AccountError {
    /// Stable machine-readable code (UI maps it to translated text).
    pub fn code(&self) -> &'static str {
        match self {
            Self::NotSignedIn => "not_signed_in",
            Self::NeedsBrowserSession => "needs_browser_session",
            Self::Empty => "empty",
            Self::TooLong => "too_long",
            Self::Unavailable => "unavailable",
            Self::Failed(_) => "failed",
        }
    }
}

impl fmt::Display for AccountError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::NotSignedIn => f.write_str("not signed in"),
            Self::NeedsBrowserSession => f.write_str("needs a connected browser session"),
            Self::Empty => f.write_str("empty text"),
            Self::TooLong => f.write_str("text too long"),
            Self::Unavailable => f.write_str("not available for this item"),
            Self::Failed(m) => f.write_str(m),
        }
    }
}

impl std::error::Error for AccountError {}

/// True when at least one sign-in mode can write to the account.
pub fn can_sync() -> bool {
    auth::signed_in() || web::connected()
}

/// Runs a signed endpoint with the modes that are connected. `prefer_web` picks the browser
/// session first (comments); likes/subscriptions use the TV login first.
fn run_signed(endpoint: &str, body: &Value, prefer_web: bool) -> Result<Value, AccountError> {
    let order: [bool; 2] = if prefer_web {
        [true, false]
    } else {
        [false, true]
    };
    let mut last: Option<AccountError> = None;
    for web_mode in order {
        let res = if web_mode {
            if !web::connected() {
                continue;
            }
            web::web_call(endpoint, body.clone())
        } else {
            if !auth::signed_in() {
                continue;
            }
            auth::tv_call(endpoint, body.clone())
        };
        match res {
            Ok(v) => return Ok(v),
            Err(e) => last = Some(AccountError::Failed(e.to_string())),
        }
    }
    Err(last.unwrap_or(AccountError::NotSignedIn))
}

// ───────────────────────── rating / subscription ─────────────────────────

pub fn rating_body(video_id: &str) -> Value {
    j!({ "target": { "videoId": video_id } })
}

/// `kind`: "like" | "dislike" | "removelike".
pub fn rate_video(video_id: &str, kind: &str) -> Result<(), AccountError> {
    let id = video_id.trim();
    if id.is_empty() || !matches!(kind, "like" | "dislike" | "removelike") {
        return Err(AccountError::Empty);
    }
    run_signed(&format!("like/{kind}"), &rating_body(id), false).map(|_| ())
}

pub fn subscription_body(channel_id: &str) -> Value {
    j!({ "channelIds": [channel_id] })
}

pub fn set_subscribed(channel_id: &str, on: bool) -> Result<(), AccountError> {
    let id = channel_id.trim();
    if id.is_empty() {
        return Err(AccountError::Empty);
    }
    let ep = if on {
        "subscription/subscribe"
    } else {
        "subscription/unsubscribe"
    };
    run_signed(ep, &subscription_body(id), false).map(|_| ())
}

// ───────────────────────── comments ─────────────────────────

fn put_varint(mut n: u64, out: &mut Vec<u8>) {
    loop {
        let b = (n & 0x7f) as u8;
        n >>= 7;
        if n == 0 {
            out.push(b);
            return;
        }
        out.push(b | 0x80);
    }
}

/// Fallback `createCommentParams` (protobuf: 2=videoId, 5={1:0}, 10=7) used only when the
/// signed-in comments response did not carry the real value.
pub fn encode_create_comment_params(video_id: &str) -> String {
    let mut b = Vec::new();
    b.push(0x12);
    put_varint(video_id.len() as u64, &mut b);
    b.extend_from_slice(video_id.as_bytes());
    b.extend_from_slice(&[0x2a, 0x02, 0x08, 0x00]);
    b.extend_from_slice(&[0x50, 0x07]);
    base64::engine::general_purpose::URL_SAFE.encode(b)
}

pub fn create_comment_body(params: &str, text: &str) -> Value {
    j!({ "createCommentParams": params, "commentText": text })
}

pub fn reply_comment_body(params: &str, text: &str) -> Value {
    j!({ "createReplyParams": params, "commentText": text })
}

fn decode_params(p: &str) -> Vec<u8> {
    let p = p.replace("%3D", "=").replace("%3d", "=");
    let e = base64::engine::general_purpose::URL_SAFE_NO_PAD;
    e.decode(p.trim_end_matches('='))
        .or_else(|_| {
            base64::engine::general_purpose::STANDARD_NO_PAD.decode(p.trim_end_matches('='))
        })
        .unwrap_or_default()
}

/// Picks the `createReplyParams` that belongs to `comment_id` (the params embed the parent id).
pub fn reply_params_for(resp: &Value, comment_id: &str) -> Option<String> {
    let id = comment_id.trim();
    if id.is_empty() {
        return None;
    }
    let mut found = Vec::new();
    json::find_all(resp, "createReplyParams", &mut found);
    found
        .into_iter()
        .filter_map(Value::as_str)
        .find(|p| {
            let raw = decode_params(p);
            raw.windows(id.len()).any(|w| w == id.as_bytes())
        })
        .map(str::to_string)
}

fn validate_text(text: &str) -> Result<String, AccountError> {
    let t = text.trim();
    if t.is_empty() {
        return Err(AccountError::Empty);
    }
    if t.chars().count() > MAX_COMMENT_CHARS {
        return Err(AccountError::TooLong);
    }
    Ok(t.to_string())
}

/// A refused write while only the TV login is connected means the browser session is needed.
pub fn map_comment_error(tv_only: bool, e: AccountError) -> AccountError {
    match e {
        AccountError::Failed(m) => {
            let m_low = m.to_lowercase();
            let session_gone =
                m_low.contains("connect it again") || m_low.contains("browser sign-in");
            let tv_refused = tv_only
                && ["HTTP 400", "HTTP 401", "HTTP 403", "HTTP 404"]
                    .iter()
                    .any(|c| m.starts_with(c));
            if session_gone || tv_refused {
                AccountError::NeedsBrowserSession
            } else {
                AccountError::Failed(m)
            }
        }
        other => other,
    }
}

fn account_display_name() -> String {
    web::account_name()
        .filter(|_| web::connected())
        .or_else(|| auth::account().map(|a| a.name))
        .unwrap_or_default()
}

/// First comment of a create/reply response, or a locally built one when the response had none.
pub fn created_comment(resp: &Value, text: &str, author: &str) -> Comment {
    innertube::parse_comments_response(resp)
        .comments
        .into_iter()
        .next()
        .unwrap_or_else(|| Comment {
            id: format!("local:{}", chrono::Utc::now().timestamp_millis()),
            author: author.to_string(),
            text: text.to_string(),
            published: "now".into(),
            likes: String::new(),
            reply_count: String::new(),
            ..Default::default()
        })
}

fn fetch_signed_comments(token: &str) -> Option<Value> {
    run_signed("next", &j!({ "continuation": token }), true).ok()
}

/// Post a top-level comment. `comments_token` is the continuation the page was loaded with;
/// the signed-in response of that page carries the real `createCommentParams`.
pub fn create_comment(
    video_id: &str,
    comments_token: Option<&str>,
    text: &str,
) -> Result<Comment, AccountError> {
    let text = validate_text(text)?;
    let vid = video_id.trim();
    if vid.is_empty() {
        return Err(AccountError::Empty);
    }
    if !can_sync() {
        return Err(AccountError::NotSignedIn);
    }
    let tv_only = !web::connected();
    let params = comments_token
        .filter(|t| !t.trim().is_empty())
        .and_then(fetch_signed_comments)
        .and_then(|r| {
            innertube::parse_comments_response(&r)
                .create_params
                .or_else(|| {
                    json::find(&r, "createCommentParams")?
                        .as_str()
                        .map(str::to_string)
                })
        })
        .unwrap_or_else(|| encode_create_comment_params(vid));
    let resp = run_signed(
        "comment/create_comment",
        &create_comment_body(&params, &text),
        true,
    )
    .map_err(|e| map_comment_error(tv_only, e))?;
    Ok(created_comment(&resp, &text, &account_display_name()))
}

/// Reply to a top-level comment. `page_token` is the continuation of the page that listed it.
pub fn reply_comment(
    comment_id: &str,
    page_token: &str,
    text: &str,
) -> Result<Comment, AccountError> {
    let text = validate_text(text)?;
    if comment_id.trim().is_empty() || page_token.trim().is_empty() {
        return Err(AccountError::Unavailable);
    }
    if !can_sync() {
        return Err(AccountError::NotSignedIn);
    }
    let tv_only = !web::connected();
    let page = fetch_signed_comments(page_token).ok_or(AccountError::Unavailable)?;
    let params = reply_params_for(&page, comment_id).ok_or(if tv_only {
        AccountError::NeedsBrowserSession
    } else {
        AccountError::Unavailable
    })?;
    let resp = run_signed(
        "comment/create_comment_reply",
        &reply_comment_body(&params, &text),
        true,
    )
    .map_err(|e| map_comment_error(tv_only, e))?;
    Ok(created_comment(&resp, &text, &account_display_name()))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn dec(p: &str) -> Vec<u8> {
        base64::engine::general_purpose::URL_SAFE.decode(p).unwrap()
    }

    #[test]
    fn fallback_params_are_valid_protobuf() {
        let p = encode_create_comment_params("dQw4w9WgXcQ");
        let raw = dec(&p);
        assert_eq!(raw[0], 0x12);
        assert_eq!(raw[1] as usize, 11);
        assert_eq!(&raw[2..13], b"dQw4w9WgXcQ");
        assert_eq!(&raw[13..], &[0x2a, 0x02, 0x08, 0x00, 0x50, 0x07]);
        assert!(!p.contains('+') && !p.contains('/'));
    }

    #[test]
    fn bodies_carry_params_and_text() {
        let b = create_comment_body("PARAMS", "hello");
        assert_eq!(b["createCommentParams"], "PARAMS");
        assert_eq!(b["commentText"], "hello");
        let r = reply_comment_body("RP", "hi");
        assert_eq!(r["createReplyParams"], "RP");
        assert_eq!(rating_body("abc")["target"]["videoId"], "abc");
        assert_eq!(subscription_body("UC1")["channelIds"][0], "UC1");
    }

    #[test]
    fn text_is_validated() {
        assert_eq!(validate_text("   "), Err(AccountError::Empty));
        assert_eq!(
            validate_text(&"a".repeat(MAX_COMMENT_CHARS + 1)),
            Err(AccountError::TooLong)
        );
        assert_eq!(validate_text("  ok \n").unwrap(), "ok");
        assert_eq!(
            create_comment("v", None, " ").unwrap_err(),
            AccountError::Empty
        );
        assert_eq!(rate_video("v", "bogus").unwrap_err(), AccountError::Empty);
        assert_eq!(set_subscribed(" ", true).unwrap_err(), AccountError::Empty);
    }

    #[test]
    fn reply_params_are_matched_by_parent_comment_id() {
        let mk = |id: &str| {
            let mut b = vec![0x12, 0x0b];
            b.extend_from_slice(b"dQw4w9WgXcQ");
            b.push(0x22);
            b.push(id.len() as u8);
            b.extend_from_slice(id.as_bytes());
            base64::engine::general_purpose::URL_SAFE.encode(b)
        };
        let (p1, p2) = (mk("UgxAAAA111"), mk("UgxBBBB222"));
        let resp = j!({ "a": [{ "createReplyParams": p1 }, { "x": { "createReplyParams": p2 } }] });
        assert_eq!(
            reply_params_for(&resp, "UgxBBBB222").as_deref(),
            Some(p2.as_str())
        );
        assert_eq!(
            reply_params_for(&resp, "UgxAAAA111").as_deref(),
            Some(p1.as_str())
        );
        assert!(reply_params_for(&resp, "UgxCCCC333").is_none());
        assert!(reply_params_for(&resp, " ").is_none());
    }

    #[test]
    fn tv_refusals_map_to_needs_browser_session() {
        let f = |m: &str| AccountError::Failed(m.into());
        assert_eq!(
            map_comment_error(true, f("HTTP 400: {}")),
            AccountError::NeedsBrowserSession
        );
        assert_eq!(
            map_comment_error(false, f("HTTP 400: {}")),
            AccountError::Failed("HTTP 400: {}".into())
        );
        assert_eq!(
            map_comment_error(
                false,
                f("YouTube refused the browser session (HTTP 403). Connect it again.")
            ),
            AccountError::NeedsBrowserSession
        );
        assert_eq!(
            map_comment_error(true, f("HTTP 500")),
            AccountError::Failed("HTTP 500".into())
        );
        assert_eq!(
            map_comment_error(true, AccountError::Empty),
            AccountError::Empty
        );
        assert_eq!(
            AccountError::NeedsBrowserSession.code(),
            "needs_browser_session"
        );
    }

    fn entity_response(action: &str) -> Value {
        j!({
            "frameworkUpdates": { "entityBatchUpdate": { "mutations": [{
                "entityKey": "K1",
                "payload": { "commentEntityPayload": {
                    "properties": { "commentId": "UgzNEW", "content": { "content": "hello world" }, "publishedTime": "now" },
                    "author": { "displayName": "@me", "channelId": "UCme", "avatarThumbnailUrl": "https://a/x.jpg" },
                    "toolbar": { "likeCountNotliked": "0", "replyCount": "0" }
                } }
            }] } },
            "actions": [{ action: { "contents": { "commentThreadRenderer": {
                "commentViewModel": { "commentViewModel": { "commentKey": "K1", "toolbarStateKey": "T1" } }
            } } } }]
        })
    }

    #[test]
    fn created_comment_is_parsed_from_the_action_response() {
        for action in ["createCommentAction", "createCommentReplyAction"] {
            let c = created_comment(&entity_response(action), "ignored", "fallback");
            assert_eq!(c.id, "UgzNEW");
            assert_eq!(c.text, "hello world");
            assert_eq!(c.author, "@me");
        }
    }

    #[test]
    fn created_comment_falls_back_to_local_copy() {
        let c = created_comment(&j!({ "success": true }), "my text", "Me");
        assert!(c.id.starts_with("local:"));
        assert_eq!((c.text.as_str(), c.author.as_str()), ("my text", "Me"));
    }

    #[test]
    fn comment_header_create_params_are_extracted() {
        let r = j!({ "onResponseReceivedEndpoints": [{ "reloadContinuationItemsCommand": { "continuationItems": [{
            "commentsHeaderRenderer": { "countText": { "runs": [{ "text": "5" }] },
              "createRenderer": { "commentSimpleboxRenderer": { "submitButton": { "buttonRenderer": { "serviceEndpoint": {
                "createCommentEndpoint": { "createCommentParams": "REAL_PARAMS" } } } } } } }
        }] } }] });
        let p = innertube::parse_comments_response(&r);
        assert_eq!(p.create_params.as_deref(), Some("REAL_PARAMS"));
        assert_eq!(p.count_text.as_deref(), Some("5"));
    }
}
