//! Single-sourced keysym → riti virtual-key table.
//!
//! This crate is intentionally platform-free (no `android.*`, `jni`, or GTK)
//! so it can be unit-tested on the host and shared across desktop/Android hosts.

use std::collections::HashMap;
use std::sync::OnceLock;

/// A virtual key code produced by the riti engine for a given physical/logical
/// keysym. These are the stable, engine-facing key identifiers.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
#[repr(u32)]
#[allow(non_camel_case_types)]
pub enum VirtualKey {
    /// No key / unknown.
    None = 0,
    /// Backspace.
    BackSpace,
    /// Tab.
    Tab,
    /// Return / Enter.
    Return,
    /// Escape.
    Escape,
    /// Space.
    Space,
    /// Shift modifier.
    Shift,
    /// Control modifier.
    Control,
    /// Alt modifier.
    Alt,
    /// AltGr (right Alt) modifier.
    AltGr,
    /// Caps Lock.
    CapsLock,
    /// Num Lock.
    NumLock,
    /// Compose key.
    Compose,
    /// Kana mode (Japanese input).
    Kana,
    /// Hangul mode (Korean input).
    Hangul,
    /// Hangul input mode toggle.
    HangulOn,
    HangulOff,
    /// Hyper modifier.
    Hyper,
    /// Super / Meta modifier.
    Super,
    /// Meta modifier.
    Meta,
    /// Screen lock.
    ScreenLock,
    /// Help key.
    Help,
    /// Print / screenshot.
    Print,
    /// SysReq.
    SysReq,
    /// Break / Pause.
    Break,
    /// Find / search.
    Find,
    /// Insert.
    Insert,
    /// Delete.
    Delete,
    /// Home.
    Home,
    /// End.
    End,
    /// Page Up.
    PageUp,
    /// Page Down.
    PageDown,
    /// Left arrow.
    Left,
    /// Up arrow.
    Up,
    /// Right arrow.
    Right,
    /// Down arrow.
    Down,
    /// Keypad modifiers.
    KP_Space,
    KP_Tab,
    KP_Enter,
    KP_Home,
    KP_Left,
    KP_Up,
    KP_Right,
    KP_Down,
    KP_PageUp,
    KP_PageDown,
    KP_End,
    KP_Begin,
    KP_Insert,
    KP_Delete,
    KP_Equal,
    KP_Multiply,
    KP_Add,
    KP_Separator,
    KP_Subtract,
    KP_Decimal,
    KP_Divide,
    KP_0,
    KP_1,
    KP_2,
    KP_3,
    KP_4,
    KP_5,
    KP_6,
    KP_7,
    KP_8,
    KP_9,
    /// F1–F12.
    F1,
    F2,
    F3,
    F4,
    F5,
    F6,
    F7,
    F8,
    F9,
    F10,
    F11,
    F12,
    F13,
    F14,
    F15,
    F16,
    F17,
    F18,
    F19,
    F20,
    F21,
    F22,
    F23,
    F24,
    /// Shift_L / Shift_R.
    ShiftL,
    ShiftR,
    /// Control_L / Control_R.
    ControlL,
    ControlR,
    /// Alt_L / Alt_R.
    AltL,
    AltR,
    /// Super_L / Super_R.
    SuperL,
    SuperR,
    /// Menu / application key.
    Menu,
    /// A printable character key (Unicode scalar value stored in `ch`).
    Char(char),
}

impl VirtualKey {
    /// Returns `true` if this key is a printable character (not a control/modifier).
    pub fn is_char(self) -> bool {
        matches!(self, VirtualKey::Char(_))
    }
}

/// Look up a virtual key from an X11-style keysym value.
///
/// Returns `None` when the keysym is not mapped (e.g. vendor-specific).
pub fn virtual_key_for_keysym(keysym: u32) -> Option<VirtualKey> {
    KEYSYM_TABLE.get_or_init(keysym_table).get(&keysym).copied()
}

/// Look up the X11-style keysym for a virtual key (reverse map).
pub fn keysym_for_virtual_key(vk: VirtualKey) -> Option<u32> {
    VIRTUAL_KEY_TABLE
        .get_or_init(virtual_key_table)
        .iter()
        .find(|(k, _)| **k == vk)
        .map(|(_, v)| *v)
}

fn keysym_table() -> HashMap<u32, VirtualKey> {
    let mut m = HashMap::new();
    m.insert(0x0020, VirtualKey::Space);
    m.insert(0xFF08, VirtualKey::BackSpace);
    m.insert(0xFF09, VirtualKey::Tab);
    m.insert(0xFF0D, VirtualKey::Return);
    m.insert(0xFF1B, VirtualKey::Escape);
    m.insert(0xFF1C, VirtualKey::Shift);
    m.insert(0xFF1D, VirtualKey::Control);
    m.insert(0xFF1E, VirtualKey::Alt);
    m.insert(0xFF20, VirtualKey::CapsLock);
    m.insert(0xFF21, VirtualKey::NumLock);
    m.insert(0xFF23, VirtualKey::ShiftL);
    m.insert(0xFF24, VirtualKey::ShiftR);
    m.insert(0xFF25, VirtualKey::ControlL);
    m.insert(0xFF26, VirtualKey::ControlR);
    m.insert(0xFF27, VirtualKey::AltL);
    m.insert(0xFF28, VirtualKey::AltR);
    m.insert(0xFF29, VirtualKey::SuperL);
    m.insert(0xFF2A, VirtualKey::SuperR);
    m.insert(0xFF2B, VirtualKey::Menu);
    m.insert(0xFF2C, VirtualKey::Hyper);
    m.insert(0xFF2D, VirtualKey::Super);
    m.insert(0xFF2E, VirtualKey::Meta);
    m.insert(0xFF2F, VirtualKey::Compose);
    m.insert(0xFF30, VirtualKey::Kana);
    m.insert(0xFF31, VirtualKey::Hangul);
    m.insert(0xFF32, VirtualKey::HangulOn);
    m.insert(0xFF33, VirtualKey::HangulOff);
    m.insert(0xFF34, VirtualKey::Insert);
    m.insert(0xFF35, VirtualKey::Home);
    m.insert(0xFF36, VirtualKey::PageUp);
    m.insert(0xFF37, VirtualKey::Delete);
    m.insert(0xFF38, VirtualKey::End);
    m.insert(0xFF39, VirtualKey::PageDown);
    m.insert(0xFF3A, VirtualKey::Left);
    m.insert(0xFF3B, VirtualKey::Up);
    m.insert(0xFF3C, VirtualKey::Right);
    m.insert(0xFF3D, VirtualKey::Down);
    m.insert(0xFF3E, VirtualKey::KP_Home);
    m.insert(0xFF3F, VirtualKey::KP_Left);
    m.insert(0xFF40, VirtualKey::KP_Up);
    m.insert(0xFF41, VirtualKey::KP_Right);
    m.insert(0xFF42, VirtualKey::KP_Down);
    m.insert(0xFF43, VirtualKey::KP_PageUp);
    m.insert(0xFF44, VirtualKey::KP_PageDown);
    m.insert(0xFF45, VirtualKey::KP_End);
    m.insert(0xFF46, VirtualKey::KP_Begin);
    m.insert(0xFF47, VirtualKey::KP_Insert);
    m.insert(0xFF48, VirtualKey::KP_Delete);
    m.insert(0xFF49, VirtualKey::KP_Enter);
    m.insert(0xFF50, VirtualKey::F1);
    m.insert(0xFF51, VirtualKey::F2);
    m.insert(0xFF52, VirtualKey::F3);
    m.insert(0xFF53, VirtualKey::F4);
    m.insert(0xFF54, VirtualKey::F5);
    m.insert(0xFF55, VirtualKey::F6);
    m.insert(0xFF56, VirtualKey::F7);
    m.insert(0xFF57, VirtualKey::F8);
    m.insert(0xFF58, VirtualKey::F9);
    m.insert(0xFF59, VirtualKey::F10);
    m.insert(0xFF5A, VirtualKey::F11);
    m.insert(0xFF5B, VirtualKey::F12);
    m.insert(0xFF5C, VirtualKey::F13);
    m.insert(0xFF5D, VirtualKey::F14);
    m.insert(0xFF5E, VirtualKey::F15);
    m.insert(0xFF5F, VirtualKey::F16);
    m.insert(0xFF60, VirtualKey::F17);
    m.insert(0xFF61, VirtualKey::F18);
    m.insert(0xFF62, VirtualKey::F19);
    m.insert(0xFF63, VirtualKey::F20);
    m.insert(0xFF64, VirtualKey::F21);
    m.insert(0xFF65, VirtualKey::F22);
    m.insert(0xFF66, VirtualKey::F23);
    m.insert(0xFF67, VirtualKey::F24);
    m.insert(0xFF68, VirtualKey::SysReq);
    m.insert(0xFF69, VirtualKey::Break);
    m.insert(0xFF6A, VirtualKey::Print);
    m.insert(0xFF6B, VirtualKey::Find);
    m.insert(0xFF6C, VirtualKey::Help);
    m.insert(0xFF6D, VirtualKey::ScreenLock);
    m.insert(0xFF6E, VirtualKey::KP_Space);
    m.insert(0xFF6F, VirtualKey::KP_Tab);
    m.insert(0xFF70, VirtualKey::KP_Multiply);
    m.insert(0xFF71, VirtualKey::KP_Add);
    m.insert(0xFF72, VirtualKey::KP_Separator);
    m.insert(0xFF73, VirtualKey::KP_Subtract);
    m.insert(0xFF74, VirtualKey::KP_Decimal);
    m.insert(0xFF75, VirtualKey::KP_Divide);
    m.insert(0xFF76, VirtualKey::KP_0);
    m.insert(0xFF77, VirtualKey::KP_1);
    m.insert(0xFF78, VirtualKey::KP_2);
    m.insert(0xFF79, VirtualKey::KP_3);
    m.insert(0xFF7A, VirtualKey::KP_4);
    m.insert(0xFF7B, VirtualKey::KP_5);
    m.insert(0xFF7C, VirtualKey::KP_6);
    m.insert(0xFF7D, VirtualKey::KP_7);
    m.insert(0xFF7E, VirtualKey::KP_8);
    m.insert(0xFF7F, VirtualKey::KP_9);
    m.insert(0xFF80, VirtualKey::KP_Equal);
    m.insert(0xFFE1, VirtualKey::ShiftL);
    m.insert(0xFFE2, VirtualKey::ShiftR);
    m.insert(0xFFE3, VirtualKey::ControlL);
    m.insert(0xFFE4, VirtualKey::ControlR);
    m.insert(0xFFE5, VirtualKey::AltL);
    m.insert(0xFFE6, VirtualKey::AltR);
    m.insert(0xFFE7, VirtualKey::Meta);
    m.insert(0xFFE8, VirtualKey::Meta);
    m.insert(0xFFE9, VirtualKey::AltGr);
    m.insert(0xFFEA, VirtualKey::Hyper);
    m.insert(0xFFEB, VirtualKey::Super);
    m
}

fn virtual_key_table() -> HashMap<VirtualKey, u32> {
    let mut m = HashMap::new();
    m.insert(VirtualKey::Space, 0x0020);
    m.insert(VirtualKey::BackSpace, 0xFF08);
    m.insert(VirtualKey::Tab, 0xFF09);
    m.insert(VirtualKey::Return, 0xFF0D);
    m.insert(VirtualKey::Escape, 0xFF1B);
    m.insert(VirtualKey::Shift, 0xFF1C);
    m.insert(VirtualKey::Control, 0xFF1D);
    m.insert(VirtualKey::Alt, 0xFF1E);
    m.insert(VirtualKey::CapsLock, 0xFF20);
    m.insert(VirtualKey::NumLock, 0xFF21);
    m.insert(VirtualKey::ShiftL, 0xFFE1);
    m.insert(VirtualKey::ShiftR, 0xFFE2);
    m.insert(VirtualKey::ControlL, 0xFFE3);
    m.insert(VirtualKey::ControlR, 0xFFE4);
    m.insert(VirtualKey::AltL, 0xFFE5);
    m.insert(VirtualKey::AltR, 0xFFE6);
    m.insert(VirtualKey::SuperL, 0xFF29);
    m.insert(VirtualKey::SuperR, 0xFF2A);
    m.insert(VirtualKey::Menu, 0xFF2B);
    m.insert(VirtualKey::Hyper, 0xFF2C);
    m.insert(VirtualKey::Super, 0xFF2D);
    m.insert(VirtualKey::Meta, 0xFFE7);
    m.insert(VirtualKey::Compose, 0xFF2F);
    m.insert(VirtualKey::Kana, 0xFF30);
    m.insert(VirtualKey::Hangul, 0xFF31);
    m.insert(VirtualKey::HangulOn, 0xFF32);
    m.insert(VirtualKey::HangulOff, 0xFF33);
    m.insert(VirtualKey::Insert, 0xFF34);
    m.insert(VirtualKey::Home, 0xFF35);
    m.insert(VirtualKey::PageUp, 0xFF36);
    m.insert(VirtualKey::Delete, 0xFF37);
    m.insert(VirtualKey::End, 0xFF38);
    m.insert(VirtualKey::PageDown, 0xFF39);
    m.insert(VirtualKey::Left, 0xFF3A);
    m.insert(VirtualKey::Up, 0xFF3B);
    m.insert(VirtualKey::Right, 0xFF3C);
    m.insert(VirtualKey::Down, 0xFF3D);
    m.insert(VirtualKey::KP_Home, 0xFF3E);
    m.insert(VirtualKey::KP_Left, 0xFF3F);
    m.insert(VirtualKey::KP_Up, 0xFF40);
    m.insert(VirtualKey::KP_Right, 0xFF41);
    m.insert(VirtualKey::KP_Down, 0xFF42);
    m.insert(VirtualKey::KP_PageUp, 0xFF43);
    m.insert(VirtualKey::KP_PageDown, 0xFF44);
    m.insert(VirtualKey::KP_End, 0xFF45);
    m.insert(VirtualKey::KP_Begin, 0xFF46);
    m.insert(VirtualKey::KP_Insert, 0xFF47);
    m.insert(VirtualKey::KP_Delete, 0xFF48);
    m.insert(VirtualKey::KP_Enter, 0xFF49);
    m.insert(VirtualKey::F1, 0xFF50);
    m.insert(VirtualKey::F2, 0xFF51);
    m.insert(VirtualKey::F3, 0xFF52);
    m.insert(VirtualKey::F4, 0xFF53);
    m.insert(VirtualKey::F5, 0xFF54);
    m.insert(VirtualKey::F6, 0xFF55);
    m.insert(VirtualKey::F7, 0xFF56);
    m.insert(VirtualKey::F8, 0xFF57);
    m.insert(VirtualKey::F9, 0xFF58);
    m.insert(VirtualKey::F10, 0xFF59);
    m.insert(VirtualKey::F11, 0xFF5A);
    m.insert(VirtualKey::F12, 0xFF5B);
    m.insert(VirtualKey::F13, 0xFF5C);
    m.insert(VirtualKey::F14, 0xFF5D);
    m.insert(VirtualKey::F15, 0xFF5E);
    m.insert(VirtualKey::F16, 0xFF5F);
    m.insert(VirtualKey::F17, 0xFF60);
    m.insert(VirtualKey::F18, 0xFF61);
    m.insert(VirtualKey::F19, 0xFF62);
    m.insert(VirtualKey::F20, 0xFF63);
    m.insert(VirtualKey::F21, 0xFF64);
    m.insert(VirtualKey::F22, 0xFF65);
    m.insert(VirtualKey::F23, 0xFF66);
    m.insert(VirtualKey::F24, 0xFF67);
    m.insert(VirtualKey::SysReq, 0xFF68);
    m.insert(VirtualKey::Break, 0xFF69);
    m.insert(VirtualKey::Print, 0xFF6A);
    m.insert(VirtualKey::Find, 0xFF6B);
    m.insert(VirtualKey::Help, 0xFF6C);
    m.insert(VirtualKey::ScreenLock, 0xFF6D);
    m.insert(VirtualKey::KP_Space, 0xFF6E);
    m.insert(VirtualKey::KP_Tab, 0xFF6F);
    m.insert(VirtualKey::KP_Multiply, 0xFF70);
    m.insert(VirtualKey::KP_Add, 0xFF71);
    m.insert(VirtualKey::KP_Separator, 0xFF72);
    m.insert(VirtualKey::KP_Subtract, 0xFF73);
    m.insert(VirtualKey::KP_Decimal, 0xFF74);
    m.insert(VirtualKey::KP_Divide, 0xFF75);
    m.insert(VirtualKey::KP_0, 0xFF76);
    m.insert(VirtualKey::KP_1, 0xFF77);
    m.insert(VirtualKey::KP_2, 0xFF78);
    m.insert(VirtualKey::KP_3, 0xFF79);
    m.insert(VirtualKey::KP_4, 0xFF7A);
    m.insert(VirtualKey::KP_5, 0xFF7B);
    m.insert(VirtualKey::KP_6, 0xFF7C);
    m.insert(VirtualKey::KP_7, 0xFF7D);
    m.insert(VirtualKey::KP_8, 0xFF7E);
    m.insert(VirtualKey::KP_9, 0xFF7F);
    m.insert(VirtualKey::KP_Equal, 0xFF80);
    m.insert(VirtualKey::AltGr, 0xFFE9);
    m
}

static KEYSYM_TABLE: OnceLock<HashMap<u32, VirtualKey>> = OnceLock::new();
static VIRTUAL_KEY_TABLE: OnceLock<HashMap<VirtualKey, u32>> = OnceLock::new();

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn space_keysym_maps_to_space() {
        assert_eq!(virtual_key_for_keysym(0x0020), Some(VirtualKey::Space));
    }

    #[test]
    fn return_keysym_maps_to_return() {
        assert_eq!(virtual_key_for_keysym(0xFF0D), Some(VirtualKey::Return));
    }

    #[test]
    fn backspace_keysym_maps_to_backspace() {
        assert_eq!(virtual_key_for_keysym(0xFF08), Some(VirtualKey::BackSpace));
    }

    #[test]
    fn unknown_keysym_returns_none() {
        assert_eq!(virtual_key_for_keysym(0xDEADBEEF), None);
    }

    #[test]
    fn reverse_map_round_trips() {
        assert_eq!(keysym_for_virtual_key(VirtualKey::Space), Some(0x0020));
        assert_eq!(keysym_for_virtual_key(VirtualKey::Return), Some(0xFF0D));
    }
}
