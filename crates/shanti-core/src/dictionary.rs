//! Dictionary JSON parsing and deduplication.
//!
//! Flattens both grouped phonetic dictionaries (`{"d":["দ",...], ...}`) and
//! plain word arrays (`["الله", ...]`) into a single deduplicated list in file
//! order, matching the desktop and Android asset formats.

use serde::de::{DeserializeSeed, Deserializer, IgnoredAny, MapAccess, SeqAccess, Visitor};
use std::collections::HashSet;
use std::fmt;

/// Parse a dictionary JSON payload (grouped object or flat array) into a
/// trimmed, deduplicated word list preserving first-seen file order.
///
/// Returns an empty list if `json` is malformed or not a JSON array/object.
pub fn parse_dictionary_json(json: &str) -> Vec<String> {
    let mut words = Vec::new();
    let mut seen = HashSet::new();
    let mut de = serde_json::Deserializer::from_str(json);
    let seed = DictionaryRootSeed {
        words: &mut words,
        seen: &mut seen,
    };
    if seed.deserialize(&mut de).is_err() {
        return Vec::new();
    }
    words
}

fn push_word(words: &mut Vec<String>, seen: &mut HashSet<String>, raw: &str) {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return;
    }
    if !seen.contains(trimmed) {
        let owned = trimmed.to_owned();
        seen.insert(owned.clone());
        words.push(owned);
    }
}

struct DictionaryRootSeed<'a> {
    words: &'a mut Vec<String>,
    seen: &'a mut HashSet<String>,
}

impl<'de> DeserializeSeed<'de> for DictionaryRootSeed<'_> {
    type Value = ();

    fn deserialize<D>(self, deserializer: D) -> Result<Self::Value, D::Error>
    where
        D: Deserializer<'de>,
    {
        deserializer.deserialize_any(self)
    }
}

impl<'de> Visitor<'de> for DictionaryRootSeed<'_> {
    type Value = ();

    fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("a JSON array of words or a JSON object mapping keys to word arrays")
    }

    fn visit_seq<A>(self, mut seq: A) -> Result<Self::Value, A::Error>
    where
        A: SeqAccess<'de>,
    {
        while seq
            .next_element_seed(WordSeed {
                words: self.words,
                seen: self.seen,
            })?
            .is_some()
        {}
        Ok(())
    }

    fn visit_map<A>(self, mut map: A) -> Result<Self::Value, A::Error>
    where
        A: MapAccess<'de>,
    {
        while map.next_key::<IgnoredAny>()?.is_some() {
            map.next_value_seed(OptionalWordArraySeed {
                words: self.words,
                seen: self.seen,
            })?;
        }
        Ok(())
    }

    fn visit_bool<E>(self, _: bool) -> Result<(), E> {
        Ok(())
    }
    fn visit_i64<E>(self, _: i64) -> Result<(), E> {
        Ok(())
    }
    fn visit_u64<E>(self, _: u64) -> Result<(), E> {
        Ok(())
    }
    fn visit_f64<E>(self, _: f64) -> Result<(), E> {
        Ok(())
    }
    fn visit_str<E>(self, _: &str) -> Result<(), E> {
        Ok(())
    }
    fn visit_unit<E>(self) -> Result<(), E> {
        Ok(())
    }
    fn visit_none<E>(self) -> Result<(), E> {
        Ok(())
    }
}

struct OptionalWordArraySeed<'a> {
    words: &'a mut Vec<String>,
    seen: &'a mut HashSet<String>,
}

impl<'de> DeserializeSeed<'de> for OptionalWordArraySeed<'_> {
    type Value = ();

    fn deserialize<D>(self, deserializer: D) -> Result<Self::Value, D::Error>
    where
        D: Deserializer<'de>,
    {
        deserializer.deserialize_any(self)
    }
}

impl<'de> Visitor<'de> for OptionalWordArraySeed<'_> {
    type Value = ();

    fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("an optional JSON array of words")
    }

    fn visit_seq<A>(self, mut seq: A) -> Result<Self::Value, A::Error>
    where
        A: SeqAccess<'de>,
    {
        while seq
            .next_element_seed(WordSeed {
                words: self.words,
                seen: self.seen,
            })?
            .is_some()
        {}
        Ok(())
    }

    fn visit_map<A>(self, mut map: A) -> Result<Self::Value, A::Error>
    where
        A: MapAccess<'de>,
    {
        while map.next_entry::<IgnoredAny, IgnoredAny>()?.is_some() {}
        Ok(())
    }

    fn visit_bool<E>(self, _: bool) -> Result<(), E> {
        Ok(())
    }
    fn visit_i64<E>(self, _: i64) -> Result<(), E> {
        Ok(())
    }
    fn visit_u64<E>(self, _: u64) -> Result<(), E> {
        Ok(())
    }
    fn visit_f64<E>(self, _: f64) -> Result<(), E> {
        Ok(())
    }
    fn visit_str<E>(self, _: &str) -> Result<(), E> {
        Ok(())
    }
    fn visit_unit<E>(self) -> Result<(), E> {
        Ok(())
    }
    fn visit_none<E>(self) -> Result<(), E> {
        Ok(())
    }
}

struct WordSeed<'a> {
    words: &'a mut Vec<String>,
    seen: &'a mut HashSet<String>,
}

impl<'de> DeserializeSeed<'de> for WordSeed<'_> {
    type Value = ();

    fn deserialize<D>(self, deserializer: D) -> Result<Self::Value, D::Error>
    where
        D: Deserializer<'de>,
    {
        deserializer.deserialize_any(self)
    }
}

impl<'de> Visitor<'de> for WordSeed<'_> {
    type Value = ();

    fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("a word string")
    }

    fn visit_str<E>(self, v: &str) -> Result<Self::Value, E> {
        push_word(self.words, self.seen, v);
        Ok(())
    }

    fn visit_string<E>(self, v: String) -> Result<Self::Value, E> {
        push_word(self.words, self.seen, &v);
        Ok(())
    }

    fn visit_seq<A>(self, mut seq: A) -> Result<Self::Value, A::Error>
    where
        A: SeqAccess<'de>,
    {
        while seq.next_element::<IgnoredAny>()?.is_some() {}
        Ok(())
    }

    fn visit_map<A>(self, mut map: A) -> Result<Self::Value, A::Error>
    where
        A: MapAccess<'de>,
    {
        while map.next_entry::<IgnoredAny, IgnoredAny>()?.is_some() {}
        Ok(())
    }

    fn visit_bool<E>(self, _: bool) -> Result<(), E> {
        Ok(())
    }
    fn visit_i64<E>(self, _: i64) -> Result<(), E> {
        Ok(())
    }
    fn visit_u64<E>(self, _: u64) -> Result<(), E> {
        Ok(())
    }
    fn visit_f64<E>(self, _: f64) -> Result<(), E> {
        Ok(())
    }
    fn visit_unit<E>(self) -> Result<(), E> {
        Ok(())
    }
    fn visit_none<E>(self) -> Result<(), E> {
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn flattens_grouped_object_in_file_order() {
        let json = r#"{"k":["ক","দু"],"d":["দ","দু"],"x":[]}"#;
        assert_eq!(parse_dictionary_json(json), vec!["ক", "দু", "দ"]);
    }

    #[test]
    fn accepts_plain_array() {
        let json = r#"["আমার","আমি"]"#;
        assert_eq!(parse_dictionary_json(json), vec!["আমার", "আমি"]);
    }

    #[test]
    fn drops_blanks_and_trims() {
        let json = r#"{"a":[" কথা ","   ",""]}"#;
        assert_eq!(parse_dictionary_json(json), vec!["কথা"]);
    }

    #[test]
    fn ignores_non_array_fields_and_invalid_json() {
        let json = r#"{"meta":{"v":1},"words":["hello",123,null,"world","hello"]}"#;
        assert_eq!(parse_dictionary_json(json), vec!["hello", "world"]);
        assert!(parse_dictionary_json("not json").is_empty());
        assert!(parse_dictionary_json("").is_empty());
    }

    #[test]
    fn parses_bundled_bangla_and_arabic_dictionaries() {
        let bn = include_str!("../../../app/src/main/assets/dictionary.json");
        let bn_words = parse_dictionary_json(bn);
        assert!(bn_words.len() > 1000);

        let ar = include_str!("../../../app/src/main/assets/arabic_dictionary.json");
        let ar_words = parse_dictionary_json(ar);
        assert!(ar_words.len() >= 150);
    }
}
