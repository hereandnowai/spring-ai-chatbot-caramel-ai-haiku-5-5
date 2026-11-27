import { useEffect, useId, useRef, useState } from 'react';
import type { ThinkingStatus } from '../types/chat';

/** How close to the bottom counts as "at the bottom", in pixels. */
const FOLLOW_SLACK_PX = 8;

interface Props {
  /** Reasoning text. Rendered as plain text only. */
  thinking: string;
  status: ThinkingStatus;
  /** Epoch milliseconds at the first non-blank reasoning text. */
  startedAt?: number;
  /** Epoch milliseconds at the first answer token. */
  endedAt?: number;
}

/**
 * Toggle label (data-model.md section 2.4, research R-13). Seconds are rounded and never below 1.
 * Only the singular is special: "Thought for 1 second".
 */
export function thinkingLabel(
  status: ThinkingStatus,
  startedAt?: number,
  endedAt?: number,
): string {
  if (status === 'streaming') {
    return 'Thinking...';
  }
  if (status === 'stopped') {
    return 'Stopped';
  }
  const seconds =
    startedAt === undefined || endedAt === undefined
      ? 1
      : Math.max(1, Math.round((endedAt - startedAt) / 1000));
  return seconds === 1 ? 'Thought for 1 second' : `Thought for ${seconds} seconds`;
}

/**
 * The reasoning bubble above an answer. It is open while reasoning streams and collapses when the
 * answer starts. The customer can toggle it at any time (spec FR-026, data-model.md section 2.5).
 */
export function ThinkingBubble({ thinking, status, startedAt, endedAt }: Props) {
  const regionId = useId();
  const isStreaming = status === 'streaming';
  // The customer's toggle. Null means "follow the status".
  const [userToggle, setUserToggle] = useState<boolean | null>(null);
  // Clear the toggle when streaming ends. Adjusting state during render avoids an extra effect pass.
  const [wasStreaming, setWasStreaming] = useState(isStreaming);
  if (wasStreaming !== isStreaming) {
    setWasStreaming(isStreaming);
    if (!isStreaming) {
      setUserToggle(null);
    }
  }

  const expanded = userToggle ?? isStreaming;

  // Keep the newest reasoning in view, unless the customer has scrolled up inside the region.
  const regionRef = useRef<HTMLDivElement>(null);
  const followRef = useRef(true);
  useEffect(() => {
    const region = regionRef.current;
    if (region && followRef.current) {
      region.scrollTop = region.scrollHeight;
    }
  }, [thinking]);

  const handleScroll = () => {
    const region = regionRef.current;
    if (region) {
      const distanceFromBottom = region.scrollHeight - region.scrollTop - region.clientHeight;
      followRef.current = distanceFromBottom <= FOLLOW_SLACK_PX;
    }
  };

  return (
    <div className="thinking">
      <button
        type="button"
        className="thinking__toggle"
        aria-expanded={expanded}
        aria-controls={regionId}
        onClick={() => setUserToggle(!expanded)}
      >
        <span className="thinking__chevron" aria-hidden="true" data-open={expanded} />
        <span>{thinkingLabel(status, startedAt, endedAt)}</span>
      </button>
      <div
        id={regionId}
        ref={regionRef}
        className="thinking__text"
        aria-live="off"
        hidden={!expanded}
        onScroll={handleScroll}
      >
        {thinking}
      </div>
    </div>
  );
}
