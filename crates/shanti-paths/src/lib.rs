//! Android data-directory discovery for Shanti user data.
//!
//! Replaces the desktop XDG paths (`~/.config/Shanti`, `~/.local/share/shanti-keyboard`)
//! with Android storage locations: internal files dir, no-backup files dir, and cache dir.
//! All paths are derived from a `Context`-provided base directory passed in from Kotlin.

use std::path::{Path, PathBuf};

/// Roots of Shanti user data on Android.
#[derive(Debug, Clone)]
pub struct Paths {
    /// Application-specific internal files dir (`context.getFilesDir()`).
    /// Persistent user data (layouts, dictionary, autocorrect).
    pub data_dir: PathBuf,
    /// Internal no-backup files dir (`context.getNoBackupFilesDir()`).
    /// Data that must not be backed up to cloud.
    pub no_backup_dir: PathBuf,
    /// Internal cache dir (`context.getCacheDir()`).
    /// Expensive-to-rebuild caches that may be cleared by the system.
    pub cache_dir: PathBuf,
}

impl Paths {
    /// Create paths rooted at the app's internal files dir.
    /// `files_dir` is `context.getFilesDir().absolutePath`.
    pub fn new(files_dir: &Path) -> Self {
        let data_dir = files_dir.join("shanti-keyboard");
        let no_backup_dir = files_dir.join("shanti-keyboard-nobackup");
        let cache_dir = files_dir.join("shanti-keyboard-cache");
        Self {
            data_dir,
            no_backup_dir,
            cache_dir,
        }
    }

    /// User-installed layouts directory (`data_dir/layouts/`).
    pub fn layouts_dir(&self) -> PathBuf {
        self.data_dir.join("layouts")
    }

    /// Autocorrect entries file (`data_dir/autocorrect.json`).
    pub fn autocorrect_file(&self) -> PathBuf {
        self.data_dir.join("autocorrect.json")
    }

    /// Settings file (`data_dir/settings.ini`).
    pub fn settings_file(&self) -> PathBuf {
        self.data_dir.join("settings.ini")
    }

    /// Bundled asset layouts directory (read-only, packaged in APK `assets/`).
    pub fn bundled_layouts_dir() -> PathBuf {
        PathBuf::from("assets/layouts")
    }
}

impl Default for Paths {
    /// Empty placeholder; `Paths::new` should be used with a real files dir.
    fn default() -> Self {
        Self::new(Path::new(""))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn paths_are_derived_from_files_dir() {
        let p = Paths::new(std::path::Path::new("/data/user/0/com.shanti.mobile/files"));
        assert_eq!(
            p.data_dir,
            std::path::Path::new("/data/user/0/com.shanti.mobile/files/shanti-keyboard")
        );
        assert_eq!(
            p.layouts_dir(),
            std::path::Path::new("/data/user/0/com.shanti.mobile/files/shanti-keyboard/layouts")
        );
        assert_eq!(
            p.autocorrect_file(),
            std::path::Path::new(
                "/data/user/0/com.shanti.mobile/files/shanti-keyboard/autocorrect.json"
            )
        );
    }
}
