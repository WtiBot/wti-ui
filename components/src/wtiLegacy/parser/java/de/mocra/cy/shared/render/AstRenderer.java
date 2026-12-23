package de.mocra.cy.shared.render;

import xapi.collect.X_Collect;
import xapi.collect.api.ClassTo;
import xapi.debug.X_Debug;
import xapi.util.api.ConvertsValue;
import xapi.util.api.RemovalHandler;

import java.util.Iterator;

/**
 * Created by james on 19/10/15.
 */
public class AstRenderer {

  public static final AstRenderer getDefaultRenderer() { return new AstRenderer(); }

  static final NodeRenderer<RenderableAst, String> DEFAULT_NODE_RENDERER = new NodeRenderer<RenderableAst, String>() {

    private ThreadLocal<RenderableAst> lastItem = new ThreadLocal<>();

    @Override
    public String render(AstRenderer renderer, RenderableAst item) {
      final RenderableAst was = lastItem.get();
      if (item == was) {
        // We use assertions for our giant debug message to make it easy to compile out of production.
        assert false :
            "You have caused an infinite loop by defaulting calls to .render() to the AstRenderer, " +
            "while this AstRenderer defaults to asking the node to render itself.\n" +
            "You can fix this by either implementing render(AstRenderer) in " + item.getClass().getCanonicalName()+", " +
            "or by adding a renderer for aforementioned classname into this ast renderer: "+ this+".\n" +
            "To discover where this renderer is created, set a breakpoint in "+getClass().getCanonicalName();
        // Make production just throw a generic error message telling the dev to run with -ea to get a better message.
        throw X_Debug.recommendAssertions();
      }
      lastItem.set(item);
      try {
        return item.render(renderer);
      } finally {
        if (was == null) {
          lastItem.remove();
        } else {
          lastItem.set(was);
        }
      }
    }
  };

  private final ClassTo<NodeRenderer<RenderableAst, String>> renderers;
  private final ClassTo<Integer> locks;

  public void setDefaultRenderer(ConvertsValue<NodeRendererMapping, NodeRendererMapping> defaultRenderer) {
    this.defaultRenderer = defaultRenderer.convert(this.defaultRenderer);
  }

  private NodeRendererMapping defaultRenderer = cls -> DEFAULT_NODE_RENDERER;

  public AstRenderer() {
    renderers = X_Collect.newClassMap(Class.class.cast(NodeRenderer.class));
    locks = X_Collect.newClassMap(Integer.class);
  }

  public NodeRenderer<RenderableAst, String> getRenderer(Class<? extends RenderableAst> node) {
    final NodeRenderer<RenderableAst, String> renderer = renderers.getOrCompute(node, defaultRenderer);
    return renderer;
  }

  public boolean hasRenderer(Class<? extends RenderableAst> node) {
    return renderers.containsKey(node);
  }

  @SuppressWarnings({"unchecked"})
  public <N extends RenderableAst> AstRenderer withRenderer(Class<N> cls, NodeRenderer<N, String> renderer) {
    renderers.put(cls, (NodeRenderer<RenderableAst, String>) renderer);
    return this;
  }

  @SuppressWarnings({"unchecked"})
  public <N extends RenderableAst> RemovalHandler addRenderer(Class<N> cls, NodeRenderer<N, String> renderer) {
    final NodeRenderer<RenderableAst, String> was = renderers.put(cls, (NodeRenderer<RenderableAst, String>) renderer);
    return () -> {
      final NodeRenderer<RenderableAst, String> is = getRenderer(cls);
      if (is == renderer) { // This is lacking in a countdown lock mechanism
        renderers.put(cls, was);
      }
    };
  }

  public String getSnippet(Iterable<RenderableAst> asts) {

    StringBuilder b = new StringBuilder();
    final Iterator<RenderableAst> itr = asts.iterator();
    String[] rendered = itr.next().render(this).split("\n");
    b.append(rendered[0]);
    while (rendered.length == 1 && b.length() < 5 && itr.hasNext()) {
      final RenderableAst next = itr.next();
      rendered = next.render(this).split("\n");
      b.append(rendered[0]);
    }
    return b.toString();
  }
}
