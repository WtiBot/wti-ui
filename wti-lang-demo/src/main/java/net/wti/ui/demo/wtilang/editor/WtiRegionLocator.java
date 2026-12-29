package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDoc;

/// Locates exact editable embed-body spans for one parsed document revision.
///
/// Implementations must fail closed (`AMBIGUOUS` or `UNMAPPED`) whenever the scanned source
/// structure does not match the parsed {@link WtiDoc} 1:1.
public interface WtiRegionLocator {

    /// Maps every embed in `document` to exact UTF-16 spans in `sourceText`.
    ///
    /// @param documentId logical document identifier
    /// @param revision   exact revision string expected to match `document.getRevision()`
    /// @param sourceText exact verbatim source text
    /// @param document   parsed document for `revision`
    /// @return typed lookup result
    WtiRegionLookupResult locate(String documentId, String revision, String sourceText, WtiDoc document);
}
