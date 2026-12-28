//! Safe Rust wrapper around the vendored `whisper.cpp` v1.5.5 C API.

use std::ffi::{c_char, c_float, c_int, c_void, CStr, CString};
use std::path::{Path, PathBuf};
use std::ptr::NonNull;
use std::sync::Mutex;

#[allow(dead_code, non_camel_case_types, non_snake_case)]
mod ffi {
    use super::*;

    #[repr(C)]
    pub struct whisper_context {
        _private: [u8; 0],
    }

    #[repr(C)]
    pub struct whisper_state {
        _private: [u8; 0],
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub enum whisper_alignment_heads_preset {
        WHISPER_AHEADS_NONE = 0,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_ahead {
        pub n_text_layer: c_int,
        pub n_head: c_int,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_aheads {
        pub n_heads: usize,
        pub heads: *const whisper_ahead,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_context_params {
        pub use_gpu: bool,
        pub gpu_device: c_int,
        pub dtw_token_timestamps: bool,
        pub dtw_aheads_preset: whisper_alignment_heads_preset,
        pub dtw_n_top: c_int,
        pub dtw_aheads: whisper_aheads,
        pub dtw_mem_size: usize,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub enum whisper_sampling_strategy {
        WHISPER_SAMPLING_GREEDY = 0,
        WHISPER_SAMPLING_BEAM_SEARCH = 1,
    }

    pub type whisper_token = i32;

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_token_data {
        pub id: whisper_token,
        pub tid: whisper_token,
        pub p: c_float,
        pub plog: c_float,
        pub pt: c_float,
        pub ptsum: c_float,
        pub t0: i64,
        pub t1: i64,
        pub t_dtw: i64,
        pub vlen: c_float,
    }

    #[repr(C)]
    pub struct whisper_grammar_element {
        _private: [u8; 0],
    }

    pub type whisper_new_segment_callback = Option<
        unsafe extern "C" fn(
            ctx: *mut whisper_context,
            state: *mut whisper_state,
            n_new: c_int,
            user_data: *mut c_void,
        ),
    >;

    pub type whisper_progress_callback = Option<
        unsafe extern "C" fn(
            ctx: *mut whisper_context,
            state: *mut whisper_state,
            progress: c_int,
            user_data: *mut c_void,
        ),
    >;

    pub type whisper_encoder_begin_callback = Option<
        unsafe extern "C" fn(
            ctx: *mut whisper_context,
            state: *mut whisper_state,
            user_data: *mut c_void,
        ) -> bool,
    >;

    pub type ggml_abort_callback = Option<unsafe extern "C" fn(data: *mut c_void) -> bool>;

    pub type whisper_logits_filter_callback = Option<
        unsafe extern "C" fn(
            ctx: *mut whisper_context,
            state: *mut whisper_state,
            tokens: *const whisper_token_data,
            n_tokens: c_int,
            logits: *mut c_float,
            user_data: *mut c_void,
        ),
    >;

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_full_params_greedy {
        pub best_of: c_int,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_full_params_beam_search {
        pub beam_size: c_int,
        pub patience: c_float,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct whisper_full_params {
        pub strategy: whisper_sampling_strategy,
        pub n_threads: c_int,
        pub n_max_text_ctx: c_int,
        pub offset_ms: c_int,
        pub duration_ms: c_int,
        pub translate: bool,
        pub no_context: bool,
        pub no_timestamps: bool,
        pub single_segment: bool,
        pub print_special: bool,
        pub print_progress: bool,
        pub print_realtime: bool,
        pub print_timestamps: bool,
        pub token_timestamps: bool,
        pub thold_pt: c_float,
        pub thold_ptsum: c_float,
        pub max_len: c_int,
        pub split_on_word: bool,
        pub max_tokens: c_int,
        pub speed_up: bool,
        pub debug_mode: bool,
        pub audio_ctx: c_int,
        pub tdrz_enable: bool,
        pub suppress_regex: *const c_char,
        pub initial_prompt: *const c_char,
        pub prompt_tokens: *const whisper_token,
        pub prompt_n_tokens: c_int,
        pub language: *const c_char,
        pub detect_language: bool,
        pub suppress_blank: bool,
        pub suppress_non_speech_tokens: bool,
        pub temperature: c_float,
        pub max_initial_ts: c_float,
        pub length_penalty: c_float,
        pub temperature_inc: c_float,
        pub entropy_thold: c_float,
        pub logprob_thold: c_float,
        pub no_speech_thold: c_float,
        pub greedy: whisper_full_params_greedy,
        pub beam_search: whisper_full_params_beam_search,
        pub new_segment_callback: whisper_new_segment_callback,
        pub new_segment_callback_user_data: *mut c_void,
        pub progress_callback: whisper_progress_callback,
        pub progress_callback_user_data: *mut c_void,
        pub encoder_begin_callback: whisper_encoder_begin_callback,
        pub encoder_begin_callback_user_data: *mut c_void,
        pub abort_callback: ggml_abort_callback,
        pub abort_callback_user_data: *mut c_void,
        pub logits_filter_callback: whisper_logits_filter_callback,
        pub logits_filter_callback_user_data: *mut c_void,
        pub grammar_rules: *const *const whisper_grammar_element,
        pub n_grammar_rules: usize,
        pub i_start_rule: usize,
        pub grammar_penalty: c_float,
    }

    extern "C" {
        pub fn whisper_context_default_params() -> whisper_context_params;
        pub fn whisper_init_from_file_with_params(
            path_model: *const c_char,
            params: whisper_context_params,
        ) -> *mut whisper_context;
        pub fn whisper_full_default_params(
            strategy: whisper_sampling_strategy,
        ) -> whisper_full_params;
        pub fn whisper_full(
            ctx: *mut whisper_context,
            params: whisper_full_params,
            samples: *const c_float,
            n_samples: c_int,
        ) -> c_int;
        pub fn whisper_full_n_segments(ctx: *mut whisper_context) -> c_int;
        pub fn whisper_full_get_segment_text(
            ctx: *mut whisper_context,
            i_segment: c_int,
        ) -> *const c_char;
        pub fn whisper_free(ctx: *mut whisper_context);
    }
}

/// Errors produced by on-device Whisper transcription.
#[derive(Debug, thiserror::Error)]
pub enum WhisperError {
    #[error("audio buffer is empty")]
    EmptyAudio,
    #[error("audio buffer exceeds maximum supported sample count")]
    AudioTooLong,
    #[error("model file not found: {0}")]
    ModelNotFound(PathBuf),
    #[error("invalid path or language string: {0}")]
    InvalidArgument(String),
    #[error("failed to load whisper model from {0}")]
    ModelLoadFailed(PathBuf),
    #[error("whisper transcription failed with status code {0}")]
    TranscriptionFailed(i32),
    #[error("whisper transcriber mutex poisoned")]
    LockPoisoned,
}

struct WhisperContextPtr {
    ptr: NonNull<ffi::whisper_context>,
}

// Safety: whisper_context is self-contained and only accessed while holding the
// WhisperTranscriber mutex, so moving ownership across threads is safe.
unsafe impl Send for WhisperContextPtr {}

impl Drop for WhisperContextPtr {
    fn drop(&mut self) {
        unsafe {
            ffi::whisper_free(self.ptr.as_ptr());
        }
    }
}

/// Thread-safe Whisper speech-to-text transcriber that caches the loaded model.
pub struct WhisperTranscriber {
    cached: Mutex<Option<(WhisperContextPtr, PathBuf)>>,
}

impl WhisperTranscriber {
    /// Create a new transcriber with no model loaded.
    pub fn new() -> Self {
        Self {
            cached: Mutex::new(None),
        }
    }

    /// Transcribe 16 kHz mono float32 PCM samples using the model at `model_path`.
    pub fn transcribe(
        &self,
        model_path: &Path,
        language: &str,
        pcm_samples: &[f32],
    ) -> Result<String, WhisperError> {
        if pcm_samples.is_empty() {
            return Err(WhisperError::EmptyAudio);
        }
        let n_samples =
            c_int::try_from(pcm_samples.len()).map_err(|_| WhisperError::AudioTooLong)?;

        if !model_path.is_file() {
            return Err(WhisperError::ModelNotFound(model_path.to_path_buf()));
        }

        let path_str = model_path
            .to_str()
            .ok_or_else(|| WhisperError::InvalidArgument("non-UTF-8 model path".to_owned()))?;
        let path_cstr = CString::new(path_str)
            .map_err(|_| WhisperError::InvalidArgument("model path contains NUL".to_owned()))?;

        let lang_cstr =
            if language.is_empty() || language.eq_ignore_ascii_case("auto") {
                None
            } else {
                Some(CString::new(language).map_err(|_| {
                    WhisperError::InvalidArgument("language contains NUL".to_owned())
                })?)
            };

        let mut guard = self.cached.lock().map_err(|_| WhisperError::LockPoisoned)?;

        let needs_reload = match guard.as_ref() {
            Some((_, cached_path)) => cached_path != model_path,
            None => true,
        };

        if needs_reload {
            // Drop any previously loaded model first to reduce peak memory usage.
            *guard = None;
            let mut cparams = unsafe { ffi::whisper_context_default_params() };
            cparams.use_gpu = false;
            let raw_ctx =
                unsafe { ffi::whisper_init_from_file_with_params(path_cstr.as_ptr(), cparams) };
            let ptr = NonNull::new(raw_ctx)
                .ok_or_else(|| WhisperError::ModelLoadFailed(model_path.to_path_buf()))?;
            *guard = Some((WhisperContextPtr { ptr }, model_path.to_path_buf()));
        }

        let ctx_ptr = guard
            .as_ref()
            .expect("cached context must exist after load")
            .0
            .ptr
            .as_ptr();

        let mut params = unsafe {
            ffi::whisper_full_default_params(
                ffi::whisper_sampling_strategy::WHISPER_SAMPLING_GREEDY,
            )
        };
        let available = std::thread::available_parallelism()
            .map(|n| n.get())
            .unwrap_or(1);
        params.n_threads = available.clamp(1, 4) as c_int;
        params.language = lang_cstr.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());
        params.detect_language = false;
        params.print_progress = false;
        params.print_realtime = false;
        params.print_special = false;
        params.print_timestamps = false;

        let rc = unsafe { ffi::whisper_full(ctx_ptr, params, pcm_samples.as_ptr(), n_samples) };
        if rc != 0 {
            return Err(WhisperError::TranscriptionFailed(rc));
        }

        let n_segments = unsafe { ffi::whisper_full_n_segments(ctx_ptr) };
        let mut segments = Vec::with_capacity(n_segments.max(0) as usize);
        for i in 0..n_segments {
            let text_ptr = unsafe { ffi::whisper_full_get_segment_text(ctx_ptr, i) };
            if !text_ptr.is_null() {
                let segment = unsafe { CStr::from_ptr(text_ptr) }.to_string_lossy();
                let trimmed = segment.trim();
                if !trimmed.is_empty() {
                    segments.push(trimmed.to_owned());
                }
            }
        }

        Ok(segments.join(" "))
    }

    /// Free any cached Whisper model context.
    pub fn unload(&self) {
        if let Ok(mut guard) = self.cached.lock() {
            *guard = None;
        }
    }
}

impl Default for WhisperTranscriber {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_audio_returns_error() {
        let transcriber = WhisperTranscriber::new();
        let err = transcriber
            .transcribe(Path::new("/nonexistent/model.bin"), "en", &[])
            .unwrap_err();
        assert!(matches!(err, WhisperError::EmptyAudio));
    }

    #[test]
    fn missing_model_returns_error() {
        let transcriber = WhisperTranscriber::new();
        let missing = Path::new("/tmp/shanti_whisper_missing_model_test.bin");
        let err = transcriber
            .transcribe(missing, "bn", &[0.0_f32; 1600])
            .unwrap_err();
        assert!(matches!(err, WhisperError::ModelNotFound(_)));
    }

    #[test]
    fn invalid_model_file_returns_error_without_crashing() {
        let path =
            std::env::temp_dir().join(format!("shanti_whisper_corrupt_{}.bin", std::process::id()));
        std::fs::write(&path, b"not a valid ggml whisper model").unwrap();

        let transcriber = WhisperTranscriber::new();
        let err = transcriber
            .transcribe(&path, "auto", &[0.0_f32; 1600])
            .unwrap_err();
        assert!(matches!(err, WhisperError::ModelLoadFailed(_)));

        transcriber.unload();
        let _ = std::fs::remove_file(&path);
    }
}
