package net.wti.ui.demo.wtilang.api;

import java.util.List;

/// Ordered catalog of built-in WTI-lang demo examples bound to a pinned dialect revision.
public interface WtiExampleCatalog {

    /// @return the exact dialect, parser, and renderer revisions this catalog targets
    WtiDialectPin getDialectPin();

    /// @return immutable ordered list of examples shown in the demo picker
    List<WtiExampleEntry> getEntries();

    /// @param id unique example identifier
    /// @return matching entry, or null when no entry has that id
    WtiExampleEntry findById(String id);
}
