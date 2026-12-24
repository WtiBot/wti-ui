package de.mocra.cy.shared.render;

import de.mocra.cy.shared.render.RenderableAst.TextRenderer;

import java.util.function.Function;

/**
 * Created by james on 23/10/15.
 */
public interface NodeRenderer <In, Out> extends Function<In, Out> {

  /**
   * This method allows you to easily create new renderers via lambdas:
   * NodeRenderer.of(
   *   {@code (renderer, in) -> out}
   * )
   */
  static <I, O> NodeRenderer<I, O> of(NodeRenderer<I, O> lambda) {
    return lambda;
  }

  default boolean canRender(AstRenderer renderer, In item) {
    return item != null; // whatevs; do something useful in a subtype
  }

  Out render(AstRenderer renderer, In item);

  default AstRenderer getRenderer() {
    return AstRenderer.getDefaultRenderer();
  }

  @Override
  default Out apply(In in) {
    assert canRender(getRenderer(), in);
    return render(getRenderer(), in);
  }



  static NodeRenderer<RenderableAst, String> of(RenderableAst ast) {
    return (r, c) -> ast.render(r);
  }

  static NodeRenderer<RenderableAst, String> useUnlessMatches(TextRenderer ast, String pattern) {
    if (ast.matches(pattern)) {
      return null; // a line should not accept any text with a line break in it
    }
    return NodeRenderer.of(ast);
  }

  static NodeRenderer<RenderableAst, String> useIfMatches(TextRenderer ast, String pattern) {
    if (ast.matches(pattern)) {
      return NodeRenderer.of(ast);
    }
    return null;
  }
}
