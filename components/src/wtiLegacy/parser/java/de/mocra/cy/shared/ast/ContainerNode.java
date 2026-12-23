package de.mocra.cy.shared.ast;

import de.mocra.cy.shared.render.AstRenderer;
import de.mocra.cy.shared.render.RenderableAst;
import xapi.collect.X_Collect;
import xapi.collect.api.IntTo;
import xapi.fu.itr.MappedIterable;

/**
 * Created by james on 19/10/15.
 */
public class ContainerNode extends RenderableNode {

  private final IntTo<RenderableAst> components;

  public ContainerNode(int i) {
    super(i);
    components = X_Collect.newList(RenderableAst.class);
  }

  public ContainerNode(WtiAst p, int i) {
    super(p, i);
    components = X_Collect.newList(RenderableAst.class);
  }

  @Override
  public final String render(AstRenderer renderer) {
    // We do not allow overriding the default rendering process for containers;
    // instead override renderHead, renderTail or renderChildren
    return super.render(renderer);
  }

  public void addText(String text) {
    components.add(TextRenderer.of(text));
  }

  public void addNode(RenderableAst renderable) {
    final Node asNode;
    if (renderable instanceof Node) {
      asNode = (Node) renderable;
    } else {
      asNode = new RenderableNode(SYSTEM_TYPE) {
        @Override
        public String render(AstRenderer renderer) {
          return renderable.render(renderer);
        }
      };
    }
    super.jjtAddChild(asNode, jjtGetNumChildren());
    components.add(renderable);
  }

  protected void insertNode(int index, RenderableAst renderable) {
    components.insert(index, renderable);
  }

  public MappedIterable<RenderableAst> getChildren() {
    return components.forEachItem();
  }

  @Override
  public String toString() {
    return render(AstRenderer.getDefaultRenderer());
  }

  @Override
  public void jjtAddChild(Node n, int i) {
    super.jjtAddChild(n, i);
    if (n instanceof RenderableAst) {
      components.insert(0, (RenderableAst) n);
    } else {
      String optional = nonRenderable(n);
      if (optional != null) {
        components.insert(0, ignored->optional);
      }
    }
  }

  @Override
  protected void renderChildren(AstRenderer renderer, StringBuilder b) {
    for (RenderableAst component : components.forEach()) {
      assert component != null : "No null children allowed, please!";
      final String text = component.render(renderer);
      b.append(text);
    }
  }

  protected String nonRenderable(Node component) {
    return null;
  }
}
