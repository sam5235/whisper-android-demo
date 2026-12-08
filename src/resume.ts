import type { ModelId, Status } from '../modules/whisper-transcriber';

/** Failed runs in a row after which the app stops restarting the job by itself. */
export const MAX_AUTO_RETRIES = 3;

/** True when the job was killed (not stopped, not finished, not failing again and again). */
export function shouldAutoResume(s: Status): boolean {
  return s.hasCheckpoint && !s.done && !s.userStopped && s.state !== 'running' && s.state !== 'loading'
    && !!s.fileUri && s.failures < MAX_AUTO_RETRIES;
}

/** What the start button does with the saved job: keep it, or replace it with a new one. */
export function resumeInfo(s: Status | null, model: ModelId, pickedUri: string | null):
  { label: 'Start' | 'Resume' | 'Start new' | 'Start over'; discardsTranscript: boolean } {
  if (!s || !s.hasCheckpoint) return { label: 'Start', discardsTranscript: false };
  const same = model === (s.modelId ?? 'base') && (!pickedUri || pickedUri === s.fileUri);
  if (!same) return { label: 'Start new', discardsTranscript: true };
  if (s.done) return { label: 'Start over', discardsTranscript: true };
  return { label: 'Resume', discardsTranscript: false };
}
