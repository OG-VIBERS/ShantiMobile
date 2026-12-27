//! Grapheme-cluster deletion sizing.
//!
//! Android's `InputConnection.deleteSurroundingTextInCodePoints` counts Unicode
//! code points (`char` count in Rust), not UTF-16 code units. Computing the code
//! point length of the final extended grapheme cluster prevents a Bangla kar,
//! conjunct, or multi-code-point emoji from being split in half.

use unicode_segmentation::UnicodeSegmentation;

/// Return the number of Unicode code points in the last extended grapheme
/// cluster of `text`, or `0` if `text` is empty.
pub fn last_cluster_code_points(text: &str) -> u32 {
    text.graphemes(true)
        .next_back()
        .map(|cluster| cluster.chars().count() as u32)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ascii() {
        assert_eq!(last_cluster_code_points("abc"), 1);
    }

    #[test]
    fn bengali_kar() {
        assert_eq!(last_cluster_code_points("কি"), 2);
    }

    #[test]
    fn bengali_conjunct() {
        // ক + ্ + ষ (InCB extended grapheme cluster)
        assert_eq!(last_cluster_code_points("ক্ষ"), 3);
    }

    #[test]
    fn empty() {
        assert_eq!(last_cluster_code_points(""), 0);
    }

    #[test]
    fn surrogate_pair_emoji() {
        // U+1F600 is 1 code point (2 UTF-16 code units).
        assert_eq!(last_cluster_code_points("a\u{1F600}"), 1);
    }
}
