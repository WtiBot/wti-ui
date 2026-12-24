package de.mocra.cy.shared.ast;

import de.mocra.cy.shared.render.AstRenderer;

import java.util.Optional;

/**
 * Created by james on 04/10/15.
 */
public class VisitorContext <Payload> {

  private AstRenderer renderer;

  private Payload payload;
  private Payload original;

  public AstRenderer getRenderer() {
    return renderer;
  }

  public Optional<AstRenderer> getRendererOptional() {
    return Optional.ofNullable(renderer);
  }

  public VisitorContext<Payload> setRenderer(AstRenderer renderer) {
    this.renderer = renderer;
    return this;
  }

  public Payload getPayload() {
    return payload;
  }
  public Payload getPayloadOriginal() {
    return original;
  }

  public VisitorContext<Payload> setPayload(Payload payload) {
    this.payload = payload;
    if (original == null) {
      original = payload;
    }
    return this;
  }

  public VisitorContext<Payload> duplicate() {
    final VisitorContext<Payload> copy = new VisitorContext<>();
    copy.renderer = renderer;
    copy.payload = payload;
    copy.original = original;
    return copy;
  }
}
