//! Pure-Rust PCM-to-MP3 encoder backed by `audio2mp3-core` with ID3v2.3 metadata tagging.

use anyhow::{Context, Result, bail};
use audio2mp3_core::{Bitrate, EncoderConfig, Mp3Encoder, PcmConverter, SampleFormat};
use std::fs::File;
use std::io::{BufReader, BufWriter, Read, Write};

fn encode_syncsafe_u32(val: u32) -> [u8; 4] {
    [
        ((val >> 21) & 0x7F) as u8,
        ((val >> 14) & 0x7F) as u8,
        ((val >> 7) & 0x7F) as u8,
        (val & 0x7F) as u8,
    ]
}

fn build_id3v2_text_frame(frame_id: &[u8; 4], text: &str) -> Vec<u8> {
    let trimmed = text.trim();
    if trimmed.is_empty() {
        return Vec::new();
    }
    let clipped: String = trimmed.chars().take(160).collect();
    let mut payload = Vec::with_capacity(3 + clipped.len() * 2);
    // ID3v2.3 text encoding 0x01 = UTF-16 with BOM (little-endian).
    payload.push(0x01);
    payload.extend_from_slice(&[0xFF, 0xFE]);
    for unit in clipped.encode_utf16() {
        payload.extend_from_slice(&unit.to_le_bytes());
    }
    let size = (payload.len() as u32).to_be_bytes();
    let mut frame = Vec::with_capacity(10 + payload.len());
    frame.extend_from_slice(frame_id);
    frame.extend_from_slice(&size);
    frame.extend_from_slice(&[0u8, 0u8]);
    frame.extend_from_slice(&payload);
    frame
}

fn build_id3v2_header(title: &str, artist: &str, album: &str) -> Vec<u8> {
    let mut body = Vec::new();
    body.extend_from_slice(&build_id3v2_text_frame(b"TIT2", title));
    body.extend_from_slice(&build_id3v2_text_frame(b"TPE1", artist));
    body.extend_from_slice(&build_id3v2_text_frame(b"TALB", album));
    if body.is_empty() {
        return Vec::new();
    }
    let mut header = Vec::with_capacity(10 + body.len());
    header.extend_from_slice(b"ID3");
    header.extend_from_slice(&[3, 0, 0]); // v2.3.0, flags = 0
    header.extend_from_slice(&encode_syncsafe_u32(body.len() as u32));
    header.extend_from_slice(&body);
    header
}

fn select_bitrate(kbps: u16) -> Bitrate {
    match kbps {
        0..=80 => Bitrate::Kbps64,
        81..=112 => Bitrate::Kbps96,
        113..=144 => Bitrate::Kbps128,
        145..=176 => Bitrate::Kbps160,
        177..=208 => Bitrate::Kbps192,
        209..=240 => Bitrate::Kbps224,
        241..=288 => Bitrate::Kbps256,
        _ => Bitrate::Kbps320,
    }
}

/// Encoding and ID3 metadata parameters for PCM-to-MP3 conversion.
pub struct Mp3EncodeParams<'a> {
    pub sample_rate: u32,
    pub channels: u8,
    pub bitrate_kbps: u16,
    pub title: &'a str,
    pub artist: &'a str,
    pub album: &'a str,
}

/// Streams raw signed 16-bit little-endian interleaved PCM from `pcm_path` and writes a
/// tagged MPEG-1 Layer III (`.mp3`) file to `mp3_path`, returning the written byte count.
pub fn encode_pcm_file_to_mp3(
    pcm_path: &str,
    mp3_path: &str,
    params: &Mp3EncodeParams<'_>,
) -> Result<u64> {
    let sample_rate = params.sample_rate;
    let channels = params.channels;
    let bitrate_kbps = params.bitrate_kbps;
    if !(8_000..=192_000).contains(&sample_rate) {
        bail!("Unsupported sample rate for MP3 encoding: {sample_rate}");
    }
    if !(1..=8).contains(&channels) {
        bail!("Unsupported channel count for MP3 encoding: {channels}");
    }

    let mut converter = PcmConverter::new(sample_rate, channels, SampleFormat::S16)
        .map_err(|e| anyhow::anyhow!("PcmConverter init failed: {e:?}"))?;
    let bitrate = select_bitrate(if bitrate_kbps == 0 { 192 } else { bitrate_kbps });
    let config = EncoderConfig {
        sample_rate: converter.out_rate(),
        channels: converter.out_channels(),
        bitrate,
    };
    let mut encoder =
        Mp3Encoder::new(config).map_err(|e| anyhow::anyhow!("Mp3Encoder init failed: {e:?}"))?;

    let in_file =
        File::open(pcm_path).with_context(|| format!("Failed to open PCM input {pcm_path}"))?;
    let mut reader = BufReader::with_capacity(64 * 1024, in_file);

    let out_file = File::create(mp3_path)
        .with_context(|| format!("Failed to create MP3 output {mp3_path}"))?;
    let res = (|| -> Result<u64> {
        let mut writer = BufWriter::with_capacity(64 * 1024, out_file);
        let mut written_bytes: u64 = 0;
        let mut audio_bytes: u64 = 0;
        let id3 = build_id3v2_header(params.title, params.artist, params.album);
        if !id3.is_empty() {
            writer.write_all(&id3)?;
            written_bytes += id3.len() as u64;
        }

        let mut in_buf = vec![0u8; 64 * 1024];
        let mut pcm_out = Vec::<i16>::new();
        let mut mp3_out = Vec::<u8>::with_capacity(32 * 1024);

        loop {
            let n = match reader.read(&mut in_buf) {
                Ok(n) => n,
                Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
                Err(e) => return Err(e.into()),
            };
            if n == 0 {
                break;
            }
            let needed = converter.max_output_samples(n);
            if pcm_out.len() < needed {
                pcm_out.resize(needed, 0);
            }
            let samples = converter
                .process_into(&in_buf[..n], &mut pcm_out)
                .map_err(|e| anyhow::anyhow!("PCM conversion failed: {e:?}"))?;
            if samples > 0 {
                mp3_out.clear();
                encoder
                    .encode(&pcm_out[..samples], &mut mp3_out)
                    .map_err(|e| anyhow::anyhow!("MP3 encode failed: {e:?}"))?;
                if !mp3_out.is_empty() {
                    writer.write_all(&mp3_out)?;
                    written_bytes += mp3_out.len() as u64;
                    audio_bytes += mp3_out.len() as u64;
                }
            }
        }

        let flush_needed = converter.max_flush_samples();
        if pcm_out.len() < flush_needed {
            pcm_out.resize(flush_needed, 0);
        }
        let tail_samples = converter
            .flush_into(&mut pcm_out)
            .map_err(|e| anyhow::anyhow!("PCM flush failed: {e:?}"))?;
        if tail_samples > 0 {
            mp3_out.clear();
            encoder
                .encode(&pcm_out[..tail_samples], &mut mp3_out)
                .map_err(|e| anyhow::anyhow!("MP3 tail encode failed: {e:?}"))?;
            if !mp3_out.is_empty() {
                writer.write_all(&mp3_out)?;
                written_bytes += mp3_out.len() as u64;
                audio_bytes += mp3_out.len() as u64;
            }
        }

        mp3_out.clear();
        encoder
            .flush(&mut mp3_out)
            .map_err(|e| anyhow::anyhow!("MP3 flush failed: {e:?}"))?;
        if !mp3_out.is_empty() {
            writer.write_all(&mp3_out)?;
            written_bytes += mp3_out.len() as u64;
            audio_bytes += mp3_out.len() as u64;
        }

        if audio_bytes == 0 {
            anyhow::bail!("No MP3 audio frames encoded");
        }
        writer.flush()?;
        Ok(written_bytes)
    })();
    if res.is_err() {
        let _ = std::fs::remove_file(mp3_path);
    }
    res
}

#[cfg(test)]
mod tests {
    use super::{Mp3EncodeParams, encode_pcm_file_to_mp3};
    use std::f32::consts::TAU;
    use std::fs;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_path(name: &str) -> std::path::PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        std::env::temp_dir().join(format!("wetube_mp3_test_{nanos}_{name}"))
    }

    #[test]
    fn encodes_stereo_44100_sine_with_id3_and_mpeg_sync() {
        let pcm_path = temp_path("sine_44k.pcm");
        let mp3_path = temp_path("sine_44k.mp3");
        let mut raw = Vec::with_capacity(44_100 * 4);
        for i in 0..44_100 {
            let sample = ((TAU * 440.0 * (i as f32) / 44_100.0).sin() * 12_000.0) as i16;
            raw.extend_from_slice(&sample.to_le_bytes());
            raw.extend_from_slice(&sample.to_le_bytes());
        }
        fs::write(&pcm_path, &raw).expect("write test pcm");

        let size = encode_pcm_file_to_mp3(
            pcm_path.to_str().expect("pcm utf8"),
            mp3_path.to_str().expect("mp3 utf8"),
            &Mp3EncodeParams {
                sample_rate: 44_100,
                channels: 2,
                bitrate_kbps: 192,
                title: "Lagu Uji 日本語",
                artist: "WeTube Artist",
                album: "WeTube Stream",
            },
        )
        .expect("encode mp3");

        let data = fs::read(&mp3_path).expect("read encoded mp3");
        let _ = fs::remove_file(&pcm_path);
        let _ = fs::remove_file(&mp3_path);

        assert_eq!(size as usize, data.len());
        assert!(data.starts_with(b"ID3"));
        assert!(
            data.windows(2)
                .any(|w| w[0] == 0xFF && (w[1] & 0xE0) == 0xE0)
        );
        assert!(data.len() > 8_000);
    }

    #[test]
    fn encodes_mono_48000_pcm() {
        let pcm_path = temp_path("mono_48k.pcm");
        let mp3_path = temp_path("mono_48k.mp3");
        let mut raw = Vec::with_capacity(24_000 * 2);
        for i in 0..24_000 {
            let sample = ((TAU * 330.0 * (i as f32) / 48_000.0).sin() * 10_000.0) as i16;
            raw.extend_from_slice(&sample.to_le_bytes());
        }
        fs::write(&pcm_path, &raw).expect("write mono pcm");

        let size = encode_pcm_file_to_mp3(
            pcm_path.to_str().expect("pcm utf8"),
            mp3_path.to_str().expect("mp3 utf8"),
            &Mp3EncodeParams {
                sample_rate: 48_000,
                channels: 1,
                bitrate_kbps: 128,
                title: "",
                artist: "",
                album: "",
            },
        )
        .expect("encode mono mp3");

        let data = fs::read(&mp3_path).expect("read mono mp3");
        let _ = fs::remove_file(&pcm_path);
        let _ = fs::remove_file(&mp3_path);

        assert_eq!(size as usize, data.len());
        assert!(
            data.windows(2)
                .any(|w| w[0] == 0xFF && (w[1] & 0xE0) == 0xE0)
        );
    }
}
