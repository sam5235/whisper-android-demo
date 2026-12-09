/** The transcript line being played, if any. */
export type Playing = { startUs: number; playing: boolean } | null;

export type TapAction = { kind: 'play'; seconds: number } | { kind: 'pause' } | { kind: 'resume' };

/** What tapping a transcript line does: play from it, or pause/resume if it is the current line. */
export function tapAction(current: Playing, lineStartUs: number): TapAction {
  if (current && current.startUs === lineStartUs) return { kind: current.playing ? 'pause' : 'resume' };
  return { kind: 'play', seconds: lineStartUs / 1e6 };
}
