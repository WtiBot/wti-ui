package net.wti.ui.components.wti.doc;

/// The one seam between a wti-lang parser and the viewer (WTI-UI-01.1 step 3).
///
/// Today an adapter over the existing `Wti.jjt` parser implements this (step 3a); the new
/// parser (WTI-PARSER-01) implements it too once it is reviewed (step 3b). The host picks
/// which source to pass the viewer; the viewer itself never imports a parser class.
public interface WtiDocSource {

    /// Parses source text into a projected document.
    ///
    /// @param revision an id for this exact text, carried into the document
    /// @param text     the source, unchanged (the caller keeps the exact bytes)
    /// @return a document, or a failure; never null and never throws for bad input
    WtiDocResult parse(String revision, String text);
}
