//! Deduplicated, pin-preserving, capped clipboard history manager.

/// Single entry in the clipboard history panel.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ClipItem {
    pub id: u64,
    pub text: String,
    pub pinned: bool,
}

/// Default maximum number of retained entries when creating a history buffer.
pub const DEFAULT_MAX_ITEMS: usize = 20;

/// Pure-Rust clipboard history manager (deduped, pinned-preserving, capped).
#[derive(Debug, Clone)]
pub struct ClipboardHistory {
    max_items: usize,
    next_id: u64,
    entries: Vec<ClipItem>,
}

impl Default for ClipboardHistory {
    fn default() -> Self {
        Self::new(DEFAULT_MAX_ITEMS)
    }
}

impl ClipboardHistory {
    /// Create a clipboard history capped at `max_items` unpinned+pinned entries
    /// (pinned entries are never evicted).
    pub fn new(max_items: usize) -> Self {
        Self {
            max_items,
            next_id: 1,
            entries: Vec::new(),
        }
    }

    /// Return a snapshot of current clipboard items in display order.
    pub fn items(&self) -> &[ClipItem] {
        &self.entries
    }

    /// Add copied text to the top, deduplicating identical entries and preserving
    /// pin state. Blank/whitespace-only entries are ignored.
    pub fn add(&mut self, raw_text: &str) {
        let text = raw_text.trim();
        if text.is_empty() {
            return;
        }

        if let Some(existing_idx) = self.entries.iter().position(|item| item.text == text) {
            let existing = self.entries.remove(existing_idx);
            self.entries.insert(0, existing);
            return;
        }

        let id = self.next_id;
        self.next_id += 1;
        self.entries.insert(
            0,
            ClipItem {
                id,
                text: text.to_owned(),
                pinned: false,
            },
        );
        self.trim_to_limit();
    }

    /// Toggle the pin state of the entry with `id`, moving pinned items above
    /// unpinned items while preserving relative recency within each group.
    pub fn toggle_pin(&mut self, id: u64) {
        let Some(idx) = self.entries.iter().position(|item| item.id == id) else {
            return;
        };
        self.entries[idx].pinned = !self.entries[idx].pinned;
        // Stable partition: pinned items first, preserving relative recency.
        let mut pinned = Vec::with_capacity(self.entries.len());
        let mut unpinned = Vec::with_capacity(self.entries.len());
        for item in self.entries.drain(..) {
            if item.pinned {
                pinned.push(item);
            } else {
                unpinned.push(item);
            }
        }
        self.entries.extend(pinned);
        self.entries.extend(unpinned);
    }

    /// Remove the entry matching `id`, if present.
    pub fn remove(&mut self, id: u64) {
        self.entries.retain(|item| item.id != id);
    }

    /// Remove all unpinned entries, keeping pinned ones intact.
    pub fn clear_unpinned(&mut self) {
        self.entries.retain(|item| item.pinned);
    }

    fn trim_to_limit(&mut self) {
        while self.entries.len() > self.max_items {
            let Some(drop_idx) = self.entries.iter().rposition(|item| !item.pinned) else {
                break;
            };
            self.entries.remove(drop_idx);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn adds_deduplicates_and_orders_recent_first() {
        let mut history = ClipboardHistory::new(5);
        history.add("first");
        history.add("second");
        history.add("first");

        let texts: Vec<&str> = history.items().iter().map(|i| i.text.as_str()).collect();
        assert_eq!(texts, vec!["first", "second"]);
    }

    #[test]
    fn pin_moves_item_to_top_and_protects_from_eviction() {
        let mut history = ClipboardHistory::new(2);
        history.add("one");
        let one_id = history.items()[0].id;
        history.toggle_pin(one_id);
        assert!(history.items()[0].pinned);

        history.add("two");
        history.add("three");

        let items = history.items();
        assert_eq!(items.len(), 2);
        assert!(items.iter().any(|i| i.text == "one" && i.pinned));
        assert!(items.iter().any(|i| i.text == "three" && !i.pinned));
        assert!(!items.iter().any(|i| i.text == "two"));
    }

    #[test]
    fn ignores_blank_and_supports_delete_and_clear_unpinned() {
        let mut history = ClipboardHistory::default();
        history.add("   ");
        assert!(history.items().is_empty());

        history.add("বাংলা");
        let id = history.items()[0].id;
        history.remove(id);
        assert!(history.items().is_empty());

        history.add("keep");
        let keep_id = history.items()[0].id;
        history.toggle_pin(keep_id);
        history.add("drop");
        history.clear_unpinned();
        assert_eq!(history.items().len(), 1);
        assert_eq!(history.items()[0].text, "keep");
    }
}
