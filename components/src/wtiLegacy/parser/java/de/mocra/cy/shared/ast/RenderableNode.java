package de.mocra.cy.shared.ast;

import de.mocra.cy.shared.render.AstRenderer;
import de.mocra.cy.shared.render.RenderableAst;

/**
 * Created by james on 19/10/15.
 */
public class RenderableNode extends SimpleNode implements RenderableAst {

  private AstRenderer renderer;

  public RenderableNode(int i) {
    super(i);
  }

  public RenderableNode(WtiAst p, int i) {
    super(p, i);
  }

  public AstRenderer getRenderer() {
    return renderer;
  }

  public RenderableNode setRenderer(AstRenderer renderer) {
    this.renderer = renderer;
    return this;
  }
}
