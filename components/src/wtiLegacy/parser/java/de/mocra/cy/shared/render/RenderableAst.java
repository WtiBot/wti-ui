package de.mocra.cy.shared.render;

/**
 * Created by james on 19/10/15.
 */
public interface RenderableAst {

  String render(AstRenderer renderer);

  class TextRenderer implements RenderableAst {

    private final String text;

    public TextRenderer(String text) {this.text = text;}

    public boolean startsWith(String starts) {
      return text.startsWith(starts);
    }

    public boolean matches(String starts) {
      return text.matches(starts);
    }

    @Override
    public String render(AstRenderer renderer) {
      return text;
    }
    public static TextRenderer of(String text) {
      return new TextRenderer(text);
    }
  }
}
