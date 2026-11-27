/**
 * Minimal shape of an mdast node. Only the fields this plugin reads are declared, so no extra
 * package is imported (research R-11).
 */
interface MdNode {
  type: string;
  children?: MdNode[];
}

/** Turns every `html` node, block and inline, into a `text` node with the same value. */
function htmlToText(node: MdNode): void {
  if (node.type === 'html') {
    node.type = 'text';
    return;
  }
  node.children?.forEach(htmlToText);
}

/**
 * remark plugin: raw HTML in the answer is shown as visible text and never becomes an element.
 * React escapes text nodes, so `<img ...>` and `<script>` appear as plain text (spec FR-038,
 * SC-012). Used together with `remarkGfm`; do not add `rehype-raw`.
 */
export function rawHtmlAsText() {
  return (tree: MdNode) => {
    htmlToText(tree);
  };
}
