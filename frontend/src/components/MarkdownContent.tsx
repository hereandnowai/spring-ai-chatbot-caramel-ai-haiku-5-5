import { isValidElement, useState, type ReactNode } from 'react';
import ReactMarkdown, { type Components } from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { rawHtmlAsText } from './rawHtmlAsText';

interface Props {
  /** Answer text from the model. Rendered as Markdown; raw HTML is never rendered as HTML. */
  text: string;
}

const REMARK_PLUGINS = [remarkGfm, rawHtmlAsText];

/** Collects the plain text of a React child tree (the code text of a fenced block). */
function textOf(node: ReactNode): string {
  if (typeof node === 'string' || typeof node === 'number') {
    return String(node);
  }
  if (Array.isArray(node)) {
    return node.map(textOf).join('');
  }
  if (isValidElement<{ children?: ReactNode }>(node)) {
    return textOf(node.props.children);
  }
  return '';
}

/** A fenced code block with a Copy button. The button is a real <button>, so Tab reaches it. */
function CodeBlock({ children }: { children?: ReactNode }) {
  const [status, setStatus] = useState<'idle' | 'copied' | 'failed'>('idle');
  // The HTML conversion appends one newline to a fenced block's text. Remove only that one, so the
  // copied text is the code exactly as written.
  const code = textOf(children).replace(/\n$/, '');

  const copy = () => {
    navigator.clipboard
      .writeText(code)
      .then(() => setStatus('copied'))
      .catch(() => setStatus('failed'));
  };

  return (
    <div className="code-block">
      <div className="code-block__bar">
        <button type="button" className="code-block__copy" onClick={copy}>
          Copy code
        </button>
        <span role="status" className="code-block__status">
          {status === 'copied' ? 'Copied' : status === 'failed' ? 'Copy failed' : ''}
        </span>
      </div>
      <div className="scroll-x">
        <pre>{children}</pre>
      </div>
    </div>
  );
}

/** Wide tables scroll sideways inside their own box, so the bubble does not overflow (FR-039). */
function ScrollTable({ children }: { children?: ReactNode }) {
  return (
    <div className="scroll-x">
      <table>{children}</table>
    </div>
  );
}

const LINK_PROTOCOLS = new Set(['http:', 'https:', 'mailto:']);

/** Only web and mail targets become links. Anything else (javascript:, ftp:, relative) is text. */
function isAllowedHref(href: string | undefined): boolean {
  try {
    return LINK_PROTOCOLS.has(new URL(href ?? '').protocol);
  } catch {
    return false;
  }
}

function SafeLink({ href, children }: { href?: string; children?: ReactNode }) {
  if (!isAllowedHref(href)) {
    return <>{children}</>;
  }
  return (
    <a href={href} target="_blank" rel="noopener noreferrer">
      {children}
    </a>
  );
}

/** Images are never loaded. The alt text, or the source, is shown as plain text instead. */
function TextImage({ alt, src }: { alt?: string; src?: string }) {
  return <>{alt || src || ''}</>;
}

const COMPONENTS: Components = {
  a: SafeLink,
  img: TextImage,
  pre: CodeBlock,
  table: ScrollTable,
};

/**
 * Renders an assistant answer as Markdown. No rehype-raw plugin is used, so raw HTML is not
 * turned into elements (spec FR-038, research R-11).
 */
export function MarkdownContent({ text }: Props) {
  return (
    <ReactMarkdown remarkPlugins={REMARK_PLUGINS} components={COMPONENTS}>
      {text}
    </ReactMarkdown>
  );
}
