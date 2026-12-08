import { useCallback, useEffect, useRef, useState } from 'react';
import WhisperTranscriber, { JobState, ModelId, Status } from '../modules/whisper-transcriber';
import { shouldAutoResume } from './resume';
import { Ring } from './ring';

export type JobView = {
  status: Status | null;
  state: JobState;
  message: string | null;
  progressPct: number;
  realTimeFactor: number | null;
  pssSeries: number[];
  /** discard: delete the saved job first, so the run starts from the beginning. */
  start: (fileUri: string, modelId: ModelId, discard?: boolean) => Promise<void>;
  stop: () => Promise<void>;
  refresh: () => Promise<void>;
};

/** Live job status from the native module, plus the last 2 hours of memory samples. */
export function useJob(): JobView {
  const [status, setStatus] = useState<Status | null>(null);
  const [state, setState] = useState<JobState>('idle');
  const [message, setMessage] = useState<string | null>(null);
  const [rtf, setRtf] = useState<number | null>(null);
  const [pssSeries, setPssSeries] = useState<number[]>([]);
  const ring = useRef(new Ring<number>(240));
  const lastPss = useRef(0);

  const refresh = useCallback(async () => {
    const s = await WhisperTranscriber.getStatus();
    setStatus(s);
    setState(s.state);
  }, []);

  useEffect(() => {
    const p = WhisperTranscriber.addListener('onProgress', (e) => {
      setStatus((s) => (s ? { ...s, offsetUs: e.offsetUs, durationUs: e.durationUs, segmentCount: e.segmentCount } : s));
      setRtf(e.windowMillis / 30_000);
      if (e.pssKb !== lastPss.current) {
        lastPss.current = e.pssKb;
        ring.current.push(e.pssKb / 1024);
        setPssSeries(ring.current.toArray());
      }
    });
    const st = WhisperTranscriber.addListener('onState', (e) => {
      setState(e.state);
      setMessage(e.message ?? null);
    });
    (async () => {
      const s = await WhisperTranscriber.getStatus();
      setStatus(s);
      setState(s.state);
      if (s.lastError) setMessage(s.lastError);
      // The job was killed, not stopped by the user: pick it up again (but not forever if it keeps failing).
      if (shouldAutoResume(s)) {
        await WhisperTranscriber.start(s.fileUri!, s.modelId ?? 'base', false);
      }
    })();
    return () => { p.remove(); st.remove(); };
  }, []);

  const start = useCallback(async (fileUri: string, modelId: ModelId, discard = false) => {
    setMessage(null);
    if (discard) await WhisperTranscriber.reset();
    await WhisperTranscriber.start(fileUri, modelId, true);
  }, []);
  const stop = useCallback(() => WhisperTranscriber.stop(), []);

  const progressPct = status && status.durationUs > 0 ? (100 * status.offsetUs) / status.durationUs : 0;
  return { status, state, message, progressPct, realTimeFactor: rtf, pssSeries, start, stop, refresh };
}
