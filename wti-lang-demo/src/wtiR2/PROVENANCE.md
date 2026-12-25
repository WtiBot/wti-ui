# Vendored `wti-lang` r2 Parser Provenance

Exact, unmodified pure-Java-8 copy of the landed `WTI-PARSER-01` r2 parser (`de.mocra.cy.lang.*`,
zero runtime dependencies) from `WtiBot/wti` `jxn/main`.

- **Source repository:** `WtiBot/wti`
- **Source commit:** `d2dd13e4b98cb46e1448709967382f1ea5ff1e92` (`d2dd13e4`)
- **Upstream PRs:** `WtiBot/wti#7` (r2 slice 1), `#8` (r2 slice 2), `#10` (r2 slice 3 — fenced code blocks)
- **File count:** 38
- **Manifest SHA-256:** `44268e3b325caaa505835cc0f941aedd97e5a439b16778303f23fa420879dfba`
- **Replacement path:** Once `de.mocra.cy:wti-lang` is published to `/opt/xapi/repo`, delete `src/wtiR2/` and replace the `srcDir` in `wti-lang-demoMain.gradle` with a single dependency coordinate.

| Path | Bytes | SHA-256 |
| --- | ---: | --- |
| `de/mocra/cy/lang/ast/Code.java` | 1028 | `4e915fab78a94c00605e125f4e2b701db9b6b65877786849e388cbfdd008153d` |
| `de/mocra/cy/lang/ast/CodeBlock.java` | 1761 | `5aebf179a03ad25e4a530f16123c5a9aec489394d38a1ea1240f6e98ac95231e` |
| `de/mocra/cy/lang/ast/Command.java` | 959 | `c86f116b624905ab0dcbfaf08e3bfe993768cc7a15ebaaaabfc7d704575d07b1` |
| `de/mocra/cy/lang/ast/Document.java` | 1077 | `c379a136b890c405395573bdd68352f5a7e5c17a10601b45f29d28115f5da3bf` |
| `de/mocra/cy/lang/ast/Embed.java` | 1324 | `732a89525e3386a7d59a751359da93b86a6deefcee928d9591f626b7d8ffbe62` |
| `de/mocra/cy/lang/ast/ErrorNode.java` | 365 | `6c3d6163bc1408ac7bbd486142c30a02ac3b396ae8ac0101f3515aeacf8abf51` |
| `de/mocra/cy/lang/ast/Inline.java` | 327 | `831d77de3ffb5f87b72951558da85e698da6367ed03e01127aca0c0094184e28` |
| `de/mocra/cy/lang/ast/Link.java` | 1004 | `de70052bb66ecc8019d1fdc5cc3b7c352a1433679551641f23aa77ae1a8b04d1` |
| `de/mocra/cy/lang/ast/Node.java` | 3013 | `deae6bb17c6cebf2dbac6135dae1182c950bcba449f593a13135221cb61c7997` |
| `de/mocra/cy/lang/ast/Outline.java` | 5060 | `13636a55586e374fde62672599e1f001375d043d52c63d764c310d2345e6e88d` |
| `de/mocra/cy/lang/ast/Quote.java` | 1268 | `0c192865a4b6fc7b9d6bd193ebae0ca2df4b6fbc9cb058863f5a4b27c0e5bb5d` |
| `de/mocra/cy/lang/ast/Reference.java` | 935 | `9ff05768b57f0819fccbfb5cfb149f28677ff6d88318fb5b024d04e7c41813e9` |
| `de/mocra/cy/lang/ast/Row.java` | 5722 | `249ee5d49d511c7faf466f573e71a4a3b9e7573493334743bf74b74569c7f0b6` |
| `de/mocra/cy/lang/ast/Run.java` | 1185 | `ff4d7fc866d4ae32224aedb8060571302aeb841d38a5b231acaf700804078dcc` |
| `de/mocra/cy/lang/ast/Section.java` | 1881 | `cae330895b6a55116b3fe2f71eb4af1e8fdc060a58ae6256c6a36121c1e5d88c` |
| `de/mocra/cy/lang/editor/DocumentSymbol.java` | 3817 | `80ca6569fde252fb3c4397869d72e7e031a054d314f16bb776ca76216d80a7f5` |
| `de/mocra/cy/lang/editor/FoldingRange.java` | 3132 | `c9673479148f275a7e048faa3c19ce96ca326aeef8a4e2cb0b05f1c0545410d8` |
| `de/mocra/cy/lang/editor/SemanticTokens.java` | 7977 | `f13787a45895d1298207d023f7ad2d9cd467a0018c3a9bb4ebdd6028c4f6d2e1` |
| `de/mocra/cy/lang/parse/EntryState.java` | 2554 | `072251a51a275fe86aa5f90088333236d96f1df0af49f4504981e4f1d920e99f` |
| `de/mocra/cy/lang/parse/FormatCursor.java` | 6173 | `97b744dc7b77075cc14ff0cc23693f4f47d36f08a5dd288ce1322f6bd1e65243` |
| `de/mocra/cy/lang/parse/FormatIndex.java` | 16165 | `14da0259c419631c73337c5298401ddbe7bfe95a619ef98b6d483cf6f6c4551c` |
| `de/mocra/cy/lang/parse/FormatKind.java` | 1915 | `1ff5ede311d0b2d4438439cbbe6423288817bfea9cc02683cc8d317d71a144b9` |
| `de/mocra/cy/lang/parse/FormatSpan.java` | 1758 | `21365cb3ef0ef9a85d2f2aaa784ac8962c1758eadf93efb619e40814024067d7` |
| `de/mocra/cy/lang/parse/ParseResult.java` | 2360 | `4d1ec93c67bfa324989b4510a592cbe04060aad664425c38b0b1ca9fbfda1a81` |
| `de/mocra/cy/lang/parse/Reparser.java` | 23636 | `48ce88b3421201b3c026daa4a91af0ca76dfbf71d5e58c7bc2d25fe5401bd01b` |
| `de/mocra/cy/lang/parse/TextEdit.java` | 1141 | `0b5727a03c585562543ad4cbbd1951c9ce10a695dd8523bbe2bf00d0dd7ba4e6` |
| `de/mocra/cy/lang/parse/WtiParser.java` | 36447 | `9abc2fbb7a8a3df0d4f9f38fd4e69950ac7c3282cfa68aa4a519ba489e92f198` |
| `de/mocra/cy/lang/syntax/Diagnostic.java` | 1747 | `c5a32e7c2688f0f55881aa94fb697d15adaceb4d6347205f44f12ffbe9c7e612` |
| `de/mocra/cy/lang/syntax/GreenBuilder.java` | 1920 | `858c81f629a25859ff4e3d3033410eae53880a9dc44b72ee6511d067178e135c` |
| `de/mocra/cy/lang/syntax/GreenElement.java` | 781 | `1e56405786f902e79d63f3e050e4da32d868538ad6edb5d74c89731d1bcd76a5` |
| `de/mocra/cy/lang/syntax/GreenNode.java` | 1210 | `70af75b555e8c115a67fa724955f63b6b145088cfdb911702a6f677222fa2c76` |
| `de/mocra/cy/lang/syntax/GreenToken.java` | 790 | `aa5dceae3e230d9844b2053790baeaaa00d7eca376e0a5c4fb0add5bcb43768a` |
| `de/mocra/cy/lang/syntax/LineIndex.java` | 3781 | `2163bffb3074fa1edc1d66acd7b2145ccaa46ab44c1b093d8a96a50a3e6aa6b6` |
| `de/mocra/cy/lang/syntax/SyntaxElement.java` | 2750 | `fb378661f03a67a99e67c7f66c2489bc9036f193aee1ad2c5efbc70bb7d3918c` |
| `de/mocra/cy/lang/syntax/SyntaxKind.java` | 6159 | `9944d4580f29fe7bbff1c50183b2bfcd153a72300d85830a4b963eabd70b8768` |
| `de/mocra/cy/lang/syntax/SyntaxNode.java` | 4933 | `44541b2749c05b3b01c0566954244e0f319fe747f432c860ac1501487c44cc22` |
| `de/mocra/cy/lang/syntax/SyntaxToken.java` | 1415 | `5f47a9798a968b0fad17283cba2324b425a642e126aef915bb287db68cce853c` |
| `de/mocra/cy/lang/syntax/TextSpan.java` | 1133 | `4a2ce69993698b48d7914c6c431564973de7c97a4355f5e93ab87307236782c0` |
