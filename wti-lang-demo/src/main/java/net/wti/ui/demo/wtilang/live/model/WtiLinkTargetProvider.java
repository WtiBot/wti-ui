package net.wti.ui.demo.wtilang.live.model;

import java.util.List;

/// Non-blocking, query-revision-tagged link suggestion provider seam.
///
/// Implementations may answer asynchronously off the input path; callers discard any
/// callback whose {@code queryRevision} does not match the latest issued query.
public interface WtiLinkTargetProvider {

    interface Callback {
        void onResults(long queryRevision, List<WtiLinkSuggestion> suggestions);
    }

    void query(
            long queryRevision,
            String labelText,
            String queryText,
            String currentDocumentSource,
            Callback callback);
}
