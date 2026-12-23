# Today's wti-lang parser, built from source

Copied unchanged from WtiBot/wti at `e80dc43f` ("get wti building on command line and importing into intellij again!"). The grammar last changed in `a28cd19` ("Add WtiBulletAst"). Paths there:

- `shared/src/main/jjtree/de/mocra/cy/shared/ast/Wti.jjt` → `jjtree/Wti.jjt`
- `shared/src/main/java/de/mocra/cy/shared/ast/*.java` → `java/de/mocra/cy/shared/ast/`
- `shared/src/main/java/de/mocra/cy/shared/render/{AstRenderer,NodeRenderer,NodeRendererMapping,RenderableAst}.java` → `java/de/mocra/cy/shared/render/`

`wti-parser.gradle` runs JJTree and JavaCC 7.0.4 on the grammar at build time; the hand-written AST replaces generated node files of the same name. No stand-ins: the XApi types the AST imports come from this build's real XApi libraries. Don't edit these files here; the new parser (WTI-PARSER-01) replaces them.

## SHA-256

```
ab13f0184f4c7dbf8228ac5d9b7d5bd8df50acae3c3a447f02f370e985154191  jjtree/Wti.jjt
cfbd3b0c930a2af7d717c2169a76ad8ea521bb521904013c5a9acb2110f4737b  java/de/mocra/cy/shared/ast/ComposableAstVisitor.java
69fb23be520b6ae202a1ab905947cbf6833dcabe4b71f1f2176e1d2a8cbefba0  java/de/mocra/cy/shared/ast/ContainerNode.java
424dc52544e4797730e65a51e25cb3b7e01981644562f04ddf70fe1075ff36c8  java/de/mocra/cy/shared/ast/FormatChars.java
47394a3f860880c7e3d9adc4bd54264864e95e8e6ad8ef86324cacf05d3c2103  java/de/mocra/cy/shared/ast/FormatState.java
1bc0b551ac45bfd431f0db7766c0fa9adb6aa73be25ca60835f3b2037ef30198  java/de/mocra/cy/shared/ast/HasIdentifier.java
24da0ca16faa38a51bb238109b0b6ea224054cb8f1c94e23c66716b4c328a63b  java/de/mocra/cy/shared/ast/HasUnparsedContent.java
f9f5ea1c14845f3c5ccaff7824f2d61c69bccec100c405b6ee242a73504fd567  java/de/mocra/cy/shared/ast/NodeWithBlock.java
2b999c8f64dff8094bc3830e88a72b837c0dc34dd52032f0c372f8fe6c1a3db1  java/de/mocra/cy/shared/ast/NodeWithId.java
310923b94ea0608b9311de92128d026a6fbcf250412825632c15fa2181ac4cfc  java/de/mocra/cy/shared/ast/NodeWithPermalink.java
9505c1ffffa0b55841b01952171857b85be4aeb9dca22927470a4fee49acf1e5  java/de/mocra/cy/shared/ast/NodeWithStringProviders.java
a10b004f315d38752f81e2677d9cb3e94dea7d18d8e7304c462b79401f81c521  java/de/mocra/cy/shared/ast/RenderableNode.java
76e26a4da88d840d1a61cc899680ba3f5b599c881658013e0af43d0e73e0c6f1  java/de/mocra/cy/shared/ast/SimpleNode.java
01c876ce61262c5584f7a87c2aa22cd169aacaea92b854c3e243eb7e0670509c  java/de/mocra/cy/shared/ast/VisitorContext.java
14731cb8c5ceb700719b14f0036a95af157003ec63225b9ab96b24c816334c8f  java/de/mocra/cy/shared/ast/WtiBlockAst.java
e477296ad67bd658b2feea4b49243b1aabeb3e9fe91243fbe53231f5cec3765b  java/de/mocra/cy/shared/ast/WtiBulletAst.java
c9ac27b7f4f0c83374023052858803218b0e84095efdbd3c29f82fbb1afe7d5d  java/de/mocra/cy/shared/ast/WtiCodeAst.java
658f8b2d88401e4def861a6e6bc68b6e1980bae4f04af4f8ea9a410fc51fcaae  java/de/mocra/cy/shared/ast/WtiCommandAst.java
43aa7e7292ea96e6d2413627abb2967139b3910a216e5c98f5248892cba526ae  java/de/mocra/cy/shared/ast/WtiContentAst.java
343a39e15268ea6eb5656a612f9cf0905633a251db0c3d6ddf55d8dbbd4bcc1c  java/de/mocra/cy/shared/ast/WtiEmbedAst.java
7db5015fbc6af7159489a09a6d4b7327164281d16859f1207c447671c7ad1c16  java/de/mocra/cy/shared/ast/WtiFormatAst.java
11cb406fe8147c156444fe35e54b4c5f3e8a9a11de9fed6d800f3c5ae446b4d2  java/de/mocra/cy/shared/ast/WtiLinkAst.java
3b236b9a234a437e2b2f04e136206c52ab3e79d82f008627c18000561a307d90  java/de/mocra/cy/shared/ast/WtiNestedAst.java
e0c4597417c15c480326d3479918356ea59a6b09a1d42414913c43893c5bcad9  java/de/mocra/cy/shared/ast/WtiQuotedAst.java
a72ac66afaa3af49cafd61a3ec5e73d44964243319b38a05717354cbdf6bb0bf  java/de/mocra/cy/shared/ast/WtiReferenceAst.java
c23176de8f6563fde36ac90b77cb94b1e1b248d8c6ffccb43af36a41f6643eb3  java/de/mocra/cy/shared/ast/WtiRowAst.java
6a0f22d7ecda612586acbfdd27589be479adb310fde7d26ccc0069a05672d74f  java/de/mocra/cy/shared/ast/WtiSectionAst.java
e3c0d7fc73af07b781c6ca96ea0c7812a30d2416ebb65573de1484d19463a4b9  java/de/mocra/cy/shared/ast/WtiTextAst.java
2c39d330f765ea7a193b1f3c73ee1b9e873437c941f3eb8fd692e8800e2b9638  java/de/mocra/cy/shared/ast/WtiWordAst.java
b556eb9dfbad122eb420866726e2ab9540e242c6756a4cced1f094d6371a5941  java/de/mocra/cy/shared/render/AstRenderer.java
fadebf4f929b10947e66f1d05e92b8bcfa08eb48d1742a4ccc24455d68d92a6d  java/de/mocra/cy/shared/render/NodeRenderer.java
a04d0dba7cc048a8277b0c38f395644930b530e0c8a8796905482543b957dba1  java/de/mocra/cy/shared/render/NodeRendererMapping.java
e29c835b5f5ad9c47b38a07887a2afd53580203724e34aeb5c98b16aeac73397  java/de/mocra/cy/shared/render/RenderableAst.java
```
