package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.api.WtiDemoShellView;
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;
import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiLegacyEmbedSpanScanner;
import net.wti.ui.demo.wtilang.editor.WtiRegionLocator;
import net.wti.ui.demo.wtilang.editor.ui.WtiScopedEditorBridge;
import net.wti.ui.demo.wtilang.editor.ui.WtiScopedEditorPanel;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.ui.WtiEditorWorkspaceHost;
import net.wti.ui.demo.wtilang.live.ui.WtiStructuredDocumentView;
import net.wti.ui.demo.wtilang.r2.WtiR2DemoRendererAdapter;
import net.wti.ui.demo.wtilang.r2.WtiR2DocSource;
import net.wti.ui.demo.wtilang.r2.WtiR2EmbedRegionLocator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// Standalone split-pane Scene2D shell for inspecting and editing WTI-lang documents.
///
/// Composes {@link WtiDemoMetadataBar}, {@link WtiDemoWarningBanner},
/// {@link WtiCitationSourceBanner}, {@link WtiDemoLiveModeHost}, {@link WtiSourceStats},
/// {@link WtiDemoSeparateEmbedOverlay}, and {@link WtiScopedEditorBridge}.
public final class WtiDemoSplitShell extends Table implements WtiDemoShellView {

    public interface ZoomListener {
        void onZoomOut();

        void onZoomReset();

        void onZoomIn();
    }

    private static final String PREV_GLYPH = "\u2039";
    private static final String NEXT_GLYPH = "\u203a";
    private static final float MIN_COMPANION_WIDTH = 840f;

    private final WtiDemoRendererAdapter renderer;
    private final WtiDemoShellTheme theme;
    private final List<WtiExampleEntry> entries;

    private final SelectBox<WtiExampleEntry> selectBox;
    private final TextButton zoomOutButton;
    private final TextButton zoomResetButton;
    private final TextButton zoomInButton;
    private final Label dialectPinLabel;
    private final Label sourceHeaderLabel;
    private final TextButton sourcePreviewButton;
    private final WtiDemoDraftPreview draftPreview;
    private final Table sourceContent;
    private final Label sourceHeaderStatsLabel;
    private final Label sourceLabel;
    private final ScrollPane sourceScrollPane;
    private final Label renderHeaderStatsLabel;
    private final TextButton liveEditorModeButton;
    private final TextButton multiPanelModeButton;
    private final TextButton editEmbedButton;
    private final TextButton detailsToggleButton;
    private final TextButton sourceToggleButton;
    private final WtiDemoMetadataBar metadataBar;
    private final WtiDemoWarningBanner warningBanner;
    private final WtiCitationSourceBanner citationSourceBanner;
    private final WtiDemoLiveModeHost liveModeHost;
    private final Table paperCard;
    private final ScrollPane renderedScrollPane;
    private final Label footerStatusLabel;
    private final WtiDemoSeparateEmbedOverlay overlay;
    private final WtiDemoInteractionListener hostListener;
    private final WtiScopedEditorBridge editorBridge;

    private Table metadataSlot;
    private Table splitTableRef;
    private Table leftPaneRef;
    private Table splitDividerRef;
    private Cell<Table> sourcePaneSlot;
    private Cell<Table> splitDividerSlot;
    private boolean detailsVisible;
    private boolean sourcePaneRequested = true;
    private boolean previewRequested;

    private ZoomListener zoomListener;
    private boolean updatingSelection;
    private boolean restoringOpenEmbeds;
    private int selectedIndex = -1;
    private WtiExampleEntry selectedEntry;
    private WtiRenderedDocument currentRender;
    private String displayedSourceText = "";
    private String lineEndingSummary = "None";
    private String lastEventMessage = "Ready";
    private String statusMessage = "";
    private int openInlineEmbedCount;
    private Set<String> previousOpenInlineAddresses = new LinkedHashSet<String>();
    private String lastOpenedInlineAddress;

    public WtiDemoSplitShell(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapter renderer,
            WtiDemoShellTheme theme) {
        this(catalog, renderer, theme, new InMemoryWtiDocumentStore());
    }

    public WtiDemoSplitShell(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapter renderer,
            WtiDemoShellTheme theme,
            WtiDocumentStore documentStore) {
        if (catalog == null) {
            throw new IllegalArgumentException("catalog must not be null");
        }
        if (renderer == null) {
            throw new IllegalArgumentException("renderer must not be null");
        }
        if (theme == null) {
            throw new IllegalArgumentException("theme must not be null");
        }
        this.renderer = renderer;
        this.theme = theme;
        final List<WtiExampleEntry> rawEntries = catalog.getEntries();
        this.entries = rawEntries == null ? Collections.<WtiExampleEntry>emptyList() : rawEntries;

        setFillParent(true);
        if (theme.getPanel() != null) {
            setBackground(theme.getPanel());
        }

        this.selectBox = new SelectBox<WtiExampleEntry>(theme.getSelectBox());
        this.zoomOutButton = makeZoomButton("A-", new Runnable() {
            @Override
            public void run() {
                if (zoomListener != null) {
                    zoomListener.onZoomOut();
                }
            }
        });
        this.zoomResetButton = makeZoomButton("100%", new Runnable() {
            @Override
            public void run() {
                if (zoomListener != null) {
                    zoomListener.onZoomReset();
                }
            }
        });
        this.zoomInButton = makeZoomButton("A+", new Runnable() {
            @Override
            public void run() {
                if (zoomListener != null) {
                    zoomListener.onZoomIn();
                }
            }
        });
        this.dialectPinLabel = new Label(catalog.getDialectPin().toSummaryLine(), theme.getMuted());
        this.dialectPinLabel.setEllipsis(true);
        this.dialectPinLabel.setAlignment(Align.left);

        this.metadataBar = new WtiDemoMetadataBar(theme);
        this.warningBanner = new WtiDemoWarningBanner(theme);
        this.sourceHeaderLabel = new Label("Source (exact verbatim)", theme.getUi());
        this.sourcePreviewButton = new TextButton("Preview", theme.getButton());
        this.sourcePreviewButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleSourcePreview();
            }
        });
        this.draftPreview = new WtiDemoDraftPreview(theme, (entry, source) ->
                renderer.render(copyEntryWithSource(entry, source), WtiDemoInteractionListener.NONE));
        this.sourceHeaderStatsLabel = new Label("", theme.getMuted());
        this.sourceHeaderStatsLabel.setAlignment(Align.right);
        this.sourceHeaderStatsLabel.setEllipsis(true);
        this.sourceLabel = new Label("", theme.getSource());
        this.sourceLabel.setWrap(true);
        this.sourceLabel.setAlignment(Align.topLeft);

        this.sourceContent = new Table();
        sourceContent.top().left();
        sourceContent.add(sourceLabel).growX().top().left().pad(12f);
        this.sourceScrollPane = new ScrollPane(sourceContent, theme.getScrollPane());
        this.sourceScrollPane.setScrollingDisabled(true, false);
        this.sourceScrollPane.setFadeScrollBars(false);
        this.sourceScrollPane.setOverscroll(false, false);

        this.renderHeaderStatsLabel = new Label("", theme.getMuted());
        this.renderHeaderStatsLabel.setAlignment(Align.right);
        this.renderHeaderStatsLabel.setEllipsis(true);

        this.editEmbedButton = new TextButton("Edit Open Embed", theme.getButton());
        this.editEmbedButton.setDisabled(true);
        this.editEmbedButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!editEmbedButton.isDisabled()) {
                    editOpenEmbed();
                }
            }
        });

        this.paperCard = new Table();
        if (theme.getPaper() != null) {
            this.paperCard.setBackground(theme.getPaper());
        }
        this.paperCard.top().left();
        this.renderedScrollPane = new ScrollPane(paperCard, theme.getScrollPane());
        this.renderedScrollPane.setScrollingDisabled(true, false);
        this.renderedScrollPane.setFadeScrollBars(false);
        this.renderedScrollPane.setOverscroll(false, false);

        this.footerStatusLabel = new Label("", theme.getStatus());
        this.footerStatusLabel.setWrap(true);
        this.footerStatusLabel.setAlignment(Align.left);

        this.hostListener = createInteractionListener();
        final boolean useR2 = renderer instanceof WtiR2DemoRendererAdapter;
        final WtiDocSource editorSource = useR2 ? WtiR2DocSource.strictForEditing() : new WtiLegacyDocSource();
        final WtiRegionLocator editorLocator = useR2 ? new WtiR2EmbedRegionLocator() : new WtiLegacyEmbedSpanScanner();
        final WtiDocumentStore storeRef = documentStore == null ? new InMemoryWtiDocumentStore() : documentStore;
        this.editorBridge = new WtiScopedEditorBridge(
                editorSource, editorLocator, storeRef, theme, createEditorHostCallbacks());
        this.overlay = new WtiDemoSeparateEmbedOverlay(theme, hostListener, new Runnable() {
            @Override
            public void run() {
                if (overlay.isOverlayOpen()) {
                    lastEventMessage = "Viewing separate embed: " + overlay.getCurrentEmbedLabel();
                } else {
                    lastEventMessage = "Closed separate embed overlay";
                    if (getStage() != null) {
                        getStage().setScrollFocus(renderedScrollPane);
                    }
                }
                refreshStatusMessage();
            }
        });

        this.detailsVisible = !useR2;
        this.detailsToggleButton = new TextButton(detailsVisible ? "Hide Details" : "Details", theme.getButton());
        this.detailsToggleButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleDetailsVisible();
            }
        });
        this.sourceToggleButton = new TextButton("Hide Source", theme.getButton());
        this.sourceToggleButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleSourcePaneVisible();
            }
        });
        this.liveEditorModeButton = new TextButton(useR2 ? "Reader View" : "Live Editor", theme.getButton());
        this.liveEditorModeButton.setVisible(useR2);
        this.liveEditorModeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleLiveEditorMode();
            }
        });
        this.multiPanelModeButton = new TextButton("Multi-Panel", theme.getButton());
        this.multiPanelModeButton.setVisible(useR2);
        this.multiPanelModeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleMultiPanelMode();
            }
        });

        this.citationSourceBanner = new WtiCitationSourceBanner(theme, new WtiCitationSourceBanner.OpenPanelListener() {
            @Override
            public void onOpenPanel(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                liveModeHost.jumpToCitationSource(statement, sliceStart, sliceEnd);
            }
        });
        this.liveModeHost = new WtiDemoLiveModeHost(
                useR2,
                this.entries,
                storeRef,
                theme,
                this.renderedScrollPane,
                createLiveModeCallbacks());

        buildLayout();
        populateSelectBox();

        if (!entries.isEmpty()) {
            selectIndex(0);
        } else {
            showEmptyCatalogState();
        }
    }

    private WtiDemoLiveModeHost.HostCallbacks createLiveModeCallbacks() {
        return new WtiDemoLiveModeHost.HostCallbacks() {
            @Override
            public void onLiveSourceChanged(String optionalPrefix, String newSource, String status) {
                updateDisplayedSource(optionalPrefix, newSource);
                if (status != null && !status.isEmpty()) {
                    lastEventMessage = status;
                    refreshStatusMessage();
                }
            }

            @Override
            public void onEventMessage(String message) {
                lastEventMessage = message;
                refreshStatusMessage();
            }

            @Override
            public void onShowCitationBanner(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                citationSourceBanner.show(statement, sliceStart, sliceEnd);
                lastEventMessage = "Viewing cited source: @" + statement.getAuthorHandle()
                        + " (" + statement.getSourceLabel() + ")";
                refreshStatusMessage();
                invalidateHierarchy();
            }

            @Override
            public void onHideCitationBanner() {
                citationSourceBanner.hide();
                invalidateHierarchy();
            }

            @Override
            public void onMountLiveActor(Actor actor, boolean showLegacyEditButton) {
                editEmbedButton.setVisible(showLegacyEditButton);
                paperCard.clearChildren();
                paperCard.add(actor).growX().minWidth(0f).top().left().pad(8f);
                invalidateHierarchy();
            }

            @Override
            public void onMountReaderSnapshot(String liveText) {
                editEmbedButton.setVisible(true);
                final WtiExampleEntry snapshotEntry = copyEntryWithSource(selectedEntry, liveText);
                final WtiRenderedDocument rendered = renderer.render(snapshotEntry, hostListener);
                currentRender = rendered;
                updateDisplayedSource("", liveText);
                paperCard.clearChildren();
                if (rendered.getActor() != null) {
                    paperCard.add(rendered.getActor()).growX().minWidth(0f).top().left().pad(14f);
                }
                warningBanner.update(rendered);
                renderHeaderStatsLabel.setText(rendered.getStatusSummary());
                invalidateHierarchy();
            }

            @Override
            public void onCloseLegacyEditorIfOpen() {
                if (editorBridge.getPanel().isPanelOpen()) {
                    editorBridge.closeEditor();
                }
            }

            @Override
            public void onDirtySwitchConfirmed(int targetIndex) {
                selectIndex(targetIndex);
            }

            @Override
            public void onUpdateModeButtons(String liveLabel, String multiLabel) {
                liveEditorModeButton.setText(liveLabel);
                multiPanelModeButton.setText(multiLabel);
            }

            @Override
            public void onResetRenderedScroll() {
                renderedScrollPane.setScrollY(0f);
                refreshStatusMessage();
                invalidateHierarchy();
            }
        };
    }

    private TextButton makeZoomButton(String label, final Runnable action) {
        final TextButton button = new TextButton(label, theme.getButton());
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return button;
    }

    private WtiDemoInteractionListener createInteractionListener() {
        return new WtiDemoInteractionListener() {
            @Override
            public void onLinkOpened(WtiDocLink link) {
                if (link == null) {
                    return;
                }
                if (liveModeHost.handleCitationLink(link.getTarget())) {
                    return;
                }
                final String kind = link.isExternal() ? "external" : "internal";
                lastEventMessage = "Link activated (" + kind + "): " + link.getTarget();
                refreshStatusMessage();
            }

            @Override
            public void onSeparateEmbedOpened(WtiDocEmbed embed) {
                if (embed == null) {
                    return;
                }
                if (editorBridge.getPanel().isPanelOpen()) {
                    editorBridge.closeEditor();
                }
                overlay.showEmbed(resolveCurrentRevision(), embed);
                final String mode = embed.isSmall() ? "peek" : "page";
                lastEventMessage = "Opened separate embed (" + mode + "): " + embed.getLabel();
                refreshStatusMessage();
            }

            @Override
            public void onViewStateChanged(List<String> openAddresses) {
                final Set<String> currentOpen = new LinkedHashSet<String>();
                if (openAddresses != null) {
                    currentOpen.addAll(openAddresses);
                }
                openInlineEmbedCount = currentOpen.size();
                if (!restoringOpenEmbeds) {
                    for (String addr : previousOpenInlineAddresses) {
                        if (!currentOpen.contains(addr)) {
                            editorBridge.onInlineEmbedCollapsed(addr);
                        }
                    }
                    for (String addr : currentOpen) {
                        if (!previousOpenInlineAddresses.contains(addr)) {
                            lastOpenedInlineAddress = addr;
                            editorBridge.onInlineEmbedReopened(addr);
                        }
                    }
                }
                previousOpenInlineAddresses = currentOpen;
                if (lastOpenedInlineAddress != null && !currentOpen.contains(lastOpenedInlineAddress)) {
                    lastOpenedInlineAddress = currentOpen.isEmpty()
                            ? null
                            : new ArrayList<String>(currentOpen).get(currentOpen.size() - 1);
                }
                refreshEditButtonState();
                lastEventMessage = openInlineEmbedCount == 0
                        ? "All inline embeds closed"
                        : "Open inline embeds: " + openInlineEmbedCount;
                refreshStatusMessage();
            }
        };
    }

    private WtiScopedEditorBridge.HostCallbacks createEditorHostCallbacks() {
        return new WtiScopedEditorBridge.HostCallbacks() {
            @Override
            public void onDocumentSaved(
                    String documentId,
                    String newSource,
                    String newRevision,
                    String editedAddress,
                    String statusDetail) {
                applyUpdatedSource(newSource, statusDetail, new LinkedHashSet<String>(previousOpenInlineAddresses));
            }

            @Override
            public void onDocumentReopened(
                    String documentId,
                    String reopenedSource,
                    String reopenedRevision,
                    String statusDetail) {
                applyUpdatedSource(reopenedSource, statusDetail, new LinkedHashSet<String>(previousOpenInlineAddresses));
            }

            @Override
            public void onEditorStateChanged(String statusDetail) {
                if (statusDetail != null && !statusDetail.isEmpty()) {
                    lastEventMessage = statusDetail;
                    refreshStatusMessage();
                }
                refreshEditButtonState();
            }
        };
    }

    private void buildLayout() {
        this.metadataSlot = new Table();
        this.metadataSlot.top().left();
        refreshMetadataSlot();

        final Table content = new Table();
        content.top().left();
        content.add(buildTopBar()).growX().row();
        content.add(buildDivider(1f, true)).height(1f).growX().row();
        content.add(metadataSlot).growX().row();
        content.add(buildSplitArea()).grow().row();
        content.add(buildDivider(1f, true)).height(1f).growX().row();
        content.add(buildFooterBar()).growX();

        final Stack layers = new Stack();
        layers.add(content);
        layers.add(overlay);
        add(layers).grow();
    }

    private Table buildTopBar() {
        final TextButton prevButton = new TextButton(PREV_GLYPH, theme.getButton());
        prevButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectPrevious();
            }
        });
        final TextButton nextButton = new TextButton(NEXT_GLYPH, theme.getButton());
        nextButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectNext();
            }
        });
        final TextButton collapseButton = new TextButton("Collapse All", theme.getButton());
        collapseButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                collapseAll();
            }
        });

        selectBox.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (updatingSelection) {
                    return;
                }
                final WtiExampleEntry chosen = selectBox.getSelected();
                if (chosen != null) {
                    if (!selectExample(chosen.getId())) {
                        event.cancel();
                    }
                    focusSelectBox();
                }
            }
        });
        selectBox.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                focusSelectBox();
            }
        });
        selectBox.getList().addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                focusSelectBox();
            }
        });
        selectBox.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (entries.isEmpty() || overlay.isOverlayOpen() || isSelectBoxOpen()) {
                    return false;
                }
                if (Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                        || Gdx.input.isKeyPressed(Input.Keys.SYM)
                        || Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT))) {
                    return false;
                }
                if (keycode == Input.Keys.UP) {
                    selectAdjacent(-1);
                    focusSelectBox();
                    return true;
                }
                if (keycode == Input.Keys.DOWN) {
                    selectAdjacent(1);
                    focusSelectBox();
                    return true;
                }
                return false;
            }
        });

        final Table controls = new Table();
        controls.add(prevButton).width(42f).height(38f).padRight(6f);
        controls.add(selectBox).growX().minWidth(140f).height(38f).padRight(6f);
        controls.add(nextButton).width(42f).height(38f).padRight(8f);
        controls.add(sourceToggleButton).height(38f).padRight(4f);
        controls.add(detailsToggleButton).height(38f).padRight(8f);
        controls.add(zoomOutButton).height(38f).padRight(4f);
        controls.add(zoomResetButton).height(38f).padRight(4f);
        controls.add(zoomInButton).height(38f).padRight(8f);
        controls.add(collapseButton).height(38f);

        final Table topBar = new Table();
        if (theme.getBar() != null) {
            topBar.setBackground(theme.getBar());
        }
        topBar.pad(8f, 12f, 6f, 12f);
        topBar.add(controls).growX().row();
        topBar.add(dialectPinLabel).growX().minWidth(0f).padTop(4f);
        return topBar;
    }

    private Table buildSplitArea() {
        final Table leftHeader = new Table();
        if (theme.getBar() != null) {
            leftHeader.setBackground(theme.getBar());
        }
        leftHeader.pad(5f, 12f, 5f, 12f);
        leftHeader.add(sourceHeaderLabel).left().padRight(8f);
        if (liveModeHost.supportsLiveEditor()) {
            leftHeader.add(sourcePreviewButton).height(29f).padRight(6f);
        }
        leftHeader.add(sourceHeaderStatsLabel).growX().minWidth(0f).right();

        final Table leftPane = new Table();
        leftPane.setClip(true);
        if (theme.getPanel() != null) {
            leftPane.setBackground(theme.getPanel());
        }
        leftPane.top().left();
        leftPane.add(leftHeader).growX().row();
        leftPane.add(buildDivider(1f, true)).height(1f).growX().row();
        leftPane.add(sourceScrollPane).grow();

        final Table rightHeader = new Table();
        if (theme.getBar() != null) {
            rightHeader.setBackground(theme.getBar());
        }
        rightHeader.pad(5f, 12f, 5f, 12f);
        rightHeader.add(new Label("Rendered Output", theme.getUi())).left().padRight(10f);
        rightHeader.add(liveEditorModeButton).height(34f).padRight(6f);
        rightHeader.add(multiPanelModeButton).height(34f).padRight(8f);
        rightHeader.add(editEmbedButton).height(34f).padRight(10f);
        rightHeader.add(renderHeaderStatsLabel).growX().minWidth(0f).right();

        final Table rightPane = new Table();
        rightPane.setClip(true);
        if (theme.getPanel() != null) {
            rightPane.setBackground(theme.getPanel());
        }
        rightPane.top().left();
        rightPane.add(rightHeader).growX().minWidth(0f).row();
        rightPane.add(buildDivider(1f, true)).height(1f).growX().row();
        rightPane.add(liveModeHost.getDirtySwitchBanner()).growX().minWidth(0f).row();
        rightPane.add(citationSourceBanner).growX().minWidth(0f).row();
        rightPane.add(warningBanner).growX().minWidth(0f).row();
        rightPane.add(renderedScrollPane).grow().minWidth(0f).row();
        rightPane.add(editorBridge.getPanel()).growX().minWidth(0f);

        final Table split = new Table();
        this.splitTableRef = split;
        this.leftPaneRef = leftPane;
        this.splitDividerRef = buildDivider(2f, false);
        this.sourcePaneSlot = split.add((Table) null).minWidth(0f).fill();
        this.splitDividerSlot = split.add((Table) null).growY().width(0f);
        split.add(rightPane).grow().uniformX().minWidth(0f);
        rebuildSplitPanes();
        return split;
    }

    private void rebuildSplitPanes() {
        if (sourcePaneSlot == null) {
            return;
        }
        final boolean show = isSourcePaneVisible();
        final Table wantedPane = show ? leftPaneRef : null;
        if (sourcePaneSlot.getActor() != wantedPane) {
            // Keep the editor mounted so resize/hide cannot clear its keyboard focus.
            sourcePaneSlot.setActor(wantedPane).expand(show, show).uniform(show, false);
            splitDividerSlot.setActor(show ? splitDividerRef : null).width(show ? 2f : 0f);
            splitTableRef.invalidateHierarchy();
        }
        updateSourceToggleLabel();
    }

    @Override
    protected void sizeChanged() {
        super.sizeChanged();
        rebuildSplitPanes();
    }

    @Override
    public void act(float delta) {
        // Coalesce pending document edits to one optional reader projection per frame.
        refreshSourcePreview();
        super.act(delta);
    }

    private boolean companionFits() {
        return getWidth() <= 0f || getWidth() >= MIN_COMPANION_WIDTH;
    }

    private void updateSourceToggleLabel() {
        sourceToggleButton.setDisabled(!companionFits());
        if (!companionFits()) {
            sourceToggleButton.setText("Side Pane");
        } else if (isSourcePaneVisible()) {
            sourceToggleButton.setText(sourceScrollPane.getActor() == draftPreview ? "Hide Preview" : "Hide Source");
        } else {
            sourceToggleButton.setText("Show Side Pane");
        }
    }

    void toggleSourcePreview() {
        if (isSourcePaneVisible() && selectedEntry != null
                && liveModeHost.getSingleDocumentDraft() != null) {
            previewRequested = !previewRequested;
            refreshSourcePreview();
        }
    }

    private void refreshSourcePreview() {
        final String draft = isSourcePaneVisible() && selectedEntry != null
                ? liveModeHost.getSingleDocumentDraft() : null;
        final boolean preview = previewRequested && draft != null;
        final Table wantedPane = preview ? draftPreview : sourceContent;
        sourcePreviewButton.setDisabled(draft == null);
        if (sourceScrollPane.getActor() != wantedPane) {
            sourceScrollPane.setActor(wantedPane);
            sourceScrollPane.setScrollY(0f);
            sourceHeaderLabel.setText(preview ? "Preview (read-only)" : "Source (exact verbatim)");
            sourcePreviewButton.setText(preview ? "Source" : "Preview");
            updateSourceToggleLabel();
        }
        if (preview) {
            draftPreview.showDraft(selectedEntry, draft);
        } else {
            draftPreview.clearDraft();
        }
    }

    private void refreshMetadataSlot() {
        if (metadataSlot == null) {
            return;
        }
        metadataSlot.clearChildren();
        if (detailsVisible) {
            metadataSlot.add(metadataBar).growX().row();
            metadataSlot.add(buildDivider(1f, true)).height(1f).growX();
        }
        invalidateHierarchy();
    }

    private Table buildFooterBar() {
        final Table footer = new Table();
        if (theme.getBar() != null) {
            footer.setBackground(theme.getBar());
        }
        footer.pad(5f, 12f, 6f, 12f);
        footer.add(footerStatusLabel).growX().minWidth(0f);
        return footer;
    }

    private Table buildDivider(float size, boolean horizontal) {
        final Table line = new Table();
        if (theme.getDivider() != null) {
            line.setBackground(theme.getDivider());
        }
        if (horizontal) {
            line.setHeight(size);
        } else {
            line.setWidth(size);
        }
        return line;
    }

    private void populateSelectBox() {
        updatingSelection = true;
        try {
            final Array<WtiExampleEntry> items = new Array<WtiExampleEntry>(entries.size());
            for (int i = 0; i < entries.size(); i++) {
                items.add(entries.get(i));
            }
            selectBox.setItems(items);
        } finally {
            updatingSelection = false;
        }
    }

    private void showEmptyCatalogState() {
        selectedIndex = -1;
        selectedEntry = null;
        currentRender = null;
        displayedSourceText = "";
        lineEndingSummary = "None";
        openInlineEmbedCount = 0;
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        lastOpenedInlineAddress = null;
        editEmbedButton.setDisabled(true);

        metadataBar.showEmpty();
        warningBanner.clearWarning();
        sourceHeaderStatsLabel.setText("0 B \u2022 None");
        sourceLabel.setText("");
        renderHeaderStatsLabel.setText("No document");
        paperCard.clearChildren();
        lastEventMessage = "Catalog is empty";
        refreshStatusMessage();
    }

    public boolean selectIndex(int index) {
        if (entries.isEmpty()) {
            return false;
        }
        final int wrapped = ((index % entries.size()) + entries.size()) % entries.size();
        final WtiExampleEntry entry = entries.get(wrapped);
        if (liveModeHost.guardDirtySwitch(selectedEntry, entry, wrapped)) {
            return false;
        }
        liveModeHost.hideDirtyBanner();
        citationSourceBanner.hide();
        overlay.closeOverlay();

        selectedIndex = wrapped;
        selectedEntry = entry;
        updateDisplayedSource("", entry.getSourceText());
        sourceScrollPane.setScrollY(0f);

        updatingSelection = true;
        try {
            selectBox.setSelected(entry);
        } finally {
            updatingSelection = false;
        }

        metadataBar.update(entry);

        final WtiRenderedDocument rendered = renderer.render(entry, hostListener);
        if (rendered == null) {
            throw new IllegalStateException("renderer returned null for example id " + entry.getId());
        }
        currentRender = rendered;
        final List<String> openAddresses = rendered.getOpenEmbedAddresses();
        openInlineEmbedCount = openAddresses == null ? 0 : openAddresses.size();
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        if (openAddresses != null) {
            previousOpenInlineAddresses.addAll(openAddresses);
        }
        lastOpenedInlineAddress = null;
        editorBridge.onDocumentLoaded(entry.getId(), displayedSourceText);
        refreshEditButtonState();

        if (!liveModeHost.mountLiveIfActive(entry)) {
            editEmbedButton.setVisible(true);
            paperCard.clearChildren();
            if (rendered.getActor() != null) {
                paperCard.add(rendered.getActor()).growX().minWidth(0f).top().left().pad(14f);
            }
        }
        renderedScrollPane.setScrollY(0f);

        warningBanner.update(rendered);
        renderHeaderStatsLabel.setText(rendered.getStatusSummary());
        final String reconcileWarning = editorBridge.getController().getLastReconcileWarning();
        final String loadedMessage = "Loaded " + (wrapped + 1) + "/" + entries.size() + ": " + entry.getTitle();
        lastEventMessage = (reconcileWarning != null && !reconcileWarning.isEmpty())
                ? loadedMessage + " | " + reconcileWarning
                : loadedMessage;
        refreshStatusMessage();
        invalidateHierarchy();
        return true;
    }

    private void updateDisplayedSource(String optionalPrefix, String text) {
        displayedSourceText = text == null ? "" : text;
        lineEndingSummary = WtiSourceStats.detectLineEndings(displayedSourceText);
        sourceHeaderStatsLabel.setText(WtiSourceStats.formatHeaderStats(optionalPrefix, displayedSourceText));
        sourceLabel.setText(displayedSourceText);
    }

    private void refreshStatusMessage() {
        final StringBuilder summary = new StringBuilder();
        summary.append(lastEventMessage);
        if (currentRender != null) {
            summary.append(" | ").append(currentRender.getStatusSummary());
        }
        summary.append(" | Inline open: ").append(openInlineEmbedCount);
        if (overlay != null && overlay.isOverlayOpen()) {
            summary.append(" | Overlay: ").append(overlay.getCurrentEmbedLabel());
        }
        statusMessage = summary.toString();
        footerStatusLabel.setText(statusMessage);
    }

    private String resolveCurrentRevision() {
        if (currentRender != null && currentRender.getDocument() != null) {
            return currentRender.getDocument().getRevision();
        }
        return selectedEntry != null ? selectedEntry.getId() : "demo";
    }

    private String resolveEditableOpenAddress() {
        if (lastOpenedInlineAddress != null
                && previousOpenInlineAddresses.contains(lastOpenedInlineAddress)
                && editorBridge.canEditAddress(lastOpenedInlineAddress)) {
            return lastOpenedInlineAddress;
        }
        if (currentRender != null) {
            final List<String> open = currentRender.getOpenEmbedAddresses();
            if (open != null) {
                for (int i = open.size() - 1; i >= 0; i--) {
                    final String addr = open.get(i);
                    if (editorBridge.canEditAddress(addr)) {
                        return addr;
                    }
                }
            }
        }
        return null;
    }

    private void refreshEditButtonState() {
        editEmbedButton.setDisabled(resolveEditableOpenAddress() == null);
    }

    private void applyUpdatedSource(String newSource, String statusDetail, Set<String> toRestore) {
        if (selectedEntry == null || newSource == null) {
            return;
        }
        final WtiExampleEntry updatedEntry = copyEntryWithSource(selectedEntry, newSource);
        updateDisplayedSource("", newSource);

        final WtiRenderedDocument rendered = renderer.render(updatedEntry, hostListener);
        if (rendered == null) {
            throw new IllegalStateException("renderer returned null for example id " + updatedEntry.getId());
        }
        currentRender = rendered;
        paperCard.clearChildren();
        if (rendered.getActor() != null) {
            paperCard.add(rendered.getActor()).growX().minWidth(0f).top().left().pad(14f);
        }
        warningBanner.update(rendered);
        renderHeaderStatsLabel.setText(rendered.getStatusSummary());

        restoringOpenEmbeds = true;
        try {
            if (toRestore != null) {
                for (String addr : toRestore) {
                    rendered.toggleEmbed(addr);
                }
            }
        } finally {
            restoringOpenEmbeds = false;
        }
        final List<String> openNow = rendered.getOpenEmbedAddresses();
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        if (openNow != null) {
            previousOpenInlineAddresses.addAll(openNow);
        }
        if (lastOpenedInlineAddress != null && !previousOpenInlineAddresses.contains(lastOpenedInlineAddress)) {
            lastOpenedInlineAddress = previousOpenInlineAddresses.isEmpty()
                    ? null
                    : new ArrayList<String>(previousOpenInlineAddresses)
                            .get(previousOpenInlineAddresses.size() - 1);
        }
        openInlineEmbedCount = previousOpenInlineAddresses.size();
        refreshEditButtonState();
        if (statusDetail != null && !statusDetail.isEmpty()) {
            lastEventMessage = statusDetail;
        }
        refreshStatusMessage();
        invalidateHierarchy();
    }

    private static WtiExampleEntry copyEntryWithSource(WtiExampleEntry base, String newSource) {
        return new WtiExampleEntry(
                base.getId(),
                base.getTitle(),
                base.getFeatureArea(),
                base.getQuestReferences(),
                base.getStatus(),
                base.getExpectedBehavior(),
                base.getDialectLimitation(),
                base.getTestReference(),
                newSource);
    }

    private void focusSelectBox() {
        final Stage stage = getStage();
        if (stage != null && !overlay.isOverlayOpen()) {
            stage.setKeyboardFocus(selectBox);
        }
    }

    // ---- public & package-private API ----

    public void toggleDetailsVisible() {
        detailsVisible = !detailsVisible;
        detailsToggleButton.setText(detailsVisible ? "Hide Details" : "Details");
        refreshMetadataSlot();
    }

    public void toggleSourcePaneVisible() {
        if (companionFits()) {
            sourcePaneRequested = !sourcePaneRequested;
            rebuildSplitPanes();
        }
    }

    public boolean isSourcePaneVisible() {
        return sourcePaneRequested && companionFits();
    }

    public boolean isDetailsVisible() {
        return detailsVisible;
    }

    public void selectNext() {
        if (!entries.isEmpty()) {
            selectIndex(selectedIndex + 1);
        }
    }

    public void selectPrevious() {
        if (!entries.isEmpty()) {
            selectIndex(selectedIndex - 1);
        }
    }

    public void collapseAll() {
        if (currentRender == null) {
            return;
        }
        currentRender.collapseAll();
        final List<String> openAddresses = currentRender.getOpenEmbedAddresses();
        openInlineEmbedCount = openAddresses == null ? 0 : openAddresses.size();
        lastEventMessage = "Collapsed all inline embeds";
        refreshStatusMessage();
    }

    @Override
    public Actor getRootActor() {
        return this;
    }

    @Override
    public boolean selectExample(String exampleId) {
        if (exampleId == null) {
            return false;
        }
        for (int i = 0; i < entries.size(); i++) {
            if (exampleId.equals(entries.get(i).getId())) {
                return selectIndex(i);
            }
        }
        return false;
    }

    @Override
    public WtiExampleEntry getSelectedExample() {
        return selectedEntry;
    }

    @Override
    public WtiRenderedDocument getCurrentRender() {
        return currentRender;
    }

    @Override
    public String getDisplayedSourceText() {
        return displayedSourceText;
    }

    @Override
    public String getStatusMessage() {
        return statusMessage;
    }

    @Override
    public boolean isOverlayOpen() {
        return overlay.isOverlayOpen();
    }

    @Override
    public void closeOverlay() {
        overlay.closeOverlay();
    }

    public SelectBox<WtiExampleEntry> getSelectBox() {
        return selectBox;
    }

    boolean isSelectBoxOpen() {
        return selectBox.getScrollPane().hasParent();
    }

    boolean selectAdjacent(int delta) {
        if (entries.isEmpty() || selectedIndex < 0) {
            return false;
        }
        final int target = selectedIndex + delta;
        return target >= 0 && target < entries.size() && selectIndex(target);
    }

    public Label getSourceLabel() {
        return sourceLabel;
    }

    public String getWarningBannerText() {
        return warningBanner.getWarningBannerText();
    }

    public String getDialectPinText() {
        return dialectPinLabel.getText().toString();
    }

    public String getLineEndingSummary() {
        return lineEndingSummary;
    }

    public ScrollPane getRenderedScrollPane() {
        return renderedScrollPane;
    }

    public ScrollPane getSourceScrollPane() {
        return sourceScrollPane;
    }

    public boolean editOpenEmbed() {
        final String target = resolveEditableOpenAddress();
        if (target == null) {
            lastEventMessage = "Open an inline embed first to edit it";
            refreshStatusMessage();
            return false;
        }
        return editorBridge.openEmbed(target);
    }

    public boolean editEmbed(String address) {
        return editorBridge.openEmbed(address);
    }

    public boolean reopenSavedDocument() {
        return editorBridge.reopenFromStore();
    }

    public boolean supportsLiveEditor() {
        return liveModeHost.supportsLiveEditor();
    }

    public WtiEditorWorkspaceHost getWorkspaceHost() {
        return liveModeHost.getWorkspaceHost();
    }

    public boolean isMultiPanelEnabled() {
        return liveModeHost.isMultiPanelEnabled();
    }

    public boolean isLiveEditorEnabled() {
        return liveModeHost.isLiveEditorEnabled();
    }

    public WtiStructuredDocumentView getLiveEditorView() {
        return liveModeHost.getActiveView();
    }

    public boolean isLiveEditorActor(Actor actor) {
        return liveModeHost.isLiveEditorActor(actor);
    }

    public void toggleMultiPanelMode() {
        liveModeHost.toggleMultiPanelMode(selectedEntry);
    }

    public void toggleLiveEditorMode() {
        liveModeHost.toggleLiveEditorMode(selectedEntry);
    }

    public WtiScopedEditorBridge getEditorBridge() {
        return editorBridge;
    }

    public WtiScopedEditorPanel getEditorPanel() {
        return editorBridge.getPanel();
    }

    public void setZoomListener(ZoomListener zoomListener) {
        this.zoomListener = zoomListener;
    }

    public void updateZoomLabel(String label) {
        if (label != null && !label.isEmpty()) {
            zoomResetButton.setText(label);
        }
    }

    public TextButton getEditEmbedButton() {
        return editEmbedButton;
    }

    TextButton getZoomOutButton() {
        return zoomOutButton;
    }

    TextButton getZoomResetButton() {
        return zoomResetButton;
    }

    TextButton getZoomInButton() {
        return zoomInButton;
    }

    public WtiDemoSeparateEmbedOverlay getOverlay() {
        return overlay;
    }

    static String detectLineEndings(String text) {
        return WtiSourceStats.detectLineEndings(text);
    }
}
